package dev.primordia.neoforge.arena;

import com.mojang.logging.LogUtils;
import dev.primordia.core.arena.ArenaEdge;
import dev.primordia.core.arena.ArenaLand;
import dev.primordia.core.arena.ArenaPlan;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.field.FieldTrip;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.ArenaWonPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Challenges in arenas of their own (docs/crowns.md), after {@link Fields}: the ground is made while everyone waits where
 * they are, then they are brought there with their companions, and go back to that very spot when it is over or they leave.
 * All of it is for the server thread.
 */
public final class Arenas {
    private Arenas() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** Chunks kept loaded round the middle, and how many of them must be there before anyone arrives: the whole plan. */
    private static final int HELD = 9, NEEDED = 6;
    /** How long those who were beaten stay before they are taken home. */
    private static final int BEATEN = 40;
    /** The key held to leave ({@code GateClient}). */
    public static final String LEAVE_KEY = "key.primordia.leave_arena";
    private static final TicketType<UUID> TICKET = TicketType.create("primordia_arena", UUID::compareTo);

    /** How asking for an arena went. */
    public enum Answer {
        COMING, ALREADY, NOT_HERE, NO_ROOM;

        public String key() {
            return "progress.arena." + name().toLowerCase(Locale.ROOT);
        }
    }

    private static final class State {
        final List<Arena> arenas = new ArrayList<>();
        /** Those being brought to an arena this instant. */
        final Set<UUID> moving = new HashSet<>();
        /** Those who fell and are taken home on the next tick. */
        final Set<UUID> fallen = new HashSet<>();
        /** Until which tick somebody who lost has to wait. */
        final Map<UUID, Integer> rest = new HashMap<>();
    }

    private static final ServerScoped<State> state = ServerScoped.of(State::new); // memory-only: a challenge ends with the server; FieldTrip takes its people home

    /** What makes the handler of a land's things. */
    private static Function<ArenaLand, ArenaHandler> handlers = land -> new ArenaHandler() {};

    /** Set once, as the mod loads. */
    public static void handledBy(Function<ArenaLand, ArenaHandler> maker) {
        handlers = maker;
    }

    // ---- asking -----------------------------------------------------------------------------------------------

    /** Brings a player to look at an arena, with as many of the companions near them as one player may bring. */
    public static Answer visit(ServerPlayer p, ArenaLand land) {
        List<UUID> pack = ArenaPacks.near(p).stream().limit(ArenaRules.pack(1)).map(Entity::getUUID).toList();
        return begin(land, Map.of(p, pack), handlers.apply(land), null);
    }

    /**
     * Starts a challenge.
     *
     * @param coming everyone who comes, and the companions each brings; more of them than {@link ArenaRules#pack} stay behind
     */
    public static Answer begin(ArenaLand land, Map<ServerPlayer, List<UUID>> coming, ArenaHandler handler) {
        return begin(land, coming, handler, null);
    }

    /** Starts a challenge of the apex at a lair. */
    static Answer begin(Map<ServerPlayer, List<UUID>> coming, Challenges.Challenge challenge) {
        ArenaLand land = Challenges.arena(challenge.land());
        return begin(land, coming, handlers.apply(land), challenge);
    }

    /** Starts one that counts for nothing ({@link TestFights}). With {@code lends}, whoever brings too few companions gets some for the fight. */
    static Answer beginTest(Map<ServerPlayer, List<UUID>> coming, Challenges.Challenge challenge, boolean lends) {
        Answer how = begin(coming, challenge);
        if (how != Answer.COMING) return how;
        Arena a = of(coming.keySet().iterator().next());
        a.test = true;
        a.lends = lends;
        return how;
    }

    private static Answer begin(ArenaLand land, Map<ServerPlayer, List<UUID>> coming, ArenaHandler handler, @Nullable Challenges.Challenge challenge) {
        if (coming.isEmpty() || coming.size() > ArenaPlan.PLAYERS) throw new IllegalArgumentException("One to four players, not " + coming.size());
        for (ServerPlayer p : coming.keySet()) {
            if (of(p) != null || Fields.phase(p).isPresent()) return Answer.ALREADY;
            if (p.level().dimension() != Level.OVERWORLD || !p.isAlive() || p.isSpectator() || Forms.isDowned(p)) return Answer.NOT_HERE;
        }
        if (!hasRoom()) return Answer.NO_ROOM;
        ServerPlayer first = coming.keySet().iterator().next();
        long seed = first.getRandom().nextLong();
        var access = first.server.registryAccess();
        // Laying the ground takes a tenth of a second, so it isn't done on the server thread.
        Arena a = new Arena(land, CompletableFuture.supplyAsync(() -> new ArenaChunks.Ground(ArenaPlan.of(land, seed), access), Util.backgroundExecutor()), handler);
        a.group = coming.size();
        a.challenge = challenge;
        a.befriending = challenge != null && challenge.befriend();
        coming.forEach((p, pack) -> {
            a.places.put(p.getUUID(), a.places.size());
            a.players.put(p.getUUID(), pack.stream().distinct().limit(ArenaRules.pack(coming.size())).toList());
        });
        state.get().arenas.add(a);
        return Answer.COMING;
    }

    public static boolean hasRoom() {
        return state.get().arenas.size() < PrimordiaConfig.get(PrimordiaConfig.ARENAS);
    }

    /** Ticks until somebody who lost may challenge again. */
    public static int rest(ServerPlayer p) {
        return Math.max(0, state.get().rest.getOrDefault(p.getUUID(), 0) - p.server.getTickCount());
    }

    static List<Arena> all() { return Collections.unmodifiableList(state.get().arenas); }

    /** The challenge somebody is in, or waits for the ground of. */
    @Nullable
    static Arena of(ServerPlayer p) {
        for (Arena a : state.get().arenas) if (a.players.containsKey(p.getUUID())) return a;
        return null;
    }

    /** The challenge that goes on at a place in the arena world. */
    @Nullable
    static Arena at(Level level, BlockPos pos) {
        for (Arena a : state.get().arenas) if (a.spot != null && a.spot.level() == level && a.holds(pos)) return a;
        return null;
    }

    public static Optional<Arena.Phase> phase(ServerPlayer p) {
        return Optional.ofNullable(of(p)).map(a -> a.phase);
    }

    static boolean moving(UUID player) {
        return state.get().moving.contains(player);
    }

    // ---- what happens there -----------------------------------------------------------------------------------

    /** Whether somebody can be hurt now: only while the fight is on, and not once they have fallen. */
    static boolean fighting(Entity e) {
        Arena a = at(e.level(), e.blockPosition());
        return a != null && a.phase == Arena.Phase.FIGHT && !state.get().fallen.contains(e.getUUID());
    }

    static boolean used(ServerPlayer p, BlockPos pos) {
        Arena a = of(p);
        return a != null && a.phase == Arena.Phase.FIGHT && !Forms.isDowned(p) && a.holds(pos) && a.handler.used(a, p, pos);
    }

    static void struck(Level level, @Nullable Entity by, BlockPos pos) {
        if (level.isClientSide || !ArenaLevel.is(level) || by instanceof ServerPlayer p && Forms.isDowned(p)) return;
        Arena a = at(level, pos);
        if (a != null && a.phase == Arena.Phase.FIGHT) a.handler.struck(a, by, pos);
    }

    /** Something burning comes down. */
    static void burned(Level level, Vec3 at) {
        Arena a = level.isClientSide || !ArenaLevel.is(level) ? null : at(level, BlockPos.containing(at));
        if (a != null) a.burned(at);
    }

    /** Somebody would die there. Nobody does: they are downed as anywhere if someone can get them up and nobody has before, or else they are out of it. Always true. */
    static boolean dying(ServerPlayer p, DamageSource source) {
        Arena a = of(p);
        int before = a == null ? 0 : a.downed.getOrDefault(p.getUUID(), 0);
        if (before < ArenaRules.REVIVES && Forms.goesDown(p, source)) {
            if (a != null) a.downed.put(p.getUUID(), before + 1);
            Notify.bar(p, Notify.Tone.DANGER, "progress.arena.one_revive");
            return true;
        }
        p.setHealth(1);
        state.get().fallen.add(p.getUUID()); // not from here, in the middle of the blow
        return true;
    }

    // ---- leaving ----------------------------------------------------------------------------------------------

    /** Takes a player out of an arena, or out of the one being made for them. False if they are in none. */
    public static boolean leave(ServerPlayer p) {
        Arena a = of(p);
        if (a == null && !ArenaLevel.is(p.level())) return false;
        home(a, p);
        return true;
    }

    /** By their own wish, from the key. It counts as lost while the fight goes on. */
    public static void leaves(ServerPlayer p) {
        if (ArenaLevel.is(p.level()) && !Forms.isDowned(p) && leave(p)) Notify.bar(p, Notify.Tone.NOTE, "progress.arena.left");
    }

    /** They are out of the challenge, and where they came from. */
    private static void home(@Nullable Arena a, ServerPlayer p) {
        if (a != null) out(a, p);
        if (ArenaLevel.is(p.level())) FieldTrip.back(p);
    }

    /** Ends a challenge for one player, wherever they are now: what is theirs goes back with them. */
    private static void out(Arena a, ServerPlayer p) {
        List<UUID> pack = a.players.remove(p.getUUID());
        boolean came = a.arrived.remove(p.getUUID());
        a.outside.remove(p.getUUID());
        boolean fell = state.get().fallen.remove(p.getUUID());
        if (!came) return;
        if (a.phase != Arena.Phase.OVER && !a.test) lost(p);
        ArenaPacks.home(p, a.level(), pack, !a.test);
        Fields.bringBelongings(p, a.level());
        Forms.standUp(p);
        p.removeAllEffects();
        for (var effect : a.atTheDoor.getOrDefault(p.getUUID(), List.of())) p.addEffect(effect);
        a.atTheDoor.remove(p.getUUID());
        if (fell) p.setHealth(Math.max(1, p.getMaxHealth() * (float) dev.primordia.core.companion.CompanionRules.REVIVE_HEALTH));
        p.clearFire();
        p.setAirSupply(p.getMaxAirSupply());
        TestKept kept = a.kept.remove(p.getUUID());
        if (kept == null) return;
        kept.giveBack(p);
        Notify.event(p, "creature", "progress.arena.test.over");
    }

    private static void lost(ServerPlayer p) {
        state.get().rest.put(p.getUUID(), p.server.getTickCount() + ArenaRules.REST);
    }

    /** Someone went to another world by themselves. */
    static void gone(ServerPlayer p) {
        Arena a = of(p);
        if (a != null) out(a, p);
        FieldTrip.forget(p);
    }

    /** Where to go back to stays with the player, for when they log in. */
    static void loggedOut(ServerPlayer p) {
        Arena a = of(p);
        if (a != null) out(a, p);
    }

    /** The server stops: everyone goes home first, so their file and their companions are saved there. */
    static void stop(MinecraftServer server) {
        for (Arena a : List.copyOf(state.get().arenas)) end(server, a);
    }

    // ---- each tick --------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        State s = state.get();
        for (Arena a : List.copyOf(s.arenas)) {
            boolean fine = false;
            try {
                fine = !a.players.isEmpty() && step(server, a);
            } catch (RuntimeException e) {
                LOG.error("Primordia had to end a challenge in the arena of {}", a.land, e);
            }
            if (!fine) end(server, a);
        }
        if (server.getTickCount() % 20 == 0) {
            // Nobody stays in an arena with no challenge.
            for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) if (ArenaLevel.is(p.level()) && of(p) == null) leave(p);
            s.rest.values().removeIf(until -> until <= server.getTickCount());
        }
        ArenaWorld.tick(server, ArenaWorld.Kind.APEX, !s.arenas.isEmpty());
    }

    /** False when the challenge can't go on, or is done with. */
    private static boolean step(MinecraftServer server, Arena a) {
        a.ticks++;
        switch (a.phase) {
            case MAKING -> {
                if (!a.making.isDone()) return mayWait(a);
                ArenaChunks.Ground ground = a.making.join();
                a.plan = ground.plan;
                a.spot = ArenaWorld.take(server, ArenaWorld.Kind.APEX, ground);
                if (a.spot == null) return false;
                a.spot.level().getChunkSource().addRegionTicket(TICKET, a.centre(), HELD, a.id);
                a.to(Arena.Phase.LOADING);
            }
            case LOADING -> {
                if (!loaded(a)) return mayWait(a);
                arrive(server, a);
                if (!a.players.isEmpty() && a.arrived.size() < a.players.size()) {
                    a.ticks = Math.min(a.ticks, ArenaRules.LANDING * 2);
                    return true; // somebody has yet to land
                }
                if (a.arrived.isEmpty()) return false;
                a.to(Arena.Phase.READY);
                if (a.challenge != null) Challenges.wake(a);
                a.started = true;
                a.handler.start(a);
                for (ServerPlayer p : a.players()) Notify.bar(p, Notify.Tone.HINT, "progress.arena.ready", Component.keybind(LEAVE_KEY));
            }
            case READY -> {
                fallen(server, a);
                bounds(server, a);
                edge(server, a);
                if (a.ticks < ArenaRules.READY) return true;
                a.to(Arena.Phase.FIGHT);
                tell(a, Notify.Tone.NEWS, a.befriending ? "progress.arena.meets" : "progress.arena.begins");
            }
            case FIGHT -> {
                fallen(server, a);
                bounds(server, a);
                edge(server, a);
                List<ServerPlayer> left = a.players();
                if (left.isEmpty()) return false;
                if (left.stream().allMatch(Forms::pastHelp)) {
                    tell(a, Notify.Tone.NOTE, "progress.arena.all_fell");
                    over(a, false);
                } else if (a.ticks >= ArenaRules.LIMIT) {
                    tell(a, Notify.Tone.NOTE, "progress.arena.time_up");
                    over(a, false);
                } else {
                    if (a.challenge != null) Challenges.tick(a);
                    a.handler.tick(a);
                }
            }
            case OVER -> {
                bounds(server, a);
                return a.ticks < 0;
            }
        }
        return true;
    }

    /** The fight is decided. Everyone stays a moment, and is then taken home. */
    static void over(Arena a, boolean won) {
        if (a.phase == Arena.Phase.OVER) return;
        if (!won && !a.test) a.players().forEach(Arenas::lost);
        a.to(Arena.Phase.OVER);
        a.ticks = won ? -ArenaRules.WON : -BEATEN;
        if (a.challenge != null) Challenges.over(server(a), a, won);
        if (won) for (ServerPlayer p : a.players()) Net.send(p, new ArenaWonPayload(Grants.settles(a), ArenaRules.WON));
        a.started = false;
        a.handler.end(a);
    }

    private static MinecraftServer server(Arena a) { return a.level().getServer(); }

    private static boolean mayWait(Arena a) {
        return Util.getMillis() - a.asked < ArenaRules.PATIENCE;
    }

    private static void tell(Arena a, Notify.Tone tone, String key) {
        for (ServerPlayer p : a.players()) Notify.bar(p, tone, key);
    }

    private static boolean loaded(Arena a) {
        ChunkPos c = a.centre();
        for (int x = -NEEDED; x <= NEEDED; x++) for (int z = -NEEDED; z <= NEEDED; z++)
            if (a.spot.level().getChunkSource().getChunkNow(c.x + x, c.z + z) == null) return false;
        return true;
    }

    private static void end(MinecraftServer server, Arena a) {
        if (a.started) {
            a.started = false;
            try {
                a.handler.end(a);
            } catch (RuntimeException e) {
                LOG.error("Primordia could not end the things in the arena of {}", a.land, e);
            }
        }
        boolean made = !a.arrived.isEmpty();
        for (UUID id : List.copyOf(a.players.keySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null) continue;
            if (!made) Notify.bar(p, Notify.Tone.NOTE, "progress.arena.failed");
            try {
                home(a, p);
            } catch (RuntimeException e) { // the others still go home, and the arena still closes
                LOG.error("Primordia could not take everyone home from the arena of {}", a.land, e);
            }
        }
        state.get().arenas.remove(a);
        if (a.spot == null) return;
        // What was put in goes with it, before its chunks do.
        List<Entity> rest = new ArrayList<>();
        for (Entity e : a.spot.level().getAllEntities()) if (!(e instanceof ServerPlayer) && a.holds(e.blockPosition())) rest.add(e);
        rest.forEach(Entity::discard);
        a.spot.level().getChunkSource().removeRegionTicket(TICKET, a.centre(), HELD, a.id);
        ArenaWorld.done(a.spot);
    }

    // ---- arriving ---------------------------------------------------------------------------------------------

    /** Brings everyone who isn't there yet. */
    private static void arrive(MinecraftServer server, Arena a) {
        for (UUID id : List.copyOf(a.players.keySet())) {
            if (a.arrived.contains(id)) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null || !p.isAlive() || p.isSpectator() || Forms.isDowned(p) || p.level().dimension() != Level.OVERWORLD) {
                a.players.remove(id);
                continue;
            }
            // Someone in mid-air would come back to it, and fall: they get a moment to land, and then come back to the ground below.
            Vec3 from = p.position();
            if (!p.onGround() && !p.isInWater() && !p.isPassenger() && !p.getAbilities().flying) {
                from = a.ticks < ArenaRules.LANDING ? null : FieldTrip.below(p).orElse(null);
                if (from == null) {
                    if (a.ticks % 20 == 1) Notify.bar(p, Notify.Tone.HINT, "progress.arena.land");
                    continue;
                }
            }
            // Out of the saddle first, so the way back leads to where they stand and not to a seat.
            if (p.isPassenger()) {
                p.stopRiding();
                from = p.position();
            }
            p.stopFallFlying();
            List<CreatureEntity> pack = new ArrayList<>();
            for (UUID c : a.players.get(id)) if (p.serverLevel().getEntity(c) instanceof CreatureEntity it && ArenaPacks.mayCome(p, it)) pack.add(it);
            if (a.test) p.closeContainer();
            TestKept kept = a.test ? TestKept.of(p) : null;
            FieldTrip.start(p, from);
            state.get().moving.add(id);
            try {
                toStart(a, p);
            } finally {
                state.get().moving.remove(id);
            }
            if (!ArenaLevel.is(p.level())) { // something else would not let them go
                FieldTrip.forget(p);
                a.players.remove(id);
                continue;
            }
            a.arrived.add(id);
            a.atTheDoor.put(id, p.getActiveEffects().stream().map(net.minecraft.world.effect.MobEffectInstance::new).toList());
            p.removeAllEffects();
            if (kept != null) {
                a.kept.put(id, kept);
                kept.save(p);
                if (p.isCreative()) p.setGameMode(GameType.SURVIVAL); // or the apex wouldn't fight them
                if (a.land == ArenaLand.CITY) p.addEffect(breath());
            }
            List<ArenaPlan.Spot> spots = a.plan.pack(a.places.get(id));
            List<UUID> came = new ArrayList<>();
            for (CreatureEntity c : pack) {
                ArenaPlan.Spot s = spots.get(came.size());
                if (ArenaPacks.send(p, a.spot.level(), c, a.at(s.x() + 0.5, s.y(), s.z() + 0.5), 180)) came.add(c.getUUID());
            }
            a.players.put(id, came);
            if (a.lends) for (int i = came.size(); i < ArenaRules.pack(a.group); i++) {
                ArenaPlan.Spot s = spots.get(i);
                ArenaPacks.lend(p, a.spot.level(), a.at(s.x() + 0.5, s.y(), s.z() + 0.5), 180, i, a.land == ArenaLand.CITY);
            }
        }
    }

    /** In a test nobody needs a body made for the water. */
    static MobEffectInstance breath() { return new MobEffectInstance(MobEffects.WATER_BREATHING, MobEffectInstance.INFINITE_DURATION, 0, false, false); }

    /** Stands someone at their place, looking to the apex. */
    private static void toStart(Arena a, ServerPlayer p) {
        ArenaPlan.Spot s = a.plan.starts().get(a.places.get(p.getUUID()));
        Vec3 at = a.at(s.x() + 0.5, s.y(), s.z() + 0.5);
        p.resetFallDistance();
        p.setDeltaMovement(0, 0, 0);
        p.teleportTo(a.spot.level(), at.x, at.y, at.z, 180, 0);
    }

    /** Whoever fell since the last tick is home. */
    private static void fallen(MinecraftServer server, Arena a) {
        for (UUID id : List.copyOf(a.arrived)) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null || !state.get().fallen.contains(id)) continue;
            home(a, p);
            Notify.bar(p, Notify.Tone.NOTE, "progress.arena.fell");
        }
    }

    /** Once a second: whoever has been past the edge too long has left, and whoever is where there is no ground is put back. */
    private static void bounds(MinecraftServer server, Arena a) {
        if (server.getTickCount() % 20 != 0) return;
        for (UUID id : List.copyOf(a.arrived)) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null) continue;
            Vec3 at = a.inPlan(p.position());
            if (at.y < ArenaPlan.LOW || Math.max(Math.abs(at.x), Math.abs(at.z)) > ArenaPlan.HALF - 1) toStart(a, p);
            else if (ArenaPlan.inside(at.x, at.z)) a.outside.remove(id);
            else if (a.phase != Arena.Phase.OVER) {
                int out = a.outside.merge(id, 20, Integer::sum);
                if (out > ArenaRules.OUTSIDE) {
                    home(a, p);
                    Notify.bar(p, Notify.Tone.NOTE, "progress.arena.left");
                } else Notify.bar(p, Notify.Tone.DANGER, "progress.arena.edge", (ArenaRules.OUTSIDE - out) / 20 + 1);
            }
        }
    }

    private static final net.minecraft.core.particles.DustParticleOptions EDGE = new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(1, 0.82f, 0.35f), 1.8f);

    /** Whoever comes near the end of the fight sees it as a curtain of light before they cross it, and is told once what it is (ArenaEdge). */
    private static void edge(MinecraftServer server, Arena a) {
        if (server.getTickCount() % ArenaEdge.EVERY_TICKS != 0) return;
        for (ServerPlayer p : a.players()) {
            Vec3 at = a.inPlan(p.position());
            if (!ArenaEdge.shows(at.x, at.z)) {
                a.toldEdge.remove(p.getUUID());
                continue;
            }
            for (double[] m : ArenaEdge.motes(at.x, at.y, at.z, server.getTickCount() / ArenaEdge.EVERY_TICKS)) {
                Vec3 w = a.at(m[0], m[1], m[2]);
                a.level().sendParticles(p, EDGE, true, w.x, w.y, w.z, 1, 0, 0, 0, 0);
            }
            if (ArenaEdge.told(at.x, at.z) && a.toldEdge.add(p.getUUID())) Notify.bar(p, Notify.Tone.HINT, "progress.arena.edge_ahead", ArenaRules.OUTSIDE / 20);
        }
    }

    /** How many motes of the edge's curtain a player would be shown now. */
    public static int forTestsEdge(ServerPlayer p) {
        Arena a = of(p);
        if (a == null) return 0;
        Vec3 at = a.inPlan(p.position());
        return ArenaEdge.motes(at.x, at.y, at.z, 0).size();
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** The challenge a player is in, as its handler sees it. */
    public static Arena forTestsArena(ServerPlayer p) {
        return of(p);
    }

    /** What is wrong with a land's ground, or "" if the game has every block and the biome it names. */
    public static String forTestsBuild(ArenaLand land, net.minecraft.core.RegistryAccess access) {
        try {
            new ArenaChunks.Ground(ArenaPlan.of(land, 1), access);
            return "";
        } catch (RuntimeException e) {
            return e.getMessage();
        }
    }
}
