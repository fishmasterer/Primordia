package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.MusicRules;
import dev.primordia.core.tribe.MusicRules.Instrument;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.goods.HideDrumItem;
import dev.primordia.neoforge.goods.InstrumentItem;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Befriending a rival tribe by music (rules: {@link MusicRules}). The chief uses the rival's Totem with an instrument
 * in hand to start a performance; the rival chief then calls for instruments one at a time and the player plays the
 * one called (using the instrument anywhere near the Totem). Three passed performances befriend the rival. It took
 * the place of the chief's trials after the Dec 2026 Tribe playtest and keeps their saved progress.
 */
public final class RivalMusic {
    private RivalMusic() {}

    /** One performance under way: whose, for which rival, its calls, and the call waiting for an answer. */
    static final class Running {
        final UUID player, rival;
        final List<Instrument> calls;
        MusicRules.Performance state = MusicRules.Performance.START;
        /** The instrument called for and not yet answered, or null between calls. */
        Instrument current;
        long callAt, nextAt;
        /** Kin of the chief's tribe playing along when the performance began ({@link MusicRules#BAND_FULL}). */
        int band;
        /** The instruments the chief's tribe has a stand for: the band answers calls for these (brief T2). */
        java.util.Set<Instrument> stands = java.util.EnumSet.noneOf(Instrument.class);

        Running(UUID player, UUID rival, List<Instrument> calls, long firstCallAt) {
            this.player = player;
            this.rival = rival;
            this.calls = calls;
            this.nextAt = firstCallAt;
        }
    }

    /** rival id → its performance. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Running>> running = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a performance needs its player there, so the world closing cancels it (see register)

    static void register() {
        WorldClock.every(5, RivalMusic::tick);
        // Closing the world takes the player away, which cancels a performance with no penalty.
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> stopping(e.getServer()));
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

    // ---- a performance ----------------------------------------------------------------------------------------

    /** Whether this rival is listening to a performance (its members never start a fight during one). */
    public static boolean performing(UUID rival) {
        return running.get().containsKey(rival);
    }

    static Optional<Running> of(ServerPlayer p) {
        for (Running r : running.get().values()) if (r.player.equals(p.getUUID())) return Optional.of(r);
        return Optional.empty();
    }

    /** A player struck one of the rival's members: a performance of theirs for that rival ends badly. */
    static void struck(ServerPlayer p, UUID rival) {
        Running r = running.get().get(rival);
        if (r != null && r.player.equals(p.getUUID())) finish(p.server, r, false, "tribe.rival_music.you_struck_them");
    }

    /**
     * The chief uses the rival Totem holding {@code held}. An instrument starts a performance (or answers the call of
     * the one under way). Returns true if music handled the use.
     */
    static boolean offer(ServerPlayer p, RivalTribe r, ItemStack held) {
        Instrument inst = instrumentOf(held);
        Running on = running.get().get(r.id());
        if (on != null) {
            if (inst != null && on.player.equals(p.getUUID())) played(p, inst);
            else Notify.bar(p, Notify.Tone.NOTE, "tribe.rival_music.performance_under_way");
            return true;
        }
        if (inst == null) return false;
        long now = p.server.overworld().getGameTime();
        if (!r.chiefHome(now)) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.rival_music.chief_is_away", r.name());
            return true;
        }
        if (!r.trialOpen(now)) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.rival_music.catch_breath", r.name(), Rivals.minutesToNextTrial(p.server, r));
            return true;
        }
        if (!RivalRules.listens(RivalRules.mood(Rivals.meter(p.server, r)), Rivals.fedToday(p.server, r))) {
            Notify.event(p, "tribe", "tribe.rival_music.food_first", r.name());
            return true;
        }
        List<Instrument> wanted = r.wantedInstruments();
        java.util.Set<Instrument> stands = standsOf(p.server, r);
        // An instrument stand at home counts as bringing it: the kin carry it along (brief T2).
        List<Instrument> missing = MusicRules.missing(wanted, MusicRules.brought(owned(p), stands));
        if (!missing.isEmpty()) {
            Notify.event(p, "tribe", "tribe.rival_music.they_want_to_hear", r.name(), MusicRules.words(wanted), MusicRules.words(missing));
            return true;
        }
        of(p).ifPresent(other -> cancel(other)); // one audience at a time
        Running run = new Running(p.getUUID(), r.id(), r.nextCalls(), now + MusicRules.START_TICKS);
        run.band = band(p.server, r).size();
        run.stands = stands;
        running.get().put(r.id(), run);
        phrase(p.serverLevel(), p.position(), inst, 0.9f);
        Notify.event(p, "tribe", "tribe.rival_music.they_gather_to_listen", r.name(), MusicRules.CALLS);
        if (run.band >= MusicRules.BAND_FULL) Notify.news(p, Notify.Tone.NOTE, "tribe.rival_music.full_band", run.band);
        else if (run.band > 0) Notify.news(p, Notify.Tone.NOTE, "tribe.rival_music.small_band", run.band, MusicRules.BAND_FULL);
        else Notify.news(p, Notify.Tone.HINT, "tribe.rival_music.no_band", MusicRules.BAND_FULL);
        return true;
    }

    /** The instruments the chief's tribe has a built stand for. */
    static java.util.Set<Instrument> standsOf(MinecraftServer server, RivalTribe r) {
        return TribeSavedData.get(server).get(r.tribe()).map(t -> (java.util.Set<Instrument>) TribeRoles.work(server, t).stands())
                .orElse(java.util.EnumSet.noneOf(Instrument.class));
    }

    /** The chief's kin near this rival's Totem, and wild ones that answered its call (Wild Kin): the band that plays along. */
    static List<CreatureEntity> band(MinecraftServer server, RivalTribe r) {
        ServerLevel level = Rivals.levelOf(server, r.camp().dim());
        if (level == null) return List.of();
        return level.getEntitiesOfClass(CreatureEntity.class, new AABB(RivalCamps.campPos(r)).inflate(MusicRules.RANGE),
                c -> c.isAlive() && (TribeRoles.tribeOf(c).filter(t -> t.id().equals(r.tribe())).isPresent() || ChiefPowers.helps(c, r.tribe())));
    }

    /**
     * The player played an instrument (used it in the air, or on the Totem). Returns false if they have no
     * performance under way, so the instrument does what it does elsewhere.
     */
    public static boolean played(ServerPlayer p, Instrument inst) {
        Optional<Running> found = of(p);
        if (found.isEmpty()) return dev.primordia.neoforge.home.HomeCamps.played(p, inst);
        Running run = found.get();
        phrase(p.serverLevel(), p.position(), inst, 1.0f);
        if (run.current == null) return true; // between calls: just music
        Optional<RivalTribe> rival = RivalSavedData.get(p.server).get(run.rival);
        if (rival.isEmpty()) { cancel(run); return true; }
        boolean right = inst == run.current;
        run.state = right ? run.state.right() : run.state.miss();
        react(p.server, rival.get(), right);
        if (!right) Notify.bar(p, Notify.Tone.NOTE, "tribe.rival_music.wrong_instrument", run.current.title);
        next(p.server, run);
        return true;
    }

    /** The call is over: on to the next one, or the end of the performance. */
    static void next(MinecraftServer server, Running run) {
        run.current = null;
        run.nextAt = server.overworld().getGameTime() + MusicRules.GAP_TICKS;
        switch (run.state.result(run.band)) {
            case PASSED -> finish(server, run, true, "");
            case FAILED -> finish(server, run, false, "tribe.rival_music.they_lose_interest");
            case GOING -> { }
        }
    }

    static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        for (Running run : List.copyOf(running.get().values())) {
            ServerPlayer p = server.getPlayerList().getPlayer(run.player);
            Optional<RivalTribe> rival = RivalSavedData.get(server).get(run.rival);
            if (p == null || rival.isEmpty() || rival.get().won()) { cancel(run); continue; }
            RivalTribe r = rival.get();
            Vec3 camp = Vec3.atBottomCenterOf(RivalCamps.campPos(r));
            if (!p.level().dimension().location().toString().equals(r.camp().dim()) || p.position().distanceTo(camp) > MusicRules.RANGE) {
                finish(server, run, false, "tribe.rival_music.you_walked_away");
                continue;
            }
            if (run.current == null) {
                if (now < run.nextAt) continue;
                run.current = run.calls.get(Math.min(run.state.answered(), run.calls.size() - 1));
                run.callAt = now;
                // The rival chief sings the call from its Totem, lower than the player's answer.
                phrase(p.serverLevel(), camp.add(0, 1, 0), run.current, 0.6f);
                callLine(p, run);
            } else if (now - run.callAt >= MusicRules.BAND_ANSWER_TICKS && MusicRules.bandAnswers(run.band, run.stands, run.current)) {
                // The kin answer from their stand's instrument when the chief hasn't (brief T2).
                bandPlays(server, r, run.current);
                run.state = run.state.right();
                react(server, r, true);
                Notify.bar(p, Notify.Tone.NEWS, "tribe.rival_music.band_answered", run.current.title);
                next(server, run);
            } else if (now - run.callAt > MusicRules.CALL_TICKS) {
                run.state = run.state.miss();
                react(server, r, false);
                Notify.bar(p, Notify.Tone.NOTE, "tribe.rival_music.too_slow", run.current.title);
                next(server, run);
            } else if ((now - run.callAt) % 20 < 5) {
                callLine(p, run); // keep the call on screen while it waits
            }
        }
    }

    /** The band plays the instrument from among them. */
    static void bandPlays(MinecraftServer server, RivalTribe r, Instrument i) {
        List<CreatureEntity> kin = band(server, r);
        if (kin.isEmpty()) return;
        CreatureEntity c = kin.get(0);
        phrase((ServerLevel) c.level(), c.position(), i, 1.0f);
    }

    static void callLine(ServerPlayer p, Running run) {
        Notify.bar(p, Notify.Tone.NEWS, "tribe.rival_music.play_the", run.current.title, run.state.answered() + 1, MusicRules.CALLS);
    }

    /** The rival's members answer the music: a hop and notes for a right call, a grumble for a miss. */
    static void react(MinecraftServer server, RivalTribe r, boolean right) {
        ServerLevel level = Rivals.levelOf(server, r.camp().dim());
        if (level == null) return;
        BlockPos camp = RivalCamps.campPos(r);
        level.playSound(null, camp, (right ? PrimordiaSounds.TRIBE_AGREE : PrimordiaSounds.TRIBE_GATHER).get(), SoundSource.NEUTRAL, 0.8f, right ? 1.3f : 0.6f);
        // The chief's own kin play along with a right answer.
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
        running.get().remove(run.rival);
        ServerPlayer p = server.getPlayerList().getPlayer(run.player);
        boolean drums = !passed && RivalSavedData.get(server).get(run.rival).map(x -> Rivals.drums(server, x)).orElse(false);
        // A full band's good performance counts for two (never past the win), if the tribe has the Show for it
        // (TribeRules.performanceCap; instrument stands add to Show).
        double show = RivalSavedData.get(server).get(run.rival).flatMap(x -> TribeSavedData.get(server).get(x.tribe()))
                .map(t -> TribeTools.show(server, t)).orElse(0.0);
        int worth = Math.min(MusicRules.worth(run.band), dev.primordia.core.tribe.TribeRules.performanceCap(show));
        boolean capped = passed && worth < MusicRules.worth(run.band);
        if (passed) for (int n = 0; n < worth; n++) {
            if (RivalSavedData.get(server).get(run.rival).map(RivalTribe::won).orElse(true)) break;
            Rivals.trialPassed(server, run.rival);
        }
        else Rivals.trialFailed(server, run.rival);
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
        String retry = drums ? "tribe.rival_music.retry_drum_circle"
                : r.trialOpen(server.overworld().getGameTime()) ? "tribe.rival_music.retry_goodwill" : "tribe.rival_music.retry_breather";
        Notify.news(p, Notify.Tone.HINT, retry);
    }

    public static void stopping(MinecraftServer server) {
        for (Running r : List.copyOf(running.get().values())) cancel(r);
    }

    static void cancel(Running r) {
        running.get().remove(r.rival);
    }

    /** For tests: a performance starts for {@code player} at a rival, with these calls, the first one due now. */
    public static void forTestsRun(MinecraftServer server, UUID player, UUID rival, List<Instrument> calls) {
        running.get().put(rival, new Running(player, rival, calls, server.overworld().getGameTime()));
    }

    /** For tests: the performance at a rival has this many kin playing along. */
    public static void forTestsBand(UUID rival, int band) {
        Running r = running.get().get(rival);
        if (r != null) r.band = band;
    }

    /** For tests: the performance at a rival has stands for these instruments. */
    public static void forTestsStands(UUID rival, java.util.Set<Instrument> stands) {
        Running r = running.get().get(rival);
        if (r != null) r.stands = stands;
    }

    /** For tests: the call at a rival was made this many ticks ago. */
    public static void forTestsCallAge(MinecraftServer server, UUID rival, long ticks) {
        Running r = running.get().get(rival);
        if (r != null) r.callAt = server.overworld().getGameTime() - ticks;
    }

    /** For tests: whether a rival has a performance under way. */
    public static boolean forTestsRunning(UUID rival) {
        return running.get().containsKey(rival);
    }

    /** For tests: the instrument a rival's performance is calling for now, or null. */
    public static Instrument forTestsCall(UUID rival) {
        Running r = running.get().get(rival);
        return r == null ? null : r.current;
    }

    /** For tests: runs the performances' clock once. */
    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }

    /** For tests: the pause before a rival's next call is over. */
    public static void forTestsSkipPause(UUID rival) {
        Running r = running.get().get(rival);
        if (r != null) r.nextAt = 0;
    }

    /** Cleared between game tests. */
    public static void reset() {
        running.get().clear();
    }
}
