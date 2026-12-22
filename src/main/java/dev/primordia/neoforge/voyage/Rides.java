package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ship.RideRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.voyage.space.Warps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What makes a ship's rooms ({@link Interiors}) feel like the inside of the ship that is flying, though they are a world of
 * their own: those inside are told what the ship does, for their client to hear, feel and show, and a door goes dark for a
 * moment as they pass it. Nothing here changes where anyone is or what they may do, and nothing is saved.
 */
public final class Rides {
    private Rides() {}

    /** Hull lost by a ship since its rooms were last told, as a share of the whole, by its body. */
    private static final ServerScoped<Map<UUID, Float>> hits = ServerScoped.of(HashMap::new); // memory-only: a tick
    /** Who is going through a door, and until which tick. */
    private static final ServerScoped<Map<UUID, Integer>> doors = ServerScoped.perPlayer(HashMap::new); // memory-only: a third of a second

    static void register() {
        WorldClock.every(1, server -> {
            boolean felt = !hits.get().isEmpty();
            if (felt || server.getTickCount() % RideRules.EVERY == 0) told(server).forEach(Net::send);
            if (felt) hits.get().clear();
        });
    }

    /** What everyone inside a ship is to be told now. Nobody else is, nor anyone whose ship isn't loaded. */
    public static Map<ServerPlayer, VoyagePayloads.Ride> told(MinecraftServer server) {
        ServerLevel rooms = server.getLevel(Interiors.KEY);
        if (rooms == null || rooms.players().isEmpty()) return Map.of();
        Map<ServerPlayer, VoyagePayloads.Ride> out = new LinkedHashMap<>();
        Map<Integer, Optional<VoyagePayloads.Ride>> of = new HashMap<>();
        for (ServerPlayer p : List.copyOf(rooms.players()))
            of.computeIfAbsent(Interiors.plotOf(p), plot -> Interiors.body(server, plot).map(Rides::of)).ifPresent(r -> out.put(p, r));
        return out;
    }

    private static VoyagePayloads.Ride of(ShipEntity s) {
        ServerLevel in = (ServerLevel) s.level();
        boolean deep = Deep.is(in);
        int[] warp = Warps.charge(in.getServer(), s.getUUID());
        boolean wet = !deep && in.getBiome(BlockPos.containing(s.position())).value().hasPrecipitation();
        int flags = (s.onGround() ? VoyagePayloads.Ride.GROUND : 0) | (deep ? VoyagePayloads.Ride.SPACE : 0) | (s.docked() != 0 ? VoyagePayloads.Ride.DOCKED : 0)
                | (s.powered().speed() > 1 ? VoyagePayloads.Ride.BOOST : 0)
                | (s.getControllingPassenger() != null ? VoyagePayloads.Ride.PILOT : 0);
        return new VoyagePayloads.Ride(in.dimension().location(), s.getX(), s.getY(), s.getZ(), s.getYRot(), (float) s.fullSpeed(deep), flags,
                warp[0], warp[1], hits.get().getOrDefault(s.getUUID(), 0f), wet ? in.getRainLevel(1) : 0, wet ? in.getThunderLevel(1) : 0);
    }

    /** A ship lost this share of its hull. */
    static void hit(ShipEntity ship, float share) {
        if (share > 0 && ShipTools.record(ship).map(ShipRecord::plot).filter(n -> Interiors.anyone(ship.getServer(), n)).isPresent()) hits.get().merge(ship.getUUID(), share, Float::sum);
    }

    /**
     * Someone goes through a door of a ship: their screen goes dark, then {@code go} moves them, then it clears. A door they
     * can't use says so with the lights on, and {@code go} has to look again, as things may have changed by then.
     */
    static void through(ServerPlayer p, Optional<String> no, Runnable go) {
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, no.get());
            return;
        }
        int now = p.server.getTickCount();
        if (doors.get().getOrDefault(p.getUUID(), 0) > now) return; // on their way already
        doors.get().put(p.getUUID(), now + RideRules.FADE + 1);
        Net.send(p, new VoyagePayloads.Airlock(true));
        WorldClock.later(p.server, RideRules.FADE, () -> {
            if (p.hasDisconnected()) return;
            if (p.isAlive()) go.run();
            Net.send(p, new VoyagePayloads.Airlock(false));
        });
    }
}
