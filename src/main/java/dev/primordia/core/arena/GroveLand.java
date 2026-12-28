package dev.primordia.core.arena;

import dev.primordia.core.arena.ArenaThing.Kind;

/** The Strangler Grove: five great trees joined by a road of boughs nine blocks up, under a wood of giants. */
final class GroveLand {
    private GroveLand() {}

    private static final String LOG = "jungle_log", LEAF = "jungle_leaves[persistent=true]", LIGHT_LEAF = "azalea_leaves[persistent=true]";
    /** The great trees, in the order the road runs past them, and how high the road is. */
    static final int[][] TREES = {{-27, 8}, {-18, -15}, {3, -25}, {21, -12}, {29, 11}};
    static final int ROAD = 9;
    /** The snapjaws. The third and fourth open for bigger groups. */
    private static final int[][] JAWS = {{12, 12}, {-13, 14}, {-9, -4}, {15, -2}};
    /** The logs on their ropes: where each hangs, and whether it lies along x. */
    private static final int[][] LOGS = {{7, 2, 1}, {-8, 5, 0}, {-19, -3, 0}, {24, 0, 0}, {-7, -20, 1}};
    private static final int LOG_AT = 4, LOG_LONG = 2;

    static void lay(ArenaCanvas c, ArenaPlan.Layout out) {
        c.land((x, z) -> {
            double d = Math.hypot(x, z), clear = Math.min(1, Math.min(Math.hypot(x - out.apexX, z - out.apexZ) / 9, Math.hypot(x / 2.0, z - out.startZ) / 9));
            double h = (c.noise(x, z, 0.14, 1) * 2 - 0.8) * clear;
            if (d > 44) h += Math.pow(d - 44, 1.25) * (0.35 + 0.5 * c.noise(x, z, 0.07, 2));
            return h;
        }, (x, y, z) -> c.noise(x, z, 0.22, 3) > 0.6 ? "moss_block" : c.noise(x, z, 0.3, 4) > 0.68 ? "rooted_dirt" : "grass_block", "dirt", "stone");
        for (int i = 0; i < TREES.length; i++) tree(c, TREES[i][0], TREES[i][1], 32 + i % 3 * 4, 3, i);
        road(c);
        for (int i = 0; i < TREES.length; i++) climb(c, TREES[i][0], TREES[i][1]);
        giants(c);
        for (int i = 0; i < LOGS.length; i++) {
            int[] l = LOGS[i];
            log(c, l[0], l[1], l[2] == 1);
            out.add(Kind.LOG, l[0], LOG_AT, l[1], 3, l[2] == 1 ? 0 : 90, Math.max(1, i));
        }
        for (int i = 0; i < JAWS.length; i++) {
            int y = c.ground(JAWS[i][0], JAWS[i][1]);
            jaw(c, JAWS[i][0], y, JAWS[i][1]);
            out.add(Kind.SNAPJAW, JAWS[i][0], y, JAWS[i][1], 2, 0, Math.max(1, i));
        }
        c.plants(5, "grass_block", (x, z) -> Math.hypot(x - out.apexX, z - out.apexZ) < 6 ? 1 : 0, "short_grass", "short_grass", "fern");
        c.plants(9, "moss_block", (x, z) -> 0, "fern", "moss_carpet");
    }

    private static void tree(ArenaCanvas c, int x, int z, int tall, double wide, int i) {
        c.trunk(LOG, x, -3, z, x, tall, z, wide, wide * 0.7);
        for (int k = 0; k < 6; k++) { // roots
            double a = k * Math.PI / 3 + i;
            c.trunk(LOG, x + Math.cos(a) * 2, 3, z + Math.sin(a) * 2, x + Math.cos(a) * (wide + 3), -2, z + Math.sin(a) * (wide + 3), 1.1, 0.6);
        }
        for (int k = 0; k < 6; k++) {
            double a = k * Math.PI / 3 + i * 0.7;
            String leaf = k % 3 == 0 ? LIGHT_LEAF : LEAF;
            c.ball(x + Math.cos(a) * 6, tall + 1 + k % 2 * 2, z + Math.sin(a) * 6, 5.4, 2.8, 0.4, false, (p, q, r) -> leaf);
        }
        c.ball(x, tall + 4, z, 6, 3, 0.4, false, (p, q, r) -> LEAF);
    }

    /** Boughs two blocks wide from tree to tree with a dip in the middle, and spurs out over the floor to leap from. */
    private static void road(ArenaCanvas c) {
        for (int i = 0; i + 1 < TREES.length; i++) {
            int[] a = TREES[i], b = TREES[i + 1];
            double mx = (a[0] + b[0]) / 2.0 * 0.95, mz = (a[1] + b[1]) / 2.0 * 0.95;
            path(c, a[0], a[1], mx, mz);
            path(c, mx, mz, b[0], b[1]);
        }
        path(c, TREES[3][0], TREES[3][1], 9, 0);
        path(c, TREES[1][0], TREES[1][1], -8, 2);
        for (int[] t : TREES) for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) { // a floor of wood round each trunk
            double d = Math.hypot(x, z);
            if (d < 5.2) c.fill(t[0] + x, ROAD - 1, t[1] + z, d < 4.4 ? "jungle_wood" : LEAF);
        }
    }

    private static void path(ArenaCanvas c, double ax, double az, double bx, double bz) {
        String log = ArenaCanvas.along(LOG, bx - ax, 0, bz - az);
        int steps = (int) (Math.hypot(bx - ax, bz - az) * 2);
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps, x = ax + (bx - ax) * t, z = az + (bz - az) * t;
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                int px = (int) Math.round(x) + dx, pz = (int) Math.round(z) + dz;
                double d = Math.hypot(px - x, pz - z);
                if (d <= 1.9) c.fill(px, ROAD - 1, pz, log);
                if (d <= 1.1) c.fill(px, ROAD - 2, pz, log);
            }
        }
    }

    /** Vines up the trunk to the road on all four sides, with a gap in the wooden floor to come up through. */
    private static void climb(ArenaCanvas c, int x, int z) {
        int[][] sides = {{0, 1}, {0, -1}, {1, 0}, {-1, 0}};
        for (int[] s : sides) for (int w = -1; w <= 1; w++) for (int y = ROAD + 1; y >= -1; y--) {
            int out = 8;
            while (out > 0 && !c.get(x + s[0] * out + s[1] * w, y, z + s[1] * out + s[0] * w).startsWith(LOG)) out--; // the trunk's own skin, past any root
            int vx = x + s[0] * (out + 1) + s[1] * w, vz = z + s[1] * (out + 1) + s[0] * w;
            if (out > 4 && y > 2) continue; // a bough of the road
            if (y == ROAD - 1 || c.free(vx, y, vz)) c.set(vx, y, vz, "vine[" + (s[1] == 1 ? "north" : s[1] == -1 ? "south" : s[0] == 1 ? "west" : "east") + "=true]");
        }
    }

    /** The wood round the arena: trunks too wide to be climbed, joined high up, with a roof of leaves. */
    private static void giants(ArenaCanvas c) {
        int many = 15;
        for (int i = 0; i < many; i++) {
            double a = (i + c.roll(-0.2, 0.2)) * Math.PI * 2 / many, out = i % 2 == 0 ? 59 : 74;
            int x = (int) (Math.cos(a) * out), z = (int) (Math.sin(a) * out);
            double w = i % 2 == 0 ? 5 : 6.5;
            c.trunk(LOG, x, -4, z, x + 2, 60, z, w, w * 0.75);
            for (int k = 0; k < 7; k++) {
                double b = k * 0.9 + i;
                c.trunk(LOG, x + Math.cos(b) * w, 11, z + Math.sin(b) * w, x + Math.cos(b) * w * 1.9, 0, z + Math.sin(b) * w * 1.9, 1.8, 1);
            }
            for (int y = 20 + i * 5 % 9; y < 56; y += 15) for (int k = 0; k < 3; k++) {
                double b = k * 2.1 + i + y;
                String shelf = k == 0 ? "brown_mushroom_block" : LEAF;
                c.ball(x + Math.cos(b) * w, y + k * 3, z + Math.sin(b) * w, 5, 1.4, 0.1, false, (p, q, r) -> shelf);
            }
            for (int k = 0; k < 14; k++) {
                double b = c.roll(0, Math.PI * 2);
                int top = (int) c.roll(18, 46), vx = (int) Math.round(x + Math.cos(b) * (w + 4)), vz = (int) Math.round(z + Math.sin(b) * (w + 4));
                while (top > 14 && c.free(vx, top + 1, vz)) top--;
                if (top > 14) c.vine(vx, top, vz, top - (int) c.roll(5, 14));
            }
        }
        for (int x = -ArenaPlan.HALF; x < ArenaPlan.HALF; x++) for (int z = -ArenaPlan.HALF; z < ArenaPlan.HALF; z++) {
            double d = Math.hypot(x, z), n = c.noise(x, z, 0.09, 6);
            if (d < 30 || n < 0.62 - (d - 30) * 0.008) continue; // open over the middle, closed at the sides
            int y = 50 + (int) (6 * c.noise(x, z, 0.12, 7));
            for (int k = 0; k < 3; k++) c.fill(x, y + k, z, n > 0.7 ? LIGHT_LEAF : LEAF);
        }
        for (int x = -ArenaPlan.HALF; x < ArenaPlan.HALF; x++) for (int z = -ArenaPlan.HALF; z < ArenaPlan.HALF; z++) { // a hedge behind them all
            double d = Math.hypot(x, z);
            if (d > 80 && d < 84) for (int y = 0; y < 50 + 4 * c.noise(x, z, 0.3, 8); y++) c.fill(x, y, z, c.noise(x + y, z, 0.2, 9) > 0.6 ? LIGHT_LEAF : LEAF);
        }
    }

    private static void log(ArenaCanvas c, int x, int z, boolean alongX) {
        int dx = alongX ? 1 : 0, dz = 1 - dx;
        for (int i = -LOG_LONG; i <= LOG_LONG; i++) {
            c.set(x + dx * i, LOG_AT, z + dz * i, "stripped_jungle_log[axis=" + (alongX ? "x" : "z") + "]");
            c.set(x + dx * i, LOG_AT - 1, z + dz * i, "pointed_dripstone[thickness=tip,vertical_direction=down]");
        }
        int top = LOG_AT + 1;
        while (top < 20 && c.free(x, top, z)) top++;
        if (top == 20) { // no bough over it: it hangs from one of its own
            top = ROAD - 1;
            int[] near = TREES[0];
            for (int[] t : TREES) if (Math.hypot(t[0] - x, t[1] - z) < Math.hypot(near[0] - x, near[1] - z)) near = t;
            path(c, near[0], near[1], x, z);
        }
        for (int s : new int[]{-1, 1}) for (int y = LOG_AT + 1; y < ROAD && !ArenaCanvas.solid(c.get(x + dx * s, y, z + dz * s)); y++) c.set(x + dx * s, y, z + dz * s, "chain[axis=y]");
    }

    /** Two red lobes, open flat, with teeth round the rim. Whoever walks between them steps on its tongue. */
    private static void jaw(ArenaCanvas c, int x, int y, int z) {
        for (int dx = -3; dx <= 3; dx++) for (int dz = -2; dz <= 2; dz++) {
            for (int h = y; h < y + 4; h++) c.set(x + dx, h, z + dz, ArenaCanvas.AIR);
            c.set(x + dx, y - 1, z + dz, Math.abs(dx) == 3 ? "moss_block" : dx == 0 ? "crimson_nylium" : "red_mushroom_block");
            if (Math.abs(dx) == 3) {
                c.set(x + dx, y, z + dz, "moss_block");
                if (dz % 2 == 0) c.set(x + dx, y + 1, z + dz, "pointed_dripstone[thickness=tip,vertical_direction=up]");
            }
        }
    }
}
