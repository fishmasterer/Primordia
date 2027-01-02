package dev.primordia.neoforge.arena;

import com.mojang.logging.LogUtils;
import dev.primordia.core.arena.ArenaPlan;
import dev.primordia.core.arena.ColosseumLand;
import dev.primordia.core.arena.ColosseumPlan;
import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.contest.ColosseumRules;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.field.FieldTrip;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.Util;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Fights in colosseums of their own (docs/championships.md), after {@link Arenas}: the ground is made while the player waits by the keeper, then
 * they are brought there, and go back to that very spot when it is over or they leave. Whoever watches is brought to a seat and home the same way.
 * Only players travel: companions, heroes and mounts stay where they are. All of it is for the server thread.
 */
public final class Scenes {
    private Scenes() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** Chunks kept loaded round the middle, and how many of them must be there before anyone arrives: the whole plan. */
    private static final int HELD = 10, NEEDED = 7;
    private static final TicketType<UUID> TICKET = TicketType.create("primordia_colosseum", UUID::compareTo);

    private static final class State {
        final List<Scene> scenes = new ArrayList<>();
        /** Those being brought to one this instant. */
        final Set<UUID> moving = new HashSet<>();
        /** Those who fell and are taken home on the next tick. */
        final Set<UUID> fallen = new HashSet<>();
    }

    private static final ServerScoped<State> state = ServerScoped.of(State::new); // memory-only: a fight ends with the server; FieldTrip takes its people home

    // ---- asking -----------------------------------------------------------------------------------------------

    public static boolean hasRoom() { return state.get().scenes.size() < PrimordiaConfig.get(PrimordiaConfig.COLOSSEUMS); }

    /** Has a colosseum made for one player's fight. They are brought there when it is ready. */
    public static Scene open(ServerPlayer p, UUID city, ColosseumLand land, Scene.Fight fight) {
        long seed = city.getLeastSignificantBits();
        var access = p.server.registryAccess();
        // Laying the ground takes a tenth of a second, so it isn't done on the server thread.
        Scene s = new Scene(city, p.getUUID(), land, fight, CompletableFuture.supplyAsync(() -> ground(land, seed, access), Util.backgroundExecutor()));
        state.get().scenes.add(s);
        Notify.bar(p, Notify.Tone.HINT, "contest.city.coming");
        return s;
    }

    private static ArenaChunks.Ground ground(ColosseumLand land, long seed, RegistryAccess access) {
        return new ArenaChunks.Ground(ColosseumPlan.of(land, seed), ResourceLocation.withDefaultNamespace(land.biome()), access);
    }

    /** Brings somebody to a seat at a fight. False if it is over or every seat is taken. */
    public static boolean watch(ServerPlayer p, Scene s) {
        if (of(p) != null || s.closing >= 0 || s.watchers.size() - (s.watchers.containsKey(s.fighter) ? 1 : 0) >= ColosseumRules.WATCHERS || !fit(p)) return false;
        int seat = 0;
        while (s.watchers.containsValue(seat)) seat++;
        s.watchers.put(p.getUUID(), seat);
        return true;
    }

    /** Takes the player whose fight it is to a seat that is kept for them, where they are like whoever watches: somebody else fights for them. */
    public static void sits(ServerPlayer p, Scene s) {
        s.watchers.put(p.getUUID(), ColosseumRules.WATCHERS);
        toSeat(s, p, ColosseumRules.WATCHERS);
    }

    /** They are free to leave it again. */
    public static void rises(ServerPlayer p, Scene s) { s.watchers.remove(p.getUUID()); }

    /** Whether somebody can be brought to one now. */
    private static boolean fit(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && !Forms.isDowned(p) && Arenas.of(p) == null && Fields.phase(p).isEmpty() && !ArenaLevel.borrowed(p.level());
    }

    /** The one a player fights or watches in, or is to be brought to. */
    @Nullable
    public static Scene of(ServerPlayer p) {
        for (Scene s : state.get().scenes) if (s.fighter.equals(p.getUUID()) && !(s.closing >= 0 && !s.here.contains(p.getUUID())) || s.watchers.containsKey(p.getUUID())) return s;
        return null;
    }

    /** The fights of a city that can be watched now. */
    public static List<Scene> at(UUID city) { return state.get().scenes.stream().filter(s -> s.city.equals(city) && s.open()).toList(); }

    /** Whether a player is there only to watch, if only for this match. */
    public static boolean watches(ServerPlayer p) {
        if (!ArenaLevel.colosseum(p.level())) return false;
        Scene s = of(p);
        return s != null && s.watchers.containsKey(p.getUUID());
    }

    static boolean moving(UUID player) { return state.get().moving.contains(player); }

    @Nullable
    private static Scene around(Entity e) {
        for (Scene s : state.get().scenes) if (s.spot != null && s.spot.level() == e.level() && s.holds(e.blockPosition())) return s;
        return null;
    }

    /** Whether a blow may land: only while the fight is on, and neither on nor from anybody who watches. Who may strike whom beyond that is the fight's to say. */
    static boolean mayHurt(Entity hit, @Nullable Entity by) {
        Scene s = around(hit);
        return s != null && s.fighting() && !s.watchers.containsKey(hit.getUUID()) && (by == null || !s.watchers.containsKey(by.getUUID())) && !state.get().fallen.contains(hit.getUUID());
    }

    // ---- leaving ----------------------------------------------------------------------------------------------

    /** By their own wish, from the key. */
    public static void leaves(ServerPlayer p) {
        if (!ArenaLevel.colosseum(p.level())) return;
        Scene s = of(p);
        if (s == null || !s.fighter.equals(p.getUUID()) || s.closing >= 0) Notify.bar(p, Notify.Tone.NOTE, "progress.arena.left");
        out(p, false);
        home(p);
    }

    /** Somebody would die there. Nobody does: they are out of it. */
    static void fell(ServerPlayer p) {
        p.setHealth(1);
        state.get().fallen.add(p.getUUID()); // not from here, in the middle of the blow
    }

    /** Someone went to another world by themselves. */
    static void gone(ServerPlayer p) {
        out(p, false);
        FieldTrip.forget(p);
    }

    /** Where to go back to stays with the player, for when they log in. */
    static void loggedOut(ServerPlayer p) { out(p, false); }

    /** Ends a player's part in a fight, wherever they are. It is over with its fighter's. */
    private static void out(ServerPlayer p, boolean fell) {
        state.get().fallen.remove(p.getUUID());
        Scene s = of(p);
        if (s == null) return;
        boolean was = s.closing < 0;
        if (s.here.remove(p.getUUID())) Fields.bringBelongings(p, s.spot.level()); // what they threw goes with them, also into the save of whoever logs out
        if (s.watchers.remove(p.getUUID()) != null && !s.fighter.equals(p.getUUID())) return;
        s.finish(0);
        if (was) s.fight.left(p, fell);
    }

    private static void home(ServerPlayer p) {
        if (!ArenaLevel.colosseum(p.level())) return;
        Fields.bringBelongings(p, p.serverLevel());
        p.clearFire();
        p.setAirSupply(p.getMaxAirSupply());
        FieldTrip.back(p);
    }

    /**
     * The server stops: everyone goes home first, so their file is saved there. That is no choice of a player's, so what they were in counts as
     * never decided, but for whoever quits the game they host: that is leaving.
     */
    static void stop(MinecraftServer server) {
        for (Scene s : List.copyOf(state.get().scenes)) {
            ServerPlayer p = server.getPlayerList().getPlayer(s.fighter);
            if (p != null && s.closing < 0 && server.isSingleplayerOwner(p.getGameProfile())) guarded(s, () -> s.fight.left(p, false));
            s.finish(0); // before anyone goes home, or going would count as leaving
            end(server, s);
        }
    }

    // ---- each tick --------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        State now = state.get();
        for (Scene s : List.copyOf(now.scenes)) {
            boolean[] on = {false};
            guarded(s, () -> on[0] = step(server, s));
            if (on[0]) continue;
            if (s.closing < 0) {
                ServerPlayer p = server.getPlayerList().getPlayer(s.fighter);
                s.finish(0);
                if (p != null) Notify.bar(p, Notify.Tone.NOTE, "progress.arena.failed");
                guarded(s, () -> s.fight.failed(p));
            }
            end(server, s);
        }
        if (server.getTickCount() % 20 == 0) // nobody stays in a colosseum with no fight
            for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) if (ArenaLevel.colosseum(p.level()) && of(p) == null) home(p);
        ArenaWorld.tick(server, ArenaWorld.Kind.COLOSSEUM, !now.scenes.isEmpty());
    }

    private static void guarded(Scene s, Runnable what) {
        try {
            what.run();
        } catch (RuntimeException e) {
            LOG.error("Primordia had to end a fight in the colosseum of {}", s.land, e);
        }
    }

    /** False when it can't go on, or is done with. */
    private static boolean step(MinecraftServer server, Scene s) {
        s.ticks++;
        switch (s.phase) {
            case MAKING -> {
                if (s.closing >= 0) return false;
                if (!s.making.isDone()) return mayWait(s);
                ArenaChunks.Ground ground = s.making.join();
                s.plan = ground.colosseum;
                s.spot = ArenaWorld.take(server, ArenaWorld.Kind.COLOSSEUM, ground);
                if (s.spot == null) return false;
                s.spot.level().getChunkSource().addRegionTicket(TICKET, s.centre(), HELD, s.id);
                s.phase = Scene.Phase.LOADING;
                s.ticks = 0;
            }
            case LOADING -> {
                if (s.closing >= 0) return false;
                if (!loaded(s)) return mayWait(s);
                ServerPlayer p = server.getPlayerList().getPlayer(s.fighter);
                double[] at = s.plan.start(0, 2, 0, 1);
                Boolean came = p == null ? Boolean.FALSE : bring(p, s, s.at(at[0], at[1], at[2]), (float) at[3], s.ticks);
                if (came == null) return mayWait(s); // they have yet to land
                if (!came) return false;
                s.phase = Scene.Phase.OPEN;
                s.ticks = 0;
                Notify.bar(p, Notify.Tone.HINT, "progress.arena.ready", Component.keybind(Arenas.LEAVE_KEY));
                s.fight.ready(s);
            }
            case OPEN -> {
                for (UUID id : List.copyOf(s.watchers.keySet())) if (!s.here.contains(id)) seat(server, s, id);
                for (UUID id : List.copyOf(s.here)) {
                    ServerPlayer p = server.getPlayerList().getPlayer(id);
                    if (p == null) continue;
                    if (state.get().fallen.contains(id)) {
                        out(p, true);
                        p.setHealth(Math.max(p.getHealth(), (float) (p.getMaxHealth() * CompanionRules.REVIVE_HEALTH)));
                        home(p);
                    } else bounds(s, p);
                }
                return s.closing < 0 || !s.here.isEmpty() && s.closing-- > 0;
            }
        }
        return true;
    }

    private static boolean mayWait(Scene s) { return Util.getMillis() - s.asked < ArenaRules.PATIENCE; }

    private static boolean loaded(Scene s) {
        ChunkPos c = s.centre();
        for (int x = -NEEDED; x <= NEEDED; x++) for (int z = -NEEDED; z <= NEEDED; z++)
            if (s.spot.level().getChunkSource().getChunkNow(c.x + x, c.z + z) == null) return false;
        return true;
    }

    /** Keeps everybody on the ground there is, whoever watches in the seats, and lets nobody drown. */
    private static void bounds(Scene s, ServerPlayer p) {
        p.setAirSupply(p.getMaxAirSupply());
        Vec3 at = s.inPlan(p.position());
        Integer seat = s.watchers.get(p.getUUID());
        if (seat != null) {
            if (at.y < 1 || at.y > ArenaPlan.HIGH || ColosseumPlan.onSand(at.x, at.z, -1)) toSeat(s, p, seat);
        } else if (at.y < ArenaPlan.LOW || Math.max(Math.abs(at.x), Math.abs(at.z)) > ColosseumPlan.HALF - 1) {
            double[] to = s.plan.start(0, 2, 0, 1);
            Vec3 back = s.at(to[0], to[1], to[2]);
            p.resetFallDistance();
            p.teleportTo(s.level(), back.x, back.y, back.z, (float) to[3], 0);
        }
    }

    private static Vec3 seat(Scene s, int seat) {
        // Together, beside the ruler's box.
        ColosseumPlan.Seat throne = s.plan.throne();
        List<ColosseumPlan.Seat> near = s.plan.seats().stream().filter(x -> x.y() >= throne.y()).sorted(java.util.Comparator.comparingDouble(x -> Math.hypot(x.x() - throne.x(), x.z() - throne.z()))).limit((ColosseumRules.WATCHERS + 1) * 2L).toList();
        ColosseumPlan.Seat at = near.get(seat * 2 % near.size());
        return s.at(at.x() + .5, at.y(), at.z() + .5);
    }

    private static void toSeat(Scene s, ServerPlayer p, int seat) {
        Vec3 at = seat(s, seat);
        p.resetFallDistance();
        p.teleportTo(s.level(), at.x, at.y, at.z, 0, 15);
    }

    private static void seat(MinecraftServer server, Scene s, UUID id) {
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        Boolean came = p == null || s.closing >= 0 ? Boolean.FALSE : bring(p, s, seat(s, s.watchers.get(id)), 0, ArenaRules.LANDING);
        if (came == null || !came) s.watchers.remove(id);
        else Notify.bar(p, Notify.Tone.HINT, "contest.city.watching", Component.keybind(Arenas.LEAVE_KEY));
    }

    /** Brings somebody there. Null while they have yet to land, and false if they can't come. */
    @Nullable
    private static Boolean bring(ServerPlayer p, Scene s, Vec3 to, float turn, int waited) {
        if (!fit(p)) return false;
        // Someone in mid-air would come back to it, and fall: they get a moment to land, and then come back to the ground below.
        Vec3 from = p.position();
        if (!p.onGround() && !p.isInWater() && !p.isPassenger() && !p.getAbilities().flying) {
            from = waited < ArenaRules.LANDING ? null : FieldTrip.below(p).orElse(null);
            if (from == null) {
                if (waited % 20 == 1) Notify.bar(p, Notify.Tone.HINT, "progress.arena.land");
                return null;
            }
        }
        // Out of the saddle first, so the way back leads to where they stand and not to a seat.
        if (p.isPassenger()) {
            p.stopRiding();
            from = p.position();
        }
        p.ejectPassengers();
        p.stopFallFlying();
        FieldTrip.start(p, from);
        p.resetFallDistance();
        p.setDeltaMovement(0, 0, 0);
        state.get().moving.add(p.getUUID());
        try {
            p.teleportTo(s.spot.level(), to.x, to.y, to.z, turn, 0);
        } finally {
            state.get().moving.remove(p.getUUID());
        }
        if (!ArenaLevel.colosseum(p.level())) { // something else would not let them go
            FieldTrip.forget(p);
            return false;
        }
        s.here.add(p.getUUID());
        return true;
    }

    private static void end(MinecraftServer server, Scene s) {
        // Nobody is left behind: the ground goes only when everyone is home.
        for (UUID id : List.copyOf(s.here)) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) guarded(s, () -> home(p));
        }
        state.get().scenes.remove(s);
        guarded(s, () -> s.fight.closed(s));
        if (s.spot == null) return;
        s.creatures().forEach(Entity::discard);
        s.spot.level().getChunkSource().removeRegionTicket(TICKET, s.centre(), HELD, s.id);
        ArenaWorld.done(s.spot);
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** What is wrong with a land's ground, or "" if the game has every block and the biome it names. */
    public static String forTestsBuild(ColosseumLand land, RegistryAccess access) {
        try {
            ground(land, 1, access);
            return "";
        } catch (RuntimeException e) {
            return e.getMessage();
        }
    }

    /** What a server that stops does. */
    public static void forTestsStop(MinecraftServer server) { stop(server); }

    /** Whether the world is open now. */
    public static Optional<ArenaLevel> forTestsLevel() { return ArenaWorld.level(ArenaWorld.Kind.COLOSSEUM); }
}
