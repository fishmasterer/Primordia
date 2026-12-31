package dev.primordia.core.fx;

import static dev.primordia.core.fx.BlockFx.PIXEL;
import static dev.primordia.core.fx.BlockFx.ease;

import java.util.Random;

/** Fire, out of the ground and out of the air, in the colour of a hearth or of a soul. Ages are in ticks. */
final class FireFx {
    private FireFx() {}

    static final int HAND_TICKS = 26, RING_TICKS = 40, LINE_STAYS = 26, SPARK_TICKS = 18;

    /** One tongue of it, its foot on the ground: glowing blocks that rise, get smaller and go from its hottest colour to its darkest. {@code own} from 0 to 1 sets it apart from the rest. */
    static void flame(FxPen pen, double x, double y, double z, double high, double own, double age) {
        if (high < 0.08) return;
        int n = Math.max(3, Math.min(6, (int) Math.round(high * 3.5)));
        double foot = 0.16 + 0.17 * Math.min(1.6, high), run = (age * 0.16 + own * 5) % 1;
        for (int i = 0; i < n; i++) {
            double u = (i + run) / n, s = BlockFx.pixels(foot * (1 - 0.8 * u) * (i == 0 ? 0.6 + 0.4 * run : 1)), sway = 0.10 * high * u * Math.sin(age * 0.35 + own * 20 + u * 3);
            pen.cube(pen.dye.tone((int) (u * 3.6)), x + sway, y + s * 0.4 + high * u, z + 0.7 * sway, s, own * 6 + i * 0.8, 0.25 * i, i, true);
        }
    }

    /** What such a fire throws up out of the ground. */
    private static Dye bits(FxPen pen) { return pen.dye == Dye.SOUL ? Dye.ASH : Dye.MAGMA; }

    private static void bitsFly(FxPen pen, double x, double y, double z, double size, double age, int seed) {
        Dye was = pen.dye;
        pen.dye = bits(pen);
        BlockFx.burst(pen, x, y, z, size, age, seed);
        pen.dye = was;
    }

    /** They burn along a ring, or {@code angle} degrees of one, {@code high} blocks. */
    static void flames(FxPen pen, double x, double y, double z, double r, double yaw, double angle, double high, double age) {
        boolean all = angle <= 0 || angle >= 360;
        double wide = all ? 2 * Math.PI : Math.toRadians(angle), from = BlockFx.turn(yaw) - wide / 2, in = ease(age / 5);
        int n = (int) Math.max(5, r * wide * 1.9);
        for (int i = 0; i < n; i++) {
            double own = i * 0.618 % 1, a = from + wide * (i + (all ? 0 : 0.5)) / n;
            flame(pen, x + Math.sin(a) * r, y, z + Math.cos(a) * r, high * (0.6 + 0.6 * own) * in, own, age);
        }
    }

    /** They run round a body, up and round again, with ash between them. */
    static void swirl(FxPen pen, double x, double y, double z, double r, double high, double age) {
        double in = Math.min(1, age / 6);
        for (int k = 0; k < 3; k++) for (int i = 0; i < 14; i++) {
            double u = i / 14.0, a = k * 2 * Math.PI / 3 + age * 0.22 - u * 2.3, h = high * (0.12 + 0.7 * ((k * 0.33 + age * 0.012 + u * 0.18) % 1)), far = r * (1 + 0.08 * Math.sin(age * 0.3 + k)), s = BlockFx.pixels((0.42 - 0.32 * u) * in);
            pen.cube(pen.dye.tone((int) (u * 3.6)), x + Math.sin(a) * far, y + h + 0.05 * Math.sin(age * 0.8 + i * 2), z + Math.cos(a) * far, s, a, 0.5 + 0.2 * i, i, true);
        }
        for (int i = 0; i < 26; i++) {
            double own = i * 0.618 % 1, u = (age * 0.03 + own) % 1, a = i * 2.39996 + age * 0.17;
            pen.cube(Dye.ASH.block(i), x + Math.sin(a) * r * 0.95, y + high * (0.1 + 0.8 * u), z + Math.cos(a) * r * 0.95, 0.24 * Math.sin(Math.PI * u) * in, a, i + age * 0.1, i, false);
        }
    }

    /** A hand comes up out of the ground and shuts on whoever stands there. */
    static void hand(FxPen pen, double x, double y, double z, double r, double age, int seed) {
        double up = Math.min(ease(age / 3), (HAND_TICKS - age) / 8);
        for (int i = 0; i < 8; i++) flame(pen, x + Math.sin(i * 0.785) * r, y, z + Math.cos(i * 0.785) * r, 0.9 * up, i * 0.618 % 1, age);
        bitsFly(pen, x, y, z, r * 0.8, age, seed);
        fingers(pen, x, y, z, r, up, ease((age - 2.5) / 4), seed * 1.3, age);
    }

    /** The hand itself, {@code up} from 0 in the ground to 1, and {@code shut} from 0 to 1. {@code way}: where its palm looks, radians from +z towards +x. */
    static void fingers(FxPen pen, double x, double y, double z, double r, double up, double shut, double way, double age) {
        if (up <= 0) return;
        double h = r * 2.6, fx = Math.sin(way), fz = Math.cos(way), sx = Math.cos(way), sz = -Math.sin(way);
        double bx = x - fx * 0.30 * h, bz = z - fz * 0.30 * h, low = y - (1 - up) * h * 1.1, lean = 0.12 + 0.2 * shut;
        pen.box(pen.dye.tone(2), bx, low + 0.14 * h, bz, 0.24 * h, 0.34 * h, 0.15 * h, way, 0, 3, 1, true);
        pen.box(pen.dye.tone(1), bx + fx * 0.03 * h, low + 0.42 * h, bz + fz * 0.03 * h, 0.56 * h, 0.30 * h, 0.15 * h, way, lean, 5, 1, true);
        for (int k = 0; k < 5; k++) { // four fingers, and its thumb
            boolean thumb = k == 4;
            double off = (thumb ? 0.33 : (k - 1.5) * 0.155) * h, px = bx + sx * off + fx * 0.07 * h, py = low + (thumb ? 0.36 : 0.56 + 0.03 * (k == 1 || k == 2 ? 1 : 0)) * h, pz = bz + sz * off + fz * 0.07 * h, thick = 0.098 * h;
            for (int j = 0; j < (thumb ? 2 : 3); j++) {
                double tip = (thumb ? 0.5 : 0.1) + shut * (0.35 + 0.62 * j) + 0.05 * Math.sin(age * 0.7 + k), l = (0.19 - 0.03 * j) * h, on = Math.sin(tip) * l, high = Math.cos(tip) * l;
                pen.box(pen.dye.tone(j == 0 ? 1 : 0), px + fx * on / 2, py + high / 2, pz + fz * on / 2, thick * (1 - 0.12 * j), l * 1.06, thick, way, tip, k * 3 + j, 1, true);
                px += fx * on;
                py += high;
                pz += fz * on;
            }
        }
    }

    /** A burning rock, or of what does not shine a cold one, on its way down to here, which it reaches after so many ticks: where it will strike, and then the rock itself. */
    static void ember(FxPen pen, double x, double y, double z, double r, double ticks, double age, int seed) {
        double u = Math.min(1, age / ticks), left = ticks - age, lean = seed * 2.4, big = r / 1.3;
        BlockFx.target(pen, x, y, z, r, u, age);
        for (int i = 11; i >= 0; i--) { // its tail, and then itself
            double back = left + i * 0.5, h = back * 1.05, off = back * 0.16, px = x + Math.sin(lean) * off, pz = z + Math.cos(lean) * off, s = BlockFx.pixels((0.72 - 0.05 * i) * big);
            if (h > 15) continue;
            if (i > 0) pen.cube(pen.dye.tone(i / 3), px + 0.16 * Math.sin(i * 2.1 + age), y + h + 0.4, pz + 0.16 * Math.cos(i * 1.7 + age), s, i, i * 0.5 + age * 0.2, i, pen.dye.bright());
            else {
                boolean hot = pen.dye.bright();
                BlockFx.ball(pen, hot ? "block/magma" : pen.dye.tone(0), px, y + h + 0.35, pz, 0.95 * big, age * 0.2, age * 0.3, hot);
                pen.cube(hot ? "block/blackstone" : pen.dye.tone(1), px, y + h + 0.35, pz, 0.78 * big, age * 0.2 + 0.6, age * 0.3, 3, false);
            }
        }
    }

    /** A round of ground that burns for so long. */
    static void patch(FxPen pen, double x, double y, double z, double r, double ticks, double age, int seed) {
        Random n = new Random(seed * 11L + 2);
        double on = Math.min(ease(age / 5), Math.min(1, (ticks - age) / 20));
        if (on <= 0) return;
        BlockFx.plates(pen, bits(pen).tone(0), x, y, z, (r + 0.3) * on, 1, 0.8);
        for (int i = 0; i < 4 + 3 * r; i++) {
            double a = i * 2.39996 + seed, far = r * Math.sqrt(n.nextDouble()) * 0.9, own = n.nextDouble();
            flame(pen, x + Math.sin(a) * far, y, z + Math.cos(a) * far, (0.5 + 0.7 * own) * on, own, age);
        }
        double u = (age * 0.05 + seed * 0.3) % 1;
        BlockFx.light(pen, x + 0.4 * Math.sin(seed + u * 4), y + 0.4 + 1.6 * u, z + 0.4 * Math.cos(seed + u * 5), 2 * PIXEL * (1 - u) * on, 1, age);
    }

    /** A whole ring of ground goes up in fire, {@code wide} blocks either side of {@code r}. */
    static void ring(FxPen pen, double x, double y, double z, double r, double wide, double high, double age, int seed) {
        double up = Math.min(ease(age / 3), Math.min(1, (RING_TICKS - 10 - age) / 14));
        Random n = new Random(seed * 31L + 5);
        BlockFx.lifted(pen, x, y, z, r + wide, 1, (dx, dz, own) -> age > 9 || Math.abs(Math.hypot(dx, dz) - r) > wide ? 0 : (0.35 + 0.4 * own) * Math.sin(Math.PI * age / 9));
        int many = (int) (r * 2 * Math.PI * 1.15);
        for (int i = 0; i < many; i++) {
            double own = n.nextDouble(), a = i * 2 * Math.PI / many + 0.2 * own, far = r + wide * (2 * n.nextDouble() - 1) * 0.8, late = Math.min(1, Math.max(0, (age - own * 1.5) / 2));
            flame(pen, x + Math.sin(a) * far, y, z + Math.cos(a) * far, high * (0.55 + 0.65 * own) * up * late, own, age);
        }
        Dye was = pen.dye;
        pen.dye = bits(pen);
        for (int i = 0; i < r * 7; i++) {
            double a = n.nextDouble() * 6.283, v = 0.2 + 0.2 * n.nextDouble(), out = 0.06 * (2 * n.nextDouble() - 1), s = 0.14 + 0.24 * n.nextDouble() * n.nextDouble();
            BlockFx.thrown(pen, pen.dye.block(i), x + Math.sin(a) * r, y, z + Math.cos(a) * r, Math.sin(a) * out, v, Math.cos(a) * out, s, age, 6 + 8 * n.nextDouble(), i);
        }
        for (int i = 0; i < r * 4; i++) { // smoke
            double a = i * 2 * Math.PI / (r * 4) + 0.4;
            BlockFx.puff(pen, Dye.ASH.block(i), x + Math.sin(a) * r, y + high * 0.8, z + Math.cos(a) * r, 0.3 * Math.sin(a), 1.3, 0.3 * Math.cos(a), 0.2 + 0.25 * n.nextDouble(), age - 5 - 5 * n.nextDouble(), 22, i);
        }
        pen.dye = was;
    }

    /** Fire runs along a line at {@code speed} blocks a tick, highest at its front, out of the crack it leaves. */
    static void line(FxPen pen, double x, double y, double z, double yaw, double near, double far, double speed, double age, int seed) {
        double a = BlockFx.turn(yaw), sx = Math.sin(a), sz = Math.cos(a), gone = Math.min(far, near + age * speed), over = Math.max(0, age - (far - near) / speed), left = Math.min(1, (LINE_STAYS - over) / 12);
        Dye was = pen.dye, bits = bits(pen);
        pen.dye = bits;
        BlockFx.crack(pen, x, y, z, yaw, near, gone, 1.3 * left, 20);
        Random n = new Random(seed * 37L + 1);
        int i = 0;
        for (double s = near + 0.3; s < far; s += 0.3, i++) {
            double t = age - (s - near) / speed, side = n.nextInt(2) * 2 - 1, v = 0.18 + 0.16 * n.nextDouble(), out = 0.05 + 0.05 * n.nextDouble();
            BlockFx.thrown(pen, pen.dye.block(i), x + sx * s, y, z + sz * s, sz * side * out, v, -sx * side * out, 0.14 + 0.16 * n.nextDouble(), t, 4 + 6 * n.nextDouble(), i);
        }
        pen.dye = was;
        for (double s = near + 0.1; s < far; s += 0.42) {
            double t = age - (s - near) / speed, own = n.nextDouble(), off = (n.nextDouble() - 0.5) * 0.7;
            if (t < 0) continue;
            double high = t < 4 ? 2.3 * Math.sin(Math.min(1, t / 2.5) * Math.PI / 2) : 2.3 * Math.max(0.3, 1 - (t - 4) / 9);
            flame(pen, x + sx * s + sz * off, y, z + sz * s - sx * off, high * (0.7 + 0.5 * own) * left, own, age);
        }
    }

    /** What a hammer strikes off an anvil: a white flash, and hot bits that fly far and bounce. */
    static void sparks(FxPen pen, double x, double y, double z, double size, double age, int seed) {
        Random n = new Random(seed * 43L + 7);
        if (age < 4) BlockFx.ball(pen, pen.dye.tone(0), x, y + 0.3, z, size * 0.9 * (1 - age / 4), 0.4, 0.3, true);
        for (int i = 0; i < 14 + 22 * size; i++) {
            double a = n.nextDouble() * 6.283, out = (0.08 + 0.22 * n.nextDouble()) * size, up = 0.10 + 0.30 * n.nextDouble(), live = SPARK_TICKS * (0.5 + 0.5 * n.nextDouble()), s = (1 + n.nextInt(2)) * PIXEL;
            if (age > live) continue;
            double flat = age * out * (1 - age / 60), h = Math.abs(up * age - 0.03 * age * age) * (age > up / 0.03 ? 0.4 : 1);
            pen.box(pen.dye.tone((int) (age / live * 3)), x + Math.sin(a) * flat, y + 0.15 + h, z + Math.cos(a) * flat, s, s, s * (1.5 + 2 * n.nextDouble()), a, -Math.atan2(up - 0.06 * age, out), i, 1, true);
        }
    }
}
