package dev.primordia.core.tidepool;

import java.util.Arrays;
import java.util.Random;

/**
 * Builds the seabed's little plants, corals, sponges and stones ({@link SeaFlora}) as real shapes: tapered boxes, a few
 * for each, in the pixels of a Spawnling's own size. Pure numbers, so it can run on any thread; the client draws them.
 */
public final class SeaSculpt {
    /** Numbers for each corner: x, y, z, red, green, blue, u, v, light, sway, phase, glow, and the two numbers of its root ({@link #root}). */
    public static final int STRIDE = 14;
    /** Pixels to a block, about those of a Spawnling's own body, and the picture's size: four beds of fine sand and one of grain, side by side. */
    public static final int PIXELS = 64, TILES = 5;

    /** Steps to a block a root is kept to, and the height that says a corner has none (the sand itself, which is never drawn bigger). */
    public static final int ROOT_STEPS = 1000, NO_ROOT = 7;
    private int rootA = NO_ROOT << 12, rootB;

    /**
     * What is built from now on stands here, in a patch 4 blocks wide and high, and is one of the {@code rank}th kind (0 to 7) to go
     * when things are drawn bigger ({@link SeaZoom}). Packed into two numbers that fit a short each: x and y, z and rank.
     */
    public void root(double x, int y, double z, int rank) {
        rootA = y << 12 | (int) Math.round(Math.clamp(x, 0, 4) * ROOT_STEPS);
        rootB = rank << 12 | (int) Math.round(Math.clamp(z, 0, 4) * ROOT_STEPS);
    }

    private float[] data = new float[STRIDE * 4096];
    private int size;
    /** What is being built: its light as the client packs it, how its top swings, and when. */
    private int light;
    private float sway, phase, rootY, tall;

    /** The corners so far, {@link #STRIDE} numbers each and four to a face. */
    public float[] corners() { return Arrays.copyOf(data, size); }

    public int faces() { return size / STRIDE / 4; }

    private void corner(double x, double y, double z, float[] rgb, double shade, double u, double v, float glow) {
        if (size + STRIDE > data.length) data = Arrays.copyOf(data, data.length * 2);
        double high = tall <= 0 ? 0 : Math.max(0, Math.min(1, (y - rootY) / tall));
        float[] d = data;
        int i = size;
        d[i] = (float) x;
        d[i + 1] = (float) y;
        d[i + 2] = (float) z;
        for (int k = 0; k < 3; k++) d[i + 3 + k] = (float) Math.max(0, Math.min(1, rgb[k] * shade));
        d[i + 6] = (float) u;
        d[i + 7] = (float) v;
        d[i + 8] = light;
        d[i + 9] = (float) (sway * high * high);
        d[i + 10] = phase;
        d[i + 11] = glow;
        d[i + 12] = rootA;
        d[i + 13] = rootB;
        size += STRIDE;
    }

    // ---- the ground -------------------------------------------------------------------------------------------

    /** Fine sand in ripples over one block's top, in the ground's colour. */
    public void sand(double x, double y, double z, int tile, int rgb, int light) {
        this.light = light;
        sway = tall = 0;
        phase = 0;
        float[] c = rgb(rgb);
        double e = 0.0004, u0 = (double) tile / TILES + e, u1 = (tile + 1.0) / TILES - e;
        corner(x, y, z, c, 1, u0, e, 0);
        corner(x, y, z + 1, c, 1, u0, 1 - e, 0);
        corner(x + 1, y, z + 1, c, 1, u1, 1 - e, 0);
        corner(x + 1, y, z, c, 1, u1, e, 0);
    }

    // ---- what grows -------------------------------------------------------------------------------------------

    /** One tuft with its foot at a point. {@code fine}: close by, with all its pieces; else a plain one for far off. */
    public void tuft(SeaFlora.Tuft t, double x, double y, double z, int light, boolean fine) {
        this.light = light;
        rootY = (float) y;
        tall = (float) t.height();
        phase = (float) (t.phase() / (Math.PI * 2));
        sway = switch (t.kind()) {
            case FROND -> (float) (0.22 * t.height());
            case ANEMONE, FAN -> (float) (0.10 * t.height());
            case CORAL, SPONGE -> 0.015f * (float) t.height();
            default -> 0;
        };
        Random r = new Random(Double.doubleToLongBits(t.phase()) ^ Double.doubleToLongBits(t.height()));
        double[] at = {x, y, z};
        float[] c = rgb(t.rgb());
        switch (t.kind()) {
            case FROND -> {
                int blades = fine ? 3 + r.nextInt(3) : 2;
                for (int i = 0; i < blades; i++)
                    blade(new double[]{x + r.nextGaussian() * 0.05, y, z + r.nextGaussian() * 0.05}, t.height() * (0.55 + 0.45 * r.nextDouble()), 0.022 + 0.023 * r.nextDouble(), c, r, fine);
            }
            case CORAL -> branch(at, new double[]{r.nextGaussian() * 0.12, 1, r.nextGaussian() * 0.12}, t.height(), t.height() * 0.11, c, 0, fine ? 3 : 2, r);
            case FAN -> {
                double yaw = r.nextDouble() * Math.PI;
                lattice(at, Math.cos(yaw), Math.sin(yaw), 0, t.height() * 0.27, t.height() * 0.07, c, 0, fine ? 4 : 3, yaw, r);
            }
            case SPONGE -> sponge(at, t.height(), c, fine ? 3 + r.nextInt(3) : 2, r);
            case ANEMONE -> anemone(at, t.height(), c, fine ? 18 : 7, r);
            case ROCK -> rock(at, t.height(), c, fine ? 3 : 2, r);
            case SHELL -> shell(at, t.height(), c, r);
        }
    }

    private void blade(double[] a, double high, double wide, float[] tip, Random r, boolean fine) {
        int n = fine ? 6 : 3;
        double ph = r.nextDouble() * Math.PI * 2, turn = r.nextDouble() * Math.PI, dx = Math.cos(ph), dz = Math.sin(ph);
        float[] root = {tip[0] * 0.24f, tip[1] * 0.42f, tip[2] * 0.42f};
        float shine = ph < 2 ? 0.7f : 0;
        for (int i = 0; i < n; i++) {
            double t = (i + 1.0) / n, s = (double) i / n, out = high / n * (0.35 * Math.pow(t, 1.4) + 0.18 * Math.sin(t * 5 + ph));
            double[] b = {a[0] + dx * out, a[1] + high / n * (1 - 0.25 * t), a[2] + dz * out};
            box(a, b, wide * (1 - 0.65 * Math.pow(s, 1.6)), wide * (1 - 0.65 * Math.pow(t, 1.6)), mix(root, tip, s), mix(root, tip, t), 0.45 + 0.55 * Math.min(1, s * 2), 1, 0.22, turn + t * 0.8,
                    i == n - 1 ? shine : 0, !fine);
            a = b;
        }
    }

    private void branch(double[] a, double[] way, double high, double wide, float[] c, int depth, int last, Random r) {
        double l = Math.sqrt(way[0] * way[0] + way[1] * way[1] + way[2] * way[2]), far = high * (depth == 0 ? 0.34 : 0.42);
        double[] d = {way[0] / l, way[1] / l, way[2] / l}, b = {a[0] + d[0] * far, a[1] + d[1] * far, a[2] + d[2] * far};
        boolean tip = depth >= last;
        box(a, b, wide, wide * 0.78, dim(c, 0.62 + 0.13 * depth), tip ? pale(c, 0.28f) : dim(c, 0.75 + 0.13 * depth), depth == 0 ? 0.5 : 0.85, 1, 1, 0, tip ? 0.9f : 0, false);
        if (tip) return;
        for (int k = 0; k < (depth == 0 ? 3 : 2); k++)
            branch(b, new double[]{d[0] + r.nextGaussian() * 0.62, d[1] + (0.05 + 0.55 * r.nextDouble()) * 0.62, d[2] + r.nextGaussian() * 0.62}, high * 0.7, wide * 0.74, c, depth + 1, last, r);
    }

    private void lattice(double[] a, double ux, double uz, double lean, double far, double wide, float[] c, int depth, int last, double yaw, Random r) {
        double[] b = {a[0] + ux * Math.sin(lean) * far, a[1] + Math.cos(lean) * far, a[2] + uz * Math.sin(lean) * far};
        box(a, b, wide, wide * 0.8, dim(c, 0.6 + 0.09 * depth), dim(c, 0.7 + 0.1 * depth), depth == 0 ? 0.55 : 1, 1, 0.6, yaw, 0, depth > 1);
        if (depth < last) for (int k = -1; k <= 1; k += 2) lattice(b, ux, uz, lean + k * (0.18 + 0.24 * r.nextDouble()), far * 0.8, wide * 0.78, c, depth + 1, last, yaw, r);
    }

    private void sponge(double[] at, double high, float[] c, int tubes, Random r) {
        for (int k = 0; k < tubes; k++) {
            double h = high * (0.45 + 0.55 * r.nextDouble()), w = high * (0.17 + 0.09 * r.nextDouble());
            double[] a = {at[0] + r.nextGaussian() * high * 0.2, at[1], at[2] + r.nextGaussian() * high * 0.2}, d = {r.nextGaussian() * 0.1, 1, r.nextGaussian() * 0.1};
            double[] m = along(a, d, h * 0.6), b = along(a, d, h);
            box(a, m, w * 0.8, w, dim(c, 0.55), dim(c, 0.85), 0.5, 1, 1, 0, 0, false);
            box(m, b, w, w * 1.22, dim(c, 0.85), dim(c, 1.12), 1, 1, 1, 0, 0, false);
            box(b, along(b, d, 0.002), w * 0.72, w * 0.72, dim(c, 0.22), dim(c, 0.22), 1, 1, 1, 0, 0, false);
        }
    }

    private void anemone(double[] at, double h, float[] c, int arms, Random r) {
        box(at, new double[]{at[0], at[1] + h * 0.42, at[2]}, h * 0.44, h * 0.52, dim(c, 0.42), dim(c, 0.62), 0.5, 1, 1, 0, 0, false);
        for (int k = 0; k < arms; k++) {
            double a = k * 2.4, out = h * 0.24 * Math.sqrt((k + 0.5) / arms), ox = Math.cos(a), oz = Math.sin(a), more = h * 0.12 * (-0.5 + 2.1 * r.nextDouble());
            double[] p = {at[0] + ox * out, at[1] + h * 0.4, at[2] + oz * out}, m = {p[0] + ox * h * 0.16, p[1] + h * 0.3, p[2] + oz * h * 0.16}, e = {m[0] + ox * more, m[1] + h * 0.28, m[2] + oz * more};
            box(p, m, h * 0.075, h * 0.062, dim(c, 0.75), c, 1, 1, 1, 0, 0, false);
            box(m, e, h * 0.062, h * 0.08, c, pale(dim(c, 0.6), 0.42f), 1, 1, 1, 0, 1, false);
        }
    }

    private void rock(double[] at, double h, float[] c, int lumps, Random r) {
        for (int k = 0; k < lumps; k++) {
            double[] a = {at[0] + r.nextGaussian() * h * 0.3, at[1] - 0.01, at[2] + r.nextGaussian() * h * 0.3};
            double[] b = {a[0] + r.nextGaussian() * h * 0.05, a[1] + h * (0.45 + 0.55 * r.nextDouble()), a[2] + r.nextGaussian() * h * 0.05};
            box(a, b, h * (0.9 + 0.4 * r.nextDouble()), h * (0.6 + 0.4 * r.nextDouble()), dim(c, 0.72), dim(c, 1.02), 0.5, 1, 1, r.nextDouble() * 3, 0, false);
        }
    }

    private void shell(double[] at, double h, float[] c, Random r) {
        double a = r.nextDouble() * Math.PI * 2, dx = Math.cos(a) * h * 0.3, dz = Math.sin(a) * h * 0.3;
        for (int i = 0; i < 4; i++)
            box(new double[]{at[0] + dx * i, at[1] + h * 0.16, at[2] + dz * i}, new double[]{at[0] + dx * (i + 1), at[1] + h * 0.12, at[2] + dz * (i + 1)}, h * (0.62 - 0.13 * i), h * (0.52 - 0.13 * i),
                    dim(c, i % 2 == 1 ? 1 : 0.72), dim(c, i % 2 == 1 ? 1 : 0.78), 1, 1, 1, 0.3, 0, false);
    }

    // ---- one tapered box --------------------------------------------------------------------------------------

    /**
     * A box from {@code a} to {@code b}: its width at each end, its colours and shade at each end, how thick it is to its
     * width, its turn about its own length, and how much its far end glows. {@code card}: one face only, seen from both sides.
     */
    private void box(double[] a, double[] b, double wa, double wb, float[] ca, float[] cb, double sa, double sb, double flat, double turn, float glow, boolean card) {
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2], l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (l < 1e-6) return;
        dx /= l;
        dy /= l;
        dz /= l;
        double rx = Math.cos(turn), ry = 0, rz = Math.sin(turn), dot = rx * dx + rz * dz;
        rx -= dx * dot;
        ry -= dy * dot;
        rz -= dz * dot;
        double rl = Math.sqrt(rx * rx + ry * ry + rz * rz);
        if (rl < 0.1) { // it runs along its own side: any other side will do
            rx = -dz;
            ry = 0;
            rz = dx;
            rl = Math.max(1e-6, Math.sqrt(rx * rx + rz * rz));
        }
        rx /= rl;
        ry /= rl;
        rz /= rl;
        double fx = ry * dz - rz * dy, fy = rz * dx - rx * dz, fz = rx * dy - ry * dx;
        double[] r = {rx, ry, rz}, f = {fx, fy, fz};
        double hx = Math.abs(a[0] * 7.3 + b[2] * 3.1), u = Math.floor((hx - Math.floor(hx)) * 32) / PIXELS, tall = Math.min(0.5, l), wide = Math.min(0.5, Math.max(wa, wb));
        if (card) {
            face(a, b, r, f, wa / 2, wb / 2, 0, ca, cb, sa, sb, glow, u, wide, tall);
            return;
        }
        face(a, b, r, f, wa / 2, wb / 2, flat, ca, cb, sa, sb, glow, u, wide, tall);
        face(a, b, r, f, wa / 2, wb / 2, -flat, ca, cb, sa, sb, glow, u, wide, tall);
        double[] r2 = {r[0] * flat, r[1] * flat, r[2] * flat}, f2 = {-f[0] * flat, -f[1] * flat, -f[2] * flat};
        // The narrow sides are the wide ones turned a quarter.
        side(a, b, f2, r, wa / 2, wb / 2, 1, ca, cb, sa, sb, glow, u, wide, tall);
        side(a, b, f2, r, wa / 2, wb / 2, -1, ca, cb, sa, sb, glow, u, wide, tall);
        double top = shade(dx, dy, dz) * sb, w = wb / 2;
        float[] c = dim(cb, 1.06);
        for (int k = 0; k < 4; k++) {
            double p = k == 0 || k == 3 ? -w : w, q = (k < 2 ? -w : w) * flat;
            corner(b[0] + r[0] * p + f[0] * q, b[1] + r[1] * p + f[1] * q, b[2] + r[2] * p + f[2] * q, c, top, grainU(u + (p > 0 ? wb : 0)), k < 2 ? 0 : Math.min(0.5, wb), glow);
        }
    }

    private void face(double[] a, double[] b, double[] r, double[] f, double wa, double wb, double out, float[] ca, float[] cb, double sa, double sb, float glow, double u, double wide, double tall) {
        side(a, b, r, f, wa, wb, out, ca, cb, sa, sb, glow, u, wide, tall);
    }

    private void side(double[] a, double[] b, double[] r, double[] f, double wa, double wb, double out, float[] ca, float[] cb, double sa, double sb, float glow, double u, double wide, double tall) {
        double way = Math.signum(out), s = out == 0 ? 0.9 : shade(f[0] * way, f[1] * way, f[2] * way);
        for (int k = 0; k < 4; k++) {
            boolean end = k > 1;
            double[] p = end ? b : a;
            double w = end ? wb : wa, x = (k == 0 || k == 3 ? -1 : 1) * w, o = out * w;
            // Only the far end of a glowing piece is bright: the light runs out down its length.
            corner(p[0] + r[0] * x + f[0] * o, p[1] + r[1] * x + f[1] * o, p[2] + r[2] * x + f[2] * o, end ? cb : ca, s * (end ? sb : sa), grainU(u + (x > 0 ? wide : 0)), end ? 0 : tall, end ? glow : glow * 0.5f);
        }
    }

    /** Along the grain, the last of the picture's tiles. */
    private static double grainU(double u) {
        return (TILES - 1 + Math.max(0.01, Math.min(0.99, u))) / TILES;
    }

    /** How light a face is by where it looks: from above, with a little from one side. */
    private static double shade(double x, double y, double z) {
        return 0.78 + 0.2 * y + 0.07 * z + 0.04 * x;
    }

    private static double[] along(double[] a, double[] d, double far) {
        return new double[]{a[0] + d[0] * far, a[1] + d[1] * far, a[2] + d[2] * far};
    }

    private static float[] rgb(int c) {
        return new float[]{(c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f};
    }

    private static float[] dim(float[] c, double k) {
        return new float[]{(float) (c[0] * k), (float) (c[1] * k), (float) (c[2] * k)};
    }

    private static float[] pale(float[] c, float more) {
        return new float[]{Math.min(1, c[0] + more), Math.min(1, c[1] + more), Math.min(1, c[2] + more)};
    }

    private static float[] mix(float[] a, float[] b, double k) {
        return new float[]{(float) (a[0] + (b[0] - a[0]) * k), (float) (a[1] + (b[1] - a[1]) * k), (float) (a[2] + (b[2] - a[2]) * k)};
    }
}
