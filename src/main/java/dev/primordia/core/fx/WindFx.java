package dev.primordia.core.fx;

import static dev.primordia.core.fx.BlockFx.PIXEL;
import static dev.primordia.core.fx.BlockFx.ease;

import java.util.Random;

/** Wind and what it carries: gusts, feathers, driven snow, and the herd that is only snow. Ages are in ticks. */
final class WindFx {
    private WindFx() {}

    static final int GUST_TICKS = 16, HERD_ENDS = 40;

    /** One beat of its wings goes out over {@code angle} degrees as far as {@code reach}. */
    static void gust(FxPen pen, double x, double y, double z, double yaw, double near, double reach, double angle, double age, int seed) {
        Random n = new Random(seed * 53L + 9);
        double wide = Math.toRadians(angle), mid = BlockFx.turn(yaw), left = Math.min(1, (GUST_TICKS - age) / 6);
        for (int i = 0; i < 30; i++) { // strokes of it, each at its own height
            double own = n.nextDouble(), a = mid + wide * (n.nextDouble() - 0.5) * 0.85, late = 3 * n.nextDouble(), t = ease((age - late) / 12), r = near + (reach - near) * t * (0.75 + 0.25 * own), h = y + 0.25 + 2.2 * n.nextDouble(), w = 0.4 + 0.4 * n.nextDouble();
            if (age <= late) continue;
            for (int k = -3; k <= 3; k++) {
                double b = a + w * k / 7, thick = (3 - 0.6 * Math.abs(k)) * PIXEL * left;
                pen.box(pen.dye.tone(k == 0 ? 0 : i % 2), x + Math.sin(b) * (r - 0.04 * k * k), h, z + Math.cos(b) * (r - 0.04 * k * k), w / 7 * r, thick, thick * 0.7, b, 0, i + k, 1, true);
            }
        }
        for (int i = 0; i < 40; i++) {
            double a = mid + wide * (n.nextDouble() - 0.5), own = n.nextDouble(), go = (reach - near) * (0.4 + 0.6 * own);
            BlockFx.puff(pen, Dye.DUST.block(i), x + Math.sin(a) * near, y + 0.1 + 0.4 * own, z + Math.cos(a) * near, Math.sin(a) * go, 0.4, Math.cos(a) * go, 0.14 + 0.22 * n.nextDouble(), age, GUST_TICKS, i);
        }
        for (int i = 0; i < 11; i++) {
            double a = mid + wide * (n.nextDouble() - 0.5) * 0.9, own = n.nextDouble(), r = near + (reach - near) * ease(age / 15) * (0.4 + 0.6 * own);
            pen.box(Dye.FEATHER.block(i), x + Math.sin(a) * r, y + 0.4 + 1.4 * own + 0.2 * Math.sin(age * 0.5 + i), z + Math.cos(a) * r, 0.14 * left, PIXEL, 0.42 * left, i + age * 0.2, i + age * 0.25, i, 1, false);
        }
    }

    /** The air it draws in before that. */
    static void draws(FxPen pen, double x, double y, double z, double yaw, double reach, double angle, double age) {
        double wide = Math.toRadians(angle), mid = BlockFx.turn(yaw), in = Math.min(1, age / 5);
        for (int i = 0; i < 26; i++) {
            double own = i * 0.618 % 1, two = i * 0.7548 % 1, u = (age * 0.05 + own) % 1, a = mid + wide * (two - 0.5), r = reach * (1 - 0.85 * u), long_ = 0.4 + 0.8 * Math.sin(Math.PI * u), h = y + 0.3 + 2 * (i * 0.57 % 1), t = PIXEL * (1 + 2 * two) * in * Math.sin(Math.PI * u);
            pen.box(pen.dye.tone(i % 2), x + Math.sin(a) * (r + long_ / 2), h, z + Math.cos(a) * (r + long_ / 2), t, t, long_, a, 0, i, 1, true);
        }
    }

    /** A feather goes to (dx, dy, dz) from here in {@code flies} ticks, sticks for so long, trembles, and comes back the way it went. */
    static void plume(FxPen pen, double x, double y, double z, double dx, double dy, double dz, double flies, double sticks, double age) {
        double far = Math.max(1e-3, Math.hypot(dx, dz)), sx = dx / far, sz = dz / far, back = flies + sticks, way = Math.atan2(dx, dz);
        boolean home = age > back, stuck = !home && age > flies;
        double u = stuck ? 1 : home ? 1 - (age - back) / flies : age / flies, px = x + dx * u, py = y + dy * u, pz = z + dz * u;
        if (u < 0) return;
        if (stuck) { // its point in the ground, its end up and shaking
            double shake = 0.25 * Math.sin(age * 2.6) * Math.exp(-(age - flies) * 0.35) + (age > back - 6 ? 0.12 * Math.sin(age * 3.4) : 0), g = y + dy - 1.2;
            feather(pen, px - sx * 0.35, g + 0.62, pz - sz * 0.35, way + shake, 1.05);
            if (age > back - 6) for (int i = 0; i < 6; i++) BlockFx.light(pen, px + 0.5 * Math.sin(i + age * 0.4), g + 0.15 + 0.2 * i, pz + 0.5 * Math.cos(i + age * 0.4), 0.12 * (age - back + 6) / 6, i, age);
            Dye was = pen.dye;
            pen.dye = Dye.DUST;
            BlockFx.burst(pen, px, g, pz, 0.4, age - flies, (int) (dx * 7 + dz * 13) & 63);
            pen.dye = was;
            return;
        }
        double turned = home ? -1 : 1, tail = Math.min(2.6, home ? (1 - u) * far : u * far);
        feather(pen, px, py, pz, way + (home ? Math.PI : 0), 0);
        // The cut it leaves in the air.
        for (int k = 0; k < 2 && tail > 0.8; k++) BlockFx.rod(pen, pen.dye.tone(k), px - sx * 0.7 * turned, py + 0.1 * (k * 2 - 1), pz - sz * 0.7 * turned, px - sx * tail * turned, py + 0.1 * (k * 2 - 1), pz - sz * tail * turned, PIXEL, PIXEL, k);
    }

    /** The feather itself, its point towards {@code way} and down by {@code pitch}: a quill, and a vane to each side that is widest in the middle. */
    private static void feather(FxPen pen, double x, double y, double z, double way, double pitch) {
        double fx = Math.sin(way) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(way) * Math.cos(pitch);
        pen.box("block/bone_block_side", x, y, z, 2 * PIXEL, 2 * PIXEL, 1.7, way, pitch, 1, 1, false);
        double[] wide = {0.30, 0.50, 0.60, 0.52, 0.32};
        for (int i = 0; i < 5; i++) {
            double on = -0.64 + 0.26 * i;
            pen.box(i < 1 ? pen.dye.tone(1) : Dye.FEATHER.tone(0), x + fx * on, y + fy * on, z + fz * on, wide[i], PIXEL, 0.24, way, pitch, i, 1, i < 1);
        }
    }

    // ---- snow -----------------------------------------------------------------------------------------------

    /** The snow it pushes ahead of it: {@code far} blocks off, so wide to each side and so high. */
    static void snowbank(FxPen pen, double x, double y, double z, double yaw, double far, double half, double high, double age) {
        double a = BlockFx.turn(yaw), sx = Math.sin(a), sz = Math.cos(a), in = ease(age / 6), h = high * in;
        int n = (int) Math.ceil(half * 2 / 0.42);
        for (int i = 0; i <= n; i++) for (int k = 0; k < 3; k++) for (int j = 0; j < 4; j++) { // a heap, highest at its front, that curls back to both sides
            double side = half * (2.0 * i / n - 1), curl = side * side / half * 0.45, top = h * (1 - 0.22 * k) * (1 - 0.35 * Math.pow(side / half, 2)), own = BlockFx.hash(i, k * 7 + j), up = top * j / 4, on = far - curl - 0.42 * k + 0.12 * j - 0.1, s = 0.40 + 0.22 * own;
            pen.cube(Dye.SNOW.block(i * 5 + k * 3 + j), x + sx * on + sz * side, y + up + s * 0.35 * in + 0.05 * Math.sin(age * 0.9 + own * 9), z + sz * on - sx * side, s * in, a + own * 2 + age * 0.03, own * 3 + age * 0.12, i + j, false);
        }
        for (int i = 0; i < 26; i++) { // lumps that roll off it and jump
            double own = i * 0.618 % 1, two = i * 0.7548 % 1, u = (age * (0.06 + 0.04 * two) + own) % 1, side = (own * 2 - 1) * half, on = far + 0.8 * u - 0.45 * side * side / half, hop = h * (0.75 + 0.55 * Math.sin(Math.PI * u)) * (1 - 0.8 * u * u);
            pen.cube(Dye.SNOW.block(i), x + sx * on + sz * side, y + hop, z + sz * on - sx * side, (0.12 + 0.2 * two) * in, i, age * 0.3 + i, i, false);
        }
    }

    /** Freezing breath over {@code angle} degrees out to {@code reach}: a little while it draws it in, all of it once it blows. */
    static void breath(FxPen pen, double x, double y, double z, double yaw, double near, double reach, double angle, double high, double strong, double age) {
        double a = BlockFx.turn(yaw), half = Math.toRadians(angle) / 2, in = Math.min(1, age / 4);
        for (int i = 0; i < 30 + 190 * strong; i++) {
            double own = i * 0.618 % 1, two = i * 0.7548 % 1, u = (age * (0.055 + 0.03 * two) + own) % 1, way = a + half * (two * 2 - 1) * (0.7 + 0.3 * u), r = near + (reach - near) * u * (0.3 + 0.7 * strong), h = y + high * (1 - 0.75 * u) + (i * 0.57 % 1 - 0.4) * (0.4 + 1.6 * u);
            double s = (i % 5 < 3 ? 0.12 + 0.24 * u : 1.5 * PIXEL) * in * Math.min(1, (1 - u) * 4);
            pen.cube(i % 5 < 3 ? Dye.SNOW.block(i) : Dye.ICE.block(i), x + Math.sin(way) * r, Math.max(y + s / 2, h), z + Math.cos(way) * r, s, i + age * 0.05, i + age * 0.1, i, false);
        }
        if (strong < 0.5) return;
        Dye was = pen.dye;
        pen.dye = Dye.ICE;
        for (int i = 0; i < 26; i++) { // rime on the ground, and spikes of it that grow as it goes on
            double own = i * 0.618 % 1, way = a + half * ((i * 0.7548 % 1) * 2 - 1), r = near + (reach - near) * (0.15 + 0.85 * own), t = Math.min(1, Math.max(0, (age - 3 - 14 * own) / 10)), px = x + Math.sin(way) * r, pz = z + Math.cos(way) * r;
            pen.box(pen.dye.block(i), px, y + PIXEL / 2, pz, (0.5 + 0.5 * own) * t, PIXEL, 0.7 * t, i, 0, i, 1, false);
            if (i % 2 == 0) BlockFx.spike(pen, px, y, pz, 0.8 * (0.5 + 0.5 * own), 0.24, i, 0.3, t, i);
        }
        pen.dye = was;
    }

    /** One of the herd runs from {@code near} to {@code far} at so many blocks a tick, and comes apart there. */
    static void herd(FxPen pen, double x, double y, double z, double yaw, double near, double far, double speed, double size, double age, int seed) {
        double a = BlockFx.turn(yaw), sx = Math.sin(a), sz = Math.cos(a), on = Math.min(far, near + age * speed), over = Math.max(0, age - (far - near) / speed), here = Math.min(1, age / 4) * Math.max(0, 1 - over / 5);
        Dye was = pen.dye;
        pen.dye = Dye.SNOW;
        for (int i = 0; i < 30; i++) { // the snow its feet throw up, left behind it
            double t = (age * 0.5 + i * 0.367) % 11 * 1.4, back = on - t * speed, own = i * 0.618 % 1, side = (own - 0.5) * 1.9 * size;
            if (back < near || t < over) continue;
            BlockFx.puff(pen, pen.dye.block(i), x + sx * back + sz * side, y + 0.1, z + sz * back - sx * side, sz * side * 0.4, 0.7, -sx * side * 0.4, 0.25 + 0.3 * own, t, 15.4, i);
        }
        if (over > 0) {
            BlockFx.burst(pen, x + sx * on, y + 0.8, z + sz * on, 1.8 * size, over, seed);
            BlockFx.burst(pen, x + sx * on, y, z + sz * on, 1.2 * size, over, seed + 1);
        }
        pen.dye = was;
        if (here > 0) mammoth(pen, x + sx * on, y + 0.12 * Math.abs(Math.sin(age * 0.6)), z + sz * on, a, 0.19 * size * here, age * 0.6 + seed);
    }

    /** A mammoth of snow and ice, {@code s} blocks to each of its parts: 16 of them high. */
    private static void mammoth(FxPen pen, double x, double y, double z, double way, double s, double step) {
        double[][] all = { // on, side, up, wide, high, long; what of: 0 snow, 1 packed ice, 2 blue ice, 3 bone
                {-0.5, 0, 9, 6.4, 6, 9, 0}, {2.4, 0, 11, 6, 6, 4.6, 1}, {-4, 0, 8.4, 5.6, 5, 3, 1}, {6, 0, 11.6, 4.4, 5, 4, 0}, {5.8, 0, 14.6, 3, 1.8, 2.8, 1},
                {5.2, 2.9, 11.6, 0.7, 3.6, 2.4, 1}, {5.2, -2.9, 11.6, 0.7, 3.6, 2.4, 1}, {8.4, 0, 9.6, 1.6, 3.4, 1.5, 1}, {8.9, 0, 6.8, 1.2, 3, 1.2, 0}, {9.3, 0, 4.6, 1, 1.8, 1.6, 1},
                {8.6, 1.7, 8.2, 0.7, 0.7, 3, 3}, {8.6, -1.7, 8.2, 0.7, 0.7, 3, 3}, {10.4, 1.9, 9, 0.6, 2, 0.6, 3}, {10.4, -1.9, 9, 0.6, 2, 0.6, 3}, {8.1, 1.5, 12.2, 0.4, 0.7, 0.7, 2}, {8.1, -1.5, 12.2, 0.4, 0.7, 0.7, 2}};
        double sx = Math.sin(way), sz = Math.cos(way);
        String[] of = {"block/snow", "block/packed_ice", "block/blue_ice", "block/bone_block_side"};
        int i = 0;
        for (double[] p : all) pen.box(of[(int) p[6]], x + (sx * p[0] + sz * p[1]) * s, y + p[2] * s, z + (sz * p[0] - sx * p[1]) * s, p[3] * s, p[4] * s, p[5] * s, way, 0, i++, 1, p[6] == 2);
        for (int k = 0; k < 4; k++) {
            double swing = 0.55 * Math.sin(step + (k == 0 || k == 3 ? 0 : Math.PI)), on = k < 2 ? 2.6 : -3.4, side = (k % 2 * 2 - 1) * 1.9, l = 7, px = on - Math.sin(swing) * l / 2, py = 6.6 - Math.cos(swing) * l / 2;
            pen.box(of[1], x + (sx * px + sz * side) * s, y + py * s, z + (sz * px - sx * side) * s, 2.1 * s, l * s, 2.3 * s, way, swing, k, 0.95, false);
        }
    }
}
