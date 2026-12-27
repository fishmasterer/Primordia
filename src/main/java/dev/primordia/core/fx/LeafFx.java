package dev.primordia.core.fx;

import java.util.Random;

/** Leaves, straw and feathers in the air, and roots and vines out of the ground. Ages are in ticks. */
final class LeafFx {
    private LeafFx() {}

    static final int BURST_TICKS = 44, ROOT_TICKS = 24, CUT_TICKS = 9;

    /** One leaf, turning over as it goes. */
    private static void leaf(FxPen pen, double x, double y, double z, double size, double spin, double age, double fade) {
        pen.facing(FxSheet.LEAF, Math.floorMod((int) Math.floor(age * 0.45 + spin * 8), 8), x, y, z, size, size, spin * 6.28 + age * 0.09 * (spin > 0.5 ? 1 : -1), FxPen.alpha(fade));
    }

    /** They burst out of here and drift down, {@code size} blocks or so round. */
    static void burst(FxPen pen, double x, double y, double z, double size, double age, int seed) {
        Random n = new Random(seed * 41L + 3);
        for (int i = 0; i < 22 + 16 * size; i++) {
            double a = n.nextDouble() * 6.28, out = size * (0.35 + 0.9 * n.nextDouble()) * EarthFx.ease(age / 16), h = n.nextDouble() * size * 0.6, up = (0.5 + 1.3 * n.nextDouble()) * size * 0.55, own = n.nextDouble();
            double fall = y + h + up * EarthFx.ease(age / 9) - Math.max(0, age - 7) * (0.045 + 0.05 * own), sway = Math.sin(age * 0.22 + own * 9) * 0.28 * Math.min(1, age / 10);
            leaf(pen, x + Math.sin(a) * out + sway, Math.max(y + 0.06, fall), z + Math.cos(a) * out + sway * 0.6, 0.34 + 0.2 * own, own, fall > y + 0.06 ? age : own * 9, Math.min(1, (BURST_TICKS - age) / (8 + 8 * own)));
        }
    }

    /** They run round in a ring {@code r} blocks out, where a blow will reach. */
    static void ring(FxPen pen, double x, double y, double z, double r, double high, double age) {
        double in = Math.min(1, age / 6);
        int many = (int) (12 + r * 9);
        for (int i = 0; i < many; i++) {
            double own = i * 0.618 % 1, a = i * 2 * Math.PI / many + age * (0.07 + 0.02 * own), far = r + 0.35 * Math.sin(age * 0.2 + own * 20), h = 0.12 + high * own * (0.6 + 0.4 * Math.sin(age * 0.17 + own * 12));
            leaf(pen, x + Math.sin(a) * far, y + h, z + Math.cos(a) * far, 0.34 + 0.16 * own, own, age, in);
        }
    }

    /** They whirl down over all between the two circles. */
    static void storm(FxPen pen, double x, double y, double z, double in, double out, double age) {
        double on = Math.min(1, age / 5);
        for (int i = 0; i < 26 * out; i++) {
            double own = i * 0.618 % 1, two = i * 0.7548 % 1, t = age * (0.03 + 0.02 * own) + two, u = t % 1, a = i * 2.39996 + age * (0.10 + 0.05 * two) + Math.floor(t) * 1.3;
            double r = Math.sqrt(in * in + own * (out * out - in * in)), h = 3.6 * (1 - u);
            leaf(pen, x + Math.sin(a) * r, y + 0.1 + h, z + Math.cos(a) * r, 0.36 + 0.2 * two, own, age * 1.4, on * Math.min(1, u * 6));
        }
    }

    /** One moment when they cut: a flurry of small sharp strokes between the two circles. */
    static void cuts(FxPen pen, double x, double y, double z, double in, double out, double age, int seed) {
        Random n = new Random(seed * 23L + 7);
        for (int i = 0; i < out * 5; i++) {
            double a = i * 2.39996 + n.nextDouble(), r = Math.sqrt(in * in + n.nextDouble() * (out * out - in * in)), late = 2.5 * n.nextDouble(), t = age - late, h = 0.3 + 1.3 * n.nextDouble(), yaw = n.nextDouble() * 360, tilt = 50 * n.nextDouble() - 25;
            if (t >= 0 && t < BladeFx.TICKS) BladeFx.slash(pen, false, x + Math.sin(a) * r, y, z + Math.cos(a) * r, yaw, 0.75, -65, 65, tilt, h, 0.3, t * 1.4);
        }
    }

    /** Light rises off the ground over {@code r} blocks. */
    static void motes(FxPen pen, double x, double y, double z, double r, double high, double age) {
        for (int i = 0; i < 10 + r * 8; i++) {
            double own = i * 0.618 % 1, u = (age * (0.03 + 0.02 * own) + i * 0.37) % 1, a = i * 2.39996, far = r * Math.sqrt(own), s = 0.3 * Math.sin(Math.PI * u) * (0.6 + 0.6 * own);
            pen.facing(FxSheet.GLOW, i % 3 == 0 ? 1 : 0, x + Math.sin(a) * far + 0.1 * Math.sin(age * 0.2 + i), y + 0.1 + high * u, z + Math.cos(a) * far, s, s, 0, FxPen.alpha(Math.min(1, age / 5)));
        }
    }

    /** Light runs from here to (dx, dy, dz) from here, in two strands that wind round each other. */
    static void stream(FxPen pen, double x, double y, double z, double dx, double dy, double dz, double age) {
        double far = Math.sqrt(dx * dx + dy * dy + dz * dz), flat = Math.max(1e-3, Math.hypot(dx, dz)), sx = dz / flat, sz = -dx / flat, grown = Math.min(1, age / 12);
        int n = (int) Math.ceil(far * 5);
        for (int i = 0; i < n; i++) for (int k = 0; k < 2; k++) {
            double u = ((double) i / n + age * 0.018) % 1, w = u * far * 1.8 - age * 0.12 + k * Math.PI, wide = 0.22 * Math.sin(Math.PI * u), s = 0.13 + 0.13 * Math.max(0, Math.sin(u * 9 - age * 0.35));
            if (u > grown) continue;
            double mid = Math.sin(Math.PI * u) * 0.5;
            pen.facing(FxSheet.GLOW, 0, x + dx * u + sx * Math.cos(w) * wide, y + dy * u + mid + Math.sin(w) * wide, z + dz * u + sz * Math.cos(w) * wide, s * 1.7, s * 1.7, 0, FxPen.alpha(0.9));
        }
        pen.facing(FxSheet.GLOW, 0, x, y, z, 1.1 + 0.15 * Math.sin(age * 0.3), 1.1 + 0.15 * Math.sin(age * 0.3), 0, FxPen.alpha(0.55));
    }

    // ---- out of the ground ----------------------------------------------------------------------------------

    /** The ground cracks along a row across {@code yaw}, but for its gap ({@code gapWide} 0: not known yet). */
    static void rowCracks(FxPen pen, double x, double y, double z, double yaw, double half, double gap, double gapWide, double age) {
        Dye was = pen.dye;
        pen.dye = Dye.EARTH;
        double a = EarthFx.turn(yaw), sx = -Math.cos(a), sz = Math.sin(a), fade = Math.min(1, age / 4), shake = 0.03 * Math.sin(age * 2.3);
        for (int k = 0; k < 2; k++) {
            double from = k == 0 ? -half : gap + gapWide / 2, to = k == 0 ? gapWide > 0 ? gap - gapWide / 2 : half : half;
            if (k == 1 && gapWide <= 0 || to - from < 0.05) continue;
            pen.strip(FxSheet.CRACK, x + sx * from, z + sz * from + shake, x + sx * to, z + sz * to + shake, y + EarthFx.LOW + 3 * EarthFx.LAYER, 0.9, 2.7, k, FxPen.alpha(fade));
            for (double s = from + 0.2; s < to; s += 0.45) {
                double u = (age * 0.09 + s * 0.71 + 40) % 1;
                pen.facing(FxSheet.BLOB, 0, x + sx * s, y + 0.05 + 0.4 * Math.sin(Math.PI * u), z + sz * s, 0.14, 0.14, 0, FxPen.alpha(fade));
            }
        }
        pen.dye = was;
    }

    /** And there they come up. */
    static void rootRow(FxPen pen, double x, double y, double z, double yaw, double half, double gap, double gapWide, double age, int seed) {
        Random n = new Random(seed * 19L + 1);
        double a = EarthFx.turn(yaw), sx = -Math.cos(a), sz = Math.sin(a), fx = Math.sin(a), fz = Math.cos(a), up = up(age);
        for (double s = -half + 0.15; s <= half; s += 0.42) {
            double own = n.nextDouble(), off = (n.nextDouble() - 0.5) * 0.7, late = 1.5 * n.nextDouble(), h = 1.7 + 1.1 * own;
            int kind = n.nextInt(4);
            if (Math.abs(s - gap) < gapWide / 2) continue;
            pen.standing(FxSheet.ROOT, kind, x + sx * s + fx * off, y - 0.05, z + sz * s + fz * off, h * 0.5, h, up(age - late), FxPen.tint(1 - 0.25 * own, 1 - 0.25 * own, 1 - 0.25 * own, 1));
        }
        Dye was = pen.dye;
        pen.dye = pen.dye == Dye.ICE ? Dye.SNOW : Dye.EARTH;
        for (double s = -half + 0.5; s <= half; s += 1.1) if (Math.abs(s - gap) >= gapWide / 2) EarthFx.burst(pen, x + sx * s, y, z + sz * s, 0.8, age, seed + (int) (s * 10));
        pen.dye = was;
    }

    /** Up in two ticks, a moment there, and back. */
    private static double up(double t) { return t <= 0 ? 0 : t < 2.5 ? EarthFx.ease(t / 2.5) * 1.08 : Math.min(1, (ROOT_TICKS - 2 - t) / 7); }

    /** They have hold of someone {@code wide} blocks across, for so long. */
    static void snare(FxPen pen, double x, double y, double z, double lasts, double wide, double age, int seed) {
        Random n = new Random(seed * 3L + 17);
        double up = Math.min(EarthFx.ease(age / 4), Math.min(1, (lasts - age) / 5)), r = wide * 0.62 + 0.12;
        if (up <= 0) return;
        for (int i = 0; i < 9; i++) {
            double a = i * 2 * Math.PI / 9 + n.nextDouble() * 0.4, h = 1.0 + 0.7 * n.nextDouble(), lean = 0.03 * Math.sin(age * 0.6 + i);
            pen.standing(FxSheet.ROOT, i % 4, x + Math.sin(a) * r + lean, y - 0.04, z + Math.cos(a) * r, h * 0.55, h, up, FxPen.alpha(1));
        }
        for (int k = 0; k < 3; k++) for (int i = 0; i < 12; i++) { // and wind round their legs
            double a = i * Math.PI / 6 + k * 2.1, b = a + Math.PI / 6 + 0.04, h = y + (0.15 + 0.3 * k) * up + 0.10 * Math.sin(a), h2 = y + (0.15 + 0.3 * k) * up + 0.10 * Math.sin(b), q = r * (0.86 - 0.05 * k), t = 0.09;
            pen.piece(FxSheet.ROOT, new float[]{(float) (x + Math.sin(a) * q), (float) (h + t), (float) (z + Math.cos(a) * q), (float) (x + Math.sin(b) * q), (float) (h2 + t), (float) (z + Math.cos(b) * q),
                    (float) (x + Math.sin(b) * q), (float) (h2 - t), (float) (z + Math.cos(b) * q), (float) (x + Math.sin(a) * q), (float) (h - t), (float) (z + Math.cos(a) * q)}, 0.42 / 4, 0.8, 0.58 / 4, 0.9, FxPen.alpha(1), false);
        }
        if (age < EarthFx.BURST_TICKS) {
            Dye was = pen.dye;
            pen.dye = Dye.EARTH;
            EarthFx.burst(pen, x, y, z, 0.9, age, seed);
            pen.dye = was;
        }
    }

    // ---- the snow in the air --------------------------------------------------------------------------------

    /** Snow driven past whoever looks, all round them. It hangs in the world as they move: (x, y, z) is any spot that stays where it is. */
    static void blizzard(FxPen pen, double x, double y, double z, double age, double strong) {
        double box = 9;
        for (int i = 0; i < 520 * strong; i++) {
            double own = i * 0.618034 % 1, two = i * 0.754878 % 1, three = i * 0.569840 % 1, fast = 0.35 + 0.35 * own;
            double px = wrap(own * 97 + age * fast + x, box), pz = wrap(two * 89 + age * fast * 0.45 + 0.4 * Math.sin(age * 0.1 + own * 9) + z, box), py = wrap(three * 83 - age * (0.10 + 0.08 * two) + y, 5);
            double far = Math.sqrt(px * px + pz * pz), s = 0.13 + 0.17 * two, lit = i % 3 == 1 ? 0.72 : 1;
            if (far > 1.2) pen.facing(FxSheet.FLAKE, i % 4, px, py, pz, s * (i % 3 == 0 ? 3.2 : 1), s, i % 3 == 0 ? 0.3 : 0, FxPen.tint(lit, lit + (1 - lit) * 0.4, 1, Math.min(1, (box - far) / 2)));
        }
        pen.dye = Dye.SNOW;
        for (int i = 0; i < 40 * strong; i++) {
            double own = i * 0.618034 % 1, two = i * 0.754878 % 1, px = wrap(own * 97 + age * 0.3 + x, box), pz = wrap(two * 89 + age * 0.13 + z, box), far = Math.hypot(px, pz);
            if (far > 2.5) pen.facing(FxSheet.MIST, 2 + 2.5 * own, px, 2.4 * (i * 0.57 % 1) - 1.4, pz, 4.2, 2.4, 0, FxPen.tint(0.9, 0.95, 1, 0.8 * Math.min(1, (box - far) / 3)));
        }
    }

    /** Within so far either side of 0, coming round again; the same flake wherever one stands. */
    private static double wrap(double v, double half) { return v - Math.floor((v + half) / (2 * half)) * 2 * half; }
}
