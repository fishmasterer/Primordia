package dev.primordia.core.voyage.fight;

/**
 * How ships that fly themselves keep out of each other: an even place each on a shared circle, and giving way to
 * whoever is too near. Pure.
 */
public final class SpacingRules {
    private SpacingRules() {}

    /** Blocks left between two ships' ends. */
    public static final double GAP = 2;
    /** A ship stops closing in on another over this share of the room they keep, so it settles there without shaking. */
    private static final double EASE = 0.2;

    /** How far apart the middles of two ships stay, from half the longer side of each. */
    public static double clear(double halfA, double halfB) {
        return halfA + halfB + GAP;
    }

    /** The angle of place {@code slot} of {@code of} on a circle that has turned this far: always evenly spread. */
    public static double angle(double turned, int slot, int of) {
        return turned + Math.PI * 2 * slot / Math.max(1, of);
    }

    /** The circle this many ships fit on with {@code clear} between neighbours, never smaller than {@code least}. */
    public static double ring(double least, int ships, double clear) {
        return ships < 2 ? least : Math.max(least, clear / 2 / Math.sin(Math.PI / ships));
    }

    /**
     * The way a ship goes with another one near: it stops closing in on it and backs off, sideways only, faster the
     * more they overlap. Never faster than it wanted to go or could.
     *
     * @param want  the way it would go, x, y and z in blocks a tick
     * @param dx    from the other ship to this one
     * @param dz    from the other ship to this one
     * @param clear the room they keep ({@link #clear})
     * @param fast  its top speed
     * @param turn  the way it goes, as an angle, when the two are in the very same place
     */
    public static double[] giveWay(double[] want, double dx, double dz, double clear, double fast, double turn) {
        double d = Math.hypot(dx, dz);
        if (d >= clear) return want;
        double nx = d < 0.01 ? Math.cos(turn) : dx / d, nz = d < 0.01 ? Math.sin(turn) : dz / d;
        double in = Math.min(0, want[0] * nx + want[2] * nz) * Math.min(1, (clear - d) / (clear * EASE));
        double push = fast * (1 - d / clear) - in;
        double x = want[0] + nx * push, z = want[2] + nz * push;
        double most = Math.max(fast, Math.hypot(want[0], want[2])), is = Math.hypot(x, z), k = is > most ? most / is : 1;
        return new double[]{x * k, want[1], z * k};
    }
}
