package dev.primordia.core.civ.vehicle;

import dev.primordia.core.voyage.ship.ShipLayout;

import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The work a vehicle's parts do in the world as it goes (docs/vehicles.md, "Farm and animals" and "Roads"). Pure; what they may touch, and for whom,
 * is {@code civ.vehicle.Works}.
 */
public enum Work {
    /** Carries animals and villagers. */ PEN,
    /** Cuts ripe crops ahead of it and plants them again. */ REAP,
    /** Tills and sows behind it. */ SOW,
    /** Fells the tree it drives into. */ SAW,
    /** Lays a road ahead of it, and planks over gaps. */ PAVE,
    /** Fishes as it sails. */ TRAWL;

    /** How many animals or villagers a pen holds. */
    public static final int PEN_ROOM = 4;
    /** How near an animal has to be to a parked pen to board it, in blocks from the vehicle's box. */
    public static final double PEN_REACH = 4;
    /** The logs of the biggest tree a saw fells, and how far from where it is sawn they may stand. */
    public static final int MOST_LOGS = 256, TREE_REACH = 6;
    /** The leaves of its own, at least, that make a stand of logs a tree. */
    public static final int LEAST_LEAVES = 5;
    /** Blocks a net is drawn for each catch. */
    public static final double A_CATCH = 120;
    /** A net fills no faster than a boat of this speed draws it, in blocks a tick: more in one tick is a jump and not a haul. */
    public static final double MOST_HAUL = 0.6;

    /** The widest gap a paver lays planks over, in blocks. */
    public static final int GAP = 8;
    /** How far past its front a paver lays, in blocks: it has to lie there before the wheels do. */
    public static final double[] LAYS = {0.2, 0.7, 1.2, 1.7};

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The work this vehicle can do. */
    public static Set<Work> of(ShipLayout l) {
        Set<Work> out = EnumSet.noneOf(Work.class);
        for (var p : l.modules()) VehicleParts.spec(p).map(VehiclePartSpec::work).ifPresent(out::add);
        return out;
    }

    /** Whether these can be on one vehicle: one work part, with a reaper and a seed drill as one farming set. */
    public static boolean together(Set<Work> all) {
        return all.size() < 2 || all.equals(EnumSet.of(REAP, SOW));
    }

    /** Whether its driver turns it on and off; a net is always out. */
    public boolean switched() {
        return this != TRAWL;
    }

    /** Ticks to saw through a tree of so many logs. */
    public static int sawTicks(int logs) {
        return Math.min(100, 20 + logs);
    }

    /** A column of blocks. */
    public record Column(int x, int z) {}

    /**
     * The columns under a strip 3 wide across the way a vehicle faces, so far ahead of its middle, or behind it below 0. They are looked
     * for every half block, so that there are no gaps when it goes at a slant.
     */
    public static List<Column> strip(double x, double z, double yaw, double ahead) {
        double a = Math.toRadians(yaw), fx = -Math.sin(a), fz = Math.cos(a);
        Set<Column> out = new LinkedHashSet<>();
        for (int i = -2; i <= 2; i++) {
            double side = i / 2.0;
            out.add(new Column((int) Math.floor(x + fx * ahead + fz * side), (int) Math.floor(z + fz * ahead - fx * side)));
        }
        return List.copyOf(out);
    }

    /** Where each of a pen's animals stands: across and along from the pen's middle, in cells. */
    public static double[] stall(int i) {
        return new double[]{i % 2 == 0 ? -0.7 : 0.7, i < 2 ? 0.45 : -0.45};
    }
}
