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

    /** How wide a gap it rolls over, in whole blocks: as long as something of it is on the ground on one side or the other. */
    public static int spans(ShipLayout l) {
        return (int) Math.floor(FrameStats.box(l).wide());
    }
}
