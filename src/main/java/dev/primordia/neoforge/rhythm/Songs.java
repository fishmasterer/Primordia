package dev.primordia.neoforge.rhythm;

import dev.primordia.core.tribe.MusicRules.Instrument;
import dev.primordia.core.tribe.RhythmRules;
import dev.primordia.core.tribe.RhythmRules.Pattern;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.RhythmCallPayload;
import dev.primordia.neoforge.network.RhythmEndPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The server's side of the rhythm game ({@link RhythmRules}), whoever listens: it sends each call, waits for the player's
 * answer, starts a call again after a hit, and goes on to the next. The client keeps time and judges
 * ({@code client.RhythmClient}). What the calls are, who hears them and what comes of it is up to each kind of {@link Song}:
 * a performance for a rival tribe or practice ({@code tribe.RivalMusic}), or a set for a city's crowd
 * ({@code civ.vehicle.PreachSongs}). A player plays one at a time.
 */
public final class Songs {
    private Songs() {}

    /** One call: its pattern, its speed, and whether it counts (lessons don't). */
    public record Call(Pattern pattern, int step, int lesson) {
        public boolean counts() { return lesson == 0; }
    }

    /** No call under way (game ticks can be negative early in a world, so not -1). */
    public static final long NONE = Long.MIN_VALUE;

    /** One song under way. */
    public abstract static class Song {
        public final UUID player;
        public final ServerLevel level;
        public final List<Call> calls;
        private int index;
        /** The game tick the current call began (count-in included), or {@link #NONE} while waiting for {@link #nextAt}. */
        private long startAt = NONE, nextAt;
        private int passes, slips;
        private int missed;

        protected Song(UUID player, ServerLevel level, List<Call> calls, long firstCallAt) {
            this.player = player;
            this.level = level;
            this.calls = calls;
            this.nextAt = firstCallAt;
        }

        public Call call() { return calls.get(Math.min(index, calls.size() - 1)); }

        /** Whether every call has been answered. */
        public boolean played() { return index >= calls.size(); }

        public int passes() { return passes; }

        public int slips() { return slips; }

        /** Notes missed so far in the calls that count. */
        public int missed() { return missed; }

        public long startAt() { return startAt; }

        public int counted() { return (int) calls.stream().filter(Call::counts).count(); }

        public int countedSoFar() {
            int n = 0;
            for (int i = 0; i <= Math.min(index, calls.size() - 1); i++) if (calls.get(i).counts()) n++;
            return n;
        }

        /** Where the calls are played from. */
        protected abstract BlockPos at();

        /** Asked every tick before anything else. A song that can't go on ends itself here and returns false. */
        protected abstract boolean goesOn(MinecraftServer server, ServerPlayer p);

        /** The current call as the player's HUD shows it. */
        protected abstract RhythmCallPayload message(ServerPlayer p);

        /** A call that counts was answered, well or not. */
        protected void judged(MinecraftServer server, boolean pass) {}

        /** The last lesson is over. */
        protected abstract void lessonsOver(ServerPlayer p);

        /** A call is over and the next is up: a song ends itself here if it is done. */
        protected abstract void next(MinecraftServer server);

        /** Every tick of a call under way. */
        protected void during(MinecraftServer server, ServerPlayer p, long now) {}

        /** It is no longer under way, however that came. */
        protected void over() {}
    }

    /** player → their song. */
    private static final ServerScoped<Map<UUID, Song>> running = ServerScoped.of(HashMap::new); // memory-only: a song needs its player there, so the world closing cancels it (see register)

    public static void register() {
        WorldClock.every(1, Songs::tick);
        // Closing the world takes the player away, which cancels a song with no penalty.
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> stopping());
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getNewDamage() > 0) hurt(p);
        });
    }

    public static SoundEvent soundOf(Instrument i) {
        return switch (i) {
            case DRUM -> PrimordiaSounds.TRIBE_DRUM.get();
            case FLUTE -> PrimordiaSounds.TRIBE_FLUTE.get();
            case HORN -> PrimordiaSounds.TRIBE_HORN.get();
        };
    }

    // ---- which are under way ------------------------------------------------------------------------------------

    public static Optional<Song> of(UUID player) {
        return Optional.ofNullable(running.get().get(player));
    }

    /** The songs of one kind that are under way. */
    public static <T extends Song> List<T> all(Class<T> kind) {
        return running.get().values().stream().filter(kind::isInstance).map(kind::cast).toList();
    }

    /** Starts a song. One the player was playing is over. */
    public static void start(Song s) {
        of(s.player).ifPresent(Songs::cancel);
        running.get().put(s.player, s);
    }

    /** Takes a song off the list, without a word to the player. */
    public static void cancel(Song s) {
        if (running.get().remove(s.player, s)) s.over();
    }

    /** Ends a song with no outcome, telling the player's HUD. */
    public static void stop(ServerPlayer p, Song s) {
        end(p, s, 0);
    }

    /** Ends a song, telling the player's HUD how ({@link RhythmEndPayload}). */
    public static void end(@Nullable ServerPlayer p, Song s, int outcome) {
        cancel(s);
        if (p != null) Net.send(p, new RhythmEndPayload(outcome));
    }

    /** The world closes: every song is over. */
    public static void stopping() {
        for (Song s : List.copyOf(running.get().values())) cancel(s);
    }

    // ---- playing ------------------------------------------------------------------------------------------------

    /** The client's result for the call that started at {@code start}. */
    public static void answered(ServerPlayer p, long start, int hits, int strays) {
        Song s = running.get().get(p.getUUID());
        if (s == null || s.startAt == NONE || s.startAt != start) return; // an old call's result, from before a pause
        long now = p.server.overworld().getGameTime();
        Call c = s.call();
        // The answer bar has to have begun on the server too: no result before the call has been played.
        if (now - s.startAt < RhythmRules.answerStart(c.pattern(), c.step())) return;
        resolve(p.server, s, Math.max(0, hits), Math.max(0, strays));
    }

    /** A hit pauses the song: the call starts again after a moment, and doesn't count as a slip. */
    public static void hurt(ServerPlayer p) {
        Song s = running.get().get(p.getUUID());
        if (s == null) return;
        if (p.isDeadOrDying()) { stop(p, s); return; } // a death ends the song with no penalty
        long now = p.server.overworld().getGameTime();
        if (s.startAt == NONE || s.startAt > now) return; // already waiting: fire or poison doesn't stall it forever
        if (now - s.startAt >= RhythmRules.callLength(s.call().pattern(), s.call().step())) return;
        s.startAt = now + RhythmRules.HIT_PAUSE_TICKS;
        Net.send(p, s.message(p));
        Notify.bar(p, Notify.Tone.NOTE, "tribe.rival_music.hit_pause");
    }

    public static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        for (Song s : List.copyOf(running.get().values())) {
            ServerPlayer p = server.getPlayerList().getPlayer(s.player);
            if (p == null) { cancel(s); continue; }
            if (!s.goesOn(server, p)) continue;
            if (s.startAt == NONE) {
                if (now < s.nextAt) continue;
                s.startAt = now + 2; // a moment for the call to reach the client
                Net.send(p, s.message(p));
                continue;
            }
            Call c = s.call();
            long rel = now - s.startAt;
            int chief = RhythmRules.chiefStart(c.step()), answer = RhythmRules.answerStart(c.pattern(), c.step());
            // Others nearby hear the call where it is played; the player hears it on their own clock.
            if (rel >= chief && rel < answer && (rel - chief) % c.step() == 0) {
                int k = (int) ((rel - chief) / c.step());
                for (Instrument i : c.pattern().at(k)) {
                    BlockPos at = s.at();
                    s.level.playSound(p, at, soundOf(i), SoundSource.RECORDS, c.pattern().volume(k, i), c.pattern().pitch(k, i));
                    s.level.sendParticles(ParticleTypes.NOTE, at.getX() + 0.5, at.getY() + 2.6, at.getZ() + 0.5, 1, 0.3, 0.1, 0.3, 1);
                }
            }
            if (rel > RhythmRules.callLength(c.pattern(), c.step()) + RhythmRules.RESULT_GRACE_TICKS) resolve(server, s, 0, 0); // no answer came
            s.during(server, p, now);
        }
    }

    /** The call is over: score it, then on to the next one or the end of the song. */
    private static void resolve(MinecraftServer server, Song s, int hits, int strays) {
        Call c = s.call();
        boolean pass = RhythmRules.passes(hits, strays, c.pattern().noteCount());
        ServerPlayer p = server.getPlayerList().getPlayer(s.player);
        if (c.counts()) {
            if (pass) s.passes++;
            else s.slips++;
            s.missed += Math.max(0, c.pattern().noteCount() - hits);
            s.judged(server, pass);
        }
        s.index++;
        s.startAt = NONE;
        s.nextAt = server.overworld().getGameTime() + RhythmRules.GAP_TICKS;
        if (c.lesson() == RhythmRules.LESSONS.size() && p != null) s.lessonsOver(p);
        s.next(server);
    }

    // ---- for tests ----------------------------------------------------------------------------------------------

    /** For tests: the player's next call is sent and has begun this tick (its count-in is playing). */
    public static void forTestsStartNow(MinecraftServer server, UUID player) {
        begin(server, player, false);
    }

    /** For tests: the current call starts now (sent to the player) and its answer bar is already over. */
    public static void forTestsCallDue(MinecraftServer server, UUID player) {
        begin(server, player, true);
    }

    private static void begin(MinecraftServer server, UUID player, boolean played) {
        Song s = running.get().get(player);
        if (s == null) return;
        s.nextAt = 0;
        tick(server);
        if (s.startAt != NONE) s.startAt = server.overworld().getGameTime() - (played ? RhythmRules.callLength(s.call().pattern(), s.call().step()) : 0);
    }

    /** For tests: the player answers the current call, hitting every note or none. Returns the call's start tick. */
    public static long forTestsAnswer(ServerPlayer p, boolean allNotes) {
        forTestsCallDue(p.server, p.getUUID());
        Song s = running.get().get(p.getUUID());
        if (s == null) return -1;
        long start = s.startAt;
        answered(p, start, allNotes ? s.call().pattern().noteCount() : 0, 0);
        return start;
    }

    /** Cleared between game tests. */
    public static void reset() {
        stopping();
    }
}
