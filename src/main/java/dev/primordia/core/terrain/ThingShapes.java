package dev.primordia.core.terrain;

import dev.primordia.core.terrain.Dressing.Shape;

/** Builds the rocks and plants of a {@link Dressing}, block by block, each one a little different by its seed. */
public final class ThingShapes {
    private ThingShapes() {}

    /** Takes a thing's blocks. y 0 is the first block above the ground; below 0 it is rooted in it. */
    @FunctionalInterface
    public interface Sink {
        void put(int x, int y, int z, boolean accent);
    }

    private static final class Dice {
        private long h;

        Dice(long seed) {
            h = seed;
        }

        double next() {
            h = StampField.mix(h + 0x9E3779B97F4A7C15L);
            return StampField.unit(h);
        }

        int below(int n) {
            return (int) (next() * n);
        }

        double turn() {
            return next() * Math.PI * 2;
        }
    }

    public static void build(Shape shape, int size, long seed, Sink out) {
        Dice d = new Dice(seed);
        switch (shape) {
            case BOULDER -> boulder(size, d, out);
            case PILLARS -> {
                int n = 2 + d.below(4);
                for (int i = 0; i < n; i++) {
                    int x = d.below(5) - 2, z = d.below(5) - 2, h = Math.max(1, (int) Math.round(size * (0.35 + 0.65 * d.next())));
                    for (int y = -3; y < h; y++) {
                        out.put(x, y, z, false);
                        if (size > 6 && y < h * 0.6) out.put(x + 1, y, z, false);
                    }
                }
            }
            case SHARD -> {
                double a = d.turn(), lean = 0.15 + 0.35 * d.next();
                for (int y = -2; y < size; y++) {
                    double w = 0.4 + Math.min(1.3, size * 0.12) * (1 - Math.max(0, y) / (double) size), cx = Math.cos(a) * lean * y, cz = Math.sin(a) * lean * y;
                    disc(cx, y, cz, w, y >= size * 0.65, out);
                }
            }
            case ARCH -> {
                double a = d.turn(), half = Math.min(size * 0.75, Dressing.Thing.REACH - 2.5), thick = 1 + size * 0.07;
                int steps = size * 5;
                for (int i = 0; i <= steps; i++) {
                    double t = Math.PI * i / steps, along = Math.cos(t) * half, up = Math.sin(t) * size - 1;
                    // Thicker at its feet than at its crown.
                    ball(Math.cos(a) * along, up, Math.sin(a) * along, thick * (1.35 - 0.5 * Math.sin(t)), out, false);
                }
            }
            case RIBS -> {
                double a = d.turn(), ca = Math.cos(a), sa = Math.sin(a);
                int ribs = 3 + size / 2;
                for (int i = 0; i < ribs; i++) {
                    double along = (i - ribs / 2.0) * 2.4, tall = size * (0.6 + 0.4 * Math.sin(Math.PI * (i + 0.7) / (ribs + 0.4)));
                    for (int k = 0; k <= 24; k++) {
                        double t = Math.PI * (0.08 + 0.84 * k / 24), out2 = Math.cos(t) * tall * 0.7, up = Math.sin(t) * tall - 1;
                        if (k > 10 && k < 14) continue;
                        cell(ca * along - sa * out2, up, sa * along + ca * out2, false, out);
                    }
                }
                for (double s = -ribs * 1.2; s <= ribs * 1.2; s += 0.5) cell(ca * s, -1, sa * s, false, out);
            }
            case ROUND -> {
                trunk(0, 0, -3, size, out);
                double r = Math.max(1.8, size * 0.36);
                crown(0, size, 0, r, r * 0.8, d, out);
            }
            case UMBRELLA -> {
                double a = d.turn();
                int fork = (int) (size * 0.55);
                trunk(0, 0, -3, fork, out);
                for (int k = 0; k < 2 + d.below(2); k++) {
                    double dir = a + k * 2.3, reach = 1.5 + size * 0.22 * d.next();
                    for (int y = fork; y <= size; y++) {
                        double t = (y - fork) / (double) Math.max(1, size - fork);
                        cell(Math.cos(dir) * reach * t, y, Math.sin(dir) * reach * t, false, out);
                    }
                    double r = 1.8 + size * 0.2;
                    disc(Math.cos(dir) * reach, size, Math.sin(dir) * reach, r, true, out);
                    disc(Math.cos(dir) * reach, size + 1, Math.sin(dir) * reach, r * 0.55, true, out);
                }
            }
            case TIERS -> {
                trunk(0, 0, -3, size - 1, out);
                for (int y = Math.max(1, size / 5); y <= size; y++) {
                    double t = 1 - (y - 1) / (double) size;
                    disc(0, y, 0, y % 2 == 0 ? 0.6 + size * 0.28 * t : 0.4 + size * 0.14 * t, true, out);
                }
                out.put(0, size + 1, 0, true);
            }
            case DROOP -> {
                trunk(0, 0, -3, size, out);
                double r = Math.max(2, size * 0.34);
                crown(0, size, 0, r, r * 0.5, d, out);
                int strands = 8 + size;
                for (int i = 0; i < strands; i++) {
                    double a = d.turn();
                    int x = (int) Math.round(Math.cos(a) * r), z = (int) Math.round(Math.sin(a) * r), len = (int) (size * (0.3 + 0.55 * d.next()));
                    for (int y = size; y > size - len && y > 0; y--) out.put(x, y, z, true);
                }
            }
            case CAP -> {
                trunk(0, 0, -3, size, out);
                double r = Math.max(2, size * 0.38);
                for (int y = 0; y <= 2; y++) disc(0, size + y, 0, r * (1 - 0.3 * y * y / 2.0), true, out);
                for (double a = 0; a < Math.PI * 2; a += 0.12) cell(Math.cos(a) * r, size - 1, Math.sin(a) * r, true, out);
            }
            case BULB -> {
                double a = d.turn(), bend = 0.2 * d.next() * size;
                for (int y = -3; y < size; y++) cell(Math.cos(a) * bend * y * y / size / size, y, Math.sin(a) * bend * y * y / size / size, false, out);
                ball(Math.cos(a) * bend, size, Math.sin(a) * bend, Math.max(1.2, size * 0.2), out, true);
            }
            case BRANCHES -> {
                trunk(0, 0, -3, (int) (size * 0.45), out);
                int arms = 3 + d.below(3);
                double a = d.turn();
                for (int k = 0; k < arms; k++) {
                    double dir = a + k * Math.PI * 2 / arms, reach = size * (0.25 + 0.25 * d.next()), from = size * (0.2 + 0.25 * d.next()), to = size * (0.7 + 0.3 * d.next());
                    for (int i = 0; i <= size * 2; i++) {
                        double t = i / (size * 2.0);
                        cell(Math.cos(dir) * reach * Math.sqrt(t), from + (to - from) * t, Math.sin(dir) * reach * Math.sqrt(t), t > 0.9, out);
                    }
                }
            }
            case COVER -> out.put(0, 0, 0, false);
        }
    }

    private static void boulder(int size, Dice d, Sink out) {
        double rx = size * (0.8 + 0.4 * d.next()), ry = size * (0.6 + 0.4 * d.next()), rz = size * (0.8 + 0.4 * d.next()), p = d.turn(), q = d.turn();
        int r = (int) Math.ceil(size * 1.4);
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) for (int y = -r; y <= r; y++) {
            double lump = 1 + 0.16 * Math.sin(x * 1.3 + p) + 0.16 * Math.sin(z * 1.1 + y * 0.9 + q);
            double v = x * x / (rx * rx) + (y + 0.3 * ry) * (y + 0.3 * ry) / (ry * ry) + z * z / (rz * rz);
            if (v < lump) out.put(x, y, z, false);
        }
    }

    private static void trunk(int x, int z, int from, int to, Sink out) {
        for (int y = from; y < to; y++) {
            out.put(x, y, z, false);
            // A tall trunk is two blocks thick.
            if (to > 11) {
                out.put(x + 1, y, z, false);
                out.put(x, y, z + 1, false);
                out.put(x + 1, y, z + 1, false);
            }
        }
    }

    /** A leafy crown with a ragged edge, hollow where the trunk is. */
    private static void crown(double cx, double cy, double cz, double r, double ry, Dice d, Sink out) {
        int n = (int) Math.ceil(r);
        double p = d.turn(), q = d.turn();
        for (int x = -n; x <= n; x++) for (int z = -n; z <= n; z++) for (int y = -(int) Math.ceil(ry); y <= Math.ceil(ry); y++) {
            double v = (x * x + z * z) / (r * r) + y * y / (ry * ry);
            if (v < 1 + 0.2 * Math.sin(x * 1.7 + p) * Math.sin(z * 1.9 + q)) cell(cx + x, cy + y, cz + z, true, out);
        }
    }

    private static void ball(double cx, double cy, double cz, double r, Sink out, boolean accent) {
        int n = (int) Math.ceil(r);
        for (int x = -n; x <= n; x++) for (int y = -n; y <= n; y++) for (int z = -n; z <= n; z++)
            if (x * x + y * y + z * z <= r * r) cell(cx + x, cy + y, cz + z, accent, out);
    }

    private static void disc(double cx, int y, double cz, double r, boolean accent, Sink out) {
        int n = (int) Math.ceil(r);
        for (int x = -n; x <= n; x++) for (int z = -n; z <= n; z++) if (x * x + z * z <= r * r + 0.3) cell(cx + x, y, cz + z, accent, out);
    }

    private static void cell(double x, double y, double z, boolean accent, Sink out) {
        out.put((int) Math.round(x), (int) Math.round(y), (int) Math.round(z), accent);
    }
}
