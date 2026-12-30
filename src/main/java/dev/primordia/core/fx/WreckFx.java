package dev.primordia.core.fx;

import static dev.primordia.core.fx.BlockFx.PIXEL;

import java.util.Random;

/** What the coast and the hills throw: an anchor on its chain, barrels, a shell left lying, slates, and rocks that roll. Ages are in ticks. */
final class WreckFx {
    private WreckFx() {}

    static final int ANCHOR_ENDS = 7, STAVE_TICKS = 46, ROCK_ENDS = 34;
    private static final String IRON = "block/iron_block", RUST = "block/anvil", SLATE = "block/polished_deepslate", STONE = "block/cobbled_deepslate", ORE = "block/raw_gold_block";

    // ---- the coast ------------------------------------------------------------------------------------------

    /** A piece of something that stands here turned by {@code a}: where it is and how large, in parts of how wide the whole is. */
    private static void part(FxPen pen, String block, double x, double y, double z, double a, double size, double px, double py, double pz, double w, double h, double d, double yaw, double pitch, int cut) {
        double s = Math.sin(a), c = Math.cos(a);
        pen.box(block, x + (px * c + pz * s) * size, y + py * size, z + (pz * c - px * s) * size, w * size, h * size, d * size, a + yaw, pitch, cut, 1, false);
    }

    /** Its shell lies there on its rim: dark plates one over the other with corals grown on them, and nothing inside. */
    static void shell(FxPen pen, double x, double y, double z, double yaw, double wide) {
        double a = BlockFx.turn(yaw);
        String plate = "block/cyan_terracotta", old = "block/deepslate_tiles", crust = "block/sandstone_top", coral = "block/fire_coral_block", tip = "block/orange_concrete_powder";
        part(pen, "block/black_concrete", x, y, z, a, wide, 0, 0.14, -0.04, 0.8, 0.26, 0.86, 0, 0, 0);
        part(pen, plate, x, y, z, a, wide, 0, 0.32, -0.06, 0.98, 0.13, 0.98, 0, 0.05, 1);
        part(pen, old, x, y, z, a, wide, 0, 0.42, -0.1, 0.8, 0.12, 0.76, 0, 0.07, 2);
        part(pen, plate, x, y, z, a, wide, 0.02, 0.5, -0.14, 0.56, 0.1, 0.52, 0.12, 0.09, 3);
        for (int side = -1; side <= 1; side += 2) for (int k = 0; k < 3; k++) { // its sides hang down in plates, with the crust of the sea on their edges
            double pz = 0.24 - 0.29 * k;
            part(pen, k == 1 ? old : plate, x, y, z, a, wide, 0.47 * side, 0.18, pz, 0.27, 0.3, 0.09, side * Math.PI / 2, -0.35, 4 + k);
            part(pen, crust, x, y, z, a, wide, 0.53 * side, 0.06, pz, 0.12, 0.1, 0.07, side * Math.PI / 2, -0.35, 7 + k);
            part(pen, crust, x, y, z, a, wide, (0.44 - 0.05 * k) * side, 0.39, pz + 0.1, 0.07, 0.05, 0.07, 0.4 * k, 0, 9 + k);
        }
        part(pen, plate, x, y, z, a, wide, 0, 0.19, -0.5, 0.7, 0.3, 0.09, 0, 0.35, 11);
        double[][] stems = {{-0.12, -0.2, 0.34}, {0.14, -0.08, 0.26}, {0.02, -0.32, 0.22}, {-0.24, 0.06, 0.15}}; // where, and how high
        for (int i = 0; i < stems.length; i++) {
            double px = stems[i][0], pz = stems[i][1], high = stems[i][2];
            part(pen, coral, x, y, z, a, wide, px, 0.52 + high / 2, pz, 0.075, high, 0.075, i, 0, i);
            for (int k = 0; k < 3; k++) { // three branches from each, bent up at their ends
                double way = i * 1.9 + k * 2.1, from = 0.52 + high * (0.5 + 0.22 * k), sx = Math.sin(way), sz = Math.cos(way);
                part(pen, coral, x, y, z, a, wide, px + sx * 0.06, from + 0.04, pz + sz * 0.06, 0.055, 0.17, 0.055, way, 0.8, i + k);
                part(pen, coral, x, y, z, a, wide, px + sx * 0.125, from + 0.13, pz + sz * 0.125, 0.05, 0.12, 0.05, way, 0.15, i + k);
                part(pen, tip, x, y, z, a, wide, px + sx * 0.132, from + 0.2, pz + sz * 0.132, 0.065, 0.035, 0.065, way, 0.15, i + k);
            }
        }
    }

    /** An anchor goes round on its chain from {@code from} to {@code to} degrees off, in so many ticks, and is hauled in. */
    static void anchor(FxPen pen, double x, double y, double z, double yaw, double r, double from, double to, double ticks, double body, double age) {
        double u = Math.min(1, age / ticks), in = Math.max(0, (age - ticks) / ANCHOR_ENDS), a = BlockFx.turn(yaw + from + (to - from) * u), far = body + (r - body) * Math.min(1, age / 2) * (1 - in * in);
        double side = Math.signum(from - to), s = Math.sin(a), c = Math.cos(a);
        if (far - body < 0.4) return;
        double hangs = 0.75 - 0.35 * u * (1 - in);
        int links = Math.max(2, (int) ((far - body) / 0.3));
        for (int i = 0; i < links; i++) { // it lags behind its anchor, and hangs through
            double v = (i + 0.5) / links, d = body * 0.6 + (far - body * 0.6) * v, lag = -side * 0.22 * Math.sin(Math.PI * v) * (1 - in), b = a + lag, h = y + 1.1 + (hangs - 1.1) * v - 0.22 * Math.sin(Math.PI * v);
            boolean flat = i % 2 == 0;
            for (int e = -1; e <= 1; e += 2) {
                double off = 0.085 * e, ox = flat ? Math.cos(b) * off : 0, oz = flat ? -Math.sin(b) * off : 0;
                pen.box(RUST, x + Math.sin(b) * d + ox, h + (flat ? 0 : off), z + Math.cos(b) * d + oz, PIXEL, PIXEL, 0.3, b, 0, i, 1, false);
                pen.box(RUST, x + Math.sin(b) * (d + 0.13 * e), h, z + Math.cos(b) * (d + 0.13 * e), flat ? 0.2 : PIXEL, flat ? PIXEL : 0.2, PIXEL, b, 0, i + 3, 1, false);
            }
        }
        double h = y + Math.max(0.22, hangs);
        // Its shank along the chain, its stock across it, and two arms that curl back with a fluke on each.
        pen.box(RUST, x + s * (far + 0.35), h, z + c * (far + 0.35), 0.17, 0.17, 1.1, a, 0, 1, 1, false);
        pen.box(IRON, x + s * (far - 0.05), h, z + c * (far - 0.05), 0.16, 0.7, 0.16, a, 0, 2, 0.8, false);
        for (int e = -1; e <= 1; e += 2) {
            double[][] arm = {{0.2, 0.9, 0.9}, {0.5, 0.72, 0.4}, {0.63, 0.45, 0}};
            for (int k = 0; k < 3; k++) {
                double px = arm[k][0] * e, pz = far + arm[k][1];
                pen.box(k == 2 ? IRON : RUST, x + s * pz + c * px, h, z + c * pz - s * px, k == 2 ? 0.3 : 0.18, k == 2 ? 0.26 : 0.18, 0.44, a + (Math.PI / 2 - (k == 0 ? 0.3 : k == 1 ? 0.95 : 1.4)) * -e + (k == 2 ? 0.1 * e : 0), 0, 4 + k, k == 2 ? 0.85 : 1, false);
            }
        }
        if (in > 0) return;
        for (int i = 1; i < 12; i++) { // grit it drags up off the ground behind it
            double back = age - i * 0.45, w = back / ticks;
            if (back < 1) break;
            double b = BlockFx.turn(yaw + from + (to - from) * w);
            pen.cube(pen.dye.block(i), x + Math.sin(b) * (r + 0.4 * BlockFx.hash(i, 1)), y + 0.12 + 0.55 * Math.sin(i * 0.28) * BlockFx.hash(i, 2), z + Math.cos(b) * (r + 0.4 * BlockFx.hash(i, 1)), 0.26 - 0.017 * i, i, i + age * 0.2, i, false);
        }
    }

    /** An anchor that came down here and stands on its arms in the ground, with a few links of its chain by it and a light at its ring. */
    static void moored(FxPen pen, double x, double y, double z, double yaw, double age) {
        double a = BlockFx.turn(yaw), s = Math.sin(a), c = Math.cos(a), h = y + 1.6 * Math.max(0, 1 - age / 4) * Math.max(0, 1 - age / 4);
        pen.box(RUST, x, h + 0.75, z, 0.2, 1.5, 0.2, a, 0, 1, 1, false);
        pen.box(IRON, x, h + 1.25, z, 0.95, 0.15, 0.15, a, 0, 2, 0.8, false);
        for (int e = -1; e <= 1; e += 2) {
            pen.box(RUST, x + c * 0.28 * e, h + 0.12, z - s * 0.28 * e, 0.46, 0.2, 0.2, a, 0, 3, 1, false);
            pen.box(RUST, x + c * 0.56 * e, h + 0.3, z - s * 0.56 * e, 0.18, 0.36, 0.18, a, 0, 4, 1, false);
            pen.box(IRON, x + c * 0.54 * e, h + 0.52, z - s * 0.54 * e, 0.28, 0.12, 0.26, a, 0, 5, 0.9, false);
        }
        pen.cube("block/sea_lantern", x, h + 1.62 + 0.03 * Math.sin(age * 0.1), z, 0.2, a + age * 0.04, 0.6, 1, true);
        for (int i = 0; i < 5; i++) pen.box(RUST, x + s * (0.25 + 0.2 * i) + 0.05 * Math.sin(i * 2), y + 0.05, z + c * (0.25 + 0.2 * i), i % 2 == 0 ? 0.15 : 0.06, 0.06, 0.2, a + 0.3 * Math.sin(i * 1.7), 0, i, 1, false);
    }

    /** One barrel on its side, rolling the way it goes. */
    static void barrel(FxPen pen, double x, double y, double z, double yaw, double speed, double age) {
        double a = BlockFx.turn(yaw), r = 0.5, roll = age * speed / r, hop = 0.12 * Math.abs(Math.sin(age * speed * 1.4)), h = y + r + hop, across = Math.cos(a), along = -Math.sin(a);
        for (int k = 0; k < 2; k++) { // two of them an eighth of a turn apart are as round as blocks get
            double turn = roll + k * Math.PI / 4;
            pen.box("block/barrel_side", x, h, z, 0.62, 0.78, 0.78, a, turn, 0, 1, false);
            for (int e = -1; e <= 1; e += 2) {
                pen.box("block/barrel_side", x + across * 0.4 * e, h, z + along * 0.4 * e, 0.2, 0.68, 0.68, a, turn, 1, 0.94, false);
                pen.box(RUST, x + across * 0.31 * e, h, z + along * 0.31 * e, PIXEL * 1.4, 0.81, 0.81, a, turn, 2, 1, false);
                pen.box("block/barrel_top", x + across * 0.49 * e, h, z + along * 0.49 * e, PIXEL * 0.7, 0.58, 0.58, a, turn, 0, 1, false);
            }
        }
        for (int i = 0; i < 7; i++) {
            double t = (age + i * 1.3) % 9, own = BlockFx.hash(i, (int) ((age + i * 1.3) / 9));
            if (age > t) BlockFx.thrown(pen, Dye.SAND == pen.dye ? "block/sand" : "block/spruce_planks", x - Math.sin(a) * (speed * t + 0.4) + across * (own - 0.5), y, z - Math.cos(a) * (speed * t + 0.4) + along * (own - 0.5), 0, 0.1 + 0.08 * own, 0, 0.13, t, 1, i);
        }
    }

    static void staves(FxPen pen, double x, double y, double z, double yaw, double age, int seed) {
        Random n = new Random(seed * 41L + 5);
        double a = BlockFx.turn(yaw), left = Math.min(1, (STAVE_TICKS - age) / 8);
        for (int i = 0; i < 12; i++) { // long boards, that turn over and lie flat
            double way = i * 2.39996 + n.nextDouble() * 0.6, out = 0.06 + 0.09 * n.nextDouble(), up = 0.2 + 0.16 * n.nextDouble(), lands = up / 0.028, t = Math.min(age, lands), turn = 0.2 + 0.2 * n.nextDouble();
            double h = 0.3 * (1 - t / lands) + up * t - 0.028 * t * t, pitch = age < lands ? t * turn : Math.rint(lands * turn / Math.PI) * Math.PI;
            pen.box("block/barrel_side", x + Math.sin(way) * (0.3 + out * t), y + h + PIXEL, z + Math.cos(way) * (0.3 + out * t), 0.22 * left, 1.4 * PIXEL * left, 0.8 * left, a + i * 1.3, pitch, i, 1, false);
        }
        for (int i = 0; i < 26; i++) {
            double way = n.nextDouble() * 6.28, out = 0.05 + 0.1 * n.nextDouble();
            BlockFx.thrown(pen, i % 6 == 0 ? RUST : "block/spruce_planks", x, y + 0.4, z, Math.sin(way) * out, 0.14 + 0.2 * n.nextDouble(), Math.cos(way) * out, 0.12 + 0.12 * n.nextDouble(), age, 12 + 8 * n.nextDouble(), i);
        }
        for (int i = 0; i < 6; i++) BlockFx.puff(pen, "block/sand", x, y, z, Math.sin(i * 1.05), 0.4, Math.cos(i * 1.05), 0.4, age, 14, i);
    }

    // ---- the hills ------------------------------------------------------------------------------------------

    /** Rolled up tight: slates that overlap all round it, with gold in the cracks between them. */
    static void slateBall(FxPen pen, double x, double y, double z, double yaw, double high, double speed, double age) {
        double a = BlockFx.turn(yaw), r = high / 2, roll = age * speed / r, h = y + r, s = Math.sin(a), c = Math.cos(a);
        BlockFx.ball(pen, ORE, x, h, z, high * 0.8, a, roll, false);
        for (int row = -2; row <= 2; row++) { // rows of plates round it, as on its back; fewer towards its sides
            double lat = row * 0.52, round = Math.cos(lat) * r * 0.9, px = Math.sin(lat) * r * 0.86;
            int each = Math.abs(row) == 2 ? 6 : 9;
            for (int i = 0; i < each; i++) {
                double at = roll + (i + (row & 1) * 0.5) * 2 * Math.PI / each, up = Math.cos(at) * round, on = Math.sin(at) * round, w = high * (Math.abs(row) == 2 ? 0.24 : 0.27);
                pen.box((i * 3 + row & 3) == 0 ? STONE : SLATE, x + c * px + s * on, h + up, z - s * px + c * on, w, high * 0.13, 2 * Math.PI * round / each * 0.98, a, at + 0.2, i * 5 + row, 1 - 0.05 * (i % 3), false);
            }
        }
        for (int i = 0; i < 16; i++) { // stones it throws up behind
            double t = (age + i * 0.7) % 11, own = BlockFx.hash(i, (int) ((age + i * 0.7) / 11)), back = speed * t + r * 0.5, side = (own - 0.5) * high;
            if (age > t) BlockFx.thrown(pen, pen.dye.block(i), x - s * back + c * side, y, z - c * back - s * side, 0, 0.13 + 0.16 * own, 0, 0.14 + 0.2 * own, t, 1, i);
        }
    }

    /** One slate spins through the air to (dx, dy, dz) from here in {@code flies} ticks, and stands in the ground there. */
    static void slate(FxPen pen, double x, double y, double z, double dx, double dy, double dz, double flies, double sticks, double age, int seed) {
        double u = Math.min(1, age / flies), way = Math.atan2(dx, dz), left = Math.min(1, (flies + sticks - age) / 7);
        if (left <= 0) return;
        double px = x + dx * u, py = y + dy * u * u, pz = z + dz * u;
        if (u < 1) {
            for (int k = 0; k < 2; k++) pen.box(SLATE, px, py, pz, 0.92, 2 * PIXEL, 0.92, way + age * 0.9 + k * Math.PI / 4, 0.12, seed, 1, false);
            pen.box(ORE, px, py - 1.4 * PIXEL, pz, 0.4, PIXEL, 0.4, way + age * 0.9, 0.12, seed, 1, false);
            for (int i = 1; i < 7; i++) {
                double v = u - i * 0.055;
                if (v > 0) pen.cube(Dye.STEEL.tone(i % 2), x + dx * v, y + dy * v * v, z + dz * v, (0.2 - 0.025 * i), way, 0, i, false);
            }
            return;
        }
        double on = age - flies, shake = 0.3 * Math.sin(on * 1.9) * Math.exp(-on * 0.25);
        for (int k = 0; k < 2; k++) pen.box(SLATE, px, py + 0.25 * left, pz, 0.8 * left, 0.95 * left, 2 * PIXEL, way + 0.02 * k, 0.45 + shake, seed + k, 1 - 0.06 * k, false);
        for (int i = 0; i < 9; i++) {
            double b = i * 0.7 + seed, own = BlockFx.hash(i, seed);
            BlockFx.thrown(pen, pen.dye.block(i), px, py, pz, Math.sin(b) * 0.07, 0.12 + 0.14 * own, Math.cos(b) * 0.07, 0.14 + 0.12 * own, on, 8, i);
        }
    }

    /** Rocks of all sizes roll out from the middle, and break up where a stone stops them or where they end. */
    static void rocks(FxPen pen, double x, double y, double z, double r0, double r1, double ticks, double age, int seed) {
        Random n = new Random(seed * 23L + 7);
        int all = (int) (r1 * 3);
        for (int i = 0; i < all; i++) {
            double a = i * 2 * Math.PI / all + (n.nextDouble() - 0.5) * 0.2, big = 0.45 + 0.75 * n.nextDouble() * n.nextDouble(), late = 3.5 * n.nextDouble(), hops = 0.5 + 0.5 * n.nextDouble(), end = r1;
            while (end > r0 && BlockFx.shut(pen, a, end)) end -= 0.5; // as far as the way is open
            double speed = (r1 - r0) / ticks, t = age - late, far = r0 + speed * t, over = t - (end - r0) / speed;
            if (t <= 0) continue;
            String block = i % 4 == 0 ? STONE : pen.dye.block(i);
            if (over < 0) {
                double hop = hops * 0.9 * Math.abs(Math.sin(far * 0.9 + i)) * Math.min(1, t / 3);
                for (int k = 0; k < 2; k++) pen.box(block, x + Math.sin(a) * far, y + big * 0.5 + hop, z + Math.cos(a) * far, big, big * 0.86, big * 0.86, a + k * 0.8, far / (big * 0.55) + k * 0.7, i, 1, false);
                BlockFx.puff(pen, pen.dye.tone(0), x + Math.sin(a) * (far - 0.8), y, z + Math.cos(a) * (far - 0.8), 0, 0.3, 0, 0.35, (age * 1.3 + i) % 7, 7, i);
            } else for (int k = 0; k < 5; k++) {
                double b = k * 1.26 + i, own = BlockFx.hash(i, k);
                BlockFx.thrown(pen, block, x + Math.sin(a) * end, y + 0.2, z + Math.cos(a) * end, Math.sin(b) * 0.07, 0.12 + 0.16 * own, Math.cos(b) * 0.07, big * (0.25 + 0.3 * own), over, 5 + 6 * own, i + k);
            }
        }
    }
}
