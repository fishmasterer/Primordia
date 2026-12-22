package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ShipRules;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * The way home for a crippled ship (docs/shipyard.md): its pilot asks for a tow, and a minute later the ship stands on its
 * town's landing deck, or at an outpost that is nearer, with everyone and everything aboard. Free, once a day for each ship.
 */
final class Tows {
    private Tows() {}

    /** The pilot asks for a tow, or calls it off. */
    static void press(ServerPlayer p, ShipEntity ship) {
        if (ship.tow > 0) {
            ship.tow = 0;
            Voyage.tellAboard(ship, Notify.Tone.NOTE, "voyage.tow.off");
            return;
        }
        Optional<ShipRecord> r = ShipTools.record(ship);
        if (r.isEmpty()) return;
        if (!ShipRules.mayTow(ship.crippled(), r.get().towed(), WorldClock.day(p.server))) Notify.bar(p, Notify.Tone.NOTE, "voyage.tow.used");
        else if (to(ship).isEmpty()) Notify.bar(p, Notify.Tone.NOTE, "voyage.tow.nowhere");
        else {
            ship.tow = ShipRules.TOW_SECONDS;
            Voyage.tellAboard(ship, Notify.Tone.NEWS, "voyage.tow.asked", ShipRules.TOW_SECONDS);
        }
    }

    /** Where a ship would be towed: its town's pad, or an outpost on the world it is on that is nearer, or any outpost with no pad. */
    static Optional<Voyage.Site> to(ShipEntity ship) {
        MinecraftServer server = ship.getServer();
        Voyage.Data d = Voyage.Data.get(server);
        var town = RivalCities.townOf(server, ship.owner());
        if (town.isEmpty()) return Optional.empty();
        Optional<Voyage.Site> pad = d.pad(town.get().id());
        String here = Voyage.dim(ship.level());
        Voyage.Site best = pad.orElse(null);
        double least = best != null && best.dim().equals(here) ? best.pos().distSqr(ship.blockPosition()) : Double.MAX_VALUE;
        for (Outpost o : d.outposts(town.get().id()).values()) {
            Voyage.Site site = new Voyage.Site(o.dim(), Outposts.pos(o));
            double far = o.dim().equals(here) ? site.pos().distSqr(ship.blockPosition()) : Double.MAX_VALUE;
            if (best != null && far >= least) continue;
            best = site;
            least = far;
        }
        return Optional.ofNullable(best);
    }

    /** Once a second: counts down, and brings the ship in. */
    static void second(ServerLevel level, ShipEntity ship) {
        if (ship.getY() < level.getMinBuildHeight() - 8) {
            under(level, ship);
            return;
        }
        if (ship.tow <= 0) return;
        if (!ship.crippled()) {
            ship.tow = 0;
            return;
        }
        if (--ship.tow > 0) {
            if (ship.tow % 10 == 0 || ship.tow <= 5)
                for (Entity e : ship.getPassengers()) if (e instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.NOTE, "voyage.tow.in", ship.tow);
            return;
        }
        arrive(ship, true);
    }

    /** A ship that has fallen out of a world is set down as a tow does it, which isn't the day's tow; with nowhere to go, back over the land. */
    private static void under(ServerLevel level, ShipEntity ship) {
        if (ship.owner() == null || to(ship).isPresent() && arrive(ship, false)) return;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, ship.getBlockX(), ship.getBlockZ());
        ship.setDeltaMovement(Vec3.ZERO);
        ship.teleportTo(ship.getX(), Math.max(top, 64) + 2, ship.getZ());
    }

    private static boolean arrive(ShipEntity ship, boolean asked) {
        MinecraftServer server = ship.getServer();
        Optional<Voyage.Site> site = to(ship);
        ServerLevel to = site.map(s -> Jumps.level(server, s.dim())).orElse(null);
        Optional<ShipRecord> r = ShipTools.record(ship);
        if (to == null || r.isEmpty()) {
            Voyage.tellAboard(ship, Notify.Tone.NOTE, "voyage.tow.nowhere");
            return false;
        }
        Docking.apart(ship);
        List<Entity> riders = List.copyOf(ship.getPassengers());
        if (asked) Voyage.Data.get(server).putShip(r.get().withTowed(WorldClock.day(server)));
        Vec3 at = Vec3.atBottomCenterOf(site.get().pos().above());
        to.getChunkAt(site.get().pos());
        Optional<ShipEntity> there = Jumps.carry(null, ship, to, at, ship.getYRot(), Float.NaN, 0);
        if (there.isEmpty()) return false;
        there.get().settleAt(site.get().pos());
        for (Entity e : riders) if (e instanceof ServerPlayer p) Galaxies.leaveOrbit(p);
        Voyage.tellAboard(there.get(), Notify.Tone.NEWS, "voyage.tow.here", there.get().design().name());
        return true;
    }
}
