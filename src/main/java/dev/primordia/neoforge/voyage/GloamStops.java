package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.fight.StopRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The Crossing's stops in the game ({@link StopRules}): which star is one for whom, which are clear, and what holds a drive back there. */
public final class GloamStops {
    private GloamStops() {}

    private static final ServerScoped<Map<String, Long>> clear = ServerScoped.of(HashMap::new); // memory-only: a restart only brings the interceptors back
    private static final ServerScoped<Set<UUID>> told = ServerScoped.perPlayer(HashSet::new); // memory-only: pilots who have heard the rules on this trip

    /** The Gloam's star this place in space belongs to, if this town is at war with them. */
    static Optional<Star> at(MinecraftServer server, Level level, Vec3 at, @Nullable UUID town) {
        if (town == null || !Deep.is(level)) return Optional.empty();
        return Deep.systemOf(level, at).filter(s -> Galaxies.galaxy(server).gloam(s))
                .filter(s -> EmpireRealms.empireAt(server, s.address(), town).filter(id -> EmpireFleets.hostile(server, town, id)).isPresent());
    }

    static Optional<Star> at(ServerPlayer p) {
        return at(p.server, p.level(), p.position(), Voyage.town(p).map(Town::id).orElse(null));
    }

    /** Whether nothing fills this ship's tank by itself where it is: in the Gloam's space, at war. */
    static boolean dry(ShipEntity ship) {
        return ship.getControllingPassenger() instanceof ServerPlayer p && at(p).isPresent();
    }

    /** Whether an interceptor of the Gloam's flies near enough to hold this ship's drive back. One that is stopped, beaten or leaving doesn't. */
    public static boolean holdsBack(ServerPlayer p, ShipEntity ship) {
        if (at(p).isEmpty()) return false;
        return !p.serverLevel().getEntitiesOfClass(Voids.CorsairEntity.class, ship.getBoundingBox().inflate(StopRules.NEAR), c -> c.distanceTo(ship) <= StopRules.NEAR && c.intercepting() && c.hostileTo(p)).isEmpty();
    }

    private static String key(int star, UUID town) {
        return star + "|" + town;
    }

    /** Whether this town has beaten this stop lately, so nobody rises there. */
    static boolean clear(MinecraftServer server, int star, UUID town) {
        return clear.get().getOrDefault(key(star, town), 0L) > WorldClock.day(server);
    }

    /** A town beat a stop's interceptors: nobody rises there for it for so many dawns. */
    static void beaten(MinecraftServer server, int star, UUID town, int dawns) {
        clear.get().values().removeIf(d -> d <= WorldClock.day(server));
        clear.get().merge(key(star, town), WorldClock.day(server) + dawns, Math::max);
    }

    /** One of a stop's interceptors was taken whole by this town. */
    static void taken(MinecraftServer server, Level level, Vec3 at, UUID town) {
        at(server, level, at, town).ifPresent(s -> beaten(server, s.address(), town, StopRules.TAKEN_DAWNS));
    }

    /** Once a second for each pilot: the rules of their space, said once as they come in. */
    static void second(ServerPlayer p) {
        if (!(p.getVehicle() instanceof ShipEntity s) || s.getControllingPassenger() != p) return;
        if (at(p).isEmpty()) {
            if (Deep.systemOf(p.level(), p.position()).isPresent() || !Deep.is(p.level())) told.get().remove(p.getUUID());
        } else if (told.get().add(p.getUUID())) Notify.chat(p, Notify.Tone.NEWS, "voyage.stop.border");
    }

    public static void forTestsClear() {
        clear.get().clear();
        told.get().clear();
    }

    public static boolean forTestsIsClear(ServerPlayer p) {
        return at(p).filter(s -> clear(p.server, s.address(), Voyage.town(p).orElseThrow().id())).isPresent();
    }
}
