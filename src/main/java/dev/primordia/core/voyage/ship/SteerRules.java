package dev.primordia.core.voyage.ship;

/** How a ship comes round to where its pilot looks, and where the view stands behind it. Pure, so the feel is tested. */
public final class SteerRules {
    private SteerRules() {}

    /** The share of what is left to turn that a ship means to turn in a tick, and how fast it takes up a new rate. */
    static final double GAIN = 0.12, EASE = 0.35;

    /** An angle in degrees as the short way round, from -180 to 180. */
    public static double wrap(double deg) {
        double d = deg % 360;
        return d >= 180 ? d - 360 : d < -180 ? d + 360 : d;
    }

    /**
     * How far a ship turns this tick toward a look, in degrees, to its right.
     *
     * @param was how far it turned the tick before
     * @param off from its nose to the look
     * @param cap the most it turns in a tick
     */
    public static double turn(double was, double off, double cap) {
        double want = Math.max(-cap, Math.min(cap, wrap(off) * GAIN));
        double now = was + (want - was) * EASE;
        return Math.abs(now) < 1e-3 && Math.abs(off) < 0.05 ? 0 : now;
    }

    /** As above, at the rate the pilot's keys ask for, -1 to 1. */
    public static double keys(double was, double side, double cap) {
        double now = was + (side * cap - was) * EASE;
        return Math.abs(now) < 1e-3 ? 0 : now;
    }

    /** How much faster than its rate a ship may turn in the pilot's messages, and for how many ticks at once after a pause. */
    static final double SPARE = 1.5;
    static final int BUDGET = 20;

    /** What a ship may still turn, in degrees, a tick later. A new pilot starts with all of it. */
    public static double refill(double left, double cap) {
        return Math.min(left + cap * SPARE, cap * SPARE * BUDGET);
    }

    /** How far a turn the pilot's game asks for is let through, with this much left. */
    public static double allow(double asked, double left) {
        return Math.max(-left, Math.min(left, wrap(asked)));
    }

    /** How far behind the middle of a ship the view stands, in blocks: all of it in the picture, and never in its own hull. */
    public static double behind(double halfLong, double halfWide, double high) {
        return Math.max(6, Math.sqrt(halfLong * halfLong + halfWide * halfWide + high * high / 4) * 1.55 + 2.5);
    }

    /** What part of their size a body is drawn at in a seat, so it fits under the glass. */
    public static double seated(double wide, double high, double length) {
        return Math.min(Math.min(1, 1.5 / Math.max(0.1, length)), Math.min(1.2 / Math.max(0.1, high), 1.1 / Math.max(0.1, wide)));
    }
}
