package dev.primordia.core.moment;

import java.util.ArrayList;
import java.util.List;

/**
 * The shell the land grows over a sleeper ({@link Sleep}): roots wound round it, moss and earth between them, in small cubes.
 * It stands in the Nest, {@code x} to the right and {@code z} back toward the view, and splits into leaves that fall outward.
 */
public final class SleepShell {
    private SleepShell() {}

    /** A cube's side in blocks, and how high over the Nest's floor the lowest one starts. */
    public static final double SIZE = 0.1, FLOOR = 0.12;
    public static final int WIDE = 30, HIGH = 27;
    /** The leaves it falls open in. */
    public static final int LEAVES = 7;

    public enum Stuff { ROOT, MOSS, EARTH, LIGHT }

    /**
     * One cube.
     *
     * @param grows  when it is there, 0 to 1 of {@link Sleep#grown}
     * @param leaf   which leaf it falls with, or -1 if it stays standing
     * @param snowed how much of the winter's snow it takes to whiten it, 0 to 1, or 2 for never
     * @param next   the cubes on its six sides (right, left, up, down, back, front) by index, -1 for none
     */
    public record Cube(int i, int j, int k, Stuff stuff, double grows, int leaf, double snowed, int[] next) {
        public double x() { return (i - WIDE / 2.0) * SIZE; }

        public double y() { return j * SIZE + FLOOR; }

        public double z() { return (k - WIDE / 2.0) * SIZE; }
    }

    public static final List<Cube> CUBES = grow();
    private static final double[] HINGES = hinges();

    /** The height a leaf turns about, over the Nest's floor. */
    public static double hinge(int leaf) { return HINGES[leaf]; }

    /** The way a leaf falls, in radians round from {@code x} to {@code z}. */
    public static double way(int leaf) { return -Math.PI + (leaf + 0.5) * 2 * Math.PI / LEAVES; }

    private static double round(double turns) { return Math.abs(turns - Math.floor(turns) - 0.5); }

    private static List<Cube> grow() {
        int[][][] at = new int[WIDE][HIGH][WIDE];
        List<Cube> out = new ArrayList<>();
        for (int i = 0; i < WIDE; i++) for (int j = 0; j < HIGH; j++) for (int k = 0; k < WIDE; k++) {
            at[i][j][k] = -1;
            double a = i - 14.5, b = j - 8, c = k - 14.5;
            double d = sq(a / 14.2) + sq(b / (b < 0 ? 9 : 18)) + sq(c / 12.8);
            if (d >= 1 || d <= 0.70) continue;
            double th = Math.atan2(c, a), turns = (th * 3 + b * 0.16) / Math.PI;
            boolean root = round(turns) < 0.13 || round((th * 2 - b * 0.21) / Math.PI) < 0.09;
            Stuff s = round(turns) < 0.055 && d > 0.84 ? Stuff.LIGHT : root ? Stuff.ROOT : noise(i + b * 3, k + b * 2) > 0.5 ? Stuff.MOSS : Stuff.EARTH;
            double wave = Math.abs(Math.sin(th * 1.5 + 0.6)), high = j / (double) HIGH;
            // The roots lead; the side toward the view fills last, so the sleeper is seen as long as may be.
            double grows = root ? 0.72 * high + 0.12 * (1 - wave) : 0.18 + 0.62 * high + 0.12 * (1 - wave) + (c > 2 && b > -3 ? 0.08 : 0);
            double stands = c < -1 ? 1.2 + 1.6 * Math.abs(Math.sin(th * 2.3)) : 5.5 + 3.6 * Math.abs(Math.sin(th * 2.3));
            int leaf = b < stands - 6 || root && b < stands - 4 ? -1 : Math.min(LEAVES - 1, (int) ((th + Math.PI) / (2 * Math.PI) * LEAVES));
            at[i][j][k] = out.size();
            out.add(new Cube(i, j, k, s, Math.min(1, grows), leaf, b > 3 && s != Stuff.LIGHT ? 0.2 + 0.7 * noise(i * 5.3, k * 5.3) : 2, new int[6]));
        }
        int[][] ways = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (Cube c : out) for (int w = 0; w < 6; w++) {
            int i = c.i + ways[w][0], j = c.j + ways[w][1], k = c.k + ways[w][2];
            c.next[w] = i < 0 || j < 0 || k < 0 || i >= WIDE || j >= HIGH || k >= WIDE ? -1 : at[i][j][k];
        }
        return List.copyOf(out);
    }

    private static double[] hinges() {
        double[] out = new double[LEAVES];
        java.util.Arrays.fill(out, HIGH * SIZE);
        for (Cube c : CUBES) if (c.leaf >= 0) out[c.leaf] = Math.min(out[c.leaf], c.y());
        return out;
    }

    private static double sq(double x) { return x * x; }

    private static double noise(double x, double y) {
        x *= 0.16;
        y *= 0.16;
        int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
        double fx = Ease.soft(0, 1, x - xi), fy = Ease.soft(0, 1, y - yi);
        return Ease.mix(Ease.mix(hash(xi, yi), hash(xi + 1, yi), fx), Ease.mix(hash(xi, yi + 1), hash(xi + 1, yi + 1), fx), fy);
    }

    private static double hash(int a, int b) {
        int n = a * 374761393 + b * 668265263 + 97;
        n = (n ^ n >>> 13) * 1274126177;
        return ((n ^ n >>> 16) & 0xFFFF) / 65535.0;
    }
}
