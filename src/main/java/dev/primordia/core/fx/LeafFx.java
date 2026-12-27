package dev.primordia.core.fx;

import static dev.primordia.core.fx.BlockFx.PIXEL;
import static dev.primordia.core.fx.BlockFx.ease;

import java.util.Random;

/** Leaves, straw and feathers in the air, and roots and vines out of the ground. Ages are in ticks. */
final class LeafFx {
    private LeafFx() {}

    static final int BURST_TICKS = 44, ROOT_TICKS = 24;

    /** One leaf, a pixel thick, turning over as it goes; or lying there. */
    private static void leaf(FxPen pen, double x, double y, double z, double size, double spin, double age, boolean lies) {
        double way = spin > 0.5 ? 1 : -1;
        pen.box(pen.dye.block((int) (spin * 97)), x, y, z, size, PIXEL, size * 0.72, spin * 6.28 + age * 0.09 * way, lies ? 0 : spin * 9 + age * 0.17 * way, (int) (spin * 31), 1, false);
    }

    /** They burst out of here and drift down, {@code size} blocks or so round. */
    static void burst(FxPen pen, double x, double y, double z, double size, double age, int seed) {
        Random n = new Random(seed * 41L + 3);
        for (int i = 0; i < 26 + 22 * size; i++) {
            double a = n.nextDouble() * 6.28, out = size * (0.35 + 0.9 * n.nextDouble()) * ease(age / 16), h = n.nextDouble() * size * 0.6, up = (0.5 + 1.3 * n.nextDouble()) * size * 0.55, own = n.nextDouble();
            double fall = y + h + up * ease(age / 9) - Math.max(0, age - 7) * (0.045 + 0.05 * own), sway = Math.sin(age * 0.22 + own * 9) * 0.28 * Math.min(1, age / 10);
            boolean down = fall < y + PIXEL;
            leaf(pen, x + Math.sin(a) * out + sway, Math.max(y + PIXEL * (0.5 + 0.3 * own), fall), z + Math.cos(a) * out + sway * 0.6, (0.26 + 0.2 * own) * Math.min(1, (BURST_TICKS - age) / (8 + 8 * own)), own, down ? 0 : age, down);
        }
    }

    /** They run round in a ring {@code r} blocks out, where a blow will reach. */
    static void ring(FxPen pen, double x, double y, double z, double r, double high, double age) {
        double in = Math.min(1, age / 6);
        int many = (int) (14 + r * 11);
        for (int i = 0; i < many; i++) {
            double own = i * 0.618 % 1, a = i * 2 * Math.PI / many + age * (0.07 + 0.02 * own), far = r + 0.35 * Math.sin(age * 0.2 + own * 20), h = 0.12 + high * own * (0.6 + 0.4 * Math.sin(age * 0.17 + own * 12));
            leaf(pen, x + Math.sin(a) * far, y + h, z + Math.cos(a) * far, (0.28 + 0.16 * own) * in, own, age, false);
        }
    }

    /** They whirl down over all between the two circles. */
    static void storm(FxPen pen, double x, double y, double z, double in, double out, double age) {
        double on = Math.min(1, age / 5);
        for (int i = 0; i < 32 * out; i++) {
            double own = i * 0.618 % 1, two = i * 0.7548 % 1, t = age * (0.03 + 0.02 * own) + two, u = t % 1, a = i * 2.39996 + age * (0.10 + 0.05 * two) + Math.floor(t) * 1.3, r = Math.sqrt(in * in + own * (out * out - in * in));
            leaf(pen, x + Math.sin(a) * r, y + 0.1 + 3.6 * (1 - u), z + Math.cos(a) * r, (0.28 + 0.2 * two) * on * Math.min(1, u * 6), own, age * 1.4, false);
        }
    }

    /** One moment when they cut: a flurry of small sharp strokes between the two circles. */
    static void cuts(FxPen pen, double x, double y, double z, double in, double out, double age, int seed) {
        Random n = new Random(seed * 23L + 7);
        for (int i = 0; i < out * 4; i++) {
            double a = i * 2.39996 + n.nextDouble(), r = Math.sqrt(in * in + n.nextDouble() * (out * out - in * in)), late = 2.5 * n.nextDouble(), t = age - late, h = 0.3 + 1.3 * n.nextDouble(), yaw = n.nextDouble() * 360, tilt = 50 * n.nextDouble() - 25;
            if (t >= 0 && t * 1.4 < BladeFx.TICKS) BladeFx.slash(pen, false, x + Math.sin(a) * r, y, z + Math.cos(a) * r, yaw, 0.75, -65, 65, tilt, h, 0.3, t * 1.4);
        }
    }

    /** Light rises off the ground over {@code r} blocks. */
    static void motes(FxPen pen, double x, double y, double z, double r, double high, double age) {
        for (int i = 0; i < 12 + r * 10; i++) {
            double own = i * 0.618 % 1, u = (age * (0.03 + 0.02 * own) + i * 0.37) % 1, a = i * 2.39996, far = r * Math.sqrt(own), s = 0.2 * Math.sin(Math.PI * u) * (0.6 + 0.6 * own) * Math.min(1, age / 5);
            BlockFx.light(pen, x + Math.sin(a) * far + 0.1 * Math.sin(age * 0.2 + i), y + 0.1 + high * u, z + Math.cos(a) * far, s, i, age);
        }
    }

    /** Light runs from here to (dx, dy, dz) from here, in two strands that wind round each other. */
    static void stream(FxPen pen, double x, double y, double z, double dx, double dy, double dz, double age) {
        double far = Math.sqrt(dx * dx + dy * dy + dz * dz), flat = Math.max(1e-3, Math.hypot(dx, dz)), sx = dz / flat, sz = -dx / flat, grown = Math.min(1, age / 12);
        int n = (int) Math.ceil(far * 5);
        for (int i = 0; i < n; i++) for (int k = 0; k < 2; k++) {
            double u = ((double) i / n + age * 0.018) % 1, w = u * far * 1.8 - age * 0.12 + k * Math.PI, wide = 0.24 * Math.sin(Math.PI * u), s = 0.11 + 0.13 * Math.max(0, Math.sin(u * 9 - age * 0.35)), mid = Math.sin(Math.PI * u) * 0.5;
            if (u <= grown) BlockFx.light(pen, x + dx * u + sx * Math.cos(w) * wide, y + dy * u + mid + Math.sin(w) * wide, z + dz * u + sz * Math.cos(w) * wide, s, i * 2 + k, age);
        }
    }

    // ---- out of the ground ----------------------------------------------------------------------------------

    /** The ground cracks along a row across {@code yaw}, but for its gap ({@code gapWide} 0: not known yet). */
    static void rowCracks(FxPen pen, double x, double y, double z, double yaw, double half, double gap, double gapWide, double age) {
        Dye was = pen.dye;
        pen.dye = Dye.EARTH;
        if (gapWide <= 0) BlockFx.crack(pen, x, y, z, yaw + 90, -half, half, 0.9, age);
        else {
            if (gap - gapWide / 2 > 0.05 - half) BlockFx.crack(pen, x, y, z, yaw + 90, -half, gap - gapWide / 2, 1.1, 20 + age);
            if (gap + gapWide / 2 < half - 0.05) BlockFx.crack(pen, x, y, z, yaw + 90, gap + gapWide / 2, half, 1.1, 20 + age);
        }
        pen.dye = was;
    }

    /** And there they come up. */
    static void rootRow(FxPen pen, double x, double y, double z, double yaw, double half, double gap, double gapWide, double age, int seed) {
        Random n = new Random(seed * 19L + 1);
        double a = BlockFx.turn(yaw), sx = -Math.cos(a), sz = Math.sin(a), fx = Math.sin(a), fz = Math.cos(a);
        int i = 0;
        for (double s = -half + 0.15; s <= half; s += 0.46, i++) {
            double own = n.nextDouble(), off = (n.nextDouble() - 0.5) * 0.7, late = 1.5 * n.nextDouble(), h = 1.6 + 1.1 * own, way = n.nextDouble() * 6.28;
            if (Math.abs(s - gap) >= gapWide / 2) BlockFx.spike(pen, x + sx * s + fx * off, y, z + sz * s + fz * off, h, 0.42, way, pen.dye == Dye.ICE ? 0.25 : 1.1, up(age - late), i + seed);
        }
        Dye was = pen.dye;
        pen.dye = pen.dye == Dye.ICE ? Dye.SNOW : Dye.EARTH;
        for (double s = -half + 0.5; s <= half; s += 1.1) if (Math.abs(s - gap) >= gapWide / 2) BlockFx.burst(pen, x + sx * s, y, z + sz * s, 0.6, age, seed + (int) (s * 10));
        pen.dye = was;
    }

    /** Up in two ticks, a moment there, and back. */
    private static double up(double t) { return t <= 0 ? 0 : t < 2.5 ? ease(t / 2.5) : Math.min(1, (ROOT_TICKS - 2 - t) / 7); }

    /** They have hold of someone {@code wide} blocks across, for so long. */
    static void snare(FxPen pen, double x, double y, double z, double lasts, double wide, double age, int seed) {
        Random n = new Random(seed * 3L + 17);
        double up = Math.min(ease(age / 4), Math.min(1, (lasts - age) / 5)), r = wide * 0.62 + 0.16;
        if (up > 0) for (int i = 0; i < 7; i++) {
            double a = i * 2 * Math.PI / 7 + n.nextDouble() * 0.4, h = 0.9 + 0.6 * n.nextDouble();
            BlockFx.spike(pen, x + Math.sin(a) * r, y, z + Math.cos(a) * r, h, 0.24, a + Math.PI, 0.9 + 0.08 * Math.sin(age * 0.6 + i), up, i);
        }
        if (up > 0) for (int k = 0; k < 3; k++) for (int i = 0; i < 10; i++) { // and wind round their legs
            double a = i * Math.PI / 5 + k * 2.1, q = r * (0.9 - 0.05 * k);
            pen.box(pen.dye.block(k), x + Math.sin(a) * q, y + (0.15 + 0.3 * k) * up + 0.10 * Math.sin(a), z + Math.cos(a) * q, q * 0.68, 2 * PIXEL, 2 * PIXEL, a, 0, i, 1, false);
        }
        Dye was = pen.dye;
        pen.dye = Dye.EARTH;
        BlockFx.burst(pen, x, y, z, 0.8, age, seed);
        pen.dye = was;
    }

    // ---- the snow in the air --------------------------------------------------------------------------------

    /** Snow driven past whoever looks, all round them. It hangs in the world as they move: (x, y, z) is any spot that stays where it is. */
    static void blizzard(FxPen pen, double x, double y, double z, double age, double strong) {
        double box = 9;
        for (int i = 0; i < 560 * strong; i++) {
            double own = i * 0.618034 % 1, two = i * 0.754878 % 1, three = i * 0.569840 % 1, fast = 0.35 + 0.35 * own;
            double px = wrap(own * 97 + age * fast + x, box), pz = wrap(two * 89 + age * fast * 0.45 + 0.4 * Math.sin(age * 0.1 + own * 9) + z, box), py = wrap(three * 83 - age * (0.10 + 0.08 * two) + y, 5);
            double far = Math.sqrt(px * px + pz * pz), s = (1 + 2.2 * two * two) * PIXEL * Math.min(1, (box - far) / 2);
            if (far > 1.2 && s > 0) pen.box(Dye.SNOW.block(i), px, py, pz, s, s, i % 3 == 0 ? s * 4 : s, 1.15, 0.2, i, i % 3 == 1 ? 0.85 : 1, false);
        }
    }

    /** Within so far either side of 0, coming round again; the same flake wherever one stands. */
    private static double wrap(double v, double half) { return v - Math.floor((v + half) / (2 * half)) * 2 * half; }
}
