package dev.primordia.core.galaxy.deep;

import dev.primordia.core.galaxy.Galaxy;

/**
 * The galaxy map's spiral, painted: clouds of light along the arms that every galaxy has, lanes of dark dust, the hot
 * middle, and thinner arms through the Reach of a galaxy that goes on past its core. It says nothing of where a
 * galaxy's unseen stars are. Pure, and slow enough to be made on another thread.
 */
public final class GalaxyPaint {
    private GalaxyPaint() {}

    /** How far out the core's own light goes, in the core's radii. */
    public static final double CORE = 1.4;
    /** The tones light is drawn in, and the brightest it gets. */
    private static final int TONES = 40;
    private static final double MOST = 1.1;
    private static final int[] DITHER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};

    /**
     * How thick the light is at a place on the disc and its colour, as {k, r, g, b}, the colours 0 to 255.
     *
     * @param x,y  in the core's radii
     * @param out  how far out the galaxy goes, in the same
     * @param fine the more, the smaller the wisps in it: 0 from far off, 2 from near
     */
    static double[] milk(double x, double y, double out, int fine) {
        // Past the core the clouds grow with the arms they are in, and are drawn out along them.
        double off = Math.hypot(x, y), grown = 1, wind = 0;
        if (off > 1) {
            grown = Math.pow(off, 0.45);
            wind = 0.2 * (Galaxy.arm(0, 1 + Math.log(off)) - Galaxy.arm(0, 1));
            double c = Math.cos(wind) / grown, s = Math.sin(wind) / grown, was = x;
            x = was * c + y * s;
            y = y * c - was * s;
        }
        double wx = Grain.hills(3, x * 3 + 9, y * 3 + 9, 1, 5 + fine) - 0.5, wy = Grain.hills(4, x * 3 + 9, y * 3 + 9, 5, 5 + fine) - 0.5;
        double px = (x + wx * 0.13) * grown, py = (y + wy * 0.13) * grown, r = Math.hypot(px, py), a = Math.atan2(py, px) + wind, best = 9;
        double along = r <= 1 ? r : 1 + Math.log(r); // past the core the arms open out
        for (int i = 0; i < Galaxy.ARMS; i++) {
            double d = a - Galaxy.arm(i, along);
            d -= 2 * Math.PI * Math.round(d / (2 * Math.PI));
            if (Math.abs(d) < Math.abs(best)) best = d;
        }
        double fall = Math.exp(-Math.pow(Math.max(0, r - 0.55) / 0.33, 2));
        if (out > 1.05) fall = Math.max(fall, 1.25 * Grain.clamp((r - 0.4) * 2) * (1 - 0.5 * r / out) * Grain.clamp((out * 1.03 - r) / (0.12 * out)));
        if (fall < 0.002) return new double[4];
        double grain = Grain.hills(21, x * 11 + 3, y * 11 + 3, 2, 6 + fine), small = Grain.hills(22, x * 34 + 3, y * 34 + 3, 2, 3 + fine);
        double arm = Math.exp(-Math.pow(best / 0.34, 2)), body = Math.exp(-r * 2.6) * 0.36;
        double lane = Math.exp(-Math.pow((best + 0.25) / 0.13, 2)) * Grain.clamp((Grain.ridges(31, x * 6 + 3, y * 6 + 3, 7, 4) - 0.3) * 2.2) * Grain.clamp(r * 7 - 0.6);
        double k = (arm * Grain.clamp(grain * 2.3 - 0.52) * 0.7 * (0.72 + 0.56 * small) + body * (0.5 + grain)) * fall * (1 - 0.8 * lane);
        double core = (Math.exp(-Math.pow(r / 0.105, 2)) * 0.9 + Math.exp(-r / 0.13) * 0.34) * (1 - 0.55 * lane);
        // Blue where stars are young, teal and violet between, rose where they are being born.
        double hue = Grain.hills(41, x * 4 + 3, y * 4 + 3, 9, 3);
        double born = 0.5 * Grain.clamp((Grain.hills(51, x * 15 + 3, y * 15 + 3, 3, 5) - 0.675) * 12) * arm * fall * Grain.clamp(r * 5 - 0.6) / grown;
        int c = hue < 0.46 ? Grain.mix(0x6D7CF0, 0x3F9FC8, Grain.clamp((0.46 - hue) * 7)) : Grain.mix(0x6D7CF0, 0x8468E0, Grain.clamp((hue - 0.46) * 7));
        c = Grain.mix(c, 0xFFC27A, Grain.clamp(1 - (r - 0.06) * 4.2));
        c = Grain.mix(c, 0xD8E2FF, Grain.clamp((k - 0.45) * 1.4));
        double all = k + core + born;
        if (all < 1e-6) return new double[4];
        int gold = Grain.mix(0xFF9A48, 0xFFF0CC, Grain.clamp(core * 1.05 - 0.15));
        double[] o = {all, 0, 0, 0};
        for (int s = 0; s < 3; s++) {
            int q = 16 - 8 * s;
            o[s + 1] = (k * (c >> q & 255) + core * (gold >> q & 255) + born * (0xF46AA0 >> q & 255)) / all;
        }
        return o;
    }

    /** A square of the disc as light to add, {@code n} by {@code n}, 0xFFRRGGBB: its middle and half its width in the core's radii. */
    public static int[] sheet(double cx, double cy, double half, int n, double out, int fine) {
        int[] rgb = new int[n * n];
        double cell = 2 * half / n;
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            double[] m = milk(cx - half + (i + 0.5) * cell, cy - half + (j + 0.5) * cell, out, fine);
            rgb[j * n + i] = tone(m, Math.min(MOST, m[0]), i, j);
        }
        return rgb;
    }

    /** Only the thickest light of a sheet, for one laid a little above it: that gives the spiral depth. {@code step} counts up from 1. */
    public static int[] above(double half, int n, double out, int step) {
        int[] rgb = new int[n * n];
        double cell = 2 * half / n;
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            double[] m = milk(-half + (i + 0.5) * cell, -half + (j + 0.5) * cell, out, 0);
            rgb[j * n + i] = tone(m, Math.max(0, m[0] - 0.2 - 0.17 * step) * 0.42, i, j);
        }
        return rgb;
    }

    private static int tone(double[] m, double k, int i, int j) {
        double edge = (DITHER[(j & 3) * 4 + (i & 3)] + 0.5) / 16 - 0.5, t = Math.max(0, Math.round(k * TONES + edge * 0.8)) / (double) TONES;
        int rgb = 0xFF000000;
        for (int s = 0; s < 3; s++) rgb |= (int) Math.min(255, m[s + 1] * t) << 16 - 8 * s;
        return rgb;
    }

    /** The soft glow round a sheet's bright places: the same picture, small and blurred, {@code small} by {@code small}. */
    public static int[] bloom(int[] sheet, int n, int small) {
        int b = n / small;
        float[] low = new float[small * small * 3];
        for (int j = 0; j < small * b; j++) for (int i = 0; i < small * b; i++) for (int q = 0; q < 3; q++)
            low[(j / b * small + i / b) * 3 + q] += (sheet[j * n + i] >> 16 - 8 * q & 255) / (float) (b * b);
        for (int pass = 0; pass < 6; pass++) {
            float[] next = new float[low.length];
            int dx = pass % 2 == 0 ? 1 : 0, dy = 1 - dx;
            for (int j = 0; j < small; j++) for (int i = 0; i < small; i++) for (int q = 0; q < 3; q++) {
                float sum = 0;
                for (int d = -2; d <= 2; d++) {
                    int x = i + d * dx, y = j + d * dy;
                    if (x >= 0 && y >= 0 && x < small && y < small) sum += low[(y * small + x) * 3 + q];
                }
                next[(j * small + i) * 3 + q] = sum / 5;
            }
            low = next;
        }
        int[] rgb = new int[small * small];
        for (int i = 0; i < rgb.length; i++) rgb[i] = 0xFF000000 | (int) low[i * 3] << 16 | (int) low[i * 3 + 1] << 8 | (int) low[i * 3 + 2];
        return rgb;
    }
}
