package dev.primordia.core.civ.vehicle;

import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

/**
 * What ground a vehicle gets over, by how it is built. A step of a block is nothing to anything that rolls. Up a higher bank it climbs with
 * what it goes on, if it has the pull for its weight, and only in the wild: what is built stops every vehicle, or walls would be worth nothing.
 */
public final class Terrain {
    private Terrain() {}

    /** The step anything on land takes as it goes. */
    public static final int STEP = 1;
    /** The weight it still climbs with, for each it pulls at full speed: a loaded wagon with an engine manages, one with none doesn't. */
    public static final double PULLS = 1.6;
    /** Blocks a tick it goes up a bank, light and heavy. */
    public static final double RISE = 0.15, RISE_HEAVY = 0.1;
    /** The share of its speed it keeps through leaves, light and heavy: weight is what parts them. */
    public static final double LEAVES = 0.55, LEAVES_HEAVY = 0.75;

    /** How high a bank of wild ground it gets up, in blocks: as the least of its wheels, tracks or legs does, and no more than a step with too much weight for its pull. */
    public static int climbs(VehicleDesign d) {
        return climbs(d.layout());
    }

    public static int climbs(ShipLayout l) {
        FrameStats s = FrameStats.of(l);
        if (s.domain() != VehiclePart.Domain.LAND || s.rail() || tooHeavy(s)) return STEP;
        int least = Integer.MAX_VALUE;
        for (Placed p : l.modules()) {
            VehiclePartSpec w = VehicleParts.spec(p).filter(x -> x.group() == VehiclePartSpec.Group.WHEELS).orElse(null);
            if (w != null) least = Math.min(least, w.climb());
        }
        return least == Integer.MAX_VALUE ? STEP : Math.max(STEP, least);
    }

    private static boolean tooHeavy(FrameStats s) {
        return s.weight() > s.pull() * PULLS;
    }

    /** Whether it would climb higher if it had the pull for its weight. */
    public static boolean overloaded(ShipLayout l) {
        FrameStats s = FrameStats.of(l);
        return s.domain() == VehiclePart.Domain.LAND && !s.rail() && tooHeavy(s)
                && l.modules().stream().flatMap(p -> VehicleParts.spec(p).stream()).filter(x -> x.group() == VehiclePartSpec.Group.WHEELS).mapToInt(VehiclePartSpec::climb).min().orElse(STEP) > STEP;
    }

    /** How far apart what holds it up may be, in blocks: its box is held by either side of a gap, and a long one by its first wheels and its last. */
    public static double reach(VehicleDesign d) {
        return reach(d.layout());
    }

    public static double reach(ShipLayout l) {
        double z0 = 99, z1 = -99;
        for (Placed p : l.modules()) if (VehicleParts.spec(p).filter(x -> x.group() == VehiclePartSpec.Group.WHEELS).isPresent()) for (ShipLayout.Cell c : p.cells()) {
            z0 = Math.min(z0, c.z());
            z1 = Math.max(z1, c.z());
        }
        return Math.max(FrameStats.box(l).wide(), (z1 - z0) * FrameStats.size(l) + TYRE);
    }

    /** What of its first and last wheel lies on the ground past their middles, in blocks. */
    private static final double TYRE = 0.5;

    /** How much further it flies at this speed, in blocks a second: less for a heavy one. */
    public static double leap(double speed, boolean heavy) {
        return Math.max(0, speed) * (heavy ? 0.1 : 0.2);
    }

    /** How wide a gap it rolls over at a crawl, and at its full speed off the road, in whole blocks. */
    public static int spans(ShipLayout l) {
        return (int) Math.floor(reach(l) + 1e-6);
    }

    public static int leaps(ShipLayout l) {
        FrameStats s = FrameStats.of(l);
        return (int) Math.floor(reach(l) + leap(s.on(VehicleRules.Ground.ROUGH), s.heavy()) + 1e-6);
    }

    /** A heavy vehicle this fast, in blocks a second, snaps a tree of no more logs than this; a bigger one takes a saw. */
    public static final double SNAPS_AT = 3.5;
    public static final int THIN = 7;
}
