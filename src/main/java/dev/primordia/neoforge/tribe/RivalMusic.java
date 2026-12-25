package dev.primordia.neoforge.tribe;

import dev.primordia.core.clock.WorldCalendar;
import dev.primordia.core.tribe.MusicRules;
import dev.primordia.core.tribe.MusicRules.Instrument;
import dev.primordia.core.tribe.RhythmRules;
import dev.primordia.core.tribe.RhythmRules.Pattern;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.goods.HideDrumItem;
import dev.primordia.neoforge.goods.InstrumentItem;
import dev.primordia.neoforge.network.RhythmCallPayload;
import dev.primordia.neoforge.network.RhythmEndPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Befriending a rival tribe by music, as a rhythm game (rules: {@link RhythmRules}, {@link MusicRules}). The chief uses
 * the rival's Totem with an instrument in hand to start a performance. Each call, the rival chief plays a pattern for a
 * bar and the player plays it back in the next on the Z, X and C keys; the client keeps time and judges
 * ({@code client.RhythmClient}), the server runs the calls, the rules and the outcome. Three passed performances, one
 * a day, befriend the rival. The first performance a player ever gives opens with three slow lessons that can't fail.
 * Using an instrument on your own Totem starts practice; the first good session of a day makes the chief "Rehearsed"
 * ({@link #rehearsed}). It replaced call-the-instrument (Dec 2026) and keeps its saved progress ("trials").
 *
 * <p>The player is not invincible while playing: the rival's guards drive off monsters that come close, and a hit
 * pauses the song and starts the call again, never counting as a slip.
 */
public final class RivalMusic {
    private RivalMusic() {}

    /** One call: its pattern, its speed, and whether it counts (lessons don't). */
    record Call(Pattern pattern, int step, int lesson) {
        boolean counts() { return lesson == 0; }
    }

    /** No call under way (game ticks can be negative early in a world, so not -1). */
    static final long NONE = Long.MIN_VALUE;

    /** One performance under way, for a rival or (with {@code rival} null) practice at the home Totem. */
    static final class Running {
        final UUID player, rival, tribe;
        final ServerLevel level;
        /** The Totem the music is played at: the rival's, or the chief's own in practice. */
        final BlockPos at;
        final List<Call> calls;
        int index;
        /** The game tick the current call began (count-in included), or {@link #NONE} while waiting for {@link #nextAt}. */
        long startAt = NONE, nextAt;
        int passes, slips, band;
        boolean rehearsed;
        Set<Instrument> stands = EnumSet.noneOf(Instrument.class);

        Running(UUID player, UUID rival, UUID tribe, ServerLevel level, BlockPos at, List<Call> calls, long firstCallAt) {
            this.player = player;
            this.rival = rival;
            this.tribe = tribe;
            this.level = level;
            this.at = at;
            this.calls = calls;
            this.nextAt = firstCallAt;
        }

        boolean practice() { return rival == null; }

        Call call() { return calls.get(Math.min(index, calls.size() - 1)); }

        int counted() { return (int) calls.stream().filter(Call::counts).count(); }

        int countedSoFar() {
            int n = 0;
            for (int i = 0; i <= Math.min(index, calls.size() - 1); i++) if (calls.get(i).counts()) n++;
            return n;
        }
    }

    /** player → their performance (a player plays one at a time; a rival hears one at a time, see {@link #performing}). */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Running>> running = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a performance needs its player there, so the world closing cancels it (see register)
    /** rival → [day, failed performances that day]. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, long[]>> failsToday = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: the saved retry time still holds a rival until tomorrow after a restart
    /** tribe → its rehearsal today. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Rehearsal>> rehearsals = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a day's buff; a restart forgets it

    /** A tribe's rehearsal: the day, the kin who played along, and whether the next performance has used its bonus. */
    static final class Rehearsal {
        final long day;
        final int band;
        boolean used;

        Rehearsal(long day, int band) {
            this.day = day;
            this.band = band;
        }
    }

    /** The flag set once the three lessons are done, in the player's persisted data (kept through death). */
    public static final String LESSONS_TAG = "primordia_rhythm_lessons";

    /** Whether the player has had the three lessons. */
    public static boolean lessonsDone(ServerPlayer p) {
        return p.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG).getBoolean(LESSONS_TAG);
    }

    /** Marks the lessons had, or (for tests) not. */
    public static void setLessonsDone(ServerPlayer p, boolean done) {
        var data = p.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);
        data.putBoolean(LESSONS_TAG, done);
        p.getPersistentData().put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG, data);
    }

    static void register() {
        WorldClock.every(1, RivalMusic::tick);
        // Closing the world takes the player away, which cancels a performance with no penalty.
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> stopping(e.getServer()));
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getNewDamage() > 0) hurt(p);
        });
    }

    // ---- instruments ------------------------------------------------------------------------------------------

    /** The instrument this stack is, or null. */
    public static Instrument instrumentOf(ItemStack stack) {
        if (stack.getItem() instanceof HideDrumItem) return Instrument.DRUM;
        return stack.getItem() instanceof InstrumentItem i ? i.kind() : null;
    }

    /** The instruments in the player's inventory. */
    public static List<Instrument> owned(ServerPlayer p) {
        List<Instrument> out = new ArrayList<>();
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            Instrument k = instrumentOf(inv.getItem(i));
            if (k != null && !out.contains(k)) out.add(k);
        }
        return out;
    }

    public static SoundEvent soundOf(Instrument i) {
        return switch (i) {
            case DRUM -> PrimordiaSounds.TRIBE_DRUM.get();
            case FLUTE -> PrimordiaSounds.TRIBE_FLUTE.get();
            case HORN -> PrimordiaSounds.TRIBE_HORN.get();
        };
    }

    /** A short phrase on the instrument, heard from {@code at}, with a few notes in the air. */
    public static void phrase(ServerLevel level, Vec3 at, Instrument i, float pitch) {
        BlockPos pos = BlockPos.containing(at);
        for (int n = 0; n < 3; n++) {
            float p = pitch + 0.1f * n;
            level.getServer().tell(new net.minecraft.server.TickTask(level.getServer().getTickCount() + n * 5,
                    () -> level.playSound(null, pos, soundOf(i), SoundSource.PLAYERS, 1.0f, p)));
        }
        level.sendParticles(ParticleTypes.NOTE, at.x, at.y + 2.1, at.z, 4, 0.4, 0.2, 0.4, 1);
    }


    // ---- starting -----------------------------------------------------------------------------------------------

    /** Whether this rival is listening to a performance (its members never start a fight during one). */
    public static boolean performing(UUID rival) {
        for (Running r : running.get().values()) if (rival.equals(r.rival)) return true;
        return false;
    }

    static Optional<Running> of(ServerPlayer p) {
        return Optional.ofNullable(running.get().get(p.getUUID()));
    }

    static Optional<Running> at(UUID rival) {
        for (Running r : running.get().values()) if (rival.equals(r.rival)) return Optional.of(r);
        return Optional.empty();
    }

    /** A player struck one of the rival's members: a performance of theirs for that rival ends badly. */
    static void struck(ServerPlayer p, UUID rival) {
        of(p).filter(r -> rival.equals(r.rival)).ifPresent(r -> finish(p.server, r, false, "tribe.rival_music.you_struck_them"));
    }

    /** The game tick the next in-game day starts. */
    static long nextDayAt(MinecraftServer server) {
        long dt = WorldClock.dayTime(server);
        return server.overworld().getGameTime() + (WorldCalendar.DAY_TICKS - Math.floorMod(dt, (long) WorldCalendar.DAY_TICKS));
    }

    static int failsToday(MinecraftServer server, UUID rival) {
        long[] f = failsToday.get().get(rival);
        return f == null || f[0] != WorldClock.day(server) ? 0 : (int) f[1];
    }

    /**
     * The chief uses the rival Totem holding {@code held}. An instrument starts a performance. Returns true if music
     * handled the use.
     */
    static boolean offer(ServerPlayer p, RivalTribe r, ItemStack held) {
        Instrument inst = instrumentOf(held);
        Optional<Running> on = at(r.id());
        if (on.isPresent()) {
            if (inst == null || !on.get().player.equals(p.getUUID())) Notify.bar(p, Notify.Tone.NOTE, "tribe.rival_music.performance_under_way");
            return true;
        }
        if (inst == null) return false;
        long now = p.server.overworld().getGameTime();
        if (!r.chiefHome(now)) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.rival_music.chief_is_away", r.name());
            return true;
        }
        if (!RhythmRules.triesLeftToday(failsToday(p.server, r.id()))) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.rival_music.come_back_tomorrow", r.name());
            return true;
        }
        if (!r.trialOpen(now)) {
            // A wait past the day's end is the once-a-day rest after a good performance or the day's last try.
            if (r.trialWaitTicks(now) >= nextDayAt(p.server) - now - 20) Notify.bar(p, Notify.Tone.NOTE, "tribe.rival_music.come_back_tomorrow", r.name());
            else Notify.bar(p, Notify.Tone.NOTE, "tribe.rival_music.catch_breath", r.name(), Rivals.minutesToNextTrial(p.server, r));
            return true;
        }
        if (!RivalRules.listens(RivalRules.mood(Rivals.meter(p.server, r)), Rivals.fedToday(p.server, r))) {
            Notify.event(p, "tribe", "tribe.rival_music.food_first", r.name());
            return true;
        }
        List<Instrument> wanted = r.wantedInstruments();
        Set<Instrument> stands = standsOf(p.server, r);
        // An instrument stand at home counts as bringing it: the kin carry it along (brief T2).
        List<Instrument> missing = MusicRules.missing(wanted, MusicRules.brought(owned(p), stands));
        if (!missing.isEmpty()) {
            Notify.event(p, "tribe", "tribe.rival_music.they_want_to_hear", r.name(), MusicRules.words(wanted), MusicRules.words(missing));
            return true;
        }
        ServerLevel level = Rivals.levelOf(p.server, r.camp().dim());
        if (level == null) return true;
        of(p).ifPresent(RivalMusic::cancel); // one song at a time
        List<Call> calls = new ArrayList<>(lessons(p));
        for (Pattern x : RhythmRules.pick(wanted.size(), r.seed(), r.trials().passed(), WorldClock.day(p.server)))
            calls.add(new Call(x, RhythmRules.STEP_TICKS, 0));
        Running run = new Running(p.getUUID(), r.id(), r.tribe(), level, RivalCamps.campPos(r), calls, now + 20);
        run.band = band(p.server, r).size();
        run.stands = stands;
        // A chief who rehearsed today brings that day's band and one more forgiven slip, once.
        Rehearsal rh = rehearsals.get().get(r.tribe());
        if (rh != null && rh.day == WorldClock.day(p.server) && !rh.used) {
            run.rehearsed = true; // spent when the performance ends (finish), not if it is cancelled
            run.band = Math.max(run.band, rh.band);
        }
        running.get().put(p.getUUID(), run);
        phrase(p.serverLevel(), p.position(), inst, 0.9f);
        if (calls.get(0).lesson() > 0) Notify.event(p, "tribe", "tribe.rival_music.lessons_first", r.name());
        Notify.event(p, "tribe", "tribe.rival_music.they_gather_to_listen", r.name(), run.counted());
        if (run.rehearsed) Notify.news(p, Notify.Tone.NEWS, "tribe.rival_music.rehearsed_bonus");
        if (run.band >= MusicRules.BAND_FULL) Notify.news(p, Notify.Tone.NOTE, "tribe.rival_music.full_band", run.band);
        else if (run.band > 0) Notify.news(p, Notify.Tone.NOTE, "tribe.rival_music.small_band", run.band, MusicRules.BAND_FULL);
        else Notify.news(p, Notify.Tone.HINT, "tribe.rival_music.no_band", MusicRules.BAND_FULL);
        return true;
    }

    /** The three slow lessons, for a player who has never had them; none for anyone else. */
    static List<Call> lessons(ServerPlayer p) {
        if (lessonsDone(p)) return List.of();
        List<Call> out = new ArrayList<>();
        for (int i = 0; i < RhythmRules.LESSONS.size(); i++) out.add(new Call(RhythmRules.LESSONS.get(i), RhythmRules.SLOW_STEP_TICKS, i + 1));
        return out;
    }

    /**
     * The chief uses their own Totem with an instrument: practice, four songs from the instruments they carry or have a
     * stand for. Returns true if it started.
     */
    public static boolean practice(ServerPlayer p, Tribe t, BlockPos totem) {
        if (of(p).isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.rival_music.already_playing");
            return false;
        }
        Set<Instrument> owned = EnumSet.noneOf(Instrument.class);
        owned.addAll(MusicRules.brought(owned(p), TribeRoles.work(p.server, t).stands()));
        List<Call> calls = new ArrayList<>(lessons(p));
        for (Pattern x : RhythmRules.practice(owned, p.server.overworld().getGameTime())) calls.add(new Call(x, RhythmRules.STEP_TICKS, 0));
        Running run = new Running(p.getUUID(), null, t.id(), p.serverLevel(), totem, calls, p.server.overworld().getGameTime() + 20);
        run.band = kinNear(p.serverLevel(), t.id(), totem).size();
        running.get().put(p.getUUID(), run);
        boolean fresh = !rehearsedToday(p.server, t.id());
        Notify.bar(p, Notify.Tone.NEWS, fresh ? "tribe.rival_music.practice_starts" : "tribe.rival_music.practice_again");
        return true;
    }

    /** The chief's tribe members near {@code at}. */
    static List<CreatureEntity> kinNear(ServerLevel level, UUID tribe, BlockPos at) {
        return level.getEntitiesOfClass(CreatureEntity.class, new AABB(at).inflate(MusicRules.RANGE),
                c -> c.isAlive() && TribeRoles.tribeOf(c).filter(x -> x.id().equals(tribe)).isPresent());
    }

    /** The instruments the chief's tribe has a built stand for. */
    static Set<Instrument> standsOf(MinecraftServer server, RivalTribe r) {
        return TribeSavedData.get(server).get(r.tribe()).map(t -> (Set<Instrument>) TribeRoles.work(server, t).stands())
                .orElse(EnumSet.noneOf(Instrument.class));
    }

    /** The chief's kin near this rival's Totem, and wild ones that answered its call (Wild Kin): the band that plays along. */
    static List<CreatureEntity> band(MinecraftServer server, RivalTribe r) {
        ServerLevel level = Rivals.levelOf(server, r.camp().dim());
        if (level == null) return List.of();
        return level.getEntitiesOfClass(CreatureEntity.class, new AABB(RivalCamps.campPos(r)).inflate(MusicRules.RANGE),
                c -> c.isAlive() && (TribeRoles.tribeOf(c).filter(t -> t.id().equals(r.tribe())).isPresent() || ChiefPowers.helps(c, r.tribe())));
    }

    // ---- rehearsal ----------------------------------------------------------------------------------------------

    /** Whether the tribe's chief had a good practice today. */
    public static boolean rehearsedToday(MinecraftServer server, UUID tribe) {
        Rehearsal r = rehearsals.get().get(tribe);
        return r != null && r.day == WorldClock.day(server);
    }

    /** A gatherer's work time, shortened by a quarter on a day its chief rehearsed (members inspired by the music). */
    public static int rehearsedPace(MinecraftServer server, UUID tribe, int ticks) {
        return rehearsedToday(server, tribe) ? Math.max(1, ticks * 3 / 4) : ticks;
    }

    // ---- playing ------------------------------------------------------------------------------------------------

    /**
     * The player played an instrument by using it. During a performance it is only music (the keys play the song);
     * otherwise it may answer a home camp's call. Returns false if it did nothing special.
     */
    public static boolean played(ServerPlayer p, Instrument inst) {
        if (of(p).isEmpty()) return dev.primordia.neoforge.home.HomeCamps.played(p, inst);
        phrase(p.serverLevel(), p.position(), inst, 1.0f);
        return true;
    }

    /** The client's result for the call that started at {@code start}. */
    public static void answered(ServerPlayer p, long start, int hits, int strays) {
        Optional<Running> found = of(p);
        if (found.isEmpty()) return;
        Running run = found.get();
        if (run.startAt == NONE || run.startAt != start) return; // an old call's result, from before a pause
        long now = p.server.overworld().getGameTime();
        Call c = run.call();
        // The answer bar has to have begun on the server too: no result before the chief has played.
        if (now - run.startAt < RhythmRules.answerStart(c.pattern(), c.step())) return;
        resolve(p.server, run, Math.max(0, hits), Math.max(0, strays));
    }

    /** A hit pauses the song: the call starts again after a moment, and doesn't count as a slip. */
    static void hurt(ServerPlayer p) {
        Optional<Running> found = of(p);
        if (found.isEmpty()) return;
        Running run = found.get();
        if (p.isDeadOrDying()) { stop(p, run); return; } // a death ends the song with no penalty
        long now = p.server.overworld().getGameTime();
        if (run.startAt == NONE || run.startAt > now) return; // already waiting: fire or poison doesn't stall it forever
        if (now - run.startAt >= RhythmRules.callLength(run.call().pattern(), run.call().step())) return;
        run.startAt = now + RhythmRules.HIT_PAUSE_TICKS;
        send(p, run);
        Notify.bar(p, Notify.Tone.NOTE, "tribe.rival_music.hit_pause");
    }

    /** The day the rests were last checked, so a new day (slept into, or set) frees every rival resting from music. */
    private static final dev.primordia.neoforge.util.ServerScoped<long[]> lastDay = dev.primordia.neoforge.util.ServerScoped.of(() -> new long[]{Long.MIN_VALUE}); // memory-only: a restart starts counting from that day

    static void newDay(MinecraftServer server, long now) {
        long day = WorldClock.day(server);
        long[] last = lastDay.get();
        if (last[0] == day) return;
        boolean first = last[0] == Long.MIN_VALUE;
        last[0] = day;
        if (first) return;
        // The once-a-day rest is saved as a game tick; sleeping or setting the time moves only the day, so end it here.
        for (RivalTribe r : List.copyOf(RivalSavedData.get(server).all()))
            if (!r.won() && r.trials().retryAt() > now) RivalSavedData.get(server).put(r.restedAt(now));
    }

    static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % 20 == 0) newDay(server, now);
        for (Running run : List.copyOf(running.get().values())) {
            ServerPlayer p = server.getPlayerList().getPlayer(run.player);
            if (p == null) { cancel(run); continue; }
            Optional<RivalTribe> rival = run.practice() ? Optional.empty() : RivalSavedData.get(server).get(run.rival);
            if (!run.practice() && (rival.isEmpty() || rival.get().won())) { stop(p, run); continue; }
            if (p.serverLevel() != run.level || p.position().distanceTo(Vec3.atBottomCenterOf(run.at)) > MusicRules.RANGE) {
                if (run.practice()) stop(p, run);
                else finish(server, run, false, "tribe.rival_music.you_walked_away");
                continue;
            }
            if (run.startAt == NONE) {
                if (now < run.nextAt) continue;
                run.startAt = now + 2; // a moment for the call to reach the client
                send(p, run);
                continue;
            }
            Call c = run.call();
            long rel = now - run.startAt;
            int chief = RhythmRules.chiefStart(c.step()), answer = RhythmRules.answerStart(c.pattern(), c.step());
            // Others nearby hear the chief's bar from the Totem; the player hears it on their own clock.
            if (rel >= chief && rel < answer && (rel - chief) % c.step() == 0) {
                int k = (int) ((rel - chief) / c.step());
                Instrument i = c.pattern().at(k);
                if (i != null) {
                    run.level.playSound(p, run.at, soundOf(i), SoundSource.RECORDS, c.pattern().volume(k), c.pattern().pitch(k));
                    run.level.sendParticles(ParticleTypes.NOTE, run.at.getX() + 0.5, run.at.getY() + 2.6, run.at.getZ() + 0.5, 1, 0.3, 0.1, 0.3, 1);
                }
            }
            if (rel > RhythmRules.callLength(c.pattern(), c.step()) + RhythmRules.RESULT_GRACE_TICKS) resolve(server, run, 0, 0); // no answer came
            if (!run.practice() && now % 20 == 0) guard(server, p, run);
        }
    }

    /** The rival's guards drive off monsters that come at the player while they play. */
    static void guard(MinecraftServer server, ServerPlayer p, Running run) {
        List<Mob> threats = run.level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(12), m -> m instanceof Enemy && m.isAlive());
        if (threats.isEmpty()) return;
        int i = 0;
        for (CreatureEntity g : RivalCamps.guards(server, run.rival)) {
            if (!g.isAlive() || g.getTarget() != null) continue;
            g.setTarget(threats.get(i++ % threats.size()));
        }
    }

    static void send(ServerPlayer p, Running run) {
        Call c = run.call();
        int needed = RivalRules.TRIALS_TO_WIN, nights = 0;
        String title = "";
        if (!run.practice()) {
            Optional<RivalTribe> r = RivalSavedData.get(p.server).get(run.rival);
            nights = r.map(x -> x.trials().passed()).orElse(0);
            title = r.map(RivalTribe::name).orElse("");
        }
        int carried = 0;
        if (run.band > 0) for (Instrument i : run.stands) carried |= 1 << i.ordinal();
        dev.primordia.neoforge.network.Net.send(p, new RhythmCallPayload(run.practice() ? 1 : 0, title, RhythmRules.indexOf(c.pattern()), c.step(), run.startAt,
                c.lesson(), c.counts() ? run.countedSoFar() : 0, run.counted(), nights, needed, run.slips,
                run.practice() ? 0 : RhythmRules.slipsAllowed(run.band, run.rehearsed), run.band, carried));
    }

    /** The call is over: score it, then on to the next one or the end of the performance. */
    static void resolve(MinecraftServer server, Running run, int hits, int strays) {
        Call c = run.call();
        boolean pass = RhythmRules.passes(hits, strays, c.pattern().noteCount());
        ServerPlayer p = server.getPlayerList().getPlayer(run.player);
        if (c.counts()) {
            if (pass) run.passes++;
            else run.slips++;
            if (!run.practice()) RivalSavedData.get(server).get(run.rival).ifPresent(r -> react(server, r, pass));
        }
        run.index++;
        run.startAt = NONE;
        run.nextAt = server.overworld().getGameTime() + RhythmRules.GAP_TICKS;
        if (c.lesson() == RhythmRules.LESSONS.size() && p != null) {
            setLessonsDone(p, true);
            Notify.bar(p, Notify.Tone.NEWS, run.practice() ? "tribe.rival_music.lessons_done_practice" : "tribe.rival_music.lessons_done");
        }
        if (run.practice()) {
            if (run.index >= run.calls.size()) finishPractice(server, run);
            return;
        }
        if (run.slips > RhythmRules.slipsAllowed(run.band, run.rehearsed)) finish(server, run, false, "tribe.rival_music.they_lose_interest");
        else if (run.index >= run.calls.size()) finish(server, run, true, "");
    }

    static void finishPractice(MinecraftServer server, Running run) {
        running.get().remove(run.player);
        ServerPlayer p = server.getPlayerList().getPlayer(run.player);
        boolean good = run.passes >= RhythmRules.PRACTICE_PASSES;
        if (p != null) dev.primordia.neoforge.network.Net.send(p, new RhythmEndPayload(3));
        if (p == null) return;
        if (good && !rehearsedToday(server, run.tribe)) {
            rehearsals.get().put(run.tribe, new Rehearsal(WorldClock.day(server), run.band));
            Notify.event(p, "tribe", "tribe.rival_music.rehearsed", run.band);
            for (CreatureEntity kin : kinNear(run.level, run.tribe, run.at)) {
                if (kin.onGround()) kin.getJumpControl().jump();
                run.level.sendParticles(ParticleTypes.NOTE, kin.getX(), kin.getY() + kin.getBbHeight() + 0.4, kin.getZ(), 2, 0.2, 0.1, 0.2, 1);
            }
        } else Notify.bar(p, Notify.Tone.NOTE, good ? "tribe.rival_music.practice_good" : "tribe.rival_music.practice_more", run.passes, run.counted());
    }

    /** The rival's members answer the music: a hop and notes for a good call, a grumble for a failed one. */
    static void react(MinecraftServer server, RivalTribe r, boolean right) {
        ServerLevel level = Rivals.levelOf(server, r.camp().dim());
        if (level == null) return;
        BlockPos camp = RivalCamps.campPos(r);
        level.playSound(null, camp, (right ? PrimordiaSounds.TRIBE_AGREE : PrimordiaSounds.TRIBE_GATHER).get(), SoundSource.NEUTRAL, 0.8f, right ? 1.3f : 0.6f);
        // The chief's own kin play along with a good call.
        if (right) for (CreatureEntity kin : band(server, r)) {
            if (kin.onGround()) kin.getJumpControl().jump();
            level.sendParticles(ParticleTypes.NOTE, kin.getX(), kin.getY() + kin.getBbHeight() + 0.4, kin.getZ(), 1, 0.2, 0.1, 0.2, 1);
        }
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(camp).inflate(MusicRules.RANGE),
                c -> RivalCamps.rivalOf(c).filter(r.id()::equals).isPresent())) {
            if (right && c.onGround()) c.getJumpControl().jump();
            level.sendParticles(right ? ParticleTypes.NOTE : ParticleTypes.ANGRY_VILLAGER, c.getX(), c.getY() + c.getBbHeight() + 0.4, c.getZ(), 1, 0.2, 0.1, 0.2, 1);
        }
    }

    static void finish(MinecraftServer server, Running run, boolean passed, String reason) {
        running.get().remove(run.player);
        Rehearsal rh = rehearsals.get().get(run.tribe);
        if (run.rehearsed && rh != null) rh.used = true;
        ServerPlayer p = server.getPlayerList().getPlayer(run.player);
        if (p != null) dev.primordia.neoforge.network.Net.send(p, new RhythmEndPayload(passed ? 1 : 2));
        boolean drums = !passed && RivalSavedData.get(server).get(run.rival).map(x -> Rivals.drums(server, x)).orElse(false);
        // A full band's good performance counts for two (never past the win), if the tribe has the Show for it
        // (TribeRules.performanceCap; instrument stands add to Show).
        double show = RivalSavedData.get(server).get(run.rival).flatMap(x -> TribeSavedData.get(server).get(x.tribe()))
                .map(t -> TribeTools.show(server, t)).orElse(0.0);
        int worth = Math.min(MusicRules.worth(run.band), dev.primordia.core.tribe.TribeRules.performanceCap(show));
        boolean capped = passed && worth < MusicRules.worth(run.band);
        int fails = failsToday(server, run.rival);
        if (passed) {
            for (int n = 0; n < worth; n++) {
                if (RivalSavedData.get(server).get(run.rival).map(RivalTribe::won).orElse(true)) break;
                Rivals.trialPassed(server, run.rival);
            }
            Rivals.restUntil(server, run.rival, nextDayAt(server)); // one performance a day
        } else {
            Rivals.trialFailed(server, run.rival);
            fails++;
            failsToday.get().put(run.rival, new long[]{WorldClock.day(server), fails});
            if (!RhythmRules.triesLeftToday(fails)) Rivals.restUntil(server, run.rival, nextDayAt(server));
        }
        Optional<RivalTribe> after = RivalSavedData.get(server).get(run.rival);
        if (p == null || after.isEmpty()) return;
        RivalTribe r = after.get();
        if (passed) {
            ServerLevel level = Rivals.levelOf(server, r.camp().dim());
            BlockPos camp = RivalCamps.campPos(r);
            if (level != null) level.sendParticles(ParticleTypes.HEART, camp.getX() + 0.5, camp.getY() + 2.5, camp.getZ() + 0.5, 8, 1.5, 0.5, 1.5, 0);
            // A win has its own line (Rivals.trialPassed).
            if (r.heardEnough()) Notify.event(p, "tribe", "tribe.rival_music.not_friends_yet", r.name());
            else if (!r.won()) Notify.event(p, "tribe", "tribe.rival_music.they_loved_it", r.name(), r.trials().passed(), RivalRules.TRIALS_TO_WIN);
            // A full band that counted once for want of Show says so, and what Show it needs.
            if (capped && !r.won()) Notify.news(p, Notify.Tone.HINT, "tribe.rival_music.show_too_low",
                    String.format(java.util.Locale.ROOT, "%.1f", show), (int) dev.primordia.core.tribe.TribeRules.SHOW_FOR_DOUBLE);
            return;
        }
        Notify.event(p, "tribe", reason, r.name());
        String retry = !RhythmRules.triesLeftToday(fails) ? "tribe.rival_music.retry_tomorrow"
                : drums ? "tribe.rival_music.retry_drum_circle"
                : r.trialOpen(server.overworld().getGameTime()) ? "tribe.rival_music.retry_goodwill" : "tribe.rival_music.retry_breather";
        Notify.news(p, Notify.Tone.HINT, retry);
    }

    public static void stopping(MinecraftServer server) {
        for (Running r : List.copyOf(running.get().values())) cancel(r);
    }

    /** Ends a performance with no outcome, telling the player's HUD. */
    static void stop(ServerPlayer p, Running r) {
        cancel(r);
        dev.primordia.neoforge.network.Net.send(p, new RhythmEndPayload(0));
    }

    static void cancel(Running r) {
        running.get().remove(r.player);
    }

    // ---- for tests ----------------------------------------------------------------------------------------------

    /** For tests: a performance of {@code calls} ritual calls starts for {@code player} at a rival, the first one due now. */
    public static void forTestsRun(MinecraftServer server, UUID player, UUID rival, int calls) {
        RivalTribe r = RivalSavedData.get(server).get(rival).orElseThrow();
        List<Call> list = new ArrayList<>();
        for (int i = 0; i < calls; i++) list.add(new Call(RhythmRules.byName("Ritual"), RhythmRules.STEP_TICKS, 0));
        ServerLevel level = Rivals.levelOf(server, r.camp().dim());
        running.get().put(player, new Running(player, rival, r.tribe(), level == null ? server.overworld() : level, RivalCamps.campPos(r), list, server.overworld().getGameTime()));
    }

    /** For tests: the performance at a rival has this many kin playing along. */
    public static void forTestsBand(UUID rival, int band) {
        at(rival).ifPresent(r -> r.band = band);
    }

    /** For tests: whether a rival has a performance under way. */
    public static boolean forTestsRunning(UUID rival) {
        return performing(rival);
    }

    /** For tests: whether {@code player} is playing (a performance or practice). */
    public static boolean forTestsPlaying(UUID player) {
        return running.get().containsKey(player);
    }

    /** For tests: the current call starts now (sent to the player) and its answer bar is already over. */
    public static void forTestsCallDue(MinecraftServer server, UUID player) {
        Running r = running.get().get(player);
        if (r == null) return;
        r.nextAt = 0;
        tick(server);
        r = running.get().get(player);
        if (r != null && r.startAt != NONE) r.startAt = server.overworld().getGameTime() - RhythmRules.callLength(r.call().pattern(), r.call().step());
    }

    /** For tests: the player answers the current call, hitting every note or none. Returns the call's start tick. */
    public static long forTestsAnswer(ServerPlayer p, boolean allNotes) {
        forTestsCallDue(p.server, p.getUUID());
        Running r = running.get().get(p.getUUID());
        if (r == null) return -1;
        long start = r.startAt;
        answered(p, start, allNotes ? r.call().pattern().noteCount() : 0, 0);
        return start;
    }

    /** For tests: the calls in the player's performance (lessons included), or -1. */
    public static int forTestsCalls(UUID player) {
        Running r = running.get().get(player);
        return r == null ? -1 : r.calls.size();
    }

    /** For tests: the lesson number of the player's current call (0 for a counted call), or -1. */
    public static int forTestsLesson(UUID player) {
        Running r = running.get().get(player);
        return r == null ? -1 : r.call().lesson();
    }

    /** For tests: a hit lands on the player now. */
    public static void forTestsHurt(ServerPlayer p) {
        hurt(p);
    }

    /** For tests: the tick the player's current call starts, or -1 between calls. */
    public static long forTestsStart(UUID player) {
        Running r = running.get().get(player);
        return r == null || r.startAt == NONE ? -1 : r.startAt;
    }

    /** For tests: the player's next call is sent and has begun this tick (its count-in is playing). */
    public static void forTestsStartNow(MinecraftServer server, UUID player) {
        Running r = running.get().get(player);
        if (r == null) return;
        r.nextAt = 0;
        tick(server);
        if (r.startAt != NONE) r.startAt = server.overworld().getGameTime();
    }

    /** For tests: a new day, so the rival listens again after a performance (its saved rest is over). */
    public static void forTestsRested(MinecraftServer server, UUID rival) {
        RivalSavedData.get(server).get(rival).ifPresent(r -> RivalSavedData.get(server).put(new RivalTribe(r.id(), r.tribe(), r.index(), r.name(),
                r.seed(), r.species(), r.diet(), r.colour(), r.camp(), r.members(), r.size(), r.food(), r.totemStanding(), r.chiefDownUntil(),
                r.goodwill(), r.raid(), r.trade(), new RivalTribe.Trials(r.trials().passed(), -1), r.wonBy())));
        failsToday.get().remove(rival);
    }

    /** For tests: runs the performances' clock once. */
    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }

    /** For tests: the tribe rehearsed today with this band. */
    public static void forTestsRehearse(MinecraftServer server, UUID tribe, int band) {
        rehearsals.get().put(tribe, new Rehearsal(WorldClock.day(server), band));
    }

    /** Cleared between game tests. */
    public static void reset() {
        running.get().clear();
        failsToday.get().clear();
        rehearsals.get().clear();
        lastDay.get()[0] = Long.MIN_VALUE;
    }
}
