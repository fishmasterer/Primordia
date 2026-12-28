package dev.primordia.core.arena;

import static dev.primordia.core.arena.ArenaCanvas.AIR;
import static dev.primordia.core.arena.ColosseumBowl.SHORT;

/** The jungle's colosseum: a ruined ring of mossy stone in the hold of great trees, with galleries hung between them under the leaves. */
final class RootRing {
    private RootRing() {}

    private static final String BARK = "jungle_wood", PLANK = "jungle_planks";
    private static final int WALL = 4, ROWS = 11, TREES = 12, DECK = 21, HIGH_DECK = 32;
    private static final double TREE_OUT = 17;

    static void lay(ArenaCanvas c, ColosseumBowl bowl) {
        c.land((x, z) -> {
            double t = ColosseumBowl.out(x, z);
            return t <= ROWS + 1 ? 0 : Math.min(1, (t - ROWS - 1) / 5) * (9 + c.noise(x, z, .07, 1) * 6) + Math.max(0, t - 30) * .35;
        }, (x, y, z) -> c.noise(x, z, .3, 2) > .72 ? "podzol" : c.noise(x, z, .24, 3) > .62 ? "moss_block" : "grass_block", "dirt", "stone");
        bowl.rise = (x, z) -> ColosseumGround.hill(x, z, -21, -13, 14, 4.6) + ColosseumGround.ridge(x, z, 12, 18, 29, 10, 11, 3.6) + ColosseumGround.hill(x, z, 20, -17, 10, 2.6) + ColosseumGround.ridge(x, z, -24, 17, -2, 9, 8, -1.4);
        for (int x = -ColosseumBowl.HALF; x < ColosseumBowl.HALF; x++) for (int z = -ColosseumBowl.HALF; z < ColosseumBowl.HALF; z++) column(c, bowl, x, z);
        for (int i = 0; i < TREES; i++) tree(c, (i + .5) / TREES);
        for (int i = 0; i < TREES; i++) {
            double from = (i + .5) / TREES, to = (i + 1.5) / TREES;
            gallery(c, bowl, from, to, DECK, i % 2 == 0);
            if (i % 2 == 1) gallery(c, bowl, from, to, HIGH_DECK, true);
        }
        canopy(c);
        ColosseumGround g = new ColosseumGround(c, bowl);
        g.log(-4, -20, 13, -11, 2.2, BARK, "moss_carpet");
        g.rocks(-22, -13, 3.4, (x, y, z) -> stone(c, x, y, z));
        g.column(20, 14, 7, 3.6, "mossy_stone_bricks", "chiseled_stone_bricks");
        g.column(28, -10, 10, 1.4, "mossy_stone_bricks", "chiseled_stone_bricks");
        g.deadTree(5, 20, 13, 1.2, BARK);
        g.strew(9, "moss_block", "moss_carpet", "fern", "short_grass");
        ColosseumBowl.gates(c, 26, "mossy_stone_bricks", "mossy_cobblestone");
        for (int s = -1; s <= 1; s += 2) arch(c, s);
        box(c, bowl);
        hang(c);
        for (int i = 0; i < 130; i++) { // the wood behind
            double a = c.roll(0, Math.PI * 2), r = c.roll(80, 101);
            int x = (int) (Math.cos(a) * r), z = (int) (Math.sin(a) * r);
            if (ColosseumBowl.out(x, z) < 34 || Math.abs(z) < 7) continue;
            int y = c.ground(x, z), tall = 16 + c.dice.nextInt(16);
            c.trunk("jungle_log", x, y - 1, z, x, y + tall, z, 1, .8);
            c.ball(x, y + tall, z, 6, 4, .5, false, (q, w, e) -> "jungle_leaves[persistent=true]");
        }
    }

    private static void column(ArenaCanvas c, ColosseumBowl bowl, int x, int z) {
        double t = ColosseumBowl.out(x, z);
        if (t > ROWS + 2) return;
        int k = (int) Math.ceil(t);
        double turn = ColosseumBowl.turn(x, z, t), spoke = ColosseumBowl.spoke(turn, t, 24), old = c.noise(x, z, .22, 4);
        if (k == 0) {
            double d = Math.hypot(x / ColosseumBowl.LONG, z / SHORT), n = c.noise(x, z, .16, 5);
            bowl.wet(c, x, z, d > .5 && d < .56 && n > .3 ? "mossy_cobblestone" : n > .7 ? "moss_block" : n < .28 ? "podzol" : c.noise(x, z, .5, 6) > .6 ? "rooted_dirt" : "packed_mud", "dirt", "mud", "water");
            return;
        }
        for (int y = -4; y < 0; y++) c.set(x, y, z, "stone");
        String up = ColosseumBowl.up(x, z, t);
        if (k == 1) {
            int top = WALL + (old > .75 ? -1 : 0);
            for (int y = 0; y <= top; y++) c.set(x, y, z, stone(c, x, y, z));
            if (old > .6) c.set(x, top + 1, z, "moss_carpet");
            return;
        }
        boolean aisle = spoke < 1.2;
        int y = WALL + k - 1;
        for (int h = 0; h < y; h++) c.set(x, h, z, stone(c, x, h, z));
        if (old > .8 && !aisle) c.set(x, y, z, "moss_block"); // rows the wood has taken back
        else {
            c.set(x, y, z, ColosseumBowl.stair(aisle ? "stone_brick" : old > .45 ? "mossy_stone_brick" : "mossy_cobblestone", up));
            if (!aisle && k <= ROWS) bowl.seat(x, y + 1, z, up);
        }
    }

    private static String stone(ArenaCanvas c, int x, int y, int z) {
        double n = c.noise(x + y * 2.3, z - y * 1.7, .45, 7);
        return n > .72 ? "mossy_cobblestone" : n > .42 ? "mossy_stone_bricks" : n > .3 ? "cracked_stone_bricks" : "stone_bricks";
    }

    /** One of the eight: roots over the stands, a trunk that leans in, and boughs under the leaves. */
    private static void tree(ArenaCanvas c, double turn) {
        double[] foot = ColosseumBowl.at(turn, TREE_OUT), top = ColosseumBowl.at(turn, 11);
        c.trunk("jungle_wood", foot[0], 2, foot[1], foot[0], 16, foot[1], 6.2, 4.6);
        c.trunk("jungle_wood", foot[0], 16, foot[1], top[0], 52, top[1], 4.6, 3);
        for (int i = 0; i < 9; i++) {
            double a = Math.PI * 2 * i / 9 + turn * 40, len = 11 + c.dice.nextInt(7), x = foot[0], y = 10 + c.dice.nextInt(5), z = foot[1];
            for (int s = 1; s <= 8; s++) { // down over whatever lies there
                double f = s / 8.0, nx = foot[0] + Math.cos(a + f * .5) * len * f, nz = foot[1] + Math.sin(a + f * .5) * len * f;
                if (ColosseumBowl.out(nx, nz) < 1.5 || ColosseumBowl.inGate(nx, nz * .6)) break;
                double ny = Math.max(c.ground((int) Math.round(nx), (int) Math.round(nz)), y - 3.2);
                c.beam(x, y, z, nx, ny, nz, 2.3 - f * 1.5, 2.2 - f * 1.6, (q, w, e) -> BARK);
                x = nx;
                y = ny;
                z = nz;
            }
        }
        for (int i = 0; i < 4; i++) {
            double a = turn * 2 * Math.PI + Math.PI + (i - 1.5) * .75, y = 38 + i * 3, f = (y - 16) / 36;
            double x = foot[0] + (top[0] - foot[0]) * f, z = foot[1] + (top[1] - foot[1]) * f, len = 13 + c.dice.nextInt(6);
            c.trunk("jungle_wood", x, y, z, x + Math.cos(a) * len, y + 9, z + Math.sin(a) * len, 2, .9);
        }
    }

    /** A deck between two of the trees, with a rail, benches and a thatched roof. */
    private static void gallery(ArenaCanvas c, ColosseumBowl bowl, double from, double to, int y, boolean roofed) {
        for (int x = -78; x <= 78; x++) for (int z = -70; z <= 70; z++) {
            double t = ColosseumBowl.out(x, z);
            if (t < 9 || t > 21) continue;
            double turn = ColosseumBowl.turn(x, z, t);
            if (turn < from - .5) turn++;
            if (turn < from || turn > to) continue;
            double f = (turn - from) / (to - from), sag = y - 1.4 * Math.sin(f * Math.PI);
            int floor = (int) Math.round(sag), k = (int) Math.floor(t);
            if (k < 11 || k > 19) {
                if (roofed && (k == 10 || k == 20)) c.fill(x, floor + 7, z, "bamboo_mosaic");
                continue;
            }
            boolean beam = Math.floorMod((long) Math.floor(turn * 84), 7) == 0;
            c.fill(x, floor, z, k == 11 || k == 19 || beam ? "stripped_jungle_log[axis=" + (Math.abs(x) * SHORT > Math.abs(z) * ColosseumBowl.LONG ? "z" : "x") + "]" : PLANK);
            if (k == 11) c.fill(x, floor + 1, z, "jungle_fence");
            if (k == 14 || k == 17) {
                for (int h = 1; h < k - 12; h += 2) c.fill(x, floor + h, z, PLANK);
                if (!beam) {
                    String up = ColosseumBowl.up(x, z, t);
                    c.fill(x, floor + (k == 14 ? 1 : 2), z, ColosseumBowl.stair("jungle", up));
                    bowl.seat(x, floor + (k == 14 ? 2 : 3), z, up);
                }
            }
            if (!roofed) continue;
            if ((k == 11 || k == 19) && beam) for (int h = 1; h < 8; h++) c.set(x, floor + h, z, "stripped_jungle_log[axis=y]");
            int rise = 7 + Math.min(k - 9, 21 - k) / 2 + 1;
            c.fill(x, floor + rise, z, Math.floorMod((long) Math.floor(turn * 255), 6) == 0 ? "lime_wool" : "bamboo_mosaic");
        }
    }

    /** Leaves over everything but the middle, where the light falls in. */
    private static void canopy(ArenaCanvas c) {
        for (int i = 0; i < 420; i++) {
            double a = c.roll(0, Math.PI * 2), r = 36 + 48 * Math.sqrt(c.dice.nextDouble());
            double x = Math.cos(a) * r * 1.12, z = Math.sin(a) * r * .95, y = 57 - Math.abs(r - 56) * .22 + c.roll(-3, 4);
            boolean bloom = c.dice.nextInt(9) == 0;
            c.ball(x, y, z, c.roll(4.5, 8), c.roll(2.2, 3.6), .45, false, (q, w, e) -> bloom ? "flowering_azalea_leaves[persistent=true]" : "jungle_leaves[persistent=true]");
        }
    }

    private static void hang(ArenaCanvas c) {
        for (int i = 0; i < 1000; i++) { // vines from the leaves and off the decks
            double a = c.roll(0, Math.PI * 2), t = c.roll(1, 30);
            double[] p = ColosseumBowl.at(a / Math.PI / 2, t);
            int x = (int) Math.round(p[0]), z = (int) Math.round(p[1]), y = c.dice.nextInt(3) == 0 ? 34 : 60;
            while (y > 14 && c.free(x, y, z)) y--;
            while (y > 14 && !c.free(x, y, z)) y--;
            if (y <= 14) continue;
            int len = 3 + c.dice.nextInt(y > 40 ? 16 : 6);
            c.vine(x, y, z, Math.max(y - len, 13));
        }
        for (int i = 0; i < 42; i++) {
            double[] p = ColosseumBowl.at((i + .5) / 42, i % 2 == 0 ? 3 : 8);
            int x = (int) Math.round(p[0]), z = (int) Math.round(p[1]), y = 64;
            while (y > 30 && c.free(x, y, z)) y--;
            while (y > 30 && !c.free(x, y, z)) y--;
            if (y <= 30) continue;
            int low = 17 + c.dice.nextInt(9);
            for (int h = y; h > low; h--) c.fill(x, h, z, "chain[axis=y]");
            c.ball(x, low, z, 1.2, 1.2, 0, true, (q, w, e) -> "shroomlight");
        }
    }

    /** A stone face with a root through it, over a gate. */
    private static void arch(ArenaCanvas c, int s) {
        int x0 = (int) ColosseumBowl.LONG;
        for (int z = -9; z <= 9; z++) for (int y = 0; y < 23; y++) for (int d = 1; d < 9; d++) {
            if (Math.abs(z) <= 3 && y < ColosseumBowl.GATE_HEIGHT - 1) continue;
            if (y > 21 - Math.pow(Math.abs(z) / 9.0, 3) * 7 - c.noise(z, d, .4, 8) * 2) { c.set(s * (x0 + d), y, z, AIR); continue; }
            boolean brow = y >= 17 && y <= 18, nose = Math.abs(z) <= 1 && y > 9 && y < 17, cheek = Math.abs(z) > 6;
            if (d == 1 && !brow && !nose) { c.set(s * (x0 + d), y, z, AIR); continue; }
            if (d <= 3 && !cheek && !nose && y >= 14 && y <= 16 && Math.abs(z) >= 2) { c.set(s * (x0 + d), y, z, d == 3 && y == 15 && Math.abs(z) == 4 ? "shroomlight" : d == 3 ? "black_concrete" : AIR); continue; }
            c.set(s * (x0 + d), y, z, y == 9 && d == 2 && Math.abs(z) < 5 && z % 2 == 0 ? "bone_block[axis=y]" : stone(c, s * (x0 + d), y, z));
        }
        c.beam(s * (x0 + 7), 24, -10, s * (x0 + 1), 12, 8, 1.6, 1, (x, y, z) -> BARK);
        c.beam(s * (x0 + 1), 12, 8, s * (x0 + 1), 0, 10, 1.2, .8, (x, y, z) -> BARK);
    }

    private static void box(ArenaCanvas c, ColosseumBowl bowl) {
        int z0 = -(int) SHORT, w = ColosseumBowl.BOX;
        for (int x = -w; x <= w; x++) for (int d = 0; d < 9; d++) for (int y = 0; y < 19; y++) if (y > 5) c.set(x, y, z0 - d, AIR);
        c.trunk("jungle_wood", 0, 0, z0 - 6, 0, 5, z0 - 6, 7.4, 6.6); // on a stump
        for (int x = -w; x <= w; x++) for (int d = 0; d < 10; d++) {
            double r = Math.hypot(x, d - 5);
            if (r <= 7) c.set(x, 6, z0 - d, r > 5.6 ? "stripped_jungle_wood[axis=y]" : r > 3 ? "stripped_jungle_log[axis=y]" : "lime_carpet");
            if (r > 6 && r <= 7 && d < 6) c.set(x, 7, z0 - d, "jungle_fence");
            if (r <= 3) { c.set(x, 6, z0 - d, "stripped_jungle_log[axis=y]"); c.set(x, 7, z0 - d, "lime_carpet"); }
        }
        c.trunk("jungle_wood", -6, 6, z0 - 8, -2, 17, z0 - 6, 1.3, .8);
        c.trunk("jungle_wood", 6, 6, z0 - 8, 2, 17, z0 - 6, 1.3, .8);
        c.ball(0, 17, z0 - 4, 8, 2.6, .25, false, (x, y, z) -> c.noise(x, z, .4, 9) > .6 ? "flowering_azalea_leaves[persistent=true]" : "azalea_leaves[persistent=true]");
        for (int y = 7; y < 12; y++) for (int x = -1; x <= 1; x++) c.set(x, y, z0 - 7, y == 11 && x != 0 ? AIR : "stripped_jungle_wood[axis=y]");
        c.set(0, 7, z0 - 6, "jungle_slab[type=bottom]");
        bowl.throne = new ColosseumPlan.Seat(0, 8, z0 - 6, 0);
    }
}
