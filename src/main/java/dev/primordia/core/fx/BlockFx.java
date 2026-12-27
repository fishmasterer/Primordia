package dev.primordia.core.fx;

import java.util.Random;

/**
 * Effects made the way the game makes things: whole blocks of the ground that jump out of their places, and pieces cut from
 * them that fly, fall and lie there. Nothing is see-through, so what goes gets smaller. Ages are in ticks.
 */
final class BlockFx {
    private BlockFx() {}

    static final int BURST_TICKS = 46, SPLASH_TICKS = 70, FURROW_ENDS = 46;
    static final double PIXEL = 1 / 16.0;
    private static final double FALLS = 0.028;

    static double ease(double u) {
        u = Math.max(0, Math.min(1, u));
        return 1 - (1 - u) * (1 - u);
    }

    /** The game's yaw in degrees as an angle here: 0 is +z and it grows towards +x. */
    static double turn(double yaw) { return -Math.toRadians(yaw); }

    /** To the pixel, as everything the game is made of. */
    static double pixels(double v) { return Math.round(v * 16) * PIXEL; }

    static double hash(int a, int b) {
        int n = a * 374761393 + b * 668265263;
        n = (n ^ n >>> 13) * 1274126177;
        return ((n ^ n >>> 16) & 0xFFFF) / 65536.0;
    }

    // ---- the ground itself ----------------------------------------------------------------------------------

    /** What a block of the ground does: how far it is out of its place, blocks, by how far off its middle is and which way. */
    interface Lifts { double at(double dx, double dz, double own); }

    /** Every block of the ground, or of what covers it, within {@code r} that is lifted, straight up out of its place. */
    static void lifted(FxPen pen, double x, double y, double z, double r, double tone, Lifts lifts) {
        int x0 = (int) Math.floor(x + pen.wx - r), x1 = (int) Math.floor(x + pen.wx + r), z0 = (int) Math.floor(z + pen.wz - r), z1 = (int) Math.floor(z + pen.wz + r);
        for (int cx = x0; cx <= x1; cx++) for (int cz = z0; cz <= z1; cz++) {
            double mx = cx + 0.5 - pen.wx, mz = cz + 0.5 - pen.wz, up = lifts.at(mx - x, mz - z, hash(cx, cz));
            if (up < PIXEL / 2) continue;
            FxPen.Ground g = pen.ground(cx, cz, y);
            if (g == null) continue;
            pen.box(pen.dye.covers() ? pen.dye.tone(0) : g.block(), mx, y + g.up() + up - 0.5, mz, 0.998, 1, 0.998, 0, 0, 0, tone, false);
        }
    }

    // ---- pieces ---------------------------------------------------------------------------------------------

    /** A piece thrown from here: it turns over as it flies, bounces once, lies flat, and gets smaller and is gone {@code lies} ticks after. */
    static void thrown(FxPen pen, String block, double x, double y, double z, double vx, double up, double vz, double size, double age, double lies, int i) {
        if (age < 0) return;
        double s = Math.max(2 * PIXEL, pixels(size)), lands = up / FALLS, again = up * 0.3 / FALLS, t = Math.min(age, lands + again);
        double on = t < lands ? t : lands + (t - lands) * 0.5, left = 1 - (age - lands - again - lies) / 7;
        if (left <= 0) return;
        double h = t < lands ? up * t - FALLS * t * t : up * 0.3 * (t - lands) - FALLS * (t - lands) * (t - lands);
        double turn = 0.24 + 0.05 * (i % 5), roll = t < lands + again ? t * turn : Math.rint((lands + again) * turn / (Math.PI / 2)) * Math.PI / 2;
        s *= Math.min(1, left);
        pen.cube(block, x + vx * on, y + Math.max(0, h) + s / 2, z + vz * on, s, i * 1.7, roll, i, false);
    }

    /** Dust as blocks: pieces that swell, drift up and shrink away. */
    static void puff(FxPen pen, String block, double x, double y, double z, double vx, double up, double vz, double size, double age, double lasts, int i) {
        double u = age / lasts;
        if (u <= 0 || u >= 1) return;
        double go = 1 - (1 - u) * (1 - u), s = size * Math.min(1, u * 5) * Math.min(1, (1 - u) * 1.7);
        pen.cube(block, x + vx * go, y + s / 2 + up * go, z + vz * go, s, i * 0.9 + age * 0.03 * (i % 2 * 2 - 1), 0.3 * (i % 3) + age * 0.025, i, false);
    }

    static void burst(FxPen pen, double x, double y, double z, double size, double age, int seed) {
        Random n = new Random(seed * 29L + 11);
        for (int i = 0; i < 4 + 5 * size; i++) {
            double a = i * 2.39996 + n.nextDouble(), far = size * (0.4 + 0.5 * n.nextDouble());
            puff(pen, pen.dye.tone(0), x, y, z, Math.sin(a) * far, 0.35 * size * n.nextDouble(), Math.cos(a) * far, size * (0.28 + 0.2 * n.nextDouble()), age - n.nextDouble() * 2, 12 + 6 * n.nextDouble(), i);
        }
        for (int i = 0; i < 8 + 12 * size; i++) {
            double a = n.nextDouble() * 6.28, out = (0.04 + 0.09 * n.nextDouble()) * Math.sqrt(size), up = (0.14 + 0.22 * n.nextDouble()) * Math.sqrt(size);
            thrown(pen, pen.dye.block(i + seed), x, y, z, Math.sin(a) * out, up, Math.cos(a) * out, (0.12 + 0.17 * n.nextDouble()) * Math.min(1.4, 0.6 + size * 0.5), age, 10 + 8 * n.nextDouble(), i);
        }
    }

    /** Something heavy lands or leaves: the blocks round it jump, those under it break up. */
    static void splash(FxPen pen, double x, double y, double z, double r, double far, double age, int seed) {
        lifted(pen, x, y, z, far, 1, (dx, dz, own) -> {
            double d = Math.hypot(dx, dz), t = age - Math.max(0, d - r * 0.5) * 1.6, high = 0.75 * (1.15 - d / (far + 0.3)) * (0.6 + 0.6 * own);
            return t <= 0 || d > far ? 0 : t < 9 ? high * Math.sin(Math.PI * Math.min(1, t / 9)) : 0;
        });
        Random n = new Random(seed * 17L + 3);
        double big = Math.min(1.2, r / 2);
        for (int i = 0; i < 26 + 26 * big; i++) {
            double a = i * 2.39996, out = 0.05 + 0.13 * n.nextDouble() * far / 4, up = 0.2 + 0.26 * n.nextDouble();
            thrown(pen, pen.dye.block(i + seed), x + Math.sin(a) * r * 0.7, y, z + Math.cos(a) * r * 0.7, Math.sin(a) * out, up, Math.cos(a) * out, 0.16 + 0.34 * n.nextDouble() * n.nextDouble() * 1.6, age, 16 + 14 * n.nextDouble(), i);
        }
        for (int i = 0; i < 20; i++) {
            double a = i * Math.PI / 10 + n.nextDouble() * 0.3, go = (far - r * 0.6) * (0.6 + 0.5 * n.nextDouble());
            puff(pen, pen.dye.tone(0), x + Math.sin(a) * r * 0.7, y, z + Math.cos(a) * r * 0.7, Math.sin(a) * go, 0.3, Math.cos(a) * go, 0.4 + 0.35 * n.nextDouble(), age - 1, 16 + 6 * n.nextDouble(), i);
        }
    }

    /** Hangs over a round of {@code r} blocks for so long: a great many grains of dust that roll over each other, so thick that they hide what is in it. */
    static void cloud(FxPen pen, double x, double y, double z, double r, double lasts, double age, int seed) {
        Random n = new Random(seed * 7L + 1);
        double out = r * (0.3 + 0.7 * ease(age / 10));
        for (int i = 0; i < 60 + r * r * 56; i++) {
            double own = n.nextDouble(), far = Math.sqrt((i * 0.618) % 1), heap = 0.75 + 0.25 * Math.sin(i % 7 * 2.1), a = i * 2.39996 + age * (0.012 + 0.012 * own), h = 0.1 + (2.9 - 1.3 * far) * heap * n.nextDouble(), size = 3 * PIXEL + 4 * PIXEL * n.nextDouble();
            double in = Math.min(1, (age - own * 4) / 5), ends = Math.min(1, (lasts - age - own * 18) / 10);
            if (in <= 0 || ends <= 0) continue;
            double s = pixels(size * in * ends), roll = 0.22 * Math.sin(age * 0.11 + i);
            pen.box(pen.dye.block(i), x + Math.sin(a) * far * out, y + h * (0.35 + 0.65 * in) + roll + s / 2, z + Math.cos(a) * far * out, s, s, s, own * 6 + age * 0.02, own * 3 + age * 0.03, i, 0.8 + 0.2 * Math.min(1, h / 1.6), false);
        }
        burst(pen, x, y, z, 1.8, age, seed);
    }

    // ---- what rolls and breaks open -------------------------------------------------------------------------

    /** A wave through the ground: each block of it jumps as the front goes by, and throws pieces up. A stone in its way stops it. */
    static void wave(FxPen pen, double x, double y, double z, double r0, double r1, double ticks, double yaw, double angle, double high, double age, int seed) {
        double wide = angle <= 0 || angle >= 360 ? 2 * Math.PI : Math.toRadians(angle), aim = turn(yaw);
        lifted(pen, x, y, z, r1 + 0.5, 1, (dx, dz, own) -> {
            double d = Math.hypot(dx, dz), a = Math.atan2(dx, dz), t = age - (d - r0) / (r1 - r0) * ticks;
            if (d < r0 - 0.4 || d > r1 + 0.3 || t <= 0 || t >= 7 || Math.abs(Math.IEEEremainder(a - aim, 2 * Math.PI)) > wide / 2 || shut(pen, a, d)) return 0;
            return high * (0.75 + 0.35 * own) * Math.sin(Math.PI * t / 7);
        });
        Random n = new Random(seed * 13L + 5);
        for (int i = 0; i < r1 * wide * 1.5; i++) {
            double a = aim + (n.nextDouble() - 0.5) * wide, at = r0 + (r1 - r0) * n.nextDouble(), up = (0.14 + 0.15 * n.nextDouble()) * Math.sqrt(high + 0.3), size = 0.12 + 0.2 * n.nextDouble(), own = n.nextDouble();
            if (!shut(pen, a, at)) thrown(pen, pen.dye.block(i), x + Math.sin(a) * at, y, z + Math.cos(a) * at, Math.sin(a) * 0.05, up, Math.cos(a) * 0.05, size, age - (at - r0) / (r1 - r0) * ticks, 5 + 9 * own, i);
        }
    }

    private static boolean shut(FxPen pen, double a, double d) { return pen.open != null && pen.open[Math.floorMod((int) Math.round(a / (2 * Math.PI) * pen.open.length), pen.open.length)] < d; }

    /** Two rows of slabs that stand up along a line, further the nearer they are to where it began, and shake. */
    static void crack(FxPen pen, double x, double y, double z, double yaw, double near, double far, double wide, double age) {
        double a = turn(yaw), sx = Math.sin(a), sz = Math.cos(a), shown = near + (far - near) * Math.min(1, age / 9);
        int i = 0;
        for (double s = near + 0.2; s < shown; s += 0.46, i++) {
            double own = hash(i, 5), up = pixels((0.10 + 0.13 * own) * Math.min(1, (shown - s) / 1.5) + 0.03 * Math.sin(age * 1.3 + i * 2)), off = wide * (0.14 + 0.08 * own);
            for (int side = -1; side <= 1; side += 2) slab(pen, x + sx * s + sz * off * side, y, z + sz * s - sx * off * side, a, side, up, 0.42, 0.40, i * 2 + side);
        }
        for (int k = 0; k < (far - near) * 1.5; k++) { // grit that jumps where it will go
            double u = (age * 0.06 + k * 0.37) % 1, s = near + (far - near) * ((k * 0.618) % 1), side = (hash(k, 9) - 0.5) * wide * 1.6;
            if (s < shown) pen.cube(pen.dye.block(k), x + sx * s + sz * side, y + 0.06 + 0.4 * Math.sin(Math.PI * u), z + sz * s - sx * side, 2 * PIXEL, k, age * 0.2, k, false);
        }
    }

    /** A piece of the ground tipped away from a line that runs along {@code a}: its inner edge is {@code up} blocks high. */
    private static void slab(FxPen pen, double x, double y, double z, double a, int side, double up, double wide, double length, int i) {
        if (up <= 0) return;
        double lean = Math.min(1.2, Math.asin(Math.min(0.93, up / wide)));
        pen.box(pen.dye.block(i / 2), x, y + up / 2 - 0.02, z, length, wide * 0.55, wide, a + side * Math.PI / 2, -lean, i, 1, false);
    }

    /**
     * Something tears along at {@code speed} blocks a tick. The ground breaks up before it, is thrown to both sides, and lies there in
     * two banks with a dark bed between them, until it sinks back.
     */
    static void furrow(FxPen pen, double x, double y, double z, double yaw, double near, double far, double speed, double age, int seed) {
        double a = turn(yaw), sx = Math.sin(a), sz = Math.cos(a), over = Math.max(0, age - (far - near) / speed), stays = Math.min(1, (FURROW_ENDS - over) / 14);
        Random n = new Random(seed * 5L + 9);
        int i = 0;
        for (double s = near + 0.25; s < far; s += 0.5, i++) {
            double t = age - (s - near) / speed, own = n.nextDouble(), big = 0.44 + 0.34 * n.nextDouble();
            if (t <= -2) continue;
            for (int side = -1; side <= 1; side += 2) {
                // Up high as it passes, then down to the bank it leaves.
                double go = Math.max(0, (t + 2) / 5), rise = go < 1 ? 0.95 * Math.sin(go * Math.PI * 0.62) : 0.95 * Math.sin(0.62 * Math.PI) - 0.55 * ease((go - 1) / 1.2), off = 0.42 + 0.3 * Math.min(1, go);
                double up = rise * (0.7 + 0.45 * ((own * 7 + side) % 1 + 1) % 1) * stays, tip = 0.5 + 0.5 * Math.min(1, go);
                pen.box(pen.dye.block(i * 2 + side), x + sx * s + sz * off * side, y + up - big * 0.42, z + sz * s - sx * off * side, big, big, big, a + side * Math.PI / 2 + (own - 0.5) * 0.7, -tip * (0.7 + 0.5 * own), i, 1, false);
            }
            if (t > 0) pen.box(pen.dye.tone(3), x + sx * s, y + PIXEL / 2 * stays, z + sz * s, 0.56, PIXEL * stays, 0.52, a, 0, i, 0.62, false);
        }
        for (double s = near + 0.1; s < far; s += 0.16, i++) {
            double t = age - (s - near) / speed, side = n.nextInt(2) * 2 - 1, up = 0.17 + 0.24 * n.nextDouble(), out = 0.04 + 0.09 * n.nextDouble(), size = 0.12 + 0.28 * n.nextDouble() * n.nextDouble(), lies = 8 + 14 * n.nextDouble();
            thrown(pen, pen.dye.block(i), x + sx * s + sz * 0.35 * side, y + 0.1, z + sz * s - sx * 0.35 * side, sx * 0.06 + sz * out * side, up, sz * 0.06 - sx * out * side, size, t, lies, i);
            if (i % 2 == 0) puff(pen, pen.dye.tone(0), x + sx * s, y + 0.1, z + sz * s, sz * 0.9 * side, 0.7, -sx * 0.9 * side, 0.34 + 0.3 * n.nextDouble(), t, 13, i);
        }
    }

    /** Where a blow will reach: the blocks along its edge work loose, and grit jumps inside it. */
    static void reach(FxPen pen, double x, double y, double z, double r, double yaw, double angle, double inner, double age) {
        double wide = angle <= 0 || angle >= 360 ? 2 * Math.PI : Math.toRadians(angle), aim = turn(yaw), in = Math.min(1, age / 5);
        lifted(pen, x, y, z, r, 0.74 + 0.12 * Math.sin(age * 0.7), (dx, dz, own) -> {
            double d = Math.hypot(dx, dz), off = Math.abs(Math.IEEEremainder(Math.atan2(dx, dz) - aim, 2 * Math.PI));
            boolean edge = d <= r && d > r - 1.05 || inner > 0.7 && d >= inner && d < inner + 1;
            return !edge || off > wide / 2 ? 0 : in * pixels(0.17 + 0.13 * own + 0.08 * Math.sin(age * 0.9 + own * 6.28));
        });
        for (int i = 0; i < r * 6; i++) {
            double u = (age * 0.07 + i * 0.37) % 1, far = inner + (r - inner) * Math.sqrt((i * 0.618) % 1), a = aim + ((i * 0.38197) % 1 - 0.5) * wide;
            pen.cube(pen.dye.block(i), x + Math.sin(a) * far, y + 0.05 + 0.4 * in * Math.sin(Math.PI * u), z + Math.cos(a) * far, 2 * PIXEL, i, age * 0.2 + i, i, false);
        }
    }

    // ---- what waits, swims and sinks ------------------------------------------------------------------------

    /** The ground in half blocks as far as {@code r}, darker or of another block, a pixel high: a shadow, a stain, or light that lies there. */
    static void plates(FxPen pen, String block, double x, double y, double z, double r, double tone, double full) {
        int x0 = (int) Math.floor((x + pen.wx - r) * 2), x1 = (int) Math.floor((x + pen.wx + r) * 2), z0 = (int) Math.floor((z + pen.wz - r) * 2), z1 = (int) Math.floor((z + pen.wz + r) * 2);
        for (int cx = x0; cx <= x1; cx++) for (int cz = z0; cz <= z1; cz++) {
            double mx = (cx + 0.5) / 2 - pen.wx, mz = (cz + 0.5) / 2 - pen.wz;
            if (Math.hypot(mx - x, mz - z) > r - 0.1 || hash(cx, cz) > full) continue;
            FxPen.Ground g = pen.ground(Math.floorDiv(cx, 2), Math.floorDiv(cz, 2), y);
            if (g != null) pen.box(block == null ? g.block() : block, mx, y + g.up() + PIXEL / 4, mz, 0.5, PIXEL, 0.5, 0, 0, cx * 3 + cz, tone, false);
        }
    }

    /** Something comes down here: its shadow grows, {@code u} of the way, and the edge of what it will strike works loose. */
    static void target(FxPen pen, double x, double y, double z, double r, double u, double age) {
        plates(pen, null, x, y, z, r * (0.4 + 0.6 * u), 0.5 - 0.2 * u, 1);
        reach(pen, x, y, z, r, 0, 0, 0, age);
    }

    /** Something swims just under the ground, {@code r} blocks to the side: the blocks over its back rise and settle as it goes by. */
    static void mound(FxPen pen, double x, double y, double z, double r, double age) {
        double in = ease(age / 5), far = r * 1.5 + 0.3;
        lifted(pen, x, y, z, far, 1, (dx, dz, own) -> in * (0.95 - 0.95 * Math.pow(Math.hypot(dx, dz) / far, 2)) * (0.8 + 0.3 * own) + 0.05 * Math.sin(age * 0.9 + own * 6));
        for (int i = 0; i < 22; i++) {
            double t = age + i * 0.8, u = t % 17.6, a = i * 2.4 + Math.floor(t / 17.6) * 1.7, own = hash(i, (int) (t / 17.6));
            if (age > u) thrown(pen, pen.dye.block(i), x + Math.sin(a) * r * 0.8, y + 0.4 * in, z + Math.cos(a) * r * 0.8, Math.sin(a) * 0.07, 0.10 + 0.14 * own, Math.cos(a) * 0.07, 0.14 + 0.2 * own, u, 1, i);
        }
    }

    /** The ground runs round and down towards the middle, over {@code r} blocks: arms of it, darker the further in they are. */
    static void vortex(FxPen pen, double x, double y, double z, double r, double age) {
        double in = Math.min(1, age / 8), size = r * (0.4 + 0.6 * ease(age / 10));
        plates(pen, null, x, y, z, size * 0.45, 0.32, 1);
        plates(pen, null, x, y, z, size, 0.62, 0.55);
        int each = (int) Math.ceil(size * 3.2);
        for (int k = 0; k < 5; k++) for (int i = 0; i < each; i++) {
            double u = (i + age * 0.10 % 1) / each, far = size * (1 - u), a = k * 2 * Math.PI / 5 + age * 0.045 + 3.2 * u * u + 0.9 * u, s = (0.52 - 0.3 * u) * in * Math.min(1, u * each);
            pen.box(pen.dye.block(k * 31 + i), x + Math.sin(a) * far, y + s * 0.18, z + Math.cos(a) * far, s, s * 0.6, s * 1.1, a + 1.2, 0.12 * Math.sin(age * 0.4 + i), i, 1 - 0.5 * u, false);
        }
        for (int i = 0; i < r * 7; i++) {
            double u = (age * 0.028 + i * 0.618) % 1, a = i * 2.39996 + age * 0.055 + 2.6 * u, far = r * (1 - u), s = (2 + i % 3) * PIXEL * in;
            pen.cube(pen.dye.block(i), x + Math.sin(a) * far, y + s / 2 + 0.25 * Math.abs(Math.sin(age * 0.35 + i)), z + Math.cos(a) * far, s, a, age * 0.2, i, false);
        }
    }

    // ---- shapes ---------------------------------------------------------------------------------------------

    /** A bar from one spot to another, cut into pieces no longer than a block. */
    static void rod(FxPen pen, String block, double ax, double ay, double az, double bx, double by, double bz, double wide, double high, int cut) {
        double dx = bx - ax, dy = by - ay, dz = bz - az, flat = Math.hypot(dx, dz), far = Math.sqrt(flat * flat + dy * dy);
        if (far < 0.02) return;
        int n = (int) Math.ceil(far);
        for (int i = 0; i < n; i++) {
            double u = (i + 0.5) / n;
            pen.box(block, ax + dx * u, ay + dy * u, az + dz * u, wide, high, far / n, Math.atan2(dx, dz), -Math.atan2(dy, flat), cut + i, 1, pen.dye.bright());
        }
    }

    /** As round as blocks get. */
    static void ball(FxPen pen, String block, double x, double y, double z, double size, double yaw, double pitch, boolean bright) {
        double s = size * 0.68;
        pen.box(block, x, y, z, size, s, s, yaw, pitch, 1, 1, bright);
        pen.box(block, x, y, z, s, size, s, yaw, pitch, 2, 1, bright);
        pen.box(block, x, y, z, s, s, size, yaw, pitch, 3, 1, bright);
        pen.box(block, x, y, z, size * 0.86, size * 0.86, s * 0.72, yaw, pitch, 4, 1, bright);
        pen.box(block, x, y, z, s * 0.72, size * 0.86, size * 0.86, yaw, pitch, 5, 1, bright);
    }

    /** A ring of short bars with gaps between them. */
    static void halo(FxPen pen, double x, double y, double z, double r, double thick, double turn) {
        int n = Math.max(6, (int) Math.round(r * 5));
        for (int i = 0; i < n; i++) {
            double a = turn + i * 2 * Math.PI / n;
            pen.box(pen.dye.tone(i % 3 == 0 ? 1 : 0), x + Math.sin(a) * r, y + thick / 2, z + Math.cos(a) * r, 2 * Math.PI * r / n * 0.62, thick, thick, a, 0, i, 1, pen.dye.bright());
        }
    }

    /** One small light. */
    static void light(FxPen pen, double x, double y, double z, double size, int i, double age) { pen.cube(pen.dye.tone(i % 3 == 0 ? 1 : 0), x, y, z, size, i + age * 0.1, i * 0.7 + age * 0.07, i, pen.dye.bright()); }

    /** A root, a vine or a spike of ice: thick where it leaves the ground and bent over at its end. {@code up} of it is out. */
    static void spike(FxPen pen, double x, double y, double z, double high, double wide, double way, double bend, double up, int i) {
        int n = Math.max(3, (int) Math.round(high / 0.34));
        double each = high / n, h = y - (1 - up) * high, px = x, pz = z;
        if (up <= 0) return;
        for (int k = 0; k < n; k++) {
            double u = (double) k / n, tip = bend * u, w = Math.max(2 * PIXEL, wide * (1 - 0.8 * u));
            double sx = Math.sin(way) * Math.sin(tip), sz = Math.cos(way) * Math.sin(tip), sy = Math.cos(tip);
            if (h + each > y) pen.box(pen.dye.block(i), px + sx * each / 2, h + sy * each / 2, pz + sz * each / 2, w, each * 1.12, w, way, tip, i + k, 1 - 0.18 * hash(i, 3), false);
            px += sx * each;
            pz += sz * each;
            h += sy * each;
        }
    }
}
