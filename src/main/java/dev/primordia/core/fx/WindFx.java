package dev.primordia.core.fx;

import java.util.Random;

/** Wind and what it carries: gusts, feathers, driven snow, and the herd that is only snow. Ages are in ticks. */
final class WindFx {
    private WindFx() {}

    static final int GUST_TICKS = 16, HERD_ENDS = 16;

    /** One beat of its wings goes out over {@code angle} degrees as far as {@code reach}. */
    static void gust(FxPen pen, double x, double y, double z, double yaw, double near, double reach, double angle, double age, int seed) {
        Random n = new Random(seed * 53L + 9);
        double wide = Math.toRadians(angle), mid = EarthFx.turn(yaw), u = EarthFx.ease(age / 13), fade = Math.min(1, (GUST_TICKS - age) / 6);
        for (int i = 0; i < 26; i++) { // strokes of it, each at its own height
            double own = n.nextDouble(), a = mid + wide * (n.nextDouble() - 0.5) * 0.85, late = 3 * n.nextDouble(), t = EarthFx.ease((age - late) / 12), r = near + (reach - near) * t * (0.75 + 0.25 * own), h = y + 0.25 + 2.2 * n.nextDouble();
            if (age <= late) continue;
            double w = 0.5 + 0.5 * n.nextDouble(), thick = 0.16 + 0.22 * own;
            pen.arc(FxSheet.SLASH, 0, x, z, r - 0.05, h, r + 0.12, h + thick, 1, a - w / 2, w, FxPen.alpha(fade * 0.95));
            // And lines along the way it blows.
            double sx = Math.sin(a), sz = Math.cos(a), from = Math.max(near, r - 1.6 - 1.4 * own);
            pen.piece(FxSheet.SLASH, new float[]{(float) (x + sx * from), (float) (h + thick), (float) (z + sz * from), (float) (x + sx * r), (float) (h + thick), (float) (z + sz * r), (float) (x + sx * r), (float) (h - 0.05), (float) (z + sz * r), (float) (x + sx * from), (float) (h - 0.05), (float) (z + sz * from)},
                    0, 0, 1, 1, FxPen.alpha(fade * 0.8), false);
        }
        Dye was = pen.dye;
        pen.dye = Dye.DUST;
        for (int i = 0; i < 24; i++) {
            double a = mid + wide * (n.nextDouble() - 0.5), own = n.nextDouble(), r = near + (reach - near) * u * (0.5 + 0.5 * own), s = 0.9 + 0.9 * u;
            pen.facing(FxSheet.MIST, Math.min(7, age / GUST_TICKS * 7.9), x + Math.sin(a) * r, y + 0.35 + 0.4 * own, z + Math.cos(a) * r, s, s * 0.8, a, FxPen.tint(1.0, 1.0, 1.0, 0.75 * fade));
        }
        pen.dye = Dye.FEATHER;
        for (int i = 0; i < 9; i++) {
            double a = mid + wide * (n.nextDouble() - 0.5) * 0.9, own = n.nextDouble(), r = near + (reach - near) * EarthFx.ease(age / 15) * (0.4 + 0.6 * own), s = 0.4;
            pen.facing(FxSheet.LEAF, (age * 0.6 + i) % 8, x + Math.sin(a) * r, y + 0.4 + 1.4 * own + 0.2 * Math.sin(age * 0.5 + i), z + Math.cos(a) * r, s, s, i + age * 0.2, FxPen.alpha(fade));
        }
        pen.dye = was;
    }

    /** The air it draws in before that. */
    static void draws(FxPen pen, double x, double y, double z, double yaw, double reach, double angle, double age) {
        double wide = Math.toRadians(angle), mid = EarthFx.turn(yaw), in = Math.min(1, age / 5);
        for (int i = 0; i < 22; i++) {
            double own = i * 0.618 % 1, two = i * 0.7548 % 1, u = (age * 0.05 + own) % 1, a = mid + wide * (two - 0.5), r = reach * (1 - 0.85 * u), long_ = 0.5 + 1.1 * Math.sin(Math.PI * u), h = y + 0.3 + 2 * (i * 0.57 % 1), t = 0.10 + 0.08 * two, sx = Math.sin(a), sz = Math.cos(a);
            pen.piece(FxSheet.SLASH, new float[]{(float) (x + sx * (r + long_)), (float) (h + t), (float) (z + sz * (r + long_)), (float) (x + sx * r), (float) (h + t), (float) (z + sz * r), (float) (x + sx * r), (float) (h - t), (float) (z + sz * r), (float) (x + sx * (r + long_)), (float) (h - t), (float) (z + sz * (r + long_))},
                    0, 0, 1, 1, FxPen.alpha(in * Math.sin(Math.PI * u)), false);
        }
    }

    /** A feather goes to (dx, dy, dz) from here in {@code flies} ticks, sticks for so long, trembles, and comes back the way it went. */
    static void plume(FxPen pen, double x, double y, double z, double dx, double dy, double dz, double flies, double sticks, double age) {
        double far = Math.max(1e-3, Math.hypot(dx, dz)), sx = dx / far, sz = dz / far, back = flies + sticks;
        boolean home = age > back, stuck = !home && age > flies;
        double u = stuck ? 1 : home ? 1 - (age - back) / flies : age / flies, px = x + dx * u, py = y + dy * u, pz = z + dz * u;
        if (u < 0) return;
        if (stuck) { // its point in the ground, its end up and shaking
            double shake = 0.25 * Math.sin(age * 2.6) * Math.exp(-(age - flies) * 0.35) + (age > back - 6 ? 0.12 * Math.sin(age * 3.4) : 0), g = y + dy - 1.2 + EarthFx.LOW;
            double ex = -sx * 0.75 + sz * shake, ez = -sz * 0.75 - sx * shake;
            blade(pen, px + ex, g + 1.25, pz + ez, px, g, pz, 0.42, 1);
            if (age > back - 6) pen.facing(FxSheet.GLOW, 1, px, g + 0.5, pz, 0.7 * (age - back + 6) / 6, 0.7 * (age - back + 6) / 6, age * 0.2, FxPen.alpha(1));
            Dye was = pen.dye;
            pen.dye = Dye.DUST;
            EarthFx.burst(pen, px, g, pz, 0.45, age - flies, (int) (dx * 7 + dz * 13) & 63);
            pen.dye = was;
            return;
        }
        double way = home ? -1 : 1;
        blade(pen, px - sx * 0.65 * way, py, pz - sz * 0.65 * way, px + sx * 0.65 * way, py, pz + sz * 0.65 * way, 0.46, 1);
        // The cut it leaves in the air.
        double tail = Math.min(2.6, home ? (1 - u) * far : u * far);
        pen.piece(FxSheet.SLASH, new float[]{(float) (px - sx * tail * way), (float) (py + 0.16), (float) (pz - sz * tail * way), (float) px, (float) (py + 0.16), (float) pz, (float) px, (float) (py - 0.16), (float) pz,
                (float) (px - sx * tail * way), (float) (py - 0.16), (float) (pz - sz * tail * way)}, 0, 0, 1, 1, FxPen.alpha(0.9), false);
    }

    /** The feather itself from its end to its point, flat and on edge, so it is seen from anywhere. */
    private static void blade(FxPen pen, double ax, double ay, double az, double bx, double by, double bz, double wide, double strong) {
        double far = Math.max(1e-3, Math.hypot(bx - ax, bz - az)), sx = (bz - az) / far * wide / 2, sz = -(bx - ax) / far * wide / 2;
        for (int k = 0; k < 2; k++) {
            double ox = k == 0 ? sx : 0, oy = k == 0 ? 0 : wide / 2, oz = k == 0 ? sz : 0;
            pen.piece(FxSheet.PLUME, new float[]{(float) (ax + ox), (float) (ay + oy), (float) (az + oz), (float) (bx + ox), (float) (by + oy), (float) (bz + oz), (float) (bx - ox), (float) (by - oy), (float) (bz - oz),
                    (float) (ax - ox), (float) (ay - oy), (float) (az - oz)}, 0, 0, 1, 1, FxPen.alpha(strong), false);
        }
    }

    // ---- snow -----------------------------------------------------------------------------------------------

    /** The snow it pushes ahead of it: {@code far} blocks off, so wide to each side and so high. */
    static void snowbank(FxPen pen, double x, double y, double z, double yaw, double far, double half, double high, double age) {
        double a = EarthFx.turn(yaw), sx = Math.sin(a), sz = Math.cos(a), in = EarthFx.ease(age / 6), h = 0.05 + high * in;
        // Part of a wide ring, so that it curls round to both sides.
        double r = half * 1.5, cx = x + sx * (far - r), cz = z + sz * (far - r), wide = 2 * Math.asin(Math.min(1, half / r));
        for (int k = 0; k < 3; k++) {
            double back = 0.55 * k, up = h * (1 - 0.16 * k) * (1 + 0.05 * Math.sin(age * 0.9 + k));
            pen.arc(FxSheet.WAVE, (age * 0.7 + k * 2) % 6, cx, cz, r - back, y, r - back - 0.25 + 0.35 * (k == 0 ? 1 : 0), y + up, 1, a - wide / 2, wide, FxPen.tint(1 - 0.08 * k, 1 - 0.05 * k, 1, 1));
        }
        for (int i = 0; i < 30; i++) { // lumps that roll off it and jump
            double own = i * 0.618 % 1, two = i * 0.7548 % 1, u = (age * (0.06 + 0.04 * two) + own) % 1, side = (own * 2 - 1) * half, on = far + 0.5 * u - 0.25 * side * side / half, hop = h * (0.75 + 0.55 * Math.sin(Math.PI * u)) * (1 - 0.8 * u * u), s = (0.2 + 0.28 * two) * in;
            pen.facing(FxSheet.BLOB, (i + age * 0.3) % 4, x + sx * on + sz * side, y + hop, z + sz * on - sx * side, s, s, 0, FxPen.alpha(1));
            if (i % 2 == 0) pen.facing(FxSheet.MIST, u * 8, x + sx * (on - 0.2) + sz * side * 1.1, y + h * 0.7 + 0.8 * u, z + sz * (on - 0.2) - sx * side * 1.1, 1.5, 1.3, i, FxPen.alpha(0.85 * in));
        }
    }

    /** Freezing breath over {@code angle} degrees out to {@code reach}: a little while it draws it in, all of it once it blows. */
    static void breath(FxPen pen, double x, double y, double z, double yaw, double near, double reach, double angle, double high, double strong, double age) {
        double a = EarthFx.turn(yaw), half = Math.toRadians(angle) / 2, in = Math.min(1, age / 4);
        for (int i = 0; i < 20 + 70 * strong; i++) {
            double own = i * 0.618 % 1, two = i * 0.7548 % 1, u = (age * (0.055 + 0.03 * two) + own) % 1, way = a + half * (two * 2 - 1) * (0.7 + 0.3 * u), r = near + (reach - near) * u * (0.3 + 0.7 * strong), h = y + high * (1 - 0.75 * u) + (i * 0.57 % 1 - 0.4) * (0.4 + 1.6 * u), s = 0.5 + 1.7 * u;
            double px = x + Math.sin(way) * r, pz = z + Math.cos(way) * r, on = in * Math.min(1, (1 - u) * 4);
            if (i % 5 < 3) pen.facing(FxSheet.MIST, 1 + 5.5 * u, px, Math.max(y + 0.2, h), pz, s, s, i + age * 0.05, FxPen.tint(0.88, 0.96, 1, 0.9 * on));
            else pen.facing(FxSheet.FLAKE, i % 4, px, Math.max(y + 0.1, h), pz, 0.2 + 0.2 * two, 0.2 + 0.2 * two, age * 0.2 + i, FxPen.alpha(on));
        }
        if (strong < 0.5) return;
        double g = y + EarthFx.LOW + EarthFx.LAYER;
        for (int i = 0; i < 26; i++) { // rime on the ground, and spikes of it that grow as it goes on
            double own = i * 0.618 % 1, way = a + half * ((i * 0.7548 % 1) * 2 - 1), r = near + (reach - near) * (0.15 + 0.85 * own), t = Math.min(1, Math.max(0, (age - 3 - 14 * own) / 10));
            if (t <= 0) continue;
            pen.lying(FxSheet.SPLAT, i % 4, x + Math.sin(way) * r, g + EarthFx.LAYER * (i % 4), z + Math.cos(way) * r, 1.5 * t, 1.5 * t, i, FxPen.alpha(0.85));
            if (i % 2 == 0) {
                Dye was = pen.dye;
                pen.dye = Dye.ICE;
                pen.standing(FxSheet.ROOT, i % 4, x + Math.sin(way) * r, y - 0.03, z + Math.cos(way) * r, 0.42, 0.85, t * (0.5 + 0.5 * own), FxPen.alpha(1));
                pen.dye = was;
            }
        }
    }

    /** One of the herd runs from {@code near} to {@code far} at so many blocks a tick, and comes apart there. */
    static void herd(FxPen pen, double x, double y, double z, double yaw, double near, double far, double speed, double size, double age, int seed) {
        double a = EarthFx.turn(yaw), sx = Math.sin(a), sz = Math.cos(a), on = Math.min(far, near + age * speed), over = Math.max(0, age - (far - near) / speed), here = Math.min(1, age / 4) * Math.max(0, 1 - over / 5);
        double px = x + sx * on, pz = z + sz * on, h = 3.1 * size, l = h * 88 / 64, w = h * 56 / 64;
        Dye was = pen.dye;
        pen.dye = Dye.SNOW;
        for (int i = 0; i < 22; i++) { // the snow its feet throw up, left behind it
            double t = (age * 0.5 + i) % 11 * 1.4, back = on - t * speed, own = i * 0.618 % 1, side = (own - 0.5) * 1.9 * size;
            if (back < near || t < over) continue;
            pen.facing(FxSheet.MIST, Math.min(7.9, t / 15.4 * 8), x + sx * back + sz * side, y + 0.4 + 0.05 * t, z + sz * back - sx * side, 1.5, 1.3, i, FxPen.alpha(0.9));
            double hop = 0.24 * t - 0.028 * t * t;
            if (hop > 0) pen.facing(FxSheet.BLOB, i % 4, x + sx * back + sz * side * 1.3, y + hop, z + sz * back - sx * side * 1.3, 0.24, 0.24, 0, FxPen.alpha(1));
        }
        if (over > 0) EarthFx.burst(pen, px, y + 0.8, pz, 2 * size, over, seed);
        pen.dye = was;
        if (here <= 0) return;
        double frame = (age * 0.42 + seed) % 4, lift = 0.12 * Math.abs(Math.sin(age * 0.6));
        // Its side, twice so that it has a thickness, and its front.
        for (int k = -1; k <= 1; k += 2) {
            double ox = sz * 0.30 * size * k, oz = -sx * 0.30 * size * k;
            int f = (int) frame;
            pen.piece4(FxSheet.MAMMOTH, f, new float[]{(float) (px - sx * l / 2 + ox), (float) (y + h + lift), (float) (pz - sz * l / 2 + oz), (float) (px + sx * l / 2 + ox), (float) (y + h + lift), (float) (pz + sz * l / 2 + oz),
                    (float) (px + sx * l / 2 + ox), (float) (y + lift), (float) (pz + sz * l / 2 + oz), (float) (px - sx * l / 2 + ox), (float) (y + lift), (float) (pz - sz * l / 2 + oz)}, FxPen.alpha(here));
        }
        double fx = px + sx * l * 0.22, fz = pz + sz * l * 0.22, hx = sz * w / 2, hz = -sx * w / 2;
        double facing = Math.abs((pen.rx * sz - pen.rz * sx) / Math.max(1e-6, Math.hypot(pen.rx, pen.rz))); // 1 seen from in front or behind
        pen.piece4(FxSheet.MAMMOTH_FRONT, (int) frame, new float[]{(float) (fx - hx), (float) (y + h + lift), (float) (fz - hz), (float) (fx + hx), (float) (y + h + lift), (float) (fz + hz), (float) (fx + hx), (float) (y + lift), (float) (fz + hz),
                (float) (fx - hx), (float) (y + lift), (float) (fz - hz)}, FxPen.alpha(here * Math.max(0, facing * 1.6 - 0.6)));
    }
}
