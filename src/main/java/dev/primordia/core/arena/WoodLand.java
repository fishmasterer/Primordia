package dev.primordia.core.arena;

import dev.primordia.core.arena.ArenaThing.Kind;

/** The Old Wood: an autumn wood round the hollow tree the Rootcrown Hart draws its strength from. */
final class WoodLand {
    private WoodLand() {}

    private static final String[] LEAVES = {"oak_leaves[persistent=true]", "birch_leaves[persistent=true]", "dark_oak_leaves[persistent=true]", "azalea_leaves[persistent=true]"};
    private static final int[][] TREES = {{-24, -12, 4}, {24, -14, 4}, {-35, 10, 4}, {36, 8, 4}, {-20, -36, 5}, {22, -37, 5}, {-31, 31, 4}, {33, 29, 4}};
    private static final int HEART_Z = -29;
    private static final int[][] MUSHROOMS = {{14, 12, 3, 4}, {-12, -13, 4, 4}, {-17, 19, 3, 4}, {13, -20, 5, 4}, {-1, 15, 3, 3}, {29, -2, 4, 4}};
    private static final int[][] HIVES = {{-15, 1}, {16, -5}, {-4, -21}, {25, 17}};
    /** Walls of root: from x, z to x, z. */
    private static final int[][] ROOTS = {{4, 7, 13, 3}, {-21, 12, -13, 7}, {-8, -4, -16, -8}, {18, 18, 24, 11}};

    static void lay(ArenaCanvas c, ArenaPlan.Layout out) {
        c.land((x, z) -> {
            double d = Math.hypot(x, z), h = (c.noise(x, z, 0.12, 1) * 2.6 - 1) * ArenaCanvas.calm(out, x, z);
            return d > 48 ? h + Math.pow(d - 48, 1.2) * (0.3 + 0.6 * c.noise(x, z, 0.06, 2)) : h;
        }, (x, y, z) -> c.noise(x, z, 0.2, 3) > 0.68 ? "moss_block" : c.noise(x, z, 0.25, 4) > 0.6 ? "podzol" : c.noise(x, z, 0.3, 5) > 0.7 ? "coarse_dirt" : "grass_block", "dirt", "stone");
        for (int i = 0; i < TREES.length; i++) tree(c, TREES[i][0], TREES[i][1], TREES[i][2], i);
        for (int i = 0; i < 13; i++) {
            double a = i * Math.PI * 2 / 13, r = i % 2 == 0 ? 59 : 73;
            tree(c, (int) (Math.cos(a) * r), (int) (Math.sin(a) * r), 5, i + 3);
        }
        for (int x = -ArenaPlan.HALF; x < ArenaPlan.HALF; x++) for (int z = -ArenaPlan.HALF; z < ArenaPlan.HALF; z++) {
            double d = Math.hypot(x, z);
            if (d > 80 && d < 84) for (int y = 0; y < 46 + 6 * c.noise(x, z, 0.3, 6); y++) c.fill(x, y, z, LEAVES[(int) (c.noise(x + y, z, 0.12, 7) * 3.99)]);
        }
        heart(c, out);
        for (int i = 0; i < MUSHROOMS.length; i++) {
            int[] m = MUSHROOMS[i];
            int y = c.ground(m[0], m[1]);
            mushroom(c, m[0], y, m[1], m[2], m[3], i % 3 != 1);
            out.add(Kind.MUSHROOM, m[0], y + m[2] + 2, m[1], m[3], 0, 1);
        }
        for (int i = 0; i < HIVES.length; i++) {
            int[] h = HIVES[i], near = TREES[0];
            for (int[] t : TREES) if (Math.hypot(t[0] - h[0], t[1] - h[1]) < Math.hypot(near[0] - h[0], near[1] - h[1])) near = t;
            if (i == 2) near = new int[]{0, HEART_Z - 5};
            c.trunk("dark_oak_log", near[0], 13, near[1], h[0], 14, h[1], 1.1, 0.7);
            c.ball(h[0], 15, h[1], 2.8, 1.6, 0.5, false, (x, y, z) -> LEAVES[1]);
            c.set(h[0], 12, h[1], "chain[axis=y]");
            c.ball(h[0], 10, h[1], 1.6, 1.9, 0, true, (x, y, z) -> "bee_nest[facing=south]");
            out.add(Kind.HIVE, h[0], 9, h[1], 3, 0, Math.max(1, i));
        }
        for (int i = 0; i < ROOTS.length; i++) {
            int[] r = ROOTS[i];
            roots(c, r);
            out.add(Kind.ROOT_WALL, (r[0] + r[2]) / 2, 0, (r[1] + r[3]) / 2, 5, (int) Math.round(Math.toDegrees(Math.atan2(r[1] - r[3], r[0] - r[2])) + 360) % 180, Math.max(1, i));
        }
        c.plants(5, "grass_block", (x, z) -> Math.hypot(x - out.apexX, z - out.apexZ) < 6 ? 1 : 0, "short_grass", "fern", "short_grass", "brown_mushroom");
        c.plants(7, "podzol", (x, z) -> 0, "fern", "fern", "red_mushroom");
        c.plants(9, "moss_block", (x, z) -> 0, "moss_carpet", "fern");
    }

    private static void tree(ArenaCanvas c, int x, int z, double wide, int i) {
        String log = i % 2 == 0 ? "dark_oak_log" : "oak_log";
        int tall = 28 + i * 7 % 9;
        c.trunk(log, x, -3, z, x + 1, tall + 8, z, wide, wide * 0.6);
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4 + i;
            c.trunk(log, x + Math.cos(a) * wide * 0.7, 4.5, z + Math.sin(a) * wide * 0.7, x + Math.cos(a) * wide * 2, -2, z + Math.sin(a) * wide * 2, 1.4, 0.7);
        }
        for (int k = 0; k < 6; k++) {
            double a = k * 1.05 + i * 0.7;
            String leaf = LEAVES[(i + k) % 4];
            c.trunk(log, x, tall - 4, z, x + Math.cos(a) * 9, tall + 3, z + Math.sin(a) * 9, 1.3, 0.6);
            c.ball(x + Math.cos(a) * 9, tall + 5 + k % 3 * 2, z + Math.sin(a) * 9, 7, 4, 0.5, false, (p, q, r) -> leaf);
        }
        String crown = LEAVES[i % 4];
        c.ball(x, tall + 10, z, 9, 5, 0.5, false, (p, q, r) -> crown);
    }

    /** The great tree at the back, hollow, with the glowing root in it. */
    private static void heart(ArenaCanvas c, ArenaPlan.Layout out) {
        int z0 = HEART_Z - 5;
        tree(c, 0, z0, 7, 1);
        for (int x = -4; x <= 4; x++) for (int y = 0; y < 9; y++) for (int z = HEART_Z - 5; z <= HEART_Z + 10; z++)
            if (x * x / 20.0 + y * y / 80.0 < 1) c.set(x, y, z, ArenaCanvas.AIR);
        for (int x = -5; x <= 5; x++) for (int z = HEART_Z - 6; z <= HEART_Z + 10; z++) c.set(x, -1, z, "rooted_dirt");
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            c.beam(0, 3, HEART_Z - 2, Math.cos(a) * 4, i % 2 == 0 ? 7 : 0, HEART_Z - 2 + Math.sin(a) * 2, 0.5, 0, (x, y, z) -> "verdant_froglight[axis=y]");
        }
        c.ball(0, 3, HEART_Z - 2, 1.5, 1.5, 0, true, (x, y, z) -> "verdant_froglight[axis=y]");
        out.add(Kind.HEART_ROOT, 0, 3, HEART_Z - 2, 3, 0, 1);
    }

    private static void mushroom(ArenaCanvas c, int x, int y, int z, int tall, int wide, boolean red) {
        for (int h = -1; h < tall; h++) c.disc(x, y + h, z, 1, "mushroom_stem");
        String cap = red ? "red_mushroom_block" : "brown_mushroom_block";
        for (int dx = -wide; dx <= wide; dx++) for (int dz = -wide; dz <= wide; dz++) {
            double d = Math.hypot(dx, dz);
            if (d > wide + 0.2) continue;
            int up = d > wide - 1 ? 0 : 1;
            c.set(x + dx, y + tall + up, z + dz, red && c.noise(x + dx, z + dz, 0.75, 8) > 0.72 ? "mushroom_stem" : cap);
            if (up == 1 && d > wide - 2) c.set(x + dx, y + tall, z + dz, cap);
        }
    }

    private static void roots(ArenaCanvas c, int[] r) {
        double long0 = Math.hypot(r[2] - r[0], r[3] - r[1]);
        for (double s = 0; s <= long0; s++) {
            double t = s / long0;
            int x = (int) Math.round(r[0] + (r[2] - r[0]) * t), z = (int) Math.round(r[1] + (r[3] - r[1]) * t), y = c.ground(x, z), tall = 4 + c.dice.nextInt(4);
            if (c.dice.nextInt(7) == 0) tall = 1; // a gap to hop
            for (int h = -1; h < tall; h++) c.set(x, y + h, z, "dark_oak_wood[axis=y]");
            if (tall > 1) c.set(x + c.dice.nextInt(3) - 1, y + tall, z + c.dice.nextInt(3) - 1, "moss_block");
            c.set(x, y + tall, z, tall > 1 ? "moss_block" : "moss_carpet");
        }
    }
}
