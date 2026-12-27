package dev.primordia.core.nest;

import dev.primordia.core.tribe.CampShots;
import dev.primordia.core.tribe.CampShots.Shot;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the view stands for the Nest's pages, and where those who live there and what they brought are in it. All of it is laid out from the
 * middle of the Nest and a direction: {@code dir} is the way from the Nest to the viewer, flat and one block long.
 */
public final class NestShots {
    private NestShots() {}

    /** Places round the Nest, as {out, side}: two beside it, two behind and two further off. */
    private static final double[][] HOME = {{0.1, -2.9}, {-0.4, 3.1}, {-2.4, -1.7}, {-2.6, 1.9}, {-1.9, 4.7}, {-4.3, 0.1}};
    private static final double[] YOU = {1.5, -1.6};
    /** The most who stand round the Nest, and the most things lying before it, in rows of {@link #ROW}. */
    public static final int RESIDENTS = HOME.length, GOODS = 10, ROW = 5;

    private static double[] up(double[] at, double by) { return new double[]{at[0], at[1] + by, at[2]}; }

    private static double big(double size) { return Math.clamp(size, 1, 3); }

    /** How much further apart larger bodies stand. */
    private static double wide(double size) { return 0.6 + 0.4 * big(size); }

    /** Everybody at home round the Nest. {@code size} is how large they are, in blocks. */
    public static Shot home(double[] nest, double[] dir, double size) {
        double big = big(size), k = wide(size);
        return new Shot(up(CampShots.spot(nest, dir, 4.2 * k + 1.8 * big, 0), 1.5 + 0.8 * big), up(CampShots.spot(nest, dir, 0.3, 0), 0.2 + 0.2 * big), 48);
    }

    public static List<double[]> residents(double[] nest, double[] dir, int n, double size) {
        double k = wide(size);
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < Math.min(n, RESIDENTS); i++) out.add(CampShots.spot(nest, dir, HOME[i][0] * k, HOME[i][1] * k));
        return out;
    }

    /** Your own place, before the Nest and a little to its left. */
    public static double[] you(double[] nest, double[] dir, double size) {
        double k = wide(size);
        return CampShots.spot(nest, dir, YOU[0] * k, YOU[1] * k);
    }

    /** Who does what, from above. {@code reach} is how far from the Nest they are. */
    public static Shot work(double[] nest, double[] dir, double reach) {
        double far = Math.clamp(reach, 7, 16);
        return new Shot(up(CampShots.spot(nest, dir, far * 1.25, 0), far * 1.1), up(CampShots.spot(nest, dir, far * 0.35, 0), 0), 60);
    }

    /** Close to the Nest and looking down, with it in the upper half so that there is room for slots under it. */
    public static Shot stores(double[] nest, double[] dir) {
        return new Shot(up(CampShots.spot(nest, dir, 3.1, 0), 2.3), up(CampShots.spot(nest, dir, 0.9, 0), -0.55), 52);
    }

    /** Where {@code n} things lie before the Nest: up to {@link #ROW} in a row, the first row nearest to it. */
    public static List<double[]> goods(double[] nest, double[] dir, int n) {
        List<double[]> out = new ArrayList<>();
        int all = Math.min(n, GOODS);
        for (int i = 0; i < all; i++) {
            int row = i / ROW, in = Math.min(ROW, all - row * ROW);
            out.add(CampShots.spot(nest, dir, 1 + 0.5 * row + (i % 2) * 0.12, (i % ROW - (in - 1) / 2.0) * 0.52 + row * 0.1));
        }
        return out;
    }
}
