package dev.primordia.neoforge.voyage;

import dev.primordia.core.galaxy.PlanetSky;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ship.RideRules;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.voyage.space.Warps;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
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

    /** Which star's surroundings each player inside was shown last, or -1. */
    private static final ServerScoped<Map<UUID, Integer>> skies = ServerScoped.perPlayer(HashMap::new); // memory-only: shown again
    /** Which crew each player inside was shown last. */
    private static final ServerScoped<Map<UUID, List<VoyagePayloads.Mate>>> crews = ServerScoped.perPlayer(HashMap::new); // memory-only: shown again

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p)) return;
            lost(p);
            crews.get().remove(p.getUUID());
        });
        WorldClock.every(10, server -> {
            ServerLevel rooms = server.getLevel(Interiors.KEY);
            if (rooms == null) return;
            for (ServerPlayer p : List.copyOf(rooms.players())) look(p);
        });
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

    /** Tells someone who has just come in what the ship does and what is outside, before anything is drawn for them there. */
    static void tell(ServerPlayer p, ShipEntity ship) {
        Net.send(p, of(ship));
    }

    /** Everyone in the rooms of a ship. */
    public static List<ServerPlayer> inside(ShipEntity ship) {
        ServerLevel rooms = ship.getServer().getLevel(Interiors.KEY);
        int plot = rooms == null || rooms.players().isEmpty() ? 0 : ShipTools.record(ship).map(ShipRecord::plot).orElse(0);
        return plot == 0 ? List.of() : rooms.players().stream().filter(p -> Interiors.plotOf(p) == plot).toList();
    }

    /** A player's client has forgotten what is round the star they were at. */
    public static void lost(ServerPlayer p) {
        skies.get().remove(p.getUUID());
    }

    /** Shows someone inside what is beyond the windows and who is at work, if that has changed. */
    private static void look(ServerPlayer p) {
        int plot = Interiors.plotOf(p);
        ShipEntity ship = Interiors.body(p.server, plot).orElse(null);
        if (ship == null) return;
        Star star = Deep.systemOf(ship.level(), ship.position()).orElse(null);
        int now = star == null ? -1 : star.address();
        if (skies.get().getOrDefault(p.getUUID(), -1) != now) {
            skies.get().put(p.getUUID(), now);
            Deep.show(p, star);
        }
        List<VoyagePayloads.Mate> crew = crew(ship, plot);
        if (!crew.equals(crews.get().put(p.getUUID(), crew))) Net.send(p, new VoyagePayloads.Crew(crew));
    }

    /** Who is seen in a ship's rooms: the players at its helm, beside the pilot, and at its engine station. */
    public static List<VoyagePayloads.Mate> crew(ShipEntity ship, int plot) {
        Rooms.Posts posts = Interiors.posts(ship.getServer(), plot);
        Rooms.Corner c = Rooms.corner(plot);
        List<VoyagePayloads.Mate> out = new ArrayList<>();
        for (Entity e : ship.getPassengers()) {
            if (!(e instanceof ServerPlayer p) || p.isSpectator() || p.isInvisible()) continue;
            int seat = ship.seatOf(p);
            Rooms.Entry at = seat == 0 ? posts.helm() : seat == ship.stationSeat() ? posts.console() : seat <= posts.beside().size() ? posts.beside().get(seat - 1) : null;
            if (at != null) out.add(new VoyagePayloads.Mate(p.getUUID(), p.getGameProfile().getName(), c.x() + at.x(), c.y() + at.y(), c.z() + at.z(), at.yaw(), p.getScale(), Forms.genome(p)));
        }
        return out;
    }

    private static VoyagePayloads.Ride of(ShipEntity s) {
        ServerLevel in = (ServerLevel) s.level();
        boolean deep = Deep.is(in);
        int[] warp = Warps.charge(in.getServer(), s.getUUID());
        var air = in.getBiome(BlockPos.containing(s.position())).value();
        boolean wet = !deep && air.hasPrecipitation();
        PlanetSky made = in instanceof PlanetLevel planet ? PlanetSky.of(planet.recipe()) : null;
        int flags = (s.onGround() ? VoyagePayloads.Ride.GROUND : 0) | (deep ? VoyagePayloads.Ride.SPACE : 0) | (s.docked() != 0 ? VoyagePayloads.Ride.DOCKED : 0)
                | (s.powered().speed() > 1 ? VoyagePayloads.Ride.BOOST : 0)
                | (s.getControllingPassenger() != null ? VoyagePayloads.Ride.PILOT : 0);
        return new VoyagePayloads.Ride(in.dimension().location(), s.getX(), s.getY(), s.getZ(), s.getYRot(), (float) s.fullSpeed(deep), flags,
                warp[0], warp[1], hits.get().getOrDefault(s.getUUID(), 0f),
                s.getHealth() / Math.max(1, s.getMaxHealth()), s.energyShown() / (float) Math.max(1, s.stats().tank() * dev.primordia.core.voyage.BeltRules.UNIT), Interiors.placeOf(s), wet ? in.getRainLevel(1) : 0, wet ? in.getThunderLevel(1) : 0,
                dev.primordia.neoforge.worldgen.PlanetDays.shownTime(in), in.dimensionType().effectsLocation(), made != null ? made.sky() : air.getSkyColor(), made != null ? made.fog() : air.getFogColor());
    }

    /** A ship lost this share of its hull. */
    static void hit(ShipEntity ship, float share) {
        if (share > 0 && ShipTools.record(ship).map(ShipRecord::plot).filter(n -> Interiors.anyone(ship.getServer(), n)).isPresent()) hits.get().merge(ship.getUUID(), share, Float::sum);
    }

    /**
     * Whether anyone aboard or near this ship is halfway through one of its doors: a warp waits for them (parts-and-flight.md
     * 2.9), so nobody is left in the gap.
     */
    public static boolean atDoor(ShipEntity ship) {
        int now = ship.getServer().getTickCount();
        for (Map.Entry<UUID, Integer> e : doors.get().entrySet()) {
            if (e.getValue() <= now) continue;
            ServerPlayer p = ship.getServer().getPlayerList().getPlayer(e.getKey());
            if (p != null && (p.getVehicle() == ship || inside(ship).contains(p) || p.level() == ship.level() && p.distanceToSqr(ship) < 24 * 24)) return true;
        }
        return false;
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
            try {
                if (p.isAlive()) go.run();
            } finally {
                Net.send(p, new VoyagePayloads.Airlock(false)); // the lights come back whatever went wrong
            }
        });
    }
}
