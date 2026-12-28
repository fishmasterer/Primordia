package dev.primordia.core.moment;

/**
 * Where the opening's outside views stand. Each has a place it likes best and moves round the Nest, then closer, until
 * nothing is in the way. A spot is null when there is none, and the scene stays in the player's own eyes for that shot.
 *
 * @param under how far the view on the bed turns from the way it likes, in radians, so that it looks along open water
 */
public record Spots(double[] beam, double[] rise, double[] far, double[] near, double under) {
    /** The world as the views need to know it. */
    public interface Ground {
        /** The height of the ground, or water, a view may stand over at this column. */
        double top(double x, double z);

        /** Whether nothing solid lies between two points. */
        boolean clear(double[] from, double[] to);
    }

    /** Round the Nest from the best angle, in degrees, nearest first; and how far out, of the distance it likes. */
    private static final int[] TURNS = {0, 15, -15, 30, -30, 45, -45, 60, -60, 80, -80, 100, -100, 130, -130, 160, -160, 180};
    private static final double[] REACH = {1, 0.85, 0.7, 0.55};

    public static Spots find(Place p, Ground g) {
        double[] nest = p.at(0, 1.6, 0), pool = {p.poolX(), p.water() + 0.6, p.poolZ()};
        return new Spots(
                pick(p, g, 41, -31, 3.2, 4, nest, p.at(0, 20, 0)),
                pick(p, g, 5.4, -4.6, 1.0, 1, nest, p.at(0, 9, 0)),
                pick(p, g, 22, -37, 3.2, 4, pool, new double[]{p.poolX(), p.water() + 14, p.poolZ()}),
                pick(p, g, -3, -15, 3.2, 2, pool, new double[]{p.poolX(), p.water() + 14, p.poolZ()}),
                open(p, g));
    }

    /** How far the view on the bed should see, in blocks. */
    private static final int[] SIGHT = {2, 4, 6, 9, 12};

    /** The turn with the longest sight from the bed, and of two as long the smaller. */
    static double open(Place p, Ground g) {
        double[] eye = {p.poolX(), p.bed() + 0.55, p.poolZ()};
        double best = 0;
        int most = -1;
        for (int turn : TURNS) {
            int seen = 0;
            for (int aside : new int[]{-22, 0, 0, 22}) for (double pitch : new double[]{0.1, 0.45}) { // the middle counts twice
                double a = Opening.UNDER_SIDE + Math.toRadians(turn + aside);
                double[] way = p.way(Math.sin(a) * Math.cos(pitch), Math.sin(pitch), Math.cos(a) * Math.cos(pitch));
                for (int far : SIGHT) {
                    if (!g.clear(eye, new double[]{eye[0] + way[0] * far, eye[1] + way[1] * far, eye[2] + way[2] * far})) break;
                    seen += far;
                }
            }
            if (seen > most) {
                most = seen;
                best = Math.toRadians(turn);
            }
        }
        return best;
    }

    /** The first place near the one it likes (to the {@code side} and {@code ahead} of the Nest) that sees every point in {@code seen}, or null. */
    static double[] pick(Place p, Ground g, double side, double ahead, double up, double drop, double[]... seen) {
        double r = Math.hypot(side, ahead), a = Math.atan2(side, ahead);
        for (double reach : REACH) for (int turn : TURNS) {
            double b = a + Math.toRadians(turn);
            double[] at = p.at(Math.sin(b) * r * reach, 0, Math.cos(b) * r * reach);
            at[1] = Math.max(g.top(at[0], at[2]) + up, p.y() + up - drop);
            if (at[1] > p.y() + 11) continue;
            boolean clear = true;
            for (double[] s : seen) clear &= g.clear(at, s);
            if (clear) return at;
        }
        return null;
    }
}
