package dev.primordia.core.fx;

import static dev.primordia.core.fx.BlockFx.PIXEL;
import static dev.primordia.core.fx.BlockFx.ease;

import java.util.Random;

/** Light that looks for somebody, and light that lies about where it is; and the caps that grow by it. Ages are in ticks. */
final class GleamFx {
    private GleamFx() {}

    static final int FLASH_TICKS = 9, SUNBURST_TICKS = 24, SPORE_TICKS = 34;

    /** Light falls on a round of ground from {@code high} over it. */
    static void spot(FxPen pen, double x, double y, double z, double r, double high, double age) {
        double in = Math.min(1, age / 3), close = r * (1.9 - 0.9 * Math.min(1, age / 9));
        BlockFx.plates(pen, pen.dye.tone(0), x, y, z, r * in, 1, 0.45);
        BlockFx.halo(pen, x, y, z, r, 2 * PIXEL * in, age * 0.05);
        if (close > r + 0.02) BlockFx.halo(pen, x, y, z, close, PIXEL * in, -age * 0.08);
        if (high > 0.1) for (int i = 0; i < 8 * high; i++) { // it comes down in small lights
            double own = i * 0.618 % 1, u = (own + age * 0.05) % 1, a = i * 2.39996, far = r * 0.85 * Math.sqrt(i * 0.7548 % 1);
            pen.box(pen.dye.tone(i % 2), x + Math.sin(a) * far, y + high * (1 - u), z + Math.cos(a) * far, PIXEL, PIXEL * (3 + 5 * own) * in, PIXEL, 0, 0, i, 1, true);
        }
    }

    /** One moment of light on the ground, and no more. */
    static void flash(FxPen pen, double x, double y, double z, double r, double age) {
        double u = age / FLASH_TICKS;
        BlockFx.plates(pen, pen.dye.tone(0), x, y, z, 1.3 * r, 1, 1 - u);
        BlockFx.halo(pen, x, y, z, r * (0.7 + 0.5 * ease(u)), 3 * PIXEL * (1 - u), 0);
        for (int i = 0; i < 12 + 8 * r; i++) {
            double a = i * 2.39996, own = i * 0.618 % 1;
            BlockFx.light(pen, x + Math.sin(a) * r * ease(u) * (0.4 + 0.6 * own), y + 0.1 + (0.5 + own) * r * ease(u), z + Math.cos(a) * r * ease(u) * (0.4 + 0.6 * own), 0.3 * (1 - u), i, age);
        }
    }

    /** A small sun: rays all round it that turn slowly, and are longer the longer it has been there. */
    static void sun(FxPen pen, double x, double y, double z, double size, double age) {
        double in = Math.min(1, age / 30), beat = 0.94 + 0.06 * Math.sin(age * 1.1);
        BlockFx.ball(pen, pen.dye.tone(0), x, y, z, (0.35 + 0.35 * in) * size * beat, age * 0.05, age * 0.03, true);
        rays(pen, x, y, z, 12, (0.3 + 0.25 * in) * size, (0.55 + 0.75 * in) * size * beat, 0.16 * size, age * 0.03);
        BlockFx.plates(pen, pen.dye.tone(0), x, y - size, z, 2 * size * in, 1, 0.16);
    }

    /** That sun bursting: its rays shoot out as far as {@code r}, let go of it and are gone. */
    static void sunburst(FxPen pen, double x, double y, double z, double r, double age) {
        double u = age / SUNBURST_TICKS, out = 1 - Math.pow(1 - u, 3), left = Math.min(1, 1.5 * (1 - u));
        if (age < 7) BlockFx.ball(pen, pen.dye.tone(0), x, y, z, 0.32 * r * (1 - age / 7), age * 0.1, 0.3, true);
        rays(pen, x, y, z, 16, r * (0.08 + 0.75 * u * u), r * (0.3 + 0.7 * out), 0.055 * r * left, 0.2 + age * 0.012);
        for (int i = 0; i < 40; i++) { // and pieces of it fly all ways
            double own = i * 0.618 % 1, up = 2 * (i * 0.7548 % 1) - 1, a = i * 2.39996, flat = Math.sqrt(1 - up * up), far = r * out * (0.35 + 0.6 * own);
            BlockFx.light(pen, x + Math.sin(a) * flat * far, y + up * far, z + Math.cos(a) * flat * far, 0.30 * left * (0.5 + own), i, age);
        }
    }

    /** Rays round one point, every other one shorter, in the plane one looks at: each a bar of three thicknesses. */
    private static void rays(FxPen pen, double x, double y, double z, int n, double near, double far, double wide, double turn) {
        for (int k = 0; k < n; k++) {
            double a = turn + k * 2 * Math.PI / n, end = far * (k % 2 == 0 ? 1 : 0.62), c = Math.cos(a), d = Math.sin(a), vx = pen.rx * c + pen.ux * d, vy = pen.ry * c + pen.uy * d, vz = pen.rz * c + pen.uz * d;
            for (int i = 0; i < 3 && end > near; i++) {
                double p = near + (end - near) * i / 3, q = near + (end - near) * (i + 1) / 3, w = Math.max(PIXEL, wide * (1 - 0.32 * i));
                BlockFx.rod(pen, pen.dye.tone(i), x + vx * p, y + vy * p, z + vz * p, x + vx * q, y + vy * q, z + vz * q, w, w, k);
            }
        }
    }

    /** Its lantern shines along {@code yaw}: a few lights while it only looks that way, a solid bar of light once it burns. */
    static void beam(FxPen pen, double x, double y, double z, double yaw, double near, double far, double high, double strong, double age) {
        double a = BlockFx.turn(yaw), sx = Math.sin(a), sz = Math.cos(a), in = Math.min(1, age / 3), long_ = far - near, fall = 0.45 * high;
        if (long_ < 0.1) return;
        double fx = x + sx * near, fz = z + sz * near, h = y + high;
        for (int i = 0; i < long_ * (2 + 3 * strong); i++) { // small lights that run along it
            double own = i * 0.618 % 1, u = (own + age * (0.02 + 0.03 * strong)) % 1, w = i * 2.4 + age * 0.3, off = 0.08 + 0.38 * strong, s = PIXEL * (1.5 + i % 3) * in;
            BlockFx.light(pen, fx + sx * long_ * u + sz * off * Math.cos(w), h - fall * u + off * Math.sin(w), fz + sz * long_ * u - sx * off * Math.cos(w), s, i, age);
        }
        BlockFx.ball(pen, pen.dye.tone(0), fx, h, fz, (0.3 + 0.35 * strong) * in, a + age * 0.1, 0, true);
        if (strong <= 0.4) return;
        double thick = 0.34 * in * (0.92 + 0.08 * Math.sin(age * 2.1));
        BlockFx.rod(pen, pen.dye.tone(0), fx, h, fz, fx + sx * long_, h - fall, fz + sz * long_, thick, thick, (int) age);
        for (int k = 0; k < 4; k++) { // four thin ones round it, that twist
            double w = k * Math.PI / 2 + age * 0.18, off = 0.30;
            BlockFx.rod(pen, pen.dye.tone(1), fx, h, fz, fx + sx * long_ + sz * off * Math.cos(w), h - fall + off * Math.sin(w), fz + sz * long_ - sx * off * Math.cos(w), 1.5 * PIXEL, 1.5 * PIXEL, k);
        }
        BlockFx.halo(pen, x + sx * far, y, z + sz * far, 0.7, 2 * PIXEL, age * 0.1);
    }

    /** A light that hangs in the air and wants to be looked at, {@code size} blocks across; it swells and sinks, and draws small lights in. */
    static void lure(FxPen pen, double x, double y, double z, double size, double age) {
        double in = ease(age / 6), s = size * in * (1 + 0.12 * Math.sin(age * 0.35));
        BlockFx.ball(pen, pen.dye.tone(0), x, y, z, 0.55 * s, age * 0.06, age * 0.04, true);
        for (int k = 0; k < 8; k++) { // a cage of small bars that turns round it
            double a = k * Math.PI / 4 + age * 0.08, r = 0.52 * s;
            pen.box(pen.dye.tone(1), x + Math.sin(a) * r, y + 0.18 * s * (k % 2 * 2 - 1), z + Math.cos(a) * r, 0.2 * s, 2 * PIXEL, PIXEL, a, 0, k, 1, true);
        }
        for (int i = 0; i < 18; i++) {
            double own = i * 0.618 % 1, u = (age * 0.035 + own) % 1, a = i * 2.39996 + u * 2.5, far = size * 2.3 * (1 - u) + 0.1;
            BlockFx.light(pen, x + Math.sin(a) * far, y + Math.cos(i * 1.9) * far * 0.6, z + Math.cos(a) * far, 0.16 * Math.sin(Math.PI * u) * in, i, age);
        }
    }

    /** A mushroom of blocks, its foot here. */
    private static void mushroom(FxPen pen, double x, double y, double z, double s, double yaw, double pitch, boolean ripe) {
        String top = ripe ? pen.dye.tone(0) : "block/warped_wart_block";
        pen.box("block/mushroom_stem", x, y + 0.28 * s, z, 0.26 * s, 0.56 * s, 0.26 * s, yaw, pitch, 2, 1, false);
        pen.box(top, x, y + 0.60 * s, z, 0.92 * s, 0.24 * s, 0.92 * s, yaw, pitch, 3, 1, ripe);
        pen.box(top, x, y + 0.78 * s, z, 0.62 * s, 0.18 * s, 0.62 * s, yaw, pitch, 5, 1, ripe);
        for (int k = 0; k < 4; k++) pen.box(pen.dye.tone(1), x + 0.36 * s * Math.sin(yaw + k * 1.571 + 0.5), y + 0.72 * s, z + 0.36 * s * Math.cos(yaw + k * 1.571 + 0.5), 0.16 * s, 0.08 * s, 0.16 * s, yaw, pitch, k, 1, true);
    }

    /** A cap flies from here to (dx, dy, dz) from here and grows there. */
    static void capFlies(FxPen pen, double x, double y, double z, double dx, double dy, double dz, double ticks, double age) {
        for (int i = 6; i >= 0; i--) {
            double u = Math.max(0, Math.min(1, (age - i * 0.8) / ticks)), px = x + dx * u, py = y + dy * u + 6 * u * (1 - u), pz = z + dz * u;
            if (i > 0) BlockFx.light(pen, px, py, pz, 0.26 - 0.035 * i, i, age);
            else mushroom(pen, px, py - 0.25, pz, 0.6, age * 0.5, 0, false);
        }
        BlockFx.halo(pen, x + dx, y + dy, z + dz, 0.5, PIXEL * Math.min(1, 2 * age / ticks), age * 0.1);
    }

    /** One stands here, and whoever treads within {@code tread} of it sets it off once it is ripe. */
    static void cap(FxPen pen, double x, double y, double z, double tread, double ripe, double age) {
        boolean on = ripe > 0;
        double s = 0.85 * ease(age / 5) * (on ? 1 + 0.10 * Math.sin(age * 0.45) : 1);
        mushroom(pen, x, y, z, s, 0.4, 0, on);
        for (int i = 0; i < 2; i++) mushroom(pen, x + (i * 2 - 1) * 0.44, y, z + 0.3 - 0.5 * i, s * 0.45, i, 0, on);
        if (!on) return;
        BlockFx.halo(pen, x, y, z, tread * 1.5, PIXEL, age * 0.03);
        for (int i = 0; i < 5; i++) {
            double u = (age * 0.03 + i * 0.2) % 1;
            BlockFx.light(pen, x + 0.3 * Math.sin(i * 2 + u * 4), y + 0.6 + u, z + 0.3 * Math.cos(i * 2 + u * 3), 0.13 * (1 - u) + 0.03, i, age);
        }
    }

    /** It bursts, and its spores fill {@code r} blocks. */
    static void spores(FxPen pen, double x, double y, double z, double r, double age, int seed) {
        Random n = new Random(seed * 47L + 3);
        if (age < 5) BlockFx.ball(pen, pen.dye.tone(0), x, y + 0.5, z, 0.8 * r * (1 - age / 5), 0.4, 0.2, true);
        for (int i = 0; i < 34 * r; i++) {
            double a = n.nextDouble() * 6.283, far = r * (0.25 + 0.75 * n.nextDouble()), h = 0.1 + 1.3 * n.nextDouble();
            BlockFx.puff(pen, pen.dye.tone(1 + i % 2), x, y + h * Math.min(1, age / 8), z, Math.sin(a) * far, 0.4, Math.cos(a) * far, 0.16 + 0.24 * n.nextDouble(), age - 2 * n.nextDouble(), 18 + 12 * n.nextDouble(), i);
        }
        for (int i = 0; i < 26 * r; i++) {
            double a = n.nextDouble() * 6.283, far = r * 1.25 * ease(age / 12) * n.nextDouble(), live = SPORE_TICKS * (0.5 + 0.5 * n.nextDouble()), h = 0.3 + 1.3 * n.nextDouble() * ease(age / 10) - age * 0.012, s = 0.06 + 0.10 * n.nextDouble();
            if (age < live) BlockFx.light(pen, x + Math.sin(a + age * 0.02) * far, y + Math.max(0.1, h), z + Math.cos(a + age * 0.02) * far, s * Math.min(1, (live - age) / 6), i, age);
        }
    }

    /** A line along the ground where something will go: two edges and marks that run the way it runs. */
    static void lane(FxPen pen, double x, double y, double z, double yaw, double near, double far, double half, double age) {
        double a = BlockFx.turn(yaw), sx = Math.sin(a), sz = Math.cos(a), end = near + (far - near) * ease(age / 8), h = y + PIXEL / 2;
        for (int s = -1; s <= 1; s += 2) for (double on = near + age * 0.10 % 0.75; on < end - 0.4; on += 0.75)
            pen.box(pen.dye.tone(0), x + sx * (on + 0.2) + sz * half * s, h, z + sz * (on + 0.2) - sx * half * s, 2 * PIXEL, PIXEL, 0.5, a, 0, (int) on, 1, true);
        for (double s = near + age * 0.14 % 1.5; s < end - 0.6; s += 1.5) for (int k = -1; k <= 1; k += 2) { // an arrow
            double w = half * 0.62;
            BlockFx.rod(pen, pen.dye.tone(1), x + sx * s + sz * w * k, h, z + sz * s - sx * w * k, x + sx * (s + w * 0.7), h, z + sz * (s + w * 0.7), 2 * PIXEL, PIXEL * 1.5, (int) s);
        }
    }
}
