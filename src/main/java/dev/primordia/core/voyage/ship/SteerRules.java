package dev.primordia.core.voyage.ship;

/** How a ship comes round to where its pilot looks, and where the view stands behind it. Pure, so the feel is tested. */
public final class SteerRules {
    private SteerRules() {}

    /** The share of what is left to turn that a ship means to turn in a tick, and how fast it takes up a new rate. */
    static final double GAIN = 0.1, EASE = 0.25;
    /** How many ticks an ordinary ship takes to come from nothing to turning as fast as it can, or back: it has weight. */
    static final double SWING = 14;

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
        return turn(was, off, cap, SWING);
    }

    /** @param swing how many ticks the ship takes to come to its full turning rate */
    public static double turn(double was, double off, double cap, double swing) {
        double left = wrap(off), push = cap / swing;
        // Never faster than it can still stop from before it points past the look.
        double want = Math.copySign(Math.min(Math.min(cap, Math.abs(left) * GAIN), 0.7 * Math.sqrt(2 * push * Math.abs(left))), left);
        double now = taken(was, want, push);
        return Math.abs(now) < 1e-3 && Math.abs(off) < 0.05 ? 0 : now;
    }

    /** As above, at the rate the pilot's keys ask for, -1 to 1. */
    public static double keys(double was, double side, double cap) {
        return keys(was, side, cap, SWING);
    }

    public static double keys(double was, double side, double cap, double swing) {
        double now = taken(was, side * cap, cap / swing);
        return Math.abs(now) < 1e-3 ? 0 : now;
    }

    private static double taken(double was, double want, double push) {
        return was + Math.max(-push, Math.min(push, (want - was) * EASE));
    }

    /** The most a ship leans, in degrees, and how hard it is drawn to its lean: it rolls into a turn and out of it. */
    public static final double LEAN = 32;
    static final double ROLL = 0.22;

    /** How far a ship leans in a turn of so many degrees a tick, to its right. */
    public static double lean(double turned) {
        return Math.max(-LEAN, Math.min(LEAN, turned * 7));
    }

    /** One tick of a lean, or of a nose coming up: where it is and how fast it moves, a tick on, without ever swinging past. */
    public static double[] roll(double at, double speed, double to) {
        double[] next = Glide.spring(at - to, speed, ROLL);
        next[0] += to;
        return next;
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

    /**
     * How far over the middle of a ship the view behind it stands, in blocks along the picture's own up: enough that the ship
     * lies under the crosshair and doesn't hide what it flies at or aims at, and never so much that it leaves the picture.
     *
     * @param up    how much of the picture's up is the world's, {@code along} the ship's nose and {@code side} its right, each 0 to 1
     * @param far   how far behind the view stands
     */
    public static double over(double halfLong, double halfWide, double high, double up, double along, double side, double far) {
        double half = Math.abs(up) * high / 2 + Math.abs(along) * halfLong + Math.abs(side) * halfWide;
        return Math.min(half + far * 0.02, far * 0.3);
    }

    /** What part of their size a body is drawn at in a seat, so it fits under the glass. */
    public static double seated(double wide, double high, double length) {
        return seated(wide, high, length, 1);
    }

    /** The same under glass of another size: {@code room} times as high and long as a plain cockpit's. */
    public static double seated(double wide, double high, double length, double room) {
        return Math.min(Math.min(1, LONG * room / Math.max(0.1, length)), Math.min(HIGH * room / Math.max(0.1, high), WIDE * room / Math.max(0.1, wide)));
    }

    /** The most a seated body is drawn, in blocks: the room under a class A cockpit's glass. */
    public static final double LONG = 0.9, HIGH = 1.0, WIDE = 0.9;
}
