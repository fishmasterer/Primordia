package dev.primordia.core.arena;

import dev.primordia.core.arena.ArenaThing.Kind;

/** The Breaking Lake: ice over deep water in a bowl of cliffs, with a shelf of snow along the back of it. */
final class LakeLand {
    private LakeLand() {}

    private static final int DEEP = -9;
    /** Where the ice is already cracked: x, z and how far it reaches. */
    private static final int[][] THIN = {{8, 8, 6}, {-14, 5, 5}, {0, -24, 5}, {20, -10, 4}};
    /** Pillars of ice: x, z, how tall and how wide. */
    private static final int[][] PILLARS = {{-13, -14, 12, 2}, {14, -19, 14, 2}, {24, 6, 11, 2}, {-26, -8, 14, 2}, {-22, 18, 10, 2}, {12, 21, 9, 2}};
    private static final int[][] POOLS = {{37, 20}, {-39, 9}};
    private static final int POOL = 4;
    /** The shelf: how high it hangs, and the part of it each fall brings down. */
    private static final int SHELF = 17;
    private static final int[] SHELVES = {-18, 0, 18};

    /** How far the ice reaches this way. */
    private static double shore(double x, double z) {
        double a = Math.atan2(z, x);
        return 34 + 2.4 * Math.sin(3 * a) + 1.6 * Math.sin(5 * a + 1);
    }

    private static double pool(double x, double z) {
        double d = 99;
        for (int[] p : POOLS) d = Math.min(d, Math.hypot(x - p[0], z - p[1]));
        return d;
    }

    static void lay(ArenaCanvas c, ArenaPlan.Layout out) {
        out.startZ = 38;
        c.land((x, z) -> {
            double d = Math.hypot(x, z), e = shore(x, z);
            if (d < e) return DEEP;
            double k = Math.min(1, (d - e) / 5), flat = Math.min(1, Math.min(Math.abs(pool(x, z) - 3) / 6, Math.hypot(x / 2.4, z - out.startZ) / 7));
            double h = 1 + k * flat * (0.6 + c.noise(x, z, 0.13, 1) * 1.6);
            if (pool(x, z) < 7) h = 1;
            if (z < -14 && d > e + 4) { // the cliffs behind come right down to the ice
                double o = d - e + 5 * c.noise(x, z, 0.13, 2) - 2.5, f = Math.min(1, (-z - 14) / 9.0);
                h += f * (o < 5 ? 0 : o < 10 ? 13 + 4 * c.noise(x, z, 0.09, 3) : 25 + 10 * c.noise(x, z, 0.07, 4));
            }
            if (d > 53) h += Math.min(38, Math.pow(d - 53, 1.35) * (0.7 + c.noise(x, z, 0.06, 5)));
            return h;
        }, (x, y, z) -> y < 0 ? "gravel" : c.noise(x, z, 0.2, 6) > 0.8 && y > 14 ? "packed_ice" : "snow_block", "snow_block", "packed_ice");
        ice(c);
        for (int[] t : THIN) out.add(Kind.THIN_ICE, t[0], 0, t[1], t[2], 0, 1);
        for (int i = 0; i < PILLARS.length; i++) {
            int[] p = PILLARS[i];
            pillar(c, p[0], p[1], p[2], p[3]);
            out.add(Kind.PILLAR, p[0], 0, p[1], p[3] + 1, 0, 1);
        }
        shelf(c);
        for (int i = 0; i < SHELVES.length; i++) out.add(Kind.SHELF, SHELVES[i], SHELF, (int) -shore(SHELVES[i], -30) + 6, 8, 0, new int[]{2, 1, 3}[i]);
        for (int[] p : POOLS) {
            spring(c, p[0], p[1]);
            out.add(Kind.HOT_POOL, p[0], -1, p[1], POOL, 0, 1);
        }
        ribs(c);
        for (int i = 0; i < 90; i++) {
            double a = c.roll(0, Math.PI * 2), r = c.roll(44, 78);
            int x = (int) (Math.cos(a) * r), z = (int) (Math.sin(a) * r);
            if (pool(x, z) < 9 || Math.abs(x) < 26 && z > 20 && r < 50 || z < -20 && r < 54) continue;
            spruce(c, x, c.ground(x, z), z, c.dice.nextInt(7) + 9);
        }
        c.plants(3, "snow_block", (x, z) -> pool(x, z) < 7 || Math.hypot(x, z) < shore(x, z) ? 1 : 0, "snow[layers=1]", "snow[layers=2]", "snow[layers=1]");
    }

    private static void ice(ArenaCanvas c) {
        for (int x = -42; x <= 42; x++) for (int z = -42; z <= 42; z++) {
            double d = Math.hypot(x, z), e = shore(x, z);
            if (d >= e) continue;
            for (int y = DEEP; y < -1; y++) c.fill(x, y, z, "water");
            double thin = 9;
            for (int[] t : THIN) thin = Math.min(thin, Math.hypot(x - t[0], z - t[1]) / t[2]);
            boolean crack = thin < 1.7 && Math.abs(c.noise(x, z, 0.55, 7) - 0.5) < 0.06;
            double n = c.noise(x, z, 0.17, 8);
            c.set(x, -1, z, d > e - 2 || c.noise(x, z, 0.3, 9) > 0.86 && thin > 1.2 ? "snow_block" : crack ? "light_blue_stained_glass" : thin < 1 ? "ice" : n < 0.42 ? "packed_ice" : "blue_ice");
            if (thin > 1.15) c.set(x, -2, z, "packed_ice"); // two thick, but one over the cracks
        }
    }

    private static void pillar(ArenaCanvas c, int px, int pz, int tall, double wide) {
        for (int y = -2; y < tall; y++) {
            double t = (double) y / tall, r = wide * (1.15 - 0.75 * t * t);
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++)
                if (Math.hypot(x + 0.1 * y * (px > 0 ? 0.6 : -0.6), z) <= r + 0.15) c.set(px + x, y, pz + z, c.noise(px + x + y, pz + z, 0.5, 10) > 0.62 ? "blue_ice" : "packed_ice");
        }
    }

    /** Snow hanging out from the cliffs over the back of the lake, with icicles under it. */
    private static void shelf(ArenaCanvas c) {
        for (int x = -32; x <= 32; x++) for (int z = -48; z < -14; z++) {
            double d = Math.hypot(x, z), over = shore(x, z) - d;
            double reach = 5 + 2.5 * c.noise(x, 3, 0.3, 11) + Math.sin(x * 0.35);
            if (over > reach || over < -12) continue;
            boolean lip = over > reach - 1.6;
            for (int y = SHELF; y < SHELF + (lip ? 1 : 2 + (int) (2.5 * c.noise(x, z, 0.2, 12))); y++) c.fill(x, y, z, "snow_block");
            if (over > 1 && c.dice.nextInt(4) == 0) {
                int n = 1 + c.dice.nextInt(4);
                for (int y = 1; y <= n; y++) c.fill(x, SHELF - y, z, y == n ? "ice" : "packed_ice");
            }
        }
    }

    private static void spring(ArenaCanvas c, int px, int pz) {
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            double d = Math.hypot(x, z);
            if (d > 6.2) continue;
            for (int y = 1; y < 12; y++) c.set(px + x, y, pz + z, ArenaCanvas.AIR);
            for (int y = -4; y < -1; y++) c.set(px + x, y, pz + z, "tuff");
            if (d <= POOL) {
                c.set(px + x, -2, pz + z, d < 1.5 ? "magma_block" : "orange_terracotta");
                c.set(px + x, -1, pz + z, d <= POOL - 1 ? "water" : "calcite");
                c.set(px + x, 0, pz + z, d <= POOL - 1 ? "water" : ArenaCanvas.AIR);
                if (d > POOL - 1) c.set(px + x, 0, pz + z, "calcite");
            } else {
                c.set(px + x, -1, pz + z, "calcite");
                c.set(px + x, 0, pz + z, d < POOL + 1.4 ? "yellow_terracotta" : "gravel");
            }
        }
    }

    /** What is left of something far bigger, arching over the lake out of the ice behind it. */
    private static void ribs(ArenaCanvas c) {
        for (int i = 0; i < 4; i++) {
            double z = -30 - i * 9, wide = 32 - i * 2, tall = 32 + 5 * Math.sin(i * 0.8 + 0.8);
            for (int s = -1; s <= 1; s += 2) {
                int last = i == 1 && s == 1 ? 7 : 15;
                for (int k = 0; k < last; k++) {
                    double a = k * Math.PI / 30, b = (k + 1) * Math.PI / 30;
                    c.beam(s * wide * Math.cos(a), -2 + tall * Math.sin(a), z, s * wide * Math.cos(b), -2 + tall * Math.sin(b), z, 1.3, 1.2, (x, y, q) -> "bone_block");
                }
            }
        }
        c.beam(0, 33, -24, 0, 36, -64, 2, 2, (x, y, q) -> "bone_block");
    }

    static void spruce(ArenaCanvas c, int x, int y, int z, int tall) {
        if (y + tall > ArenaPlan.HIGH - 2) return;
        for (int h = 0; h < tall; h++) c.set(x, y + h, z, "spruce_log[axis=y]");
        for (int h = 2; h < tall + 2; h++) {
            double r = Math.max(0.6, (tall + 2 - h) * 0.36 * (h % 2 == 1 ? 1 : 0.7));
            int q = (int) Math.ceil(r);
            for (int dx = -q; dx <= q; dx++) for (int dz = -q; dz <= q; dz++) if (Math.hypot(dx, dz) <= r + 0.2) c.fill(x + dx, y + h, z + dz, "spruce_leaves[persistent=true]");
        }
    }
}
