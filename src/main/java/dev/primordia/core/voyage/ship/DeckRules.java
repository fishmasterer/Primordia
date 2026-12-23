package dev.primordia.core.voyage.ship;

/**
 * The landing deck: a square of deck plates with the Launch Pad in its middle, at the pad's height. A ship is built or
 * refitted only over a deck big enough for its class with nothing standing on it. A bigger deck serves smaller classes too.
 */
public final class DeckRules {
    private DeckRules() {}

    /** Plates every town gets for nothing: the first deck, for class A. */
    public static final int FREE = plates(ShipClass.A);
    /** Clear blocks over the top of the tallest ship of a class: what it needs to lift off, not open sky. */
    private static final int LIFT_OFF = 16;

    /** Blocks along a side of the deck. */
    public static int side(ShipClass c) {
        return switch (c) {
            case A -> 7;
            case B -> 11;
            case C -> 15;
        };
    }

    /** Blocks from the pad to the deck's edge. */
    public static int reach(ShipClass c) {
        return side(c) / 2;
    }

    /** Blocks from the pad that have to be clear for a ship that reaches further than class C did before it grew: it stands out over its deck. */
    public static final int FAR = ShipClass.C.length * ShipLayout.PIXELS / 16 / 2 + 1;

    /** Whether a ship is one of those. */
    public static boolean far(ShipLayout l) {
        return l.modules().stream().flatMap(p -> p.cells().stream()).anyMatch(c -> ShipClass.far(c.x(), c.z()));
    }

    /** Plates in a deck; the pad is its middle. */
    public static int plates(ShipClass c) {
        return side(c) * side(c) - 1;
    }

    /** Blocks over the deck that have to be clear. */
    public static int clear(ShipClass c) {
        return (int) Math.ceil(Math.min(5, c.high * ShipLayout.PIXELS / 16.0)) + LIFT_OFF;
    }

    /** The smallest class whose deck has this place in it, in blocks from the pad, or null if none does. */
    public static ShipClass around(int dx, int dz) {
        int far = Math.max(Math.abs(dx), Math.abs(dz));
        for (ShipClass c : ShipClass.values()) if (far <= reach(c)) return c;
        return null;
    }

    /** What is painted on a plate. */
    public enum Look { PLAIN, LINE, BEND, EDGE, CORNER, RAMP }

    /**
     * How a plate is drawn.
     *
     * @param turn quarter turns clockwise, seen from above: a line, an edge or a ramp turned 0 is the north one, and a bend
     *             or a corner turned 0 the one in the north-west
     */
    public record Paint(Look look, int turn) {}

    /**
     * What a plate looks like on a deck for a class: lights along the edge, a ring round the pad, and a striped way on.
     *
     * @param ramp the side with the way on, in quarter turns clockwise from north
     */
    public static Paint paint(ShipClass c, int dx, int dz, int ramp) {
        int reach = reach(c), far = Math.max(Math.abs(dx), Math.abs(dz)), ring = c == ShipClass.A ? 2 : reach - 2;
        if (far != reach && far != ring) return new Paint(Look.PLAIN, 0);
        boolean edge = far == reach;
        if (Math.abs(dx) == Math.abs(dz)) return new Paint(edge ? Look.CORNER : Look.BEND, dz < 0 ? dx < 0 ? 0 : 1 : dx > 0 ? 2 : 3);
        int side = Math.abs(dz) == far ? dz < 0 ? 0 : 2 : dx > 0 ? 1 : 3;
        if (edge && side == Math.floorMod(ramp, 4) && Math.min(Math.abs(dx), Math.abs(dz)) <= 1) return new Paint(Look.RAMP, side);
        return new Paint(edge ? Look.EDGE : Look.LINE, side);
    }

    /**
     * How a deck stands for one class.
     *
     * @param missing plates still to lay
     * @param blocked blocks that stand where the deck or the ship over it goes
     * @param away    places on it that aren't the town's land
     */
    public record State(int missing, int blocked, int away) {
        public static final State READY = new State(0, 0, 0);

        public boolean ready() {
            return missing + blocked + away == 0;
        }
    }

    /** What stands between a deck and a ship of this class, in words, or "" when it is ready. */
    public static String says(ShipClass c, State s) {
        if (s.ready()) return "";
        if (s.away > 0) return "Landing deck: " + s.away + (s.away == 1 ? " block isn't" : " blocks aren't") + " your land.";
        if (s.blocked > 0) return "Landing deck: " + s.blocked + (s.blocked == 1 ? " block" : " blocks") + " in the way.";
        return "Landing deck: " + s.missing + (s.missing == 1 ? " plate" : " plates") + " missing.";
    }

    /** What a ship asks for, for the line under it. */
    public static String why(ShipLayout l) {
        ShipClass c = l.shipClass();
        if (far(l)) return "A ship this big is built over " + side(c) + " by " + side(c) + " blocks of deck plates, with " + (2 * FAR + 1) + " by " + (2 * FAR + 1) + " blocks clear round it.";
        return "Class " + c + " is built over " + side(c) + " by " + side(c) + " blocks of deck plates.";
    }
}
