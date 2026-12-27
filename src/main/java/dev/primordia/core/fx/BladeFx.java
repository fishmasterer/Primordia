package dev.primordia.core.fx;

/** The way a blade, a claw or a horn went. Ages are in ticks. */
final class BladeFx {
    private BladeFx() {}

    static final int TICKS = 9;

    /**
     * A sweep round a body: {@code r} blocks out, from one angle to another in degrees either side of its aim, {@code high}
     * over the ground, on a slant of {@code tilt} degrees (90 is straight up and over). {@code wide} is the blade.
     */
    static void slash(FxPen pen, boolean claws, double x, double y, double z, double yaw, double r, double from, double to, double tilt, double high, double wide, double age) {
        double head = EarthFx.ease(Math.min(1, (age + 0.6) / 3.2)), tail = Math.max(0, Math.min(1, (age - 1.6) / (TICKS - 2.2))), aim = EarthFx.turn(yaw);
        if (tail >= head) return;
        FxSheet s = claws ? FxSheet.CLAWS : FxSheet.SLASH;
        double c = Math.cos(Math.toRadians(tilt)), q = Math.sin(Math.toRadians(tilt)), fx = Math.sin(aim), fz = Math.cos(aim), sx = Math.cos(aim), sz = -Math.sin(aim);
        int n = Math.max(6, (int) Math.ceil(Math.abs(to - from) / 9));
        double[] out = new double[3], in = new double[3], was = new double[3], wasIn = new double[3];
        for (int layer = 0; layer < 2; layer++) {
            double ro = r + (layer == 0 ? 0 : 0.10), ri = ro - wide * (layer == 0 ? 1 : 0.35), fade = (layer == 0 ? 1 : 0.8) * Math.min(1, (TICKS - age) / 4);
            for (int i = 0; i <= n; i++) {
                double u = tail + (head - tail) * i / n, a = Math.toRadians(from + (to - from) * u), side = Math.sin(a), on = Math.cos(a);
                put(out, x, y + high, z, fx, fz, sx, sz, side * ro, on * ro, c, q);
                put(in, x, y + high, z, fx, fz, sx, sz, side * ri, on * ri, c, q);
                if (i > 0) pen.piece(s, new float[]{(float) was[0], (float) was[1], (float) was[2], (float) out[0], (float) out[1], (float) out[2], (float) in[0], (float) in[1], (float) in[2],
                        (float) wasIn[0], (float) wasIn[1], (float) wasIn[2]}, (double) (i - 1) / n, 0, (double) i / n, 1, FxPen.alpha(fade), false);
                System.arraycopy(out, 0, was, 0, 3);
                System.arraycopy(in, 0, wasIn, 0, 3);
            }
        }
        double tip = Math.toRadians(from + (to - from) * head);
        put(out, x, y + high, z, fx, fz, sx, sz, Math.sin(tip) * r, Math.cos(tip) * r, c, q);
        if (age < 4.5) pen.facing(FxSheet.GLOW, 1, out[0], out[1], out[2], 1.1 * wide, 1.1 * wide, age * 0.3, FxPen.alpha(1 - age / 5));
    }

    /** Its circle lies flat, or leans: what is to its side then rises on one side and falls on the other. */
    private static void put(double[] p, double x, double y, double z, double fx, double fz, double sx, double sz, double side, double on, double c, double q) {
        p[0] = x + fx * on + sx * side * c;
        p[1] = y + side * q;
        p[2] = z + fz * on + sz * side * c;
    }

    /** It was there and is here: streaks along the way it came, to (dx, dy, dz) from here. */
    static void dash(FxPen pen, double x, double y, double z, double dx, double dy, double dz, double age) {
        double far = Math.hypot(dx, dz), fade = 1 - age / TICKS;
        if (far < 0.1) return;
        double sx = dz / far, sz = -dx / far;
        for (int i = 0; i < 5; i++) {
            double off = (i - 2) * 0.32, h = 0.5 + i * 0.7 % 1.9, wide = 0.42 * fade, a = Math.max(0, age / TICKS - 0.1 * (i % 3)), b = Math.min(1, 0.35 + age / 3 + 0.1 * i);
            double ax = x + dx * a + sx * off, az = z + dz * a + sz * off, bx = x + dx * b + sx * off, bz = z + dz * b + sz * off, ay = y + h + dy * a, by = y + h + dy * b;
            pen.piece(FxSheet.SLASH, new float[]{(float) ax, (float) (ay + wide), (float) az, (float) bx, (float) (by + wide), (float) bz, (float) bx, (float) (by - wide), (float) bz, (float) ax, (float) (ay - wide), (float) az},
                    0, 0, 1, 1, FxPen.alpha(fade), false);
        }
    }

    /** Eyes in the dark, that blink now and then. Red ones are wide open. */
    static void eyes(FxPen pen, double x, double y, double z, boolean red, double age) {
        double open = Math.min(1, age / 4), wide = red ? 1.5 : 1;
        pen.facing(FxSheet.EYES, !red && (age % 27 > 24.5 || age < 2) ? 1 : 0, x, y, z, 1.15 * wide, (0.45 * open + 0.05) * wide, 0, red ? FxPen.tint(1, 0.12, 0.08, 1) : FxPen.alpha(1));
    }

    /** Whoever stands here is watched: a ring that closes, and two eyes on them. */
    static void watched(FxPen pen, double x, double y, double z, double age) {
        double beat = age % 10 / 10, h = y + EarthFx.LOW + EarthFx.LAYER;
        for (int i = 0; i < 2; i++) {
            double r = i == 0 ? 0.95 : 1.9 - 0.95 * beat, on = i == 0 ? 1 : beat;
            for (int k = 0; k < 4; k++) pen.arc(FxSheet.SLASH, 0, x, z, r - 0.3, h, r, h, 1, k * Math.PI / 2 + age * 0.04 * (i * 2 - 1), 1.25, FxPen.alpha(on));
        }
    }
}
