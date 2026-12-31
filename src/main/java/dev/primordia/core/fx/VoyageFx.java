package dev.primordia.core.fx;

/** Things made of blocks in the space stage's big moments (docs/space-moments.md). Seconds are the moment's. */
public final class VoyageFx {
    private VoyageFx() {}

    private static double hash(int a, int b) {
        double x = Math.sin(a * 127.1 + b * 311.7) * 43758.5453;
        return x - Math.floor(x);
    }

    /**
     * Where one bit of dust is that a landing ship blows out, from the ground under the ship: out, up. Up is below 0 once it lies. Without air it flies in a
     * clean arc and drops; with air it slows and hangs.
     *
     * @param u seconds since it left the ground
     */
    public static double[] dust(int i, double u, double wide, boolean air) {
        double out = 2.4 + 4.5 * hash(i, 1), up = 1.6 + 3 * hash(i, 2), start = wide * 0.35 * hash(i, 3);
        if (air) {
            double slow = 1 - Math.exp(-1.6 * u);
            return new double[]{start + out / 1.6 * slow, up * 0.9 * slow - 0.45 * u * u * 0.6};
        }
        return new double[]{start + out * u, up * u - 1.6 * u * u};
    }

    /** The dust a landing ship blows up, from {@code from} to {@code to}, round {@code x, y, z} on the ground. */
    public static void dust(FxPen pen, String block, double x, double y, double z, double wide, double from, double to, double t, boolean air, int n) {
        for (int i = 0; i < n; i++) {
            double u = t - from - (to - from) * i / n;
            if (u < 0) continue;
            double[] d = dust(i, u, wide, air);
            if (d[1] < 0) continue;
            double a = 6.283 * hash(i, 4), size = 0.1 + 0.26 * hash(i, 5) * hash(i, 6);
            pen.box(block, x + Math.cos(a) * d[0], y + d[1] + size / 2, z + Math.sin(a) * d[0], size, size, size, a + u * 3 * hash(i, 7), u * 4 * hash(i, 8), i, 1, false);
        }
    }
}
