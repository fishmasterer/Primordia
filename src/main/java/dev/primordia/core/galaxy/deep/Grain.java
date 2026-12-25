package dev.primordia.core.galaxy.deep;

/** The noise the Deep's sky is made of: smooth hills of numbers in space, the same for the same seed. Pure. */
final class Grain {
    private Grain() {}

    static long mix(long z) {
        z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
        z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
        return z ^ z >>> 31;
    }

    /** A number from 0 up to 1. */
    static double unit(long z) {
        return (mix(z + 0x9E3779B97F4A7C15L) >>> 11) * 0x1.0p-53;
    }

    private static double at(long seed, long x, long y, long z) {
        long h = (seed ^ x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L) * 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (h * 0x94D049BB133111EBL >>> 11) * 0x1.0p-53;
    }

    /** One layer, 0 to 1. */
    static double value(long seed, double x, double y, double z) {
        double fx = Math.floor(x), fy = Math.floor(y), fz = Math.floor(z);
        long ix = (long) fx, iy = (long) fy, iz = (long) fz;
        double u = ease(x - fx), v = ease(y - fy), w = ease(z - fz);
        return lerp(w, lerp(v, lerp(u, at(seed, ix, iy, iz), at(seed, ix + 1, iy, iz)), lerp(u, at(seed, ix, iy + 1, iz), at(seed, ix + 1, iy + 1, iz))),
                lerp(v, lerp(u, at(seed, ix, iy, iz + 1), at(seed, ix + 1, iy, iz + 1)), lerp(u, at(seed, ix, iy + 1, iz + 1), at(seed, ix + 1, iy + 1, iz + 1))));
    }

    /** Several layers, each half as large and half as strong, 0 to 1 and mostly near the middle. */
    static double hills(long seed, double x, double y, double z, int layers) {
        double sum = 0, all = 0, k = 1;
        for (int i = 0; i < layers; i++) {
            sum += k * value(seed + i * 7919L, x, y, z);
            all += k;
            k *= 0.5;
            // Turned a little each time, so that no layer's grid lies along the last one's.
            double nx = 1.6 * x - 1.2 * z + 5.3, nz = 1.2 * x + 1.6 * z - 2.9;
            x = nx;
            y = 2 * y + 1.7;
            z = nz;
        }
        return sum / all;
    }

    /** Sharp lines where {@link #hills} crosses its middle, 0 to 1. */
    static double ridges(long seed, double x, double y, double z, int layers) {
        return 1 - Math.min(1, Math.abs(hills(seed, x, y, z, layers) - 0.5) * 6);
    }

    private static double ease(double t) { return t * t * (3 - 2 * t); }

    static double lerp(double k, double a, double b) { return a + (b - a) * k; }

    static double clamp(double v) { return Math.max(0, Math.min(1, v)); }

    static int mix(int a, int b, double k) {
        k = clamp(k);
        int out = 0;
        for (int s = 0; s <= 16; s += 8) out |= (int) Math.round((a >> s & 255) * (1 - k) + (b >> s & 255) * k) << s;
        return out;
    }

    /** A colour made this many times as bright. */
    static int scale(int rgb, double k) {
        int out = 0;
        for (int s = 0; s <= 16; s += 8) out |= (int) Math.max(0, Math.min(255, Math.round((rgb >> s & 255) * k))) << s;
        return out;
    }

    /** A colour seen in light of another. */
    static int lit(int rgb, int light, double k) {
        int out = 0;
        for (int s = 0; s <= 16; s += 8) out |= (int) Math.max(0, Math.min(255, Math.round((rgb >> s & 255) * k * (light >> s & 255) / 255.0))) << s;
        return out;
    }
}
