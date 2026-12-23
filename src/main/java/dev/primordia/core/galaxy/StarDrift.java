package dev.primordia.core.galaxy;

import java.util.SplittableRandom;

/**
 * Faint stars of the Deep's sky with places of their own, so that they drift by as a ship flies: the near ones fast, the
 * far ones slowly. Each layer is a cube of them that repeats without end; only those in the ball round the eye show, and
 * they fade in and out at its edge, so none ever pops. Pure, so that is tested.
 */
public final class StarDrift {
    private StarDrift() {}

    /** How wide each layer's cube is, in blocks, from the nearest on. */
    public static final double[] WIDE = {900, 3200, 11000};
    /** Stars in each layer's cube; about half of them are in the ball. */
    public static final int EACH = 320;

    /** Each star's place in its cube, from 0 to 1, three numbers a star. */
    private static final double[] PLACES = new double[WIDE.length * EACH * 3];

    static {
        SplittableRandom r = new SplittableRandom(41);
        for (int i = 0; i < PLACES.length; i++) PLACES[i] = r.nextDouble();
    }

    /**
     * Where a star is seen from a place in the Deep.
     *
     * @param out the way to it, as a unit, and how bright it is, 0 to 1
     * @return whether it shows at all
     */
    public static boolean seen(int layer, int star, double x, double y, double z, double[] out) {
        double wide = WIDE[layer], reach = wide / 2;
        int at = (layer * EACH + star) * 3;
        double dx = near(PLACES[at] * wide - x, wide), dy = near(PLACES[at + 1] * wide - y, wide), dz = near(PLACES[at + 2] * wide - z, wide);
        double far = Math.sqrt(dx * dx + dy * dy + dz * dz) / reach;
        if (far >= 1 || far < 0.05) return false;
        out[0] = dx / (far * reach);
        out[1] = dy / (far * reach);
        out[2] = dz / (far * reach);
        // Dark at the edge, and again right by the ship, where it would shoot across the view.
        out[3] = Math.min(1, (1 - far) / 0.3) * Math.min(1, (far - 0.05) / 0.1);
        return true;
    }

    /** The same place in the cube round 0. */
    private static double near(double d, double wide) {
        return d - wide * Math.floor(d / wide + 0.5);
    }
}
