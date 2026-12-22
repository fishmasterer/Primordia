package dev.primordia.core.galaxy;

/** How ships and walkers move in the Deep, and what the sun does to them. Pure; the game side is {@code neoforge.voyage.space}. */
public final class DeepRules {
    private DeepRules() {}

    /** Climbing past this height on a planet, or at home, leaves its sky. */
    public static final int LEAVE = 320;
    /** Diving into a planet's air brings you out at this height over its land. */
    public static final int ARRIVE = 300;
    /** A starter Dart cruises at this in the Deep, blocks a second, and each point of speed over or under its own is worth this much. */
    public static final double CRUISE = 60, POINT = 3, SLOWEST = 40;
    /** A starter Dart's speed near the ground. */
    private static final int DART = 16;
    /** The wait before a warp to another star with the drive at full power, in ticks. */
    public static final int WARP = 200;
    /** Within this many times the sun's radius its heat gets through any hull. */
    public static final double HOT = 1.35;
    /** The space between a ship's side and a ball's surface: it can't be flown into the rock. */
    public static final double HULL = 2;
    /** Out of the ship: the push of each tick's thrust, and what is left of your speed after it. */
    public static final double THRUST = 0.012, DRIFT = 0.96;

    /** A ship's full speed in the Deep, in blocks a tick, from its speed ({@code ShipStats.speed}). */
    public static double perTick(int speed) {
        return Math.max(SLOWEST, CRUISE + POINT * (speed - DART)) / 20;
    }

    /** How far off a ball's surface the middle of a ship stays, by how wide it is. */
    public static double gap(double wide) {
        return wide / 2 + HULL;
    }

    /** Whether the sun's heat reaches a place. A black hole has none. */
    public static boolean hot(SystemLayout s, double x, double y, double z) {
        SystemLayout.Body sun = s.sun();
        return sun.kind() == SystemLayout.Kind.SUN && sun.distance(x, y, z) < sun.radius() * HOT;
    }

    /**
     * A move as the Deep allows it: it slides along the surface of a ball instead of entering it, and turns back at the
     * cell's edge and at the top and bottom of the plane.
     *
     * @param gap how far off a surface to stay
     * @return the move to make, blocks a tick
     */
    public static double[] steer(SystemLayout s, double x, double y, double z, double[] v, double gap) {
        double[] out = v.clone();
        for (SystemLayout.Body b : s.bodies()) {
            double nx = x + out[0] - b.x(), ny = y + out[1] - b.y(), nz = z + out[2] - b.z();
            double d = Math.sqrt(nx * nx + ny * ny + nz * nz), r = b.radius() + gap;
            if (d >= r) continue;
            if (d < 1e-6) { nx = 0; ny = 1; nz = 0; d = 1; }
            double push = r - d;
            out[0] += nx / d * push;
            out[1] += ny / d * push;
            out[2] += nz / d * push;
        }
        double ox = x - SystemLayout.middleX(s.star()), oz = z - SystemLayout.middleZ(s.star());
        if (Math.abs(ox) > SystemLayout.EDGE) out[0] = Math.signum(ox) * Math.min(-0.4, out[0] * Math.signum(ox));
        if (Math.abs(oz) > SystemLayout.EDGE) out[2] = Math.signum(oz) * Math.min(-0.4, out[2] * Math.signum(oz));
        if (y > SystemLayout.HEIGHT && out[1] > 0 || y < -SystemLayout.HEIGHT && out[1] < 0) out[1] = 0;
        return out;
    }

    /** Whether a place is out of the Deep: past where any ship flies or walker drifts, above or below. */
    public static boolean out(double y) {
        return Math.abs(y) > SystemLayout.HEIGHT + 40;
    }
}
