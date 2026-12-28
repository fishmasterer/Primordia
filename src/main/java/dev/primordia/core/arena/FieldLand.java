package dev.primordia.core.arena;

import dev.primordia.core.arena.ArenaThing.Kind;

/** The Endless Field: wheat over everyone's head, with paths mown through it and a windmill turning over it. */
final class FieldLand {
    private FieldLand() {}

    private static final int MILL_X = 27, MILL_Z = -22, SAILS = 16;
    private static final int[][] CROWS = {{14, 15}, {-16, 6}, {9, -12}, {-13, -17}, {-26, 20}, {30, 6}};
    private static final int[][] BALES = {{8, 8}, {-10, -5}, {14, -3}, {-21, -8}, {22, 18}, {-9, 18}, {2, -24}, {-31, 3}};

    private static double road(double x, double z) {
        double along = Math.abs(x - 6 * Math.sin(z * 0.1)), across = Math.abs(z + 8 - 5 * Math.sin(x * 0.09));
        return Math.min(along, across);
    }

    /** Whether the ground is mown here: the clearing in the middle, the two paths, and round what stands in the field. */
    private static boolean mown(ArenaPlan.Layout out, double x, double z) {
        if (Math.hypot(x - out.apexX, z - out.apexZ) < 9 || Math.hypot(x / 2, z - out.startZ - 1) < 8 || road(x, z) < 1.8 || Math.hypot(x - MILL_X, z - MILL_Z) < 9) return true;
        for (int[] p : CROWS) if (Math.hypot(x - p[0], z - p[1]) < 1.8) return true;
        for (int[] p : BALES) if (Math.hypot(x - p[0], z - p[1]) < 2.6) return true;
        return false;
    }

    static void lay(ArenaCanvas c, ArenaPlan.Layout out) {
        c.land((x, z) -> {
            double d = Math.hypot(x, z), h = (c.noise(x, z, 0.06, 1) * 3 - 1.2) * ArenaCanvas.calm(out, x, z);
            if (Math.hypot(x - MILL_X, z - MILL_Z) < 8) h = 1;
            return d > 52 ? h + Math.pow(d - 52, 1.1) * (0.25 + 0.7 * c.noise(x, z, 0.05, 2)) : h;
        }, (x, y, z) -> Math.hypot(x, z) > 49 ? "grass_block" : mown(out, x, z) ? c.noise(x, z, 0.3, 3) > 0.6 ? "coarse_dirt" : c.noise(x, z, 0.5, 4) > 0.7 ? "hay_block[axis=y]" : "dirt_path" : "farmland[moisture=7]", "dirt", "stone");
        for (int x = -50; x <= 50; x++) for (int z = -50; z <= 50; z++) {
            int y = c.ground(x, z);
            if (!c.get(x, y - 1, z).startsWith("farmland")) continue;
            c.set(x, y, z, "wheat[age=7]");
        }
        // Where the wheat is thick enough to hide in: a patch to each side of the paths.
        for (int[] p : new int[][]{{-20, 12, 9}, {18, 9, 8}, {-22, -24, 10}, {12, -22, 8}}) out.add(Kind.WHEAT, p[0], 0, p[1], p[2], 0, 1);
        mill(c);
        out.add(Kind.WINDMILL, MILL_X, 18, MILL_Z + 8, SAILS, 0, 1);
        for (int i = 0; i < CROWS.length; i++) {
            int[] p = CROWS[i];
            int y = c.ground(p[0], p[1]);
            crow(c, p[0], y, p[1]);
            out.add(Kind.SCARECROW, p[0], y, p[1], 2, 0, i < 3 ? 1 : i - 1);
        }
        for (int i = 0; i < BALES.length; i++) {
            int[] p = BALES[i];
            int y = c.ground(p[0], p[1]);
            bale(c, p[0], y, p[1], i % 2 == 0);
            out.add(Kind.BALE, p[0], y, p[1], 2, i % 2 == 0 ? 0 : 90, 1);
        }
        for (int i = 0; i < 200; i++) { // a fence round it, and trees behind
            double a = i * Math.PI / 100;
            int x = (int) Math.round(Math.cos(a) * 51), z = (int) Math.round(Math.sin(a) * 51);
            c.fill(x, c.ground(x, z), z, "spruce_fence");
        }
        for (int i = 0; i < 70; i++) {
            double a = c.roll(0, Math.PI * 2), r = c.roll(57, 84);
            int x = (int) (Math.cos(a) * r), z = (int) (Math.sin(a) * r), y = c.ground(x, z);
            c.trunk("oak_log", x, y, z, x, y + 6, z, 0.6, 0.6);
            c.ball(x, y + 9, z, 4.6, 4, 0.5, false, (p, q, s) -> "oak_leaves[persistent=true]");
        }
        c.plants(5, "grass_block", (x, z) -> 0, "short_grass", "short_grass", "dandelion", "poppy", "cornflower");
    }

    private static void mill(ArenaCanvas c) {
        int y0 = 1;
        for (int y = -2; y < 22; y++) {
            double r = 5.8 - Math.max(0, y) * 0.13;
            for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
                double d = Math.hypot(x, z);
                if (d > r + 0.2) continue;
                boolean skin = d > r - 1.2, floor = y == 7 || y == 15 || y < 0;
                if (!skin && !floor) c.set(MILL_X + x, y0 + y, MILL_Z + z, ArenaCanvas.AIR);
                else c.set(MILL_X + x, y0 + y, MILL_Z + z, floor || y == 8 ? "dark_oak_planks" : y < 7 ? c.noise(x + y, z, 0.5, 5) > 0.4 ? "cobblestone" : "mossy_cobblestone" : "white_terracotta");
            }
            for (int x = -1; x <= 0; x++) if (y >= 0 && y < 15) c.set(MILL_X + x, y0 + y, MILL_Z - (int) (r - 1.6), "ladder[facing=south]"); // up through both floors
        }
        for (int y = 0; y < 9; y++) c.disc(MILL_X, y0 + 22 + y, MILL_Z, 5 - y * 0.6, "dark_oak_planks");
        for (int x = -1; x <= 1; x++) for (int y = 0; y < 4; y++) for (int z = 3; z < 8; z++) c.set(MILL_X + x, y0 + y, MILL_Z + z, ArenaCanvas.AIR);
        for (int x = -1; x <= 1; x++) for (int y = 0; y < 3; y++) for (int z = 2; z < 6; z++) c.set(MILL_X + x, y0 + 15 + y + 1, MILL_Z + z, ArenaCanvas.AIR); // the door out to the hub
        c.trunk("dark_oak_log", MILL_X, 19, MILL_Z, MILL_X, 19, MILL_Z + 7, 0.6, 0.6);
        // The sails are not blocks: they turn, so whoever runs the arena draws them round this hub.
        c.ball(MILL_X, 19, MILL_Z + 7, 1.2, 1.2, 0, true, (x, y, z) -> "stripped_dark_oak_log[axis=z]");
    }

    private static void crow(ArenaCanvas c, int x, int y, int z) {
        c.set(x, y, z, "spruce_fence");
        c.set(x, y + 1, z, "hay_block[axis=y]");
        c.set(x, y + 2, z, "red_wool");
        for (int s = -1; s <= 1; s += 2) {
            c.set(x + s, y + 2, z, "red_wool");
            c.set(x + s * 2, y + 2, z, "spruce_fence");
        }
        c.set(x, y + 3, z, "carved_pumpkin[facing=south]");
        c.set(x, y + 4, z, "hay_block[axis=y]");
    }

    private static void bale(ArenaCanvas c, int x, int y, int z, boolean alongX) {
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) for (int h = 0; h < 3; h++) if (Math.abs(b) + Math.abs(h - 1) < 2) c.set(alongX ? x + a : x + b, y + h, alongX ? z + b : z + a, "hay_block[axis=" + (alongX ? "x" : "z") + "]");
    }
}
