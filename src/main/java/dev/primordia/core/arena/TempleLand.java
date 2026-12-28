package dev.primordia.core.arena;

import dev.primordia.core.arena.ArenaThing.Kind;

/** The Buried Temple: stone floors standing out of the sand, under the carved head of a beast. */
final class TempleLand {
    private TempleLand() {}

    private static final String CUT = "cut_sandstone", STONE = "sandstone", CARVED = "chiseled_sandstone";
    private static final int[][] PITS = {{14, 13, 5}, {-20, 12, 5}, {-3, 20, 4}, {27, -7, 5}};
    /** Floors: from x, z to x, z, and how high they stand. */
    private static final int[][] FLOORS = {{-18, -31, 18, -20, 3}, {-13, -44, 13, -31, 6}, {17, -2, 24, 5, 1}, {-30, -6, -22, 2, 1}, {-13, 6, -8, 11, 1}, {4, 22, 10, 27, 1}};
    private static final int[][] GONGS = {{-7, -23, 1}, {-26, -2, 2}};

    static void lay(ArenaCanvas c, ArenaPlan.Layout out) {
        out.apexZ = -4;
        c.land((x, z) -> {
            double d = Math.hypot(x, z), h = (c.noise(x, z, 0.09, 1) * 3 - 1.5) * ArenaCanvas.calm(out, x, z);
            if (d > 40) h += (d - 40) * 0.5 * (0.3 + c.noise(x, z, 0.05, 2) * 1.5);
            if (d > 66) h += (d - 66) * 1.6;
            for (int[] p : PITS) {
                double q = Math.hypot(x - p[0], z - p[1]) / p[2];
                if (q < 1.5) h = Math.min(h, q < 1 ? -1.4 * (1 - q) : (q - 1) * 2);
            }
            if (z < -28 && Math.abs(x) < 24 && d < 66) h = Math.min(h, 2);
            return h;
        }, (x, y, z) -> "sand", "sand", STONE);
        for (int[] p : PITS) {
            for (int x = -p[2]; x <= p[2]; x++) for (int z = -p[2]; z <= p[2]; z++) {
                double d = Math.hypot(x, z);
                if (d >= p[2]) continue;
                double turn = Math.atan2(z, x) / Math.PI + d * 0.42;
                c.set(p[0] + x, c.ground(p[0] + x, p[1] + z) - 1, p[1] + z, turn - Math.floor(turn) < 0.42 ? "packed_mud" : "smooth_sandstone");
            }
            out.add(Kind.QUICKSAND, p[0], -1, p[1], p[2], 0, 1);
        }
        head(c);
        for (int[] f : FLOORS) {
            for (int x = f[0]; x <= f[2]; x++) for (int z = f[1]; z <= f[3]; z++) {
                boolean rim = x == f[0] || x == f[2] || z == f[1] || z == f[3];
                if (rim && c.noise(x, z, 0.4, 3) > 0.8) continue;
                for (int y = -3; y < f[4]; y++) c.set(x, y, z, rim ? CUT : y == f[4] - 1 ? "smooth_sandstone" : STONE);
                for (int y = f[4]; y < f[4] + 4; y++) if (c.get(x, y, z).equals("sand")) c.set(x, y, z, ArenaCanvas.AIR);
            }
            out.add(Kind.STONE_FLOOR, (f[0] + f[2]) / 2, f[4], (f[1] + f[3]) / 2, Math.min(f[2] - f[0], f[3] - f[1]) / 2, 0, 1);
        }
        for (int s = 0; s < 3; s++) for (int x = -5; x <= 5; x++) { // the two flights of steps
            for (int y = 0; y < 3 - s; y++) c.set(x, y, -19 + s, CUT);
            for (int y = 3; y < 6 - s; y++) c.set(x, y, -30 + s, CUT);
        }
        for (int x : new int[]{-16, 16}) {
            pillar(c, x, 3, -29, 12, false);
            pillar(c, x, 3, -22, 12, x > 0);
        }
        pillar(c, 9, 3, -29, 12, false);
        pillar(c, -9, 3, -29, 12, false);
        for (int[] p : new int[][]{{-34, -16, 9}, {35, -18, 11}, {33, 18, 7}, {-36, 18, 8}}) pillar(c, p[0], c.ground(p[0], p[1]) - 1, p[1], p[2], true);
        c.beam(-16, 16, -29, -9, 16, -29, 1, 1, (x, y, z) -> CUT);
        for (int i = 0; i < GONGS.length; i++) {
            int[] g = GONGS[i];
            int y = c.ground(g[0], g[1]);
            gong(c, g[0], y, g[1]);
            out.add(Kind.GONG, g[0], y, g[1], 3, 0, g[2]);
        }
        for (int[] p : new int[][]{{-62, -50, 34}, {64, -46, 30}, {60, 58, 26}, {-64, 52, 30}}) for (int y = -2; y < p[2]; y++) { // pyramids
            int q = p[2] - y;
            for (int i = -q; i <= q; i++) for (int s = -1; s <= 1; s += 2) {
                String b = y % 3 == 0 ? CUT : STONE;
                c.set(p[0] + i, y, p[1] + q * s, b);
                c.set(p[0] + q * s, y, p[1] + i, b);
            }
        }
        c.plants(40, "sand", (x, z) -> ArenaCanvas.calm(out, x, z) < 1 ? 1 : 0, "dead_bush");
    }

    private static void pillar(ArenaCanvas c, int x, int y, int z, int tall, boolean broken) {
        c.disc(x, y - 1, z, 1.9, CARVED);
        c.disc(x, y, z, 1.9, CARVED);
        for (int h = 1; h < tall; h++) c.disc(x, y + h, z, 1.4, h % 4 == 0 ? CARVED : CUT);
        if (broken) return;
        c.disc(x, y + tall, z, 2.2, CARVED);
        c.disc(x, y + tall + 1, z, 2.6, CUT);
    }

    /** A disc of gold on two posts, five blocks across, to be struck from either side. */
    private static void gong(ArenaCanvas c, int x, int y, int z) {
        for (int s = -4; s <= 4; s += 8) for (int h = 0; h < 7; h++) c.set(x + s, y + h, z, "stripped_acacia_log[axis=y]");
        for (int i = -5; i <= 5; i++) c.set(x + i, y + 7, z, "stripped_acacia_log[axis=x]");
        for (int i = -2; i <= 2; i++) for (int h = -2; h <= 2; h++) if (Math.hypot(i, h) < 2.5) c.set(x + i, y + 3 + h, z, i == 0 && h == 0 ? "raw_gold_block" : "gold_block");
        for (int s = -1; s <= 1; s += 2) c.set(x + s, y + 6, z, "chain[axis=y]");
    }

    private static void head(ArenaCanvas c) {
        for (int x = -14; x <= 14; x++) for (int y = -2; y < 36; y++) for (int z = -70; z < -44; z++) {
            double u = Math.abs(x) / 13.5, v = Math.abs(y - 14) / 19.0, w = Math.abs(z + 58) / 12.5;
            if (u * u * u + v * v * v + w * w * w >= 1) continue;
            c.set(x, y, z, Math.abs(x) > 9 ? y / 2 % 2 == 1 ? "lapis_block" : "gold_block" : Math.floorMod(y / 3, 2) == 1 ? STONE : CUT);
        }
        for (int s = -1; s <= 1; s += 2) {
            for (int x = 3; x < 8; x++) for (int y = 18; y < 21; y++) for (int z = -47; z < -43; z++) if (z > -47 || x > 3 && x < 7) c.set(s * x, y, z, z == -47 ? "black_concrete" : ArenaCanvas.AIR);
            c.set(s * 5, 19, -47, "shroomlight");
            c.beam(s * 9, 29, -56, s * 18, 34, -52, 2.4, 1.6, (x, y, z) -> "gold_block");
            c.beam(s * 18, 34, -52, s * 20, 43, -48, 1.6, 0.5, (x, y, z) -> "gold_block");
            c.beam(s * 5, 9, -40, s * 7, 15, -37, 0.9, 0.3, (x, y, z) -> "quartz_block");
        }
        for (int z = -47; z < -36; z++) { // its muzzle, over the back of the upper floor
            double t = (z + 47) / 11.0;
            int w = (int) (7 - 2.4 * t);
            for (int x = -w; x <= w; x++) for (int y = 6; y < 18 - 3.5 * t; y++) {
                boolean mouth = (y == 9 || y == 10) && z > -45;
                c.set(x, y, z, mouth ? x % 2 == 0 && y == 10 ? "quartz_block" : "black_concrete" : y / 3 % 2 == 1 ? STONE : CUT);
            }
        }
        for (int s = -1; s <= 1; s += 2) c.set(s * 2, 13, -37, "black_concrete");
    }
}
