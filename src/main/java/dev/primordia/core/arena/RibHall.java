package dev.primordia.core.arena;

import static dev.primordia.core.arena.ArenaCanvas.AIR;
import static dev.primordia.core.arena.ColosseumBowl.LONG;
import static dev.primordia.core.arena.ColosseumBowl.SHORT;

/** The snow's colosseum: timber stands in a bowl of ice, longhouses along the rim, and over it all the bones of a giant whose jaws are the gate. */
final class RibHall {
    private RibHall() {}

    private static final String LOG = "stripped_spruce_log", DARK = "dark_oak_planks", BONE = "bone_block";
    private static final int WALL = 4, ROWS = 14, WALK = 17;
    /** Where round the bowl a longhouse stands. */
    private static final double[] HALLS = {.1, .175, .25, .325, .4, .6, .675, .75, .825, .9};

    static void lay(ArenaCanvas c, ColosseumBowl bowl) {
        c.land((x, z) -> {
            double t = ColosseumBowl.out(x, z);
            if (t <= WALK) return 0;
            double k = t - WALK, cliff = 18 + Math.min(4, k * .3);
            return cliff + (k > 11 ? Math.pow(k - 11, 1.12) * (.45 + 1.25 * c.noise(x, z, .05, 1)) + c.noise(x, z, .16, 2) * 4 : c.noise(x, z, .2, 3) * 1.5);
        }, (x, y, z) -> y > 24 && c.noise(x, z, .14, 4) > .74 ? "stone" : "snow_block", "snow_block", "packed_ice");
        bowl.rise = (x, z) -> ColosseumGround.ridge(x, z, -28, 13, -10, 19, 12, 4) + ColosseumGround.hill(x, z, 24, -13, 13, 4.2) + ColosseumGround.hill(x, z, -18, -16, 10, 2.8) + ColosseumGround.hill(x, z, 14, 13, 13, -2);
        for (int x = -ColosseumBowl.HALF; x < ColosseumBowl.HALF; x++) for (int z = -ColosseumBowl.HALF; z < ColosseumBowl.HALF; z++) column(c, bowl, x, z);
        for (double h : HALLS) hall(c, h, h == .75);
        ColosseumGround g = new ColosseumGround(c, bowl);
        g.deadTree(-19, -14, 18, .6, "stripped_birch_wood");
        g.deadTree(-22, 15, 11, 4, "stripped_birch_wood");
        g.rocks(25, -14, 3.6, (x, y, z) -> !c.free(x, y, z) || c.noise(x + y, z, .4, 20) < .55 ? "deepslate" : "snow_block");
        for (int[] p : new int[][]{{-3, -21, 9}, {-7, -19, 6}, {0, -18, 5}, {30, 11, 8}, {32, 14, 5}, {27, 15, 5}}) c.beam(p[0], bowl.floor(p[0], p[1]) - 1, p[1], p[0] + p[2] * .3, bowl.floor(p[0], p[1]) + p[2], p[1] + 1, 1.7, .1, (x, y, z) -> c.noise(x, y, .6, 21) > .5 ? "blue_ice" : "packed_ice");
        g.log(3, 22, -6, 25, 1.5, "stripped_spruce_wood", "snow[layers=2]");
        ColosseumBowl.gates(c, 40, LOG + "[axis=y]", "packed_mud");
        box(c, bowl);
        for (int i = 0; i < 7; i++) for (int s = -1; s <= 1; s += 2) rib(c, -33 + i * 11, s, i == 0 || i == 6 ? .88 : 1);
        spine(c);
        skull(c);
        for (int i = 0; i < 20; i++) {
            double[] p = ColosseumBowl.at((i + .5) / 20, 1);
            if (p[1] < 0 && Math.abs(p[0]) < ColosseumBowl.BOX + 2 || Math.abs(p[1]) < 5) continue;
            ColosseumBowl.brazier(c, (int) Math.round(p[0]), WALL + 1, (int) Math.round(p[1]), 2, "polished_deepslate", "chiseled_deepslate");
        }
        shields(c);
        for (int i = 0; i < 380; i++) {
            double a = c.roll(0, Math.PI * 2), r = c.roll(72, 103);
            int x = (int) (Math.cos(a) * r), z = (int) (Math.sin(a) * r);
            if (ColosseumBowl.out(x, z) < WALK + 14 || Math.abs(z) < 8) continue;
            int y = c.ground(x, z);
            if (y > 20 && y < 52) LakeLand.spruce(c, x, y, z, 9 + c.dice.nextInt(6));
        }
    }

    private static void column(ArenaCanvas c, ColosseumBowl bowl, int x, int z) {
        double t = ColosseumBowl.out(x, z);
        if (t > WALK + 3) return;
        int k = (int) Math.ceil(t);
        double turn = ColosseumBowl.turn(x, z, t), spoke = ColosseumBowl.spoke(turn, t, 20);
        if (k == 0) {
            double n = c.noise(x, z, .13, 5);
            bowl.sand(c, x, z, bowl.floor(x, z) < 0 ? n > .5 ? "blue_ice" : "packed_ice" : n > .88 ? "packed_ice" : n < .3 && c.noise(x, z, .4, 6) > .35 ? "coarse_dirt" : "snow_block", "packed_ice");
            return;
        }
        String up = ColosseumBowl.up(x, z, t);
        for (int y = -4; y < 0; y++) c.set(x, y, z, "deepslate_bricks");
        if (k == 1) { // a palisade, some of its stakes higher, hung with shields
            int stake = Math.floorMod(x * 7 + z * 13, 5) == 0 ? 1 : 0;
            for (int y = 0; y <= WALL + stake; y++) c.set(x, y, z, y == 0 ? "deepslate_bricks" : LOG + "[axis=y]");
            return;
        }
        if (k <= ROWS) {
            int y = WALL + k - 1;
            boolean aisle = spoke < 1.2;
            for (int h = 0; h < y; h++) c.set(x, h, z, h == y - 1 ? DARK : "spruce_planks");
            c.set(x, y, z, ColosseumBowl.stair(aisle ? "cobbled_deepslate" : k % 2 == 0 ? "spruce" : "dark_oak", up));
            if (!aisle) {
                bowl.seat(x, y + 1, z, up);
                if (k > 9 && c.noise(x, z, .3, 7) > .72) c.set(x, y + 1, z, "snow[layers=1]");
            }
            return;
        }
        int walk = WALL + ROWS - 1;
        if (k <= WALK) {
            for (int y = 0; y < walk; y++) c.set(x, y, z, y == walk - 1 ? "spruce_planks" : "deepslate_bricks");
            if (k == ROWS + 1 && Math.floorMod((long) Math.floor(turn * 135), 6) == 0) {
                for (int y = walk; y < walk + 4; y++) c.set(x, y, z, "spruce_fence");
                c.set(x, walk + 4, z, "lantern");
            }
            return;
        }
        // the ice behind, with long icicles at its lip
        for (int y = walk - 1; y < 24; y++) if (!c.free(x, y, z)) c.set(x, y, z, y > 17 ? "snow_block" : c.noise(x + y * 2, z, .25, 8) > .55 ? "blue_ice" : "packed_ice");
    }

    /** Round shields hung on the palisade, a boss in the middle of each. */
    private static void shields(ArenaCanvas c) {
        String[] paint = {"light_blue_terracotta", "white_concrete", "yellow_terracotta", "blue_wool"};
        for (int i = 0; i < 38; i++) {
            double[] mid = ColosseumBowl.at((i + .5) / 38, .5);
            if (mid[1] < 0 && Math.abs(mid[0]) < ColosseumBowl.BOX + 2 || Math.abs(mid[1]) < 6) continue;
            for (int x = (int) mid[0] - 4; x <= mid[0] + 4; x++) for (int z = (int) mid[1] - 4; z <= mid[1] + 4; z++) for (int y = 1; y < WALL; y++) {
                double d = Math.hypot(Math.hypot(x - mid[0], z - mid[1]), y - 2);
                if (d < 1.9 && c.get(x, y, z).startsWith(LOG)) c.set(x, y, z, d < .75 ? "iron_block" : paint[i % paint.length]);
            }
        }
    }

    /** A longhouse that looks down into the bowl: open in front, with a steep roof and crossed boards on its gable. */
    private static void hall(ArenaCanvas c, double turn, boolean great) {
        double[] mid = ColosseumBowl.at(turn, WALK - 1);
        boolean ns = Math.abs(mid[1]) / SHORT > Math.abs(mid[0]) / LONG * .8;
        int sx = ns ? 0 : mid[0] > 0 ? 1 : -1, sz = ns ? mid[1] > 0 ? 1 : -1 : 0, wide = great ? 9 : 7, deep = 13, floor = 18, high = great ? 7 : 5;
        for (int a = -wide - 1; a <= wide + 1; a++) for (int d = -1; d < deep; d++) {
            int x = (int) Math.round(mid[0]) + (ns ? a : sx * d), z = (int) Math.round(mid[1]) + (ns ? sz * d : a);
            boolean side = Math.abs(a) == wide, inside = Math.abs(a) < wide;
            int roof = floor + high + (int) Math.round((wide + 1 - Math.abs(a)) * 1.25);
            if (d >= 0) {
                for (int y = 13; y < floor; y++) if (Math.abs(a) <= wide) c.set(x, y, z, y == floor - 1 ? "spruce_planks" : d == 0 ? DARK : "deepslate_bricks");
                for (int y = floor; y < 60; y++) c.set(x, y, z, AIR);
                if (side) for (int y = floor; y < roof; y++) c.set(x, y, z, d % 4 == 0 ? "dark_oak_log[axis=y]" : "spruce_planks");
                if (d == deep - 1 && inside) for (int y = floor; y < roof; y++) c.set(x, y, z, y % 4 == 0 ? "dark_oak_log[axis=" + (ns ? "x" : "z") + "]" : "spruce_planks");
                if (d == 0 && inside && a % 4 == 0) for (int y = floor; y < floor + high; y++) c.set(x, y, z, "dark_oak_log[axis=y]");
                if (d == 0 && inside && a % 4 != 0) c.set(x, floor, z, "dark_oak_fence");
                if (d == 0 && inside) {
                    c.set(x, floor + high, z, "dark_oak_log[axis=" + (ns ? "x" : "z") + "]");
                    for (int y = floor + high + 1; y < roof; y++) c.set(x, y, z, Math.abs(a) < 3 && y < floor + high + 6 ? Math.abs(a) + Math.abs(y - floor - high - 3) < 3 ? "light_blue_wool" : "blue_wool" : "spruce_planks");
                }
                if (d == 5 && inside && a % 4 == 2) c.set(x, roof - 3, z, "lantern[hanging=true]");
                if (d > 1 && d % 3 == 0 && inside && Math.abs(a) > 1 && d < deep - 1) c.set(x, floor, z, "spruce_slab[type=bottom]");
            }
            for (int y = roof; y < roof + 2; y++) c.set(x, y, z, y > roof ? d == -1 ? "dark_oak_planks" : "snow_block" : DARK);
        }
        for (int s = -1; s <= 1; s += 2) for (int i = 0; i < 6; i++) { // the boards cross and run on past the ridge
            int a = s * i, y = floor + high + (int) Math.round((wide + 1) * 1.25) + 1 + i;
            c.set((int) Math.round(mid[0]) + (ns ? a : -sx), y, (int) Math.round(mid[1]) + (ns ? -sz : a), "dark_oak_wood[axis=y]");
        }
    }

    private static void rib(ArenaCanvas c, int x, int s, double size) {
        double[] was = null;
        for (int i = 0; i <= 26; i++) {
            double a = Math.PI * (.03 + .43 * i / 26) , z = s * Math.cos(a) * (SHORT + 13.5) * (1 + .12 * Math.sin(a * 2)), y = 12 + Math.sin(a) * 37 * size, lean = Math.sin(a) * 2.5;
            double[] p = {x + lean, y, z};
            if (was != null) c.beam(was[0], was[1], was[2], p[0], p[1], p[2], 2.3 - i * .045, 2.3 - i * .045, (q, w, e) -> c.noise(q + w, e, .5, 9) > .8 ? "white_terracotta" : BONE + "[axis=y]");
            was = p;
        }
    }

    private static void spine(ArenaCanvas c) {
        for (int x = -40; x <= 46; x++) {
            double y = 50 - Math.pow((x - 3) / 46.0, 2) * 5;
            boolean lump = Math.floorMod(x, 5) < 3;
            c.ball(x, y, 0, lump ? 2.4 : 1.4, lump ? 2.2 : 1.3, 0, true, (a, b, d) -> BONE + "[axis=x]");
            if (Math.floorMod(x, 5) == 1) c.beam(x, y + 2, 0, x + 1.5, y + 7, 0, 1.2, .3, (a, b, d) -> BONE + "[axis=y]");
        }
        for (int z = -42; z <= 42; z++) for (int i = 0; i < 7; i++) { // icicles
            int x = -33 + i * 11 + 2;
            if (c.dice.nextInt(3) != 0) continue;
            int y = 56;
            while (y > 20 && c.free(x, y, z)) y--;
            while (y > 20 && !c.free(x, y, z)) y--;
            if (y > 22) for (int j = 0; j < 1 + c.dice.nextInt(4); j++) c.fill(x, y - j, z, "packed_ice");
        }
    }

    /** The skull lies on the rim over the east gate and looks in. The gate is its throat. */
    private static void skull(ArenaCanvas c) {
        double x0 = LONG + 16;
        ArenaCanvas.Brush bone = (x, y, z) -> c.noise(x + y, z + y, .3, 10) > .82 ? "white_terracotta" : BONE + "[axis=y]";
        for (int x = (int) LONG + 2; x < LONG + 18; x++) for (int z = -10; z <= 10; z++) for (int y = GATE_TOP + 2; y < 46; y++) c.set(x, y, z, AIR);
        c.beam(48, 47, 0, x0 + 6, 30, 0, 2.6, 4, bone); // the neck
        c.ball(x0 + 2, 25, 0, 10, 9, 0, true, bone);
        c.ball(x0 - 5, 21, 0, 7.5, 6, 0, true, bone);
        c.ball(x0 - 10, 18.5, 0, 5.5, 4.2, 0, true, bone);
        for (int e = -1; e <= 1; e += 2) {
            c.ball(x0 - 6, 25, e * 6, 2.8, 2.6, 0, true, (x, y, z) -> "black_concrete");
            c.set((int) (x0 - 8), 25, e * 6, "soul_lantern");
            c.ball(x0 - 14, 20, e * 2, 1.2, 1.3, 0, true, (x, y, z) -> "black_concrete");
            c.beam(x0 + 2, 32, e * 6, x0 + 4, 42, e * 13, 2.2, .5, bone);
            c.beam(x0 + 2, 32, e * 6, x0 - 4, 40, e * 10, 1.4, .3, bone);
            for (int i = 0; i < 6; i++) { // teeth of the upper jaw, down over the gate
                double x = x0 - 13 + i * 2.4, z = e * (3 + i * .75), len = i == 1 ? 6 : 3.4;
                c.beam(x, 16, z, x - .4, 16 - len, z, 1.0, .2, bone);
            }
        }
    }

    private static final int GATE_TOP = ColosseumBowl.GATE_HEIGHT;

    private static void box(ArenaCanvas c, ColosseumBowl bowl) {
        int z0 = -(int) SHORT, w = ColosseumBowl.BOX;
        for (int x = -w; x <= w; x++) for (int d = 0; d < 10; d++) {
            int z = z0 - d;
            for (int y = 0; y < 6; y++) c.set(x, y, z, x % 3 == 0 ? "dark_oak_log[axis=y]" : "deepslate_bricks");
            for (int y = 6; y < 17; y++) c.set(x, y, z, AIR);
            c.set(x, 5, z, "dark_oak_planks");
            if (d == 0) c.set(x, 6, z, "dark_oak_fence");
            if (d == 9) for (int y = 6; y < 15; y++) c.set(x, y, z, x % 3 == 0 ? "dark_oak_log[axis=y]" : "spruce_planks");
            if (d > 0 && d < 8 && Math.abs(x) < 3) c.set(x, 6, z, "light_blue_carpet");
            int roof = 13 + (int) Math.round((w - Math.abs(x)) * .8);
            c.set(x, roof, z, DARK);
            c.set(x, roof + 1, z, "snow_block");
            if (d == 0) for (int y = 13; y < roof; y++) c.set(x, y, z, "blue_wool");
        }
        for (int x : new int[]{-w, w}) {
            for (int y = 0; y < 14; y++) c.set(x, y, z0, "dark_oak_log[axis=y]");
            c.beam(x, 13, z0, x * 1.5, 19, z0 + 3, 1, .3, (a, b, d) -> BONE + "[axis=y]");
        }
        for (int y = 6; y < 11; y++) for (int x = -1; x <= 1; x++) c.set(x, y, z0 - 7, y > 9 && x == 0 ? AIR : BONE + "[axis=y]");
        c.set(0, 6, z0 - 6, "dark_oak_slab[type=bottom]");
        bowl.throne = new ColosseumPlan.Seat(0, 7, z0 - 6, 0);
    }
}
