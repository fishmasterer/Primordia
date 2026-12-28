package dev.primordia.core.arena;

import dev.primordia.core.arena.ArenaThing.Kind;

/** The Broken Ship: a beach in a ring of older wrecks, under a sea that stands up round it like a wall. */
final class ShipLand {
    private ShipLand() {}

    private static final String PLANK = "spruce_planks", DARK = "dark_oak_planks", FRAME = "stripped_spruce_log";
    /** The highest block of the sea at low water, and how many higher the tide brings it. */
    static final int SEA = -2, TIDE = 2;
    private static final int[][] BARRELS = {{-15, 8}, {-14, 9}, {5, 9}, {19, 11}, {8, -8}, {-22, -2}, {26, 3}};

    /** One half of the ship: where it broke, the way it points, how long, wide and tall it is, and how far it leans. */
    private record Hull(double x, double z, double turn, int longs, double wide, double tall, boolean bow, double lean) {
        double[] at(double along, double side, double up) {
            double s = side * Math.cos(lean) - up * Math.sin(lean), u = side * Math.sin(lean) + up * Math.cos(lean);
            return new double[]{x + along * Math.cos(turn) - s * Math.sin(turn), u - 1, z + along * Math.sin(turn) + s * Math.cos(turn)};
        }
    }

    private static final Hull STERN = new Hull(-7, -17, Math.toRadians(192), 29, 8.5, 9, false, 0.08), BOW = new Hull(11, -19, Math.toRadians(-12), 29, 8, 9, true, -0.1);

    static void lay(ArenaCanvas c, ArenaPlan.Layout out) {
        out.apexZ = 4;
        out.startZ = 36;
        c.land((x, z) -> {
            double d = Math.hypot(x, z), h = 0.6 + (z - 4) * 0.045 + (x + 6) * -0.03 + c.noise(x, z, 0.08, 1) * 3 - 1.5;
            if (z < -9) h -= (-9 - z) * 0.17;
            for (int[] b : new int[][]{{3, -14, 8}, {22, 1, 7}, {-15, -8, 7}}) h = Math.max(h, 1.4 - Math.pow(Math.hypot(x - b[0], z - b[1]) / b[2], 3));
            if (Math.hypot(x / 2.4, z - out.startZ) < 8) h = Math.max(h, 1);
            if (d > 46) h -= (d - 46) * 0.6;
            return Math.max(-9, h);
        }, (x, y, z) -> y < SEA ? c.noise(x, z, 0.3, 2) > 0.6 ? "gravel" : "sand" : "sand", "sand", "sandstone");
        hull(c, STERN);
        hull(c, BOW);
        masts(c, out);
        guns(c, out);
        for (int i = 0; i < BARRELS.length; i++) {
            int[] b = BARRELS[i];
            int y = c.ground(b[0], b[1]);
            c.set(b[0], y, b[1], "barrel[facing=up]");
            out.add(Kind.BARREL, b[0], y, b[1], 1, 0, i < 4 ? 1 : i - 2);
        }
        wreckage(c);
        wreck(c, -56, -4, 1.4, 34, 9, 20);
        wreck(c, 54, -14, 1.9, 36, 11, 24);
        wreck(c, 4, -62, 0.2, 34, 10, 22);
        for (int[] r : new int[][]{{-42, 26, 6}, {44, 24, 6}, {-30, 45, 5}, {31, 46, 5}, {0, 57, 7}})
            c.ball(r[0], c.ground(r[0], r[1]), r[1], r[2], r[2] * 0.9, 0.3, false, (x, y, z) -> c.noise(x + y, z, 0.4, 3) > 0.6 ? "mossy_cobblestone" : "stone");
        sea(c);
        out.add(Kind.TIDE, 0, SEA, 0, ArenaPlan.RADIUS, 0, 1);
    }

    private static void put(ArenaCanvas c, double[] p, String block) {
        c.set((int) Math.round(p[0]), (int) Math.round(p[1]), (int) Math.round(p[2]), block);
    }

    private static void hull(ArenaCanvas c, Hull h) {
        String rib = ArenaCanvas.along(FRAME, 0, 1, 0);
        for (double i = 1; i < h.longs; i += 0.5) {
            double t = i / h.longs, wide = Math.max(0.6, h.wide * (1 - (h.bow ? Math.pow(t, 2.6) : t > 0.8 ? 0.15 : 0)));
            double tall = h.tall + (h.bow ? 2.2 * t * t : t > 0.62 ? 3.4 : 0);
            for (double k = -Math.ceil(wide) - 1; k <= wide + 1; k += 0.5) for (double y = 0; y <= tall; y += 0.5) {
                double half = wide * Math.min(1, 0.35 + Math.pow(y / h.tall, 0.6) * 0.75);
                if (Math.abs(k) > half + 0.3) continue;
                boolean skin = Math.abs(k) > half - 0.75 || y < 0.8, deck = Math.abs(y - h.tall + 1) < 0.3, cabin = !h.bow && t > 0.62 && Math.abs(y - h.tall - 2.2) < 0.3, back = i > h.longs - 0.8;
                boolean frame = (int) i % 3 == 0;
                if (!(skin || deck || cabin || back)) continue;
                if (i < 2.6 + 1.6 * c.noise(k * 3, y * 3, 0.5, 4) && !frame) continue; // where it broke
                if (skin && !deck && y > 0.8 && !frame && c.noise(i + k, y * 1.3, 0.42, 5) > 0.74) continue; // holes to come in by
                put(c, h.at(i, k, y), y > h.tall - 0.6 && skin || Math.abs(y - h.tall * 0.45) < 0.3 && skin ? DARK : frame && skin ? rib : PLANK);
            }
        }
        for (double k = -1; k <= 1; k++) for (double y = 0; y < h.tall; y++) for (int s = 0; s < 3; s++) {
            // A slope of fallen planks from the sand up to the deck, at the break.
            double along = 1 + y * 1.6 + s * 0.5;
            put(c, h.at(along - 1.5, k + (h.bow ? 2 : -2), y - 0.5), DARK);
        }
    }

    private static void masts(ArenaCanvas c, ArenaPlan.Layout out) {
        double[] foot = STERN.at(9, 0, STERN.tall - 1);
        int x = (int) Math.round(foot[0]), y = (int) Math.round(foot[1]), z = (int) Math.round(foot[2]);
        for (int h = 0; h < 30; h++) {
            c.disc(x, y + h, z, h < 18 ? 1 : 0, ArenaCanvas.along(FRAME, 0, 1, 0));
            if (h > 0) for (int s = 0; s < 2; s++) c.set(x, y + h, z + (h < 18 ? 2 : 1), "ladder[facing=south]");
        }
        c.disc(x, y + 18, z, 2.4, DARK);
        c.set(x, y + 18, z + 2, "ladder[facing=south]");
        c.trunk("spruce_log", x - 10, y + 24, z, x + 10, y + 24, z, 0.3, 0.3);
        for (int s = -9; s <= 9; s++) for (int d = 1; d < 12; d++) {
            if (d > 8 && Math.floorMod(s * 7 + d * 3, 4) != 0 || c.noise(s, d, 0.6, 6) > 0.72) continue;
            c.fill(x + s, y + 24 - d, z + 1 + (d > 2 && d < 9 ? 1 : 0), s % 5 == 0 ? "light_gray_wool" : "white_wool");
        }
        out.add(Kind.MAST, x, y, z, 30, 0, 1);
        // The other one is down already: a way up from the sand to the bow's deck.
        double[] top = BOW.at(11, 0, BOW.tall);
        c.trunk(FRAME, top[0], top[1], top[2], 6, 0, -1, 1.4, 1);
    }

    private static void guns(ArenaCanvas c, ArenaPlan.Layout out) {
        double[] a = STERN.at(6, 5, STERN.tall), b = BOW.at(7, 5, BOW.tall);
        int[][] spots = {{16, 99, 8, 90}, {(int) Math.round(a[0]), (int) Math.round(a[1]), (int) Math.round(a[2]), 0}, {-19, 99, 13, 270}, {(int) Math.round(b[0]), (int) Math.round(b[1]), (int) Math.round(b[2]), 0}};
        for (int i = 0; i < spots.length; i++) {
            int[] s = spots[i];
            int y = s[1] == 99 ? c.ground(s[0], s[2]) : s[1], dx = s[3] == 90 ? -1 : s[3] == 270 ? 1 : 0, dz = s[3] == 0 ? 1 : 0;
            for (int w = -1; w <= 1; w++) for (int l = -1; l <= 2; l++) for (int h = 0; h < 3; h++) c.set(s[0] + dx * l + dz * w, y + h, s[2] + dz * l + dx * w, ArenaCanvas.AIR);
            for (int w = -1; w <= 1; w++) for (int l = -1; l <= 1; l++) c.fill(s[0] + dx * l + dz * w, y - 1, s[2] + dz * l + dx * w, s[1] == 99 ? "sand" : DARK);
            String barrel = ArenaCanvas.along("polished_basalt", dx, 0, dz);
            c.set(s[0], y, s[2], "dark_oak_slab[type=top]");
            for (int l = -1; l <= 1; l++) c.set(s[0] + dx * l, y + 1, s[2] + dz * l, l == 1 ? "blackstone_wall[up=true]" : barrel);
            c.set(s[0] + dx, y + 1, s[2] + dz, barrel);
            out.add(Kind.CANNON, s[0], y, s[2], 3, s[3], Math.max(1, i));
        }
    }

    private static void wreckage(ArenaCanvas c) {
        for (int i = 0; i < 34; i++) {
            double a = c.roll(0, Math.PI * 2), r = c.roll(9, 44), turn = c.roll(0, Math.PI);
            int x = (int) (Math.cos(a) * r), z = (int) (Math.sin(a) * r), n = 1 + c.dice.nextInt(3);
            if (z > 26 || Math.hypot(x, z - 4) < 9) continue;
            for (int k = -n; k <= n; k++) {
                int px = (int) Math.round(x + Math.cos(turn) * k), pz = (int) Math.round(z + Math.sin(turn) * k), y = c.ground(px, pz);
                if (y < 4) c.fill(px, y, pz, "spruce_slab[type=bottom]");
            }
        }
    }

    /** The ribs of an older, bigger ship. */
    private static void wreck(ArenaCanvas c, double cx, double cz, double turn, int longs, double wide, double tall) {
        double cos = Math.cos(turn), sin = Math.sin(turn), bx = cx - cos * longs / 2, bz = cz - sin * longs / 2;
        c.trunk(FRAME, bx, -7, bz, bx + cos * longs, -7, bz + sin * longs, 1.4, 1.4);
        c.trunk(FRAME, bx + cos * longs, -7, bz + sin * longs, bx + cos * (longs + 8), tall, bz + sin * (longs + 8), 1.5, 0.8);
        for (int i = 1; i < longs; i += 3) for (int s = -1; s <= 1; s += 2) {
            double w = wide * (1 - Math.pow((double) i / longs, 3) * 0.8), top = (i * 7 + s) % 5 == 0 ? 0.55 : 1, px = bx + cos * i, py = -7, pz = bz + sin * i;
            for (int t = 1; t <= 8; t++) {
                double a = t / 8.0 * top, side = s * w * Math.sin(a * 1.5), nx = bx + cos * i - sin * side, ny = -7 + (tall + 7) * Math.pow(a, 1.6), nz = bz + sin * i + cos * side;
                c.trunk(FRAME, px, py, pz, nx, ny, nz, 0.8, 0.8);
                if (t <= 4 && (i * 5 + s) % 7 != 0) c.beam(nx, ny, nz, nx + cos * 3, ny, nz + sin * 3, 0.6, 0.6, (x, y, z) -> PLANK);
                px = nx;
                py = ny;
                pz = nz;
            }
        }
    }

    private static void sea(ArenaCanvas c) {
        for (int x = -ArenaPlan.HALF; x < ArenaPlan.HALF; x++) for (int z = -ArenaPlan.HALF; z < ArenaPlan.HALF; z++) {
            for (int y = SEA; y > ArenaPlan.LOW && c.free(x, y, z); y--) c.set(x, y, z, "water");
            double d = Math.hypot(x, z), a = Math.atan2(z, x), inner = 72 + 1.5 * Math.sin(a * 9);
            if (d < inner - 4) continue;
            // The wall of water: it leans in at the top, where it is white.
            double tall = 25 + 5 * Math.sin(a * 5 + 1) + 3 * Math.sin(a * 13);
            for (int y = SEA + 1; y < tall; y++) {
                double t = y / tall, edge = inner - 4 * Math.max(0, t - 0.55) * 2.2;
                if (d < edge || d > edge + 4) continue;
                boolean foam = t > 0.86 && c.noise(x + z, y, 0.6, 7) > 0.35 || t > 0.95;
                c.fill(x, y, z, foam ? "snow_block" : c.noise(x + z, y, 0.22, 8) < t - 0.05 ? "light_blue_concrete_powder" : c.noise(x + z, y, 0.3, 9) > 0.35 + t * 1.2 ? "blue_concrete_powder" : "cyan_concrete_powder");
            }
        }
    }
}
