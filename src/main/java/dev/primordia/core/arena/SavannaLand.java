package dev.primordia.core.arena;

import dev.primordia.core.arena.ArenaThing.Kind;

/** The Burning Savanna: dry grass that burns once, a waterhole, and a high rock with shade under it. */
final class SavannaLand {
    private SavannaLand() {}

    private static final int[][] HOLES = {{19, 12, 7}, {-23, -14, 5}};
    /** Patches of long dry grass. */
    private static final int[][] GRASS = {{-16, 12, 9}, {3, -19, 8}, {27, -8, 8}, {-32, 4, 8}, {4, 18, 6}, {-6, -33, 7}, {31, 27, 8}};
    private static final int[][] HUTS = {{-12, -4}, {14, -9}, {-27, 22}, {35, 8}};

    static void lay(ArenaCanvas c, ArenaPlan.Layout out) {
        c.land((x, z) -> {
            double d = Math.hypot(x, z), h = (c.noise(x, z, 0.08, 1) * 2.8 - 1.1) * ArenaCanvas.calm(out, x, z);
            for (int[] p : HOLES) {
                double q = Math.hypot(x - p[0], z - p[1]) + c.noise(x, z, 0.4, 2) * 1.4;
                h = q < p[2] ? -(1 - q / p[2]) * 5 - 0.6 : q < p[2] + 5 ? Math.min(h, (q - p[2]) * 0.4) : h;
            }
            return d > 52 ? h + Math.pow(d - 52, 1.12) * (0.2 + 0.7 * c.noise(x, z, 0.05, 3)) : h;
        }, (x, y, z) -> hole(x, z) < 1.4 ? "packed_mud" : c.noise(x, z, 0.2, 4) > 0.68 ? "coarse_dirt" : "grass_block", "dirt", "stone");
        for (int[] p : HOLES) {
            for (int x = -p[2] - 2; x <= p[2] + 2; x++) for (int z = -p[2] - 2; z <= p[2] + 2; z++) for (int y = -2; y > -8 && c.free(p[0] + x, y, p[1] + z); y--) c.set(p[0] + x, y, p[1] + z, "water");
            out.add(Kind.WATERHOLE, p[0], -2, p[1], p[2], 0, p[0] > 0 ? 1 : 3);
        }
        rock(c, out);
        for (int[] h : HUTS) mound(c, h[0], c.ground(h[0], h[1]), h[1]);
        for (int i = 0; i < 40; i++) {
            double a = c.roll(0, Math.PI * 2), r = i < 9 ? c.roll(28, 46) : c.roll(52, 84);
            int x = (int) (Math.cos(a) * r), z = (int) (Math.sin(a) * r);
            if (z < -20 && Math.abs(x) < 46 && r < 66 || Math.hypot(x / 2.0, z - out.startZ) < 9 || hole(x, z) < 1.5) continue;
            acacia(c, x, c.ground(x, z), z, 7 + i % 3 * 2);
        }
        for (int i = 0; i < GRASS.length; i++) {
            int[] p = GRASS[i];
            for (int x = -p[2]; x <= p[2]; x++) for (int z = -p[2]; z <= p[2]; z++) {
                if (Math.hypot(x, z) > p[2] - 2 * c.noise(x, z, 0.4, 5) || hole(p[0] + x, p[1] + z) < 1.4) continue;
                int y = c.ground(p[0] + x, p[1] + z);
                if (y > 4 || !c.free(p[0] + x, y, p[1] + z)) continue;
                c.set(p[0] + x, y - 1, p[1] + z, "grass_block");
                c.set(p[0] + x, y, p[1] + z, "tall_grass[half=lower]");
                c.set(p[0] + x, y + 1, p[1] + z, "tall_grass[half=upper]");
            }
            out.add(Kind.DRY_GRASS, p[0], 0, p[1], p[2], 0, 1);
        }
        c.plants(3, "grass_block", (x, z) -> Math.hypot(x - out.apexX, z - out.apexZ) < 6 ? 1 : 0, "short_grass");
    }

    /** How far from the nearest waterhole's middle, 1 at its edge. */
    private static double hole(double x, double z) {
        double d = 9;
        for (int[] p : HOLES) d = Math.min(d, Math.hypot(x - p[0], z - p[1]) / p[2]);
        return d;
    }

    private static void rock(ArenaCanvas c, ArenaPlan.Layout out) {
        ArenaCanvas.Brush rock = (x, y, z) -> c.noise(x, z + y * 1.5, 0.22, 6) > 0.62 ? "terracotta" : c.noise(x + y, z, 0.4, 7) > 0.35 ? "granite" : "packed_mud";
        c.ball(26, -2, -46, 17, 24, 0.1, true, rock);
        c.ball(42, -2, -38, 12, 15, 0.1, true, rock);
        c.ball(10, -2, -52, 13, 15, 0.1, true, rock);
        for (int i = 0; i <= 40; i++) { // the long slab out over the floor
            double t = i / 40.0;
            c.ball(28 - 38 * t, 15 + 5 * t, -42 + 16 * t, 7 - 2.4 * t, 2.6 - 0.8 * t, 0.05, true, rock);
        }
        for (int y = -3; y < 19; y++) {
            c.ball(-32 + c.noise(y, 1, 0.5, 8) * 3, y, -24, 3.4 - Math.abs(y - 9) * 0.08, 1.4, 0.05, true, rock);
            c.ball(-13 + c.noise(y, 4, 0.5, 9) * 2, y, -29, 3, 1.4, 0.05, true, rock);
        }
        c.beam(-32, 19, -24, -13, 20, -29, 2.6, 2, rock);
        for (int i = 0; i < 44; i++) { // a way up its back
            double a = 0.35 + i * 0.045, r = 21;
            int x = (int) Math.round(26 + Math.cos(a) * r), z = (int) Math.round(-46 + Math.sin(a) * r), top = Math.min(16, i / 2);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int y = -2; y < top; y++) c.fill(x + dx, y, z + dz, rock.at(x + dx, y, z + dz));
        }
        out.add(Kind.SHADE, 4, 0, -33, 9, 0, 1);
        out.add(Kind.SHADE, -23, 0, -27, 6, 0, 1);
    }

    /** A termite mound: something to stand behind. */
    private static void mound(ArenaCanvas c, int x, int y, int z) {
        for (int h = -1; h < 6; h++) c.disc(x, y + h, z, 2.2 * (1 - h / 7.0), h % 2 == 0 ? "packed_mud" : "terracotta");
    }

    private static void acacia(ArenaCanvas c, int x, int y, int z, int tall) {
        c.trunk("acacia_log", x, y, z, x + 2, y + tall * 0.6, z, 0.7, 0.6);
        c.trunk("acacia_log", x + 2, y + tall * 0.6, z, x - 2, y + tall, z + 1, 0.5, 0.5);
        c.trunk("acacia_log", x + 2, y + tall * 0.6, z, x + 6, y + tall - 1, z - 1, 0.5, 0.5);
        c.ball(x - 2, y + tall + 1, z + 1, 6, 1.4, 0.2, false, (p, q, r) -> "acacia_leaves[persistent=true]");
        c.ball(x + 6, y + tall, z - 1, 4.6, 1.2, 0.2, false, (p, q, r) -> "acacia_leaves[persistent=true]");
    }
}
