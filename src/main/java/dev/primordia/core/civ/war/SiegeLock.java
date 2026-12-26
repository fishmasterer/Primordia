package dev.primordia.core.civ.war;

import java.util.Optional;

/**
 * The locked ground of a siege (civilizations design, "The siege lock"): a siege is won at the gates, the walls and the
 * square, never through the ground. While a War Banner stands before a city, nobody on either side changes its land, and
 * nobody flies or throws themselves over its wall. Pure geometry; the world side is {@code neoforge/civ/war/SiegeGround}.
 */
public final class SiegeLock {
    private SiegeLock() {}

    /** The locked ground reaches this far past the city's own. */
    public static final int MARGIN = 24;
    /** The wall is this thick, from its inner face on the ring to the outer edge of its towers. */
    public static final int THICK = 3;
    /** Who is thrown back at the wall lands this far from it. */
    public static final int CLEAR = 2;

    /** Which side of a city's wall a spot is on. */
    public enum Side { INSIDE, ON_WALL, OUTSIDE }

    /** Whether an offset from the city's centre is on the locked ground, at any height. */
    public static boolean locked(double dx, double dz, int footprint) {
        return out(dx, dz) <= footprint + MARGIN;
    }

    /** Whether it is the city's own land, not only the ground round it. */
    public static boolean own(double dx, double dz, int footprint) {
        return out(dx, dz) <= footprint;
    }

    public static Side side(double dx, double dz, int ring) {
        double d = out(dx, dz);
        return d < ring - 0.5 ? Side.INSIDE : d > ring + THICK + 0.5 ? Side.OUTSIDE : Side.ON_WALL;
    }

    private static double out(double dx, double dz) {
        return Math.max(Math.abs(dx), Math.abs(dz));
    }

    /**
     * Where someone who would leap from one offset to another lands instead: at the wall's foot, on the side they came from
     * and where their way met it. Empty if the way crosses no wall. Who already stands on the wall may go down either side.
     */
    public static Optional<double[]> foot(double fromX, double fromZ, double toX, double toZ, int ring) {
        Side from = side(fromX, fromZ, ring), to = side(toX, toZ, ring);
        if (from == Side.ON_WALL || from == to) return Optional.empty();
        double edge = from == Side.OUTSIDE ? ring + THICK + CLEAR : ring - CLEAR;
        // The first step of the way at which it comes as near the wall as the edge.
        int steps = (int) Math.ceil(2 * Math.max(Math.abs(toX - fromX), Math.abs(toZ - fromZ))) + 1;
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps, x = fromX + (toX - fromX) * t, z = fromZ + (toZ - fromZ) * t;
            if (from == Side.OUTSIDE ? out(x, z) > edge : out(x, z) < edge) continue;
            if (i == 0) return Optional.of(new double[]{fromX, fromZ}); // at the foot already
            return Optional.of(from == Side.OUTSIDE ? push(x, z, edge) : new double[]{clamp(x, edge), clamp(z, edge)});
        }
        return Optional.of(new double[]{fromX, fromZ});
    }

    /** The spot moved straight out to the edge, along whichever way it is further out. */
    private static double[] push(double x, double z, double edge) {
        return Math.abs(x) >= Math.abs(z) ? new double[]{Math.copySign(edge, x), z} : new double[]{x, Math.copySign(edge, z)};
    }

    private static double clamp(double v, double edge) {
        return Math.max(-edge, Math.min(edge, v));
    }
}
