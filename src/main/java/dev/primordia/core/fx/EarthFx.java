package dev.primordia.core.fx;

import java.util.Random;

/** Ground that flies up, rolls along, cracks and sinks, whatever it is made of: mud, sand, snow or water. Ages are in ticks. */
final class EarthFx {
    private EarthFx() {}

    static final int LAND_TICKS = 70, BURST_TICKS = 40, WAVE_ENDS = 7, FURROW_ENDS = 40;
    /** Blocks over the ground that the lowest pieces lie, and between one layer and the next. */
    static final double LOW = 0.02, LAYER = 0.006;

    static double ease(double u) {
        u = Math.max(0, Math.min(1, u));
        return 1 - (1 - u) * (1 - u);
    }

    /** The game's yaw in degrees as an angle here: 0 is +z and it grows towards +x. */
    static double turn(double yaw) { return -Math.toRadians(yaw); }

    /** Where a blow will reach: a pale ripple that stays. */
    static void edge(FxPen pen, double x, double y, double z, double r, double strong) {
        pen.band(FxSheet.RIPPLE, 0, x, z, r - 0.62, y + LOW + 2 * LAYER, r + 0.35, y + LOW + 2 * LAYER, times(r), 0, FxPen.tint(1, 0.95, 0.85, strong));
    }

    static void ripple(FxPen pen, double x, double y, double z, double r, double wide, double strong) {
        if (r - wide * 0.65 > 0.05) pen.band(FxSheet.RIPPLE, 0, x, z, r - wide * 0.65, y + LOW + LAYER, r + wide * 0.35, y + LOW + LAYER, times(r), r, FxPen.alpha(strong));
    }

    /** So often round a ring that its pixels stay about square. */
    static int times(double r) { return Math.max(1, (int) Math.round(2 * Math.PI * r / 4)); }

    /** The ground flies up from a body {@code r} blocks to its edge that lands or leaves, and {@code mud} blocks out. */
    public static void splash(FxPen pen, double x, double y, double z, double r, double mud, double age, int seed) {
        Random n = new Random(seed * 17L + 3);
        double big = Math.min(1, r / 2.4);
        double fade = Math.min(1, (LAND_TICKS - age) / 22);
        for (int i = 0; i < 9; i++) { // what it lands in is thrown flat all round
            double a = i * 0.7 + n.nextDouble() * 0.5, far = r * (0.25 + 0.75 * n.nextDouble()), size = (0.9 + 0.9 * n.nextDouble()) * big;
            pen.lying(FxSheet.SPLAT, i % 4, x + Math.sin(a * 1.6) * far, y + LOW + LAYER * (1 + i % 4), z + Math.cos(a * 1.6) * far, size, size, a * 3, FxPen.alpha(fade * Math.min(1, age / 2)));
        }
        for (int i = 0; i < 3; i++) {
            double u = (age - 1 - 5 * i) / 17;
            if (u > 0 && u < 1) ripple(pen, x, y + LAYER * i, z, r * 0.6 + (mud - r * 0.6) * ease(u), 1.1 - 0.4 * u, (1 - u) * 1.3);
        }
        for (int i = 0; i < (int) (12 * big); i++) {
            double a = i * 2 * Math.PI / 12 + n.nextDouble() * 0.4, u = (age - 1 - 2 * n.nextDouble()) / 20, far = r * 0.75 + (mud - r * 0.55) * ease(u) * (0.6 + 0.5 * n.nextDouble());
            double size = 1.3 + n.nextDouble();
            if (u > 0 && u < 1) pen.facing(FxSheet.MIST, u * 8, x + Math.sin(a) * far, y + 0.4 + 0.5 * u, z + Math.cos(a) * far, size, size, a, FxPen.tint(0.85, 0.75, 0.68, 0.7));
        }
        crown(pen, x, y, z, r * 0.72, 1.1 * big, 2.9 * big, age / 17, 0);
        crown(pen, x, y, z, r * 0.4, 0.7 * big, 1.9 * big, (age - 2) / 15, 1.3);
        int drops = (int) (46 * big);
        for (int i = 0; i < drops; i++) {
            double a = n.nextDouble() * 2 * Math.PI, out = (0.05 + 0.13 * n.nextDouble()) * (0.6 + 0.4 * mud / 5), up = 0.2 + 0.27 * n.nextDouble(), size = 0.2 + 0.26 * n.nextDouble();
            double lands = up / 0.028, t = Math.min(age, lands), far = r * 0.7 + out * t;
            double px = x + Math.sin(a) * far, pz = z + Math.cos(a) * far;
            if (age < lands) {
                double v = up - 0.056 * t, long_ = 1 + Math.min(0.8, Math.abs(v) * 2.2);
                pen.facing(FxSheet.BLOB, (i + age * 0.4) % 4, px, y + up * t - 0.028 * t * t + 0.05, pz, size, size * long_, 0, FxPen.alpha(1));
            } else {
                double since = age - lands, s = size * 2.3 * Math.min(1, 0.4 + since * 0.3);
                pen.lying(FxSheet.SPLAT, i % 4, px, y + LOW + LAYER * (2 + i % 5), pz, s, s, a * 5, FxPen.alpha(fade));
            }
        }
    }

    /** A sheet of mud thrown up in a ring and out, {@code u} of the way through. */
    private static void crown(FxPen pen, double x, double y, double z, double r, double out, double high, double u, double turn) {
        if (u < 0 || u >= 1) return;
        double low = r + out * 0.55 * ease(u);
        pen.band(FxSheet.CROWN, u * 9, x, z, low, y, low + out * (0.35 + 0.65 * u) * high / 2.2, y + high, Math.max(1, (int) Math.round(low * 0.95)), turn, FxPen.alpha(1));
    }

    // ---- warnings -------------------------------------------------------------------------------------------

    /** The edge of what a blow will reach: all round, or {@code angle} degrees of it with its two sides, and an inner edge if it spares what is close. */
    static void reach(FxPen pen, double x, double y, double z, double r, double yaw, double angle, double inner, double age) {
        double strong = (0.75 + 0.25 * Math.sin(age * 0.7)) * Math.min(1, age / 4);
        int c = FxPen.alpha(strong);
        if (angle <= 0 || angle >= 360) {
            edge(pen, x, y, z, r, strong);
            if (inner > 0.7) edge(pen, x, y, z, inner, strong * 0.8);
        } else {
            double wide = Math.toRadians(angle), from = turn(yaw) - wide / 2, h = y + LOW + 2 * LAYER;
            pen.arc(FxSheet.RIPPLE, 0, x, z, r - 0.62, h, r + 0.35, h, Math.max(1, (int) Math.round(r * wide / 4)), from, wide, c);
            if (inner > 0.7) pen.arc(FxSheet.RIPPLE, 0, x, z, inner - 0.62, h, inner + 0.35, h, Math.max(1, (int) Math.round(inner * wide / 4)), from, wide, c);
            for (int s = 0; s < 2; s++) {
                double a = from + s * wide;
                pen.strip(FxSheet.RIPPLE, x + Math.sin(a) * inner, z + Math.cos(a) * inner, x + Math.sin(a) * r, z + Math.cos(a) * r, h + LAYER, 0.7, 4, 0, c);
            }
        }
        // The ground there trembles.
        for (int i = 0; i < r * 5; i++) {
            double u = (age * 0.07 + i * 0.37) % 1, k = i * 2.39996, far = inner + (r - inner) * Math.sqrt((i * 0.618) % 1), wide = angle <= 0 ? 360 : angle, a = turn(yaw) + (((k / (2 * Math.PI)) % 1) - 0.5) * Math.toRadians(wide);
            pen.facing(FxSheet.BLOB, i % 4, x + Math.sin(a) * far, y + 0.05 + 0.35 * Math.sin(Math.PI * u), z + Math.cos(a) * far, 0.13, 0.13, 0, FxPen.alpha(strong));
        }
    }

    /** Something comes down here: its shadow, {@code u} of the way, and rings that draw in on it. */
    static void target(FxPen pen, double x, double y, double z, double r, double u, double age) {
        double size = 2.3 * r * (0.45 + 0.55 * u);
        pen.lying(FxSheet.GLOW, 0, x, y + LOW, z, size, size, 0, FxPen.tint(0.02, 0.02, 0.03, 0.55 + 0.45 * u));
        edge(pen, x, y, z, r, 0.7 + 0.3 * Math.sin(age * 0.8));
        double in = age % 7 / 7;
        ripple(pen, x, y + LAYER, z, r * (1.6 - 0.55 * in), 0.55, 0.9 * Math.sin(Math.PI * in));
    }

    // ---- what flies -----------------------------------------------------------------------------------------

    /** Bits and a puff, {@code size} blocks or so across. */
    static void burst(FxPen pen, double x, double y, double z, double size, double age, int seed) {
        Random n = new Random(seed * 29L + 11);
        double fade = Math.min(1, (BURST_TICKS - age) / 12);
        for (int i = 0; i < 3 + 4 * size; i++) {
            double a = n.nextDouble() * 6.28, late = 2 * n.nextDouble(), u = (age - late) / (13 + 5 * n.nextDouble()), far = size * 0.6 * ease(u) * (0.3 + 0.7 * n.nextDouble()), s = size * (0.55 + 0.4 * n.nextDouble());
            if (u > 0 && u < 1) pen.facing(FxSheet.MIST, u * 8, x + Math.sin(a) * far, y + s * 0.3 + 0.4 * u * size, z + Math.cos(a) * far, s, s, a, FxPen.alpha(0.85));
        }
        for (int i = 0; i < 6 + 12 * size; i++) {
            double a = n.nextDouble() * 6.28, out = (0.03 + 0.10 * n.nextDouble()) * Math.sqrt(size), up = 0.12 + 0.24 * n.nextDouble() * Math.sqrt(size), s = 0.14 + 0.16 * n.nextDouble();
            fling(pen, x + Math.sin(a) * size * 0.2, y, z + Math.cos(a) * size * 0.2, Math.sin(a) * out, up, Math.cos(a) * out, s, age, fade, i);
        }
    }

    /** One bit thrown from here, and the splat it leaves. */
    private static void fling(FxPen pen, double x, double y, double z, double vx, double up, double vz, double size, double age, double fade, int i) {
        double lands = up / 0.028, t = Math.min(age, lands), px = x + vx * t, pz = z + vz * t;
        if (age < lands) {
            double v = up - 0.056 * t;
            pen.facing(FxSheet.BLOB, (i + age * 0.4) % 4, px, y + up * t - 0.028 * t * t + 0.05, pz, size, size * (1 + Math.min(0.7, Math.abs(v) * 2)), 0, FxPen.alpha(1));
        } else {
            double s = size * 2.1 * Math.min(1, 0.4 + (age - lands) * 0.3);
            pen.lying(FxSheet.SPLAT, i % 4, px, y + LOW + LAYER * (2 + i % 5), pz, s, s, i * 2.4, FxPen.alpha(fade));
        }
    }

    /** Hangs over a round of {@code r} blocks for so long: thick while it hides something, then it comes apart. */
    static void cloud(FxPen pen, double x, double y, double z, double r, double lasts, double age, int seed) {
        Random n = new Random(seed * 7L + 1);
        double out = r * (0.35 + 0.65 * ease(age / 14)), left = lasts - age;
        for (int i = 0; i < 16 + r * r * 3.2; i++) {
            double a = i * 2.39996 + age * 0.012 * (i % 2 * 2 - 1), far = out * Math.sqrt(n.nextDouble()), h = 0.3 + 2.1 * n.nextDouble(), s = 1.9 + 1.5 * n.nextDouble(), own = n.nextDouble();
            double in = Math.min(1, (age - own * 5) / 6), ends = Math.min(1, (left - own * 12) / 18);
            if (in <= 0 || ends <= 0) continue;
            double roll = own * 6.28 + age * 0.015 * (i % 3 - 1), breath = 0.12 * Math.sin(age * 0.1 + own * 6);
            pen.facing(FxSheet.MIST, ends < 1 ? 3 + 4 * (1 - ends) : 1.2 + 1.8 * in, x + Math.sin(a) * far, y + h * (0.6 + 0.4 * in) + breath, z + Math.cos(a) * far, s * (0.6 + 0.4 * in), s * (0.6 + 0.4 * in), roll, FxPen.alpha(0.95));
        }
        if (age < BURST_TICKS) burst(pen, x, y, z, 2.2, age, seed);
    }

    // ---- what rolls -----------------------------------------------------------------------------------------

    /**
     * A wave that rolls out from {@code r0} to {@code r1} in so many ticks, all round or {@code angle} degrees wide, {@code high}
     * blocks at its lip, with bits that jump as it passes. A stone in its way stops it there.
     */
    static void wave(FxPen pen, double x, double y, double z, double r0, double r1, double ticks, double yaw, double angle, double high, double age, int seed) {
        double u = Math.min(1, age / ticks), r = r0 + (r1 - r0) * u, ends = Math.max(0, age - ticks) / WAVE_ENDS, h = high * (0.35 + 0.65 * ease(age / 4)) * (1 - 0.2 * u) * (1 - ends), fade = 1 - ends;
        double wide = angle <= 0 || angle >= 360 ? 2 * Math.PI : Math.toRadians(angle), from = turn(yaw) - wide / 2;
        int times = Math.max(1, (int) Math.round(r * wide / 4));
        for (int i = 1; i <= 3; i++) {
            double q = r - i * 0.8, g = y + LOW + LAYER * (1 + i % 2);
            if (q > r0) pen.arc(FxSheet.RIPPLE, 0, x, z, q - 0.55, g, q + 0.3, g, times, from + i, wide > 6.28 ? wide : wide, FxPen.alpha(fade * (0.9 - i * 0.2)));
        }
        pen.arc(FxSheet.WAVE, (age * 0.8 + 3) % 6, x, z, r - 0.75, y, r - 0.35, y + h * 0.6, times, from, wide, FxPen.tint(0.82, 0.82, 0.82, fade));
        pen.arc(FxSheet.WAVE, age * 0.8 % 6, x, z, r - 0.1, y, r + 0.3 * h, y + h, times, from, wide, FxPen.alpha(fade));
        Random n = new Random(seed * 13L + 5);
        for (int i = 0; i < r1 * wide * 1.6; i++) {
            double a = from + n.nextDouble() * wide, at = r0 + (r1 - r0) * n.nextDouble(), t = age - (at - r0) / (r1 - r0) * ticks, up = (0.13 + 0.15 * n.nextDouble()) * Math.sqrt(high + 0.3), own = n.nextDouble();
            if (t <= 0 || pen.open != null && pen.open[Math.floorMod((int) Math.round(a / (2 * Math.PI) * pen.open.length), pen.open.length)] < at) continue;
            double hop = up * t - 0.028 * t * t, px = x + Math.sin(a) * (at + 0.05 * t), pz = z + Math.cos(a) * (at + 0.05 * t);
            if (hop > 0) pen.facing(FxSheet.BLOB, (i + age * 0.4) % 4, px, y + hop + 0.1, pz, 0.16 + 0.14 * own, 0.2 + 0.18 * own, 0, FxPen.alpha(1));
            if (i % 5 == 0 && t < 14) pen.facing(FxSheet.MIST, t / 14 * 8, px, y + 0.35 + t * 0.03, pz, 0.8 + high * 0.6, 0.8 + high * 0.6, a, FxPen.alpha(0.7));
        }
    }

    /** The ground breaks open along a line: {@code yaw}, from {@code near} to {@code far} blocks off. */
    static void crack(FxPen pen, double x, double y, double z, double yaw, double near, double far, double wide, double shown, double fade) {
        double a = turn(yaw), sx = Math.sin(a), sz = Math.cos(a), end = near + (far - near) * Math.min(1, shown);
        pen.strip(FxSheet.CRACK, x + sx * near, z + sz * near, x + sx * end, z + sz * end, y + LOW + 3 * LAYER, wide, wide * 3, 0, FxPen.alpha(fade));
    }

    /** Something tears along under the ground at {@code speed} blocks a tick, and what it turns over is thrown to both sides. */
    static void furrow(FxPen pen, double x, double y, double z, double yaw, double near, double far, double speed, double age, int seed) {
        double gone = Math.min(far, near + age * speed), over = Math.max(0, age - (far - near) / speed), fade = Math.min(1, (FURROW_ENDS - over) / 15), a = turn(yaw), sx = Math.sin(a), sz = Math.cos(a);
        crack(pen, x, y, z, yaw, near, gone, 1.5, 1, fade);
        Random n = new Random(seed * 5L + 9);
        for (double s = near + 0.2; s < far; s += 0.28) {
            double t = age - (s - near) / speed, own = n.nextDouble(), side = n.nextInt(2) * 2 - 1, up = 0.16 + 0.2 * n.nextDouble(), out = 0.03 + 0.07 * n.nextDouble(), size = 0.2 + 0.24 * n.nextDouble(), off = 0.3 + 0.3 * own;
            if (t < 0) continue;
            fling(pen, x + sx * s + sz * off * side, y, z + sz * s - sx * off * side, sx * 0.05 + sz * out * side, up, sz * 0.05 - sx * out * side, size, t, fade, (int) (s * 31));
            if (t < 15 && own < 0.5) pen.facing(FxSheet.MIST, t / 15 * 8, x + sx * s + sz * off * side, y + 0.5 + 0.03 * t, z + sz * s - sx * off * side, 1.5, 1.5, own * 6, FxPen.alpha(0.85));
        }
        if (over > 8) return;
        // The bow of it: slabs that rise to both sides of its front.
        double high = (1.25 + 0.15 * Math.sin(age * 1.9)) * (1 - over / 8) * Math.min(1, 0.4 + age / 4), hx = x + sx * (gone - 0.9), hz = z + sz * (gone - 0.9);
        pen.arc(FxSheet.CROWN, 3 + age % 2, hx, hz, 0.55, y, 1.15, y + high, 1, a - 1.5, 3, FxPen.alpha(1));
        pen.arc(FxSheet.CROWN, 2 + (age + 1) % 2, hx - sx * 0.7, hz - sz * 0.7, 0.5, y, 1.25, y + high * 0.75, 1, a - 1.9, 3.8, FxPen.tint(0.85, 0.85, 0.85, 1));
    }

    /** Something swims just under the ground: it rises over its back, {@code r} blocks to the side. */
    static void mound(FxPen pen, double x, double y, double z, double r, double age) {
        double in = ease(age / 5), h = 0.05 + 0.7 * in, sway = 0.06 * Math.sin(age * 0.9);
        int times = Math.max(1, (int) Math.round(r * 1.6));
        pen.band(FxSheet.RIPPLE, 0, x, z, r * 0.7, y + LOW + LAYER, r * 1.35, y + LOW + LAYER, times, age * 0.05, FxPen.alpha(0.9 * in));
        pen.band(FxSheet.WAVE, age * 0.7 % 6, x, z, r, y, r * 0.55, y + h * (0.72 + sway), times, age * 0.04, FxPen.alpha(1));
        pen.band(FxSheet.WAVE, (age * 0.7 + 2) % 6, x, z, r * 0.6, y + h * 0.5, r * 0.08, y + h * (1.05 + sway), times, -age * 0.04, FxPen.alpha(1));
        for (int i = 0; i < 10; i++) {
            double u = (age * 0.08 + i * 0.1) % 1, a = i * 2.4 + Math.floor(age * 0.08 + i * 0.1);
            pen.facing(FxSheet.MIST, u * 8, x + Math.sin(a) * r * (0.7 + 0.5 * u), y + 0.3 + 0.5 * u, z + Math.cos(a) * r * (0.7 + 0.5 * u), 1.1, 1.1, a, FxPen.alpha(0.8 * in));
            double hop = 0.7 * Math.sin(Math.PI * u);
            pen.facing(FxSheet.BLOB, i % 4, x + Math.sin(a + 1) * r * (0.6 + 0.8 * u), y + h * 0.5 + hop, z + Math.cos(a + 1) * r * (0.6 + 0.8 * u), 0.2, 0.24, 0, FxPen.alpha(in));
        }
    }

    /** The ground runs round and down towards the middle, over {@code r} blocks. */
    static void vortex(FxPen pen, double x, double y, double z, double r, double age) {
        double in = Math.min(1, age / 8), size = 2 * r * (0.4 + 0.6 * ease(age / 10));
        pen.lying(FxSheet.SPIRAL, 0, x, y + LOW, z, size, size, age * 0.055, FxPen.alpha(0.9 * in));
        pen.lying(FxSheet.SPIRAL, 0, x, y + LOW + LAYER, z, size * 0.62, size * 0.62, age * 0.10 + 1, FxPen.alpha(0.75 * in));
        for (int i = 0; i < r * 9; i++) {
            double u = (age * 0.028 + i * 0.618) % 1, a = i * 2.39996 + age * 0.055 + 2.6 * u, far = r * (1 - u), s = 0.16 + 0.12 * (i % 3);
            double px = x + Math.sin(a) * far, pz = z + Math.cos(a) * far, on = in * Math.min(1, u * 8);
            if (i % 3 == 0) pen.facing(FxSheet.MIST, 1 + u * 5, px, y + 0.35, pz, 1.2, 0.9, 0, FxPen.alpha(0.6 * on));
            else pen.facing(FxSheet.BLOB, (i + age * 0.3) % 4, px, y + 0.08 + 0.12 * Math.abs(Math.sin(age * 0.5 + i)), pz, s, s, 0, FxPen.alpha(on));
        }
    }
}
