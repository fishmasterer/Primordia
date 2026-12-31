package dev.primordia.core.fx;

import dev.primordia.core.civ.Ending;
import dev.primordia.core.moment.CityBeats;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.EndingBeats;

import java.util.List;

/** The flags of an ending ({@link EndingBeats}), cut from the game's own blocks and only drawn: the last banner as it climbs, one over each city in sight, and each ally's own behind its ruler. */
public final class EndingFx {
    private EndingFx() {}

    /**
     * One city's flag.
     * @param x    where its light is seen, from the middle, and {@code y} the height of what stands there
     * @param from the second it goes up
     */
    public record Flag(double x, double y, double z, double from) {}

    /**
     * @param x      the middle, less the view's place
     * @param dye    the town's
     * @param rulers where they stand, {@code dyes} what each one flies, and {@code answers} how many cities it answers for
     */
    public static void draw(FxPen pen, double x, double y, double z, Ending ending, String dye, double top, List<Flag> cities, List<CityBeats.Spot> rulers, List<String> dyes, List<Integer> answers, double t) {
        if (ending != Ending.UNION) {
            double up = Ease.soft(EndingBeats.CLIMBS, EndingBeats.OPENS - 0.2, t);
            CityFx.planted(pen, x, y + Ease.mix(top * 0.35, top - 1, up), z, 5.6, 4.6, 2.8, CityFx.wool(dye), t);
            for (Flag f : cities) {
                double k = Ease.out(0, 0.6, t - f.from);
                if (k > 0.02) CityFx.planted(pen, x + f.x, y + f.y - 5 * (1 - k), z + f.z, 13, 10, 6, CityFx.wool(dye), t + f.x);
            }
            return;
        }
        for (int i = 0; i < rulers.size(); i++) {
            CityBeats.Spot s = rulers.get(i);
            if (s != null) CityFx.planted(pen, x + s.x() * 1.17, y + s.y(), z + s.z() * 1.17, 4.4, 1.8, 1.1, CityFx.wool(dyes.get(i)), t + i);
            // A pennant for each city, down the other side of the pole.
            if (s != null) for (int j = 0, n = Math.min(6, answers.get(i)); n > 1 && j < n; j++)
                pen.box(CityFx.wool(dyes.get(i)), x + s.x() * 1.17 - 0.36, y + s.y() + 3.9 - 0.42 * j, z + s.z() * 1.17 + 0.06 * Math.sin(t * 4 + i + j), 0.54, 0.24, 0.06, 0, 0, i + j, 1, false);
        }
    }

    // ---- the three of them side by side -------------------------------------------------------------------------------------

    /** How far to the right and out from the Spire's middle each stands, seen from before it, and how high its name hangs. */
    public static final double[] EVERY = {-8, 4, 5.6}, ACT = {0, 5, 6}, UNION = {8, 4, 5.6};

    /** Where the i-th flag of the cities stands: the town's own behind, and those still to win before them. */
    private static double[] city(int i, int of, boolean own) {
        double wide = Math.min(1.9, 8.0 / Math.max(1, of));
        return new double[]{EVERY[0] + (i - (of - 1) / 2.0) * wide, own ? 2.6 : 5.4};
    }

    /** Where the i-th of n allies stands. */
    public static double[] ally(int i, int n) { return new double[]{UNION[0] + (i - (n - 1) / 2.0) * Math.min(2.6, 9.0 / Math.max(1, n)), 4.4 + 0.8 * (i % 2)}; }

    /**
     * What a town that can choose sees: a flag for every city it has and one without colour for each it has not, the bell that calls its last
     * act, and its allies' flags.
     * @param side the viewer's right, x and z, and {@code out} the way to the viewer
     * @param way  the block of the last act's colour
     */
    public static void choice(FxPen pen, double x, double y, double z, double[] side, double[] out, int held, int left, String dye, String way, List<String> allies, double t) {
        held = Math.min(held, 12);
        left = Math.min(left, 8);
        for (int i = 0; i < held; i++) flag(pen, x, y, z, side, out, city(i, held, true), 4.4, dye + "_wool", t + i);
        for (int i = 0; i < left; i++) flag(pen, x, y, z, side, out, city(i, left, false), 2.9, "gray_wool", t + i * 1.3);
        for (int i = 0; i < allies.size(); i++) {
            double[] p = ally(i, allies.size());
            flag(pen, x, y, z, side, out, new double[]{p[0] - 0.8, p[1] - 1.2}, 4.4, allies.get(i) + "_wool", t + i * 0.7);
        }
        double yaw = Math.atan2(-side[1], side[0]), swing = 0.05 * Math.sin(t * 1.3);
        for (int s = -1; s <= 1; s += 2) at(pen, x, y, z, side, out, s * 1.7, 5, 2.1, "block/dark_oak_planks", 0.3, 4.2, 0.3, yaw);
        at(pen, x, y, z, side, out, 0, 5, 4.2, "block/dark_oak_planks", 3.9, 0.34, 0.4, yaw);
        double[] wide = {0.9, 1.3, 1.5, 1.7, 2.3};
        for (int i = 0; i < wide.length; i++) at(pen, x, y, z, side, out, swing * (i + 1), 5, 3.7 - 0.5 * i, i == 3 ? way : "block/gold_block", wide[i], 0.5, wide[i], yaw);
        at(pen, x, y, z, side, out, swing * 6, 5, 1.25, "block/iron_block", 0.4, 0.4, 0.4, yaw);
    }

    private static void at(FxPen pen, double x, double y, double z, double[] side, double[] out, double right, double far, double up, String block, double w, double h, double d, double yaw) {
        pen.box(block, x + side[0] * right + out[0] * far, y + up, z + side[1] * right + out[1] * far, w, h, d, yaw, 0, 3, 1, false);
    }

    private static void flag(FxPen pen, double x, double y, double z, double[] side, double[] out, double[] at, double high, String wool, double t) {
        double yaw = Math.atan2(-side[1], side[0]);
        at(pen, x, y, z, side, out, at[0], at[1], high / 2, "block/dark_oak_planks", 0.16, high, 0.16, yaw);
        for (int i = 0; i < 5; i++) for (int j = 0; j < 3; j++)
            at(pen, x, y, z, side, out, at[0] + 0.24 + i * 0.3, at[1] + 0.12 * (i + 1) / 5 * Math.sin(t * 3 - i * 0.8), high - 0.3 - j * 0.45, i == 2 && j == 1 ? "block/white_wool" : "block/" + wool, 0.31, 0.46, 0.06, yaw);
    }
}
