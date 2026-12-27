package dev.primordia.core.fx;

import java.util.Random;

/** Light that looks for somebody, and light that lies about where it is; and the caps that grow by it. Ages are in ticks. */
final class GleamFx {
    private GleamFx() {}

    static final int FLASH_TICKS = 9, SUNBURST_TICKS = 24, SPORE_TICKS = 34;

    /** Light falls on a round of ground from {@code high} over it. */
    static void spot(FxPen pen, double x, double y, double z, double r, double high, double age) {
        double in = Math.min(1, age / 3), g = y + EarthFx.LOW + EarthFx.LAYER, beat = 0.85 + 0.15 * Math.sin(age * 0.9);
        pen.lying(FxSheet.GLOW, 0, x, g, z, 2.7 * r, 2.7 * r, 0, FxPen.alpha(in * beat));
        for (int k = 0; k < 3; k++) pen.arc(FxSheet.SLASH, 0, x, z, r - 0.28, g + EarthFx.LAYER, r, g + EarthFx.LAYER, 1, k * 2 * Math.PI / 3 + age * 0.13, 1.8, FxPen.alpha(in));
        double close = r * (1.9 - 0.9 * Math.min(1, age / 9));
        for (int k = 0; k < 3; k++) pen.arc(FxSheet.SLASH, 0, x, z, close - 0.2, g + 2 * EarthFx.LAYER, close, g + 2 * EarthFx.LAYER, 1, k * 2 * Math.PI / 3 - age * 0.2, 1.2, FxPen.alpha(0.8 * in));
        if (high > 0.1) for (int k = 0; k < 2; k++) shaft(pen, x, y, z, 0, high, 0, (k == 0 ? 1.7 : 0.8) * r, (k == 0 ? 0.35 : 0.6) * in * beat, age);
    }

    /** One moment of light on the ground, and no more. */
    static void flash(FxPen pen, double x, double y, double z, double r, double age) {
        double u = age / FLASH_TICKS;
        pen.lying(FxSheet.GLOW, 0, x, y + EarthFx.LOW, z, 3.4 * r, 3.4 * r, 0, FxPen.alpha(1.2 * (1 - u)));
        pen.facing(FxSheet.GLOW, 1, x, y + 0.5, z, 2.6 * r * (1 - 0.5 * u), 2.6 * r * (1 - 0.5 * u), 0.3, FxPen.alpha(1 - u));
        for (int k = 0; k < 3; k++) pen.arc(FxSheet.SLASH, 0, x, z, r - 0.28, y + EarthFx.LOW + EarthFx.LAYER, r, y + EarthFx.LOW + EarthFx.LAYER, 1, k * 2 * Math.PI / 3, 2.05, FxPen.alpha(1 - u));
    }

    /** A small sun: rays all round it that turn slowly, and are longer the longer it has been there. */
    static void sun(FxPen pen, double x, double y, double z, double size, double age) {
        double in = Math.min(1, age / 30), beat = 0.92 + 0.08 * Math.sin(age * 1.1);
        pen.facing(FxSheet.GLOW, 1, x, y, z, (1 + 1.2 * in) * size * beat, (1 + 1.2 * in) * size * beat, 0, FxPen.alpha(0.4 + 0.5 * in));
        rays(pen, x, y, z, 14, 0.25 * size, (0.7 + 0.9 * in) * size * beat, 0.42 * size, 0.4 + 0.5 * in, age * 0.03);
        pen.lying(FxSheet.GLOW, 0, x, y - size + EarthFx.LOW, z, 5 * size * in, 5 * size * in, 0, FxPen.alpha(0.4 * in));
    }

    /** That sun bursting: its rays shoot out as far as {@code r}, let go of it and are gone. */
    static void sunburst(FxPen pen, double x, double y, double z, double r, double age) {
        double u = age / SUNBURST_TICKS, out = 1 - Math.pow(1 - u, 3), left = Math.min(1, 1.5 * (1 - u)), white = Math.max(0, 1 - age / 7);
        pen.facing(FxSheet.GLOW, 1, x, y, z, 0.8 * r * (1 - 0.4 * u), 0.8 * r * (1 - 0.4 * u), 0, FxPen.alpha(0.35 * left + 0.65 * white));
        rays(pen, x, y, z, 16, r * (0.08 + 0.6 * u * u), r * (0.4 + 0.6 * out), 0.2 * r, left, 0.2 + age * 0.012);
        rays(pen, x, y, z, 10, r * (0.05 + 0.4 * u * u), r * (0.3 + 0.35 * out), 0.26 * r, 0.8 * left, 0.5 - age * 0.02);
    }

    /** Rays round one point, every other one shorter, in the plane one looks at. */
    private static void rays(FxPen pen, double x, double y, double z, int n, double near, double far, double wide, double strong, double turn) {
        for (int k = 0; k < n; k++) {
            double a = turn + k * 2 * Math.PI / n, end = Math.max(near + 0.1, far * (k % 2 == 0 ? 1 : 0.58 + 0.12 * Math.sin(k * 2.3))), w = wide / 2 * (k % 2 == 0 ? 1 : 0.7);
            float[] p = new float[12];
            for (int i = 0; i < 4; i++) {
                double l = i == 1 || i == 2 ? end : near, s = i < 2 ? w : -w, c = Math.cos(a) * l - Math.sin(a) * s, d = Math.sin(a) * l + Math.cos(a) * s;
                p[3 * i] = (float) (x + pen.rx * c + pen.ux * d);
                p[3 * i + 1] = (float) (y + pen.ry * c + pen.uy * d);
                p[3 * i + 2] = (float) (z + pen.rz * c + pen.uz * d);
            }
            pen.piece(FxSheet.RAY, p, 0, 0, 1, 1, FxPen.alpha(strong), false);
        }
    }

    /** A band of light from here to (dx, dy, dz) from here, its flat side to the view as far as it can be. */
    private static void shaft(FxPen pen, double x, double y, double z, double dx, double dy, double dz, double wide, double strong, double age) {
        double fx = pen.uy * pen.rz - pen.uz * pen.ry, fy = pen.uz * pen.rx - pen.ux * pen.rz, fz = pen.ux * pen.ry - pen.uy * pen.rx; // towards the view, or away
        double sx = dy * fz - dz * fy, sy = dz * fx - dx * fz, sz = dx * fy - dy * fx, l = Math.sqrt(sx * sx + sy * sy + sz * sz), far = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (l < 1e-5 || far < 0.05) return;
        sx *= wide / 2 / l;
        sy *= wide / 2 / l;
        sz *= wide / 2 / l;
        double each = Math.max(1.5, wide * 2.7);
        int n = (int) Math.ceil(far / each);
        for (int i = 0; i < n; i++) {
            double a = i / (double) n, b = (i + 1) / (double) n;
            pen.piece(FxSheet.BEAM, new float[]{(float) (x + dx * a + sx), (float) (y + dy * a + sy), (float) (z + dz * a + sz), (float) (x + dx * b + sx), (float) (y + dy * b + sy), (float) (z + dz * b + sz),
                    (float) (x + dx * b - sx), (float) (y + dy * b - sy), (float) (z + dz * b - sz), (float) (x + dx * a - sx), (float) (y + dy * a - sy), (float) (z + dz * a - sz)}, 0, 0, 1, 1, FxPen.alpha(strong), false);
        }
    }

    /** Its lantern shines along {@code yaw}: faint while it only looks that way, blinding once it burns. */
    static void beam(FxPen pen, double x, double y, double z, double yaw, double near, double far, double high, double strong, double age) {
        double a = EarthFx.turn(yaw), sx = Math.sin(a), sz = Math.cos(a), in = Math.min(1, age / 3), flick = 0.9 + 0.1 * Math.sin(age * 2.1), long_ = far - near;
        if (long_ < 0.1) return;
        double fx = x + sx * near, fz = z + sz * near;
        pen.strip(FxSheet.BEAM, fx, fz, x + sx * far, z + sz * far, y + EarthFx.LOW + 2 * EarthFx.LAYER, 0.5 + 1.1 * strong, 3, age * 0.4, FxPen.alpha(in * (0.45 + 0.4 * strong)));
        shaft(pen, fx, y + high, fz, sx * long_, -high * 0.45, sz * long_, 0.3 + 1.3 * strong, in * flick * (0.4 + 0.45 * strong), age);
        if (strong > 0.4) shaft(pen, fx, y + high, fz, sx * long_, -high * 0.45, sz * long_, 0.55, in * flick, age);
        pen.facing(FxSheet.GLOW, 0, fx, y + high, fz, 1 + 1.6 * strong, 1 + 1.6 * strong, 0, FxPen.alpha(in));
        if (strong <= 0.4) return;
        pen.facing(FxSheet.GLOW, 1, fx, y + high, fz, 1.9 * flick, 1.9 * flick, age * 0.1, FxPen.alpha(in));
        pen.facing(FxSheet.GLOW, 0, x + sx * far, y + high * 0.55, z + sz * far, 1.9, 1.9, 0, FxPen.alpha(in * 0.9));
        for (int i = 0; i < long_ * 3; i++) { // dust in it
            double own = i * 0.618 % 1, u = (own + age * 0.02) % 1, s = 0.10 + 0.10 * (i % 3), off = 0.5 * Math.sin(i * 2.4 + age * 0.12);
            pen.facing(FxSheet.GLOW, 1, fx + sx * long_ * u + sz * off, y + high * (1 - 0.45 * u) + 0.4 * Math.cos(i * 1.7 + age * 0.1), fz + sz * long_ * u - sx * off, s, s, 0, FxPen.alpha(0.9));
        }
    }

    /** A light that hangs in the air and wants to be looked at, {@code size} blocks across; it swells and sinks, and draws small lights in. */
    static void lure(FxPen pen, double x, double y, double z, double size, double age) {
        double in = EarthFx.ease(age / 6), beat = 1 + 0.12 * Math.sin(age * 0.35), s = size * in * beat;
        pen.facing(FxSheet.GLOW, 0, x, y, z, 2.6 * s, 2.6 * s, 0, FxPen.alpha(0.55));
        pen.facing(FxSheet.GLOW, 0, x, y, z, 1.4 * s, 1.4 * s, 0, FxPen.alpha(1));
        for (int k = 0; k < 2; k++) pen.facing(FxSheet.GLOW, 1, x, y, z, 1.7 * s, 1.7 * s, age * 0.03 * (k * 2 - 1) + k * 0.785, FxPen.alpha(0.9));
        for (int i = 0; i < 14; i++) {
            double own = i * 0.618 % 1, u = (age * 0.035 + own) % 1, a = i * 2.39996 + u * 2.5, far = size * 2.3 * (1 - u) + 0.1, h = Math.cos(i * 1.9) * far * 0.6, q = 0.2 * Math.sin(Math.PI * u);
            pen.facing(FxSheet.GLOW, i % 2, x + Math.sin(a) * far, y + h, z + Math.cos(a) * far, q, q, 0, FxPen.alpha(in));
        }
    }

    /** A cap flies from here to (dx, dy, dz) from here and grows there. */
    static void capFlies(FxPen pen, double x, double y, double z, double dx, double dy, double dz, double ticks, double age) {
        for (int i = 5; i >= 0; i--) {
            double u = Math.max(0, Math.min(1, (age - i * 0.8) / ticks)), px = x + dx * u, py = y + dy * u + 6 * u * (1 - u), pz = z + dz * u, s = 0.62 - 0.08 * i;
            if (i > 0) pen.facing(FxSheet.GLOW, 0, px, py, pz, s, s, 0, FxPen.alpha(0.8 - 0.12 * i));
            else pen.facing(FxSheet.CAP, 0, px, py, pz, 0.6, 0.6, age * 0.8, FxPen.alpha(1));
        }
        double in = age / ticks;
        pen.lying(FxSheet.GLOW, 0, x + dx, y + dy + EarthFx.LOW, z + dz, 1.2 * in, 1.2 * in, 0, FxPen.alpha(0.7));
    }

    /** One stands here, and whoever treads within {@code tread} of it sets it off once it is ripe. */
    static void cap(FxPen pen, double x, double y, double z, double tread, double ripe, double age) {
        double up = EarthFx.ease(age / 5), beat = ripe > 0 ? 1 + 0.10 * Math.sin(age * 0.45) : 1, s = 0.95 * up * beat, g = y + EarthFx.LOW + EarthFx.LAYER;
        pen.lying(FxSheet.GLOW, 0, x, g, z, 3.2 * tread * beat, 3.2 * tread * beat, 0, FxPen.alpha(ripe > 0 ? 0.95 : 0.45));
        pen.standing(FxSheet.CAP, ripe > 0 ? 1 : 0, x, y, z, s, s, 1, FxPen.alpha(1));
        for (int i = 0; i < 2; i++) pen.standing(FxSheet.CAP, ripe > 0 ? 1 : 0, x + (i * 2 - 1) * 0.34, y, z + 0.2 - 0.35 * i, s * 0.5, s * 0.5, 1, FxPen.alpha(1));
        if (ripe <= 0) return;
        for (int k = 0; k < 3; k++) pen.arc(FxSheet.SLASH, 0, x, z, tread * 1.5 - 0.12, g + EarthFx.LAYER, tread * 1.5, g + EarthFx.LAYER, 1, k * 2.094 + age * 0.08, 1.5, FxPen.alpha(0.9));
        for (int i = 0; i < 4; i++) {
            double u = (age * 0.03 + i * 0.25) % 1;
            pen.facing(FxSheet.GLOW, 1, x + 0.3 * Math.sin(i * 2 + u * 4), y + 0.5 + u, z + 0.3 * Math.cos(i * 2 + u * 3), 0.2 * (1 - u) + 0.04, 0.2 * (1 - u) + 0.04, 0, FxPen.alpha(1 - u));
        }
    }

    /** It bursts, and its spores fill {@code r} blocks. */
    static void spores(FxPen pen, double x, double y, double z, double r, double age, int seed) {
        Random n = new Random(seed * 47L + 3);
        if (age < 5) pen.facing(FxSheet.GLOW, 1, x, y + 0.5, z, r * (1.5 + 0.4 * age), r * (1.5 + 0.4 * age), 0.4, FxPen.alpha(1 - age / 5));
        pen.lying(FxSheet.GLOW, 0, x, y + EarthFx.LOW, z, 2.8 * r, 2.8 * r, 0, FxPen.alpha(1 - age / SPORE_TICKS));
        for (int i = 0; i < 16 * r; i++) {
            double a = n.nextDouble() * 6.283, late = 2 * n.nextDouble(), u = (age - late) / (18 + 10 * n.nextDouble()), far = r * EarthFx.ease(u * 1.6) * (0.25 + 0.75 * n.nextDouble()), h = 0.2 + 1.1 * n.nextDouble(), s = 0.9 + 0.8 * n.nextDouble();
            if (u > 0 && u < 1) pen.facing(FxSheet.GAS, u * 8, x + Math.sin(a) * far, y + h + 0.5 * u, z + Math.cos(a) * far, s, s, a, FxPen.tint(0.45, 1, 0.75, 0.9));
        }
        for (int i = 0; i < 22 * r; i++) {
            double a = n.nextDouble() * 6.283, far = r * 1.25 * EarthFx.ease(age / 12) * n.nextDouble(), live = SPORE_TICKS * (0.5 + 0.5 * n.nextDouble()), h = 0.3 + 1.3 * n.nextDouble() * EarthFx.ease(age / 10) - age * 0.012, s = 0.10 + 0.14 * n.nextDouble();
            if (age < live) pen.facing(FxSheet.GLOW, i % 2, x + Math.sin(a + age * 0.02) * far, y + Math.max(0.1, h), z + Math.cos(a + age * 0.02) * far, s, s, 0, FxPen.alpha((live - age) / 8));
        }
    }

    /** A line along the ground where something will go: two edges and marks that run the way it runs. */
    static void lane(FxPen pen, double x, double y, double z, double yaw, double near, double far, double half, double age) {
        double a = EarthFx.turn(yaw), sx = Math.sin(a), sz = Math.cos(a), end = near + (far - near) * EarthFx.ease(age / 8), strong = 0.75 + 0.25 * Math.sin(age * 0.7), h = y + EarthFx.LOW + 2 * EarthFx.LAYER;
        for (int s = -1; s <= 1; s += 2) {
            double ox = sz * half * s, oz = -sx * half * s;
            pen.strip(FxSheet.BEAM, x + sx * near + ox, z + sz * near + oz, x + sx * end + ox, z + sz * end + oz, h, 0.3, 3, -age * 0.12 + 300, FxPen.alpha(strong));
        }
        for (double s = near + age * 0.14 % 1.5; s < end - 0.3; s += 1.5) for (int k = -1; k <= 1; k += 2) { // an arrow
            double w = half * 0.62;
            pen.strip(FxSheet.BEAM, x + sx * s + sz * w * k, z + sz * s - sx * w * k, x + sx * (s + w * 0.7), z + sz * (s + w * 0.7), h + EarthFx.LAYER, 0.26, 3, 0, FxPen.alpha(strong * Math.min(1, (end - s) / 2)));
        }
    }
}
