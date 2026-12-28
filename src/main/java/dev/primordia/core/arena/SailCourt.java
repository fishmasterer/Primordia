package dev.primordia.core.arena;

import static dev.primordia.core.arena.ArenaCanvas.AIR;
import static dev.primordia.core.arena.ColosseumBowl.LONG;
import static dev.primordia.core.arena.ColosseumBowl.SHORT;

/** The desert's colosseum: two tiers of sandstone with a colonnade on top, striped sails over the seats and a stone beast over each gate. */
final class SailCourt {
    private SailCourt() {}

    private static final String STONE = "sandstone", CUT = "cut_sandstone", SMOOTH = "smooth_sandstone", CARVED = "chiseled_sandstone", RED = "cut_red_sandstone";
    private static final int WALL = 4, ROWS = 13, WALK = 17, STEP = 23, TIER = 27, END = 32, ROOF = 41;
    private static final int SPOKES = 22;

    static void lay(ArenaCanvas c, ColosseumBowl bowl) {
        c.land((x, z) -> {
            double t = ColosseumBowl.out(x, z);
            if (t <= END + 2) return 0;
            double k = t - END - 2;
            return Math.min(1, k / 12) * (c.noise(x, z, .045, 1) * 15 - 3 + c.noise(x, z, .13, 2) * 2);
        }, (x, y, z) -> "sand", "sand", STONE);
        bowl.rise = (x, z) -> ColosseumGround.ridge(x, z, -30, -14, -6, -20, 12, 4) + ColosseumGround.ridge(x, z, 4, 17, 28, 9, 13, 4.4) + ColosseumGround.hill(x, z, -20, 14, 11, 2.6) + ColosseumGround.hill(x, z, 17, -14, 10, -2.4);
        for (int x = -ColosseumBowl.HALF; x < ColosseumBowl.HALF; x++) for (int z = -ColosseumBowl.HALF; z < ColosseumBowl.HALF; z++) column(c, bowl, x, z);
        ColosseumGround g = new ColosseumGround(c, bowl);
        g.deadTree(-13, 11, 19, 2.4, "stripped_oak_wood");
        g.rocks(20, 14, 3.4, (x, y, z) -> c.noise(x, y + z, .4, 20) > .5 ? "smooth_red_sandstone" : RED);
        g.rocks(-27, -13, 2.6, (x, y, z) -> c.noise(x, y + z, .4, 20) > .5 ? "smooth_red_sandstone" : RED);
        g.column(9, -19, 9, 2.6, SMOOTH, CARVED);
        g.column(27, -5, 5, 1.9, SMOOTH, CARVED);
        g.bones(-24, 20, .12, 3.4);
        g.strew(70, "sand", "dead_bush");
        ColosseumBowl.gates(c, END + 2, RED, SMOOTH);
        for (int s = -1; s <= 1; s += 2) beast(c, s);
        box(c, bowl);
        sails(c);
        for (int s = -1; s <= 1; s += 2) for (int e = -1; e <= 1; e += 2) {
            double[] p = ColosseumBowl.at((s > 0 ? 0 : .5) + e * .085, 4);
            obelisk(c, (int) Math.round(p[0]), (int) Math.round(p[1]));
        }
        for (int i = 0; i < 12; i++) {
            double[] p = ColosseumBowl.at((i + .5) / 12, 1);
            if (p[1] < 0 && Math.abs(p[0]) < ColosseumBowl.BOX + 3 || Math.abs(p[1]) < 9) continue;
            ColosseumBowl.brazier(c, (int) Math.round(p[0]), WALL + 1, (int) Math.round(p[1]), 2, CARVED, "gold_block");
        }
    }

    private static void column(ArenaCanvas c, ColosseumBowl bowl, int x, int z) {
        double t = ColosseumBowl.out(x, z);
        if (t > END + 1) return;
        int k = (int) Math.ceil(t);
        double turn = ColosseumBowl.turn(x, z, t);
        if (k == 0) {
            double d = Math.hypot(x / LONG, z / SHORT);
            boolean sign = d > .34 && d < .38 || d > .43 && d < .455 || d < .34 && Math.abs(Math.sin(turn * Math.PI * 8)) < .10 + (.34 - d) * .5;
            bowl.sand(c, x, z, sign && c.noise(x, z, .7, 5) > .2 ? "red_sand" : c.noise(x, z, .25, 4) > .8 ? SMOOTH : "sand", "sandstone");
            return;
        }
        for (int y = -4; y < 0; y++) c.set(x, y, z, STONE);
        double spoke = ColosseumBowl.spoke(turn, t, SPOKES);
        String up = ColosseumBowl.up(x, z, t);
        if (k == 1) {
            for (int y = 0; y <= WALL; y++) c.set(x, y, z, y == 0 ? RED : y == WALL ? CARVED : y == 3 ? "orange_terracotta" : CUT);
            c.set(x, WALL + 1, z, "sandstone_wall");
            return;
        }
        if (k <= ROWS) { // the lower seats
            rows(c, bowl, x, z, WALL + k - 1, spoke < 1.2, up, 0);
            return;
        }
        int walk = WALL + ROWS;
        if (k <= WALK) { // a broad walk behind them
            for (int y = 0; y < walk; y++) c.set(x, y, z, y == walk - 1 ? k == ROWS + 1 ? CARVED : SMOOTH : STONE);
            return;
        }
        int foot = walk + STEP - WALK;
        if (k <= TIER + 1 && k > WALK) { // the upper seats stand on a wall of arches
            boolean face = k == WALK + 1;
            double arch = Math.floorMod((long) Math.floor(turn * 360), 6);
            boolean hole = arch >= 1 && arch <= 4;
            for (int y = 0; y < foot; y++) {
                int h = y - walk;
                String b = h < 0 ? STONE : h == foot - walk - 1 ? CARVED : CUT;
                if (h >= 0 && h < 4 && hole && k <= WALK + 3 && !(h == 3 && (arch == 1 || arch == 4))) b = k == WALK + 3 ? "magenta_terracotta" : AIR;
                c.set(x, y, z, b);
            }
            if (face) {
                c.set(x, foot, z, "sandstone_wall");
                return;
            }
            rows(c, bowl, x, z, foot + k - WALK - 2, spoke < 1.2, up, foot - 1);
            return;
        }
        // the colonnade round the top, and the outer wall
        int top = foot + TIER - WALK;
        long post = Math.floorMod((long) Math.floor(turn * 480), 5);
        for (int y = 0; y < top; y++) {
            boolean outer = k > END - 1;
            long arch = Math.floorMod((long) Math.floor(turn * 240), 5);
            boolean hole = outer && arch >= 1 && arch <= 3 && Math.floorMod(y, 9) < 6 && !(Math.floorMod(y, 9) == 5 && arch != 2);
            c.set(x, y, z, hole ? k > END ? AIR : "brown_terracotta" : Math.floorMod(y, 9) == 7 ? RED : y == top - 1 ? SMOOTH : CUT);
        }
        for (int y = top; y < ROOF; y++) {
            boolean pillar = (k == TIER + 2 || k == END) && post < 2;
            if (pillar) c.set(x, y, z, y == top || y == ROOF - 1 ? CARVED : CUT);
        }
        c.set(x, ROOF, z, k == TIER + 2 || k >= END ? RED : SMOOTH);
        if (k == END + 1 || k == TIER + 2) c.set(x, ROOF + 1, z, post % 2 == 0 ? CARVED : "sandstone_slab[type=bottom]");
    }

    /** One column of a tier of seats whose top block is at {@code y}. */
    private static void rows(ArenaCanvas c, ColosseumBowl bowl, int x, int z, int y, boolean aisle, String up, int from) {
        for (int h = Math.max(0, from); h < y; h++) c.set(x, h, z, STONE);
        c.set(x, y, z, ColosseumBowl.stair(aisle ? "red_sandstone" : SMOOTH, up));
        if (!aisle) bowl.seat(x, y + 1, z, up);
    }

    /** Sails of wool from the colonnade in over the seats, two sectors in three. */
    private static void sails(ArenaCanvas c) {
        for (int x = -90; x <= 90; x++) for (int z = -82; z <= 82; z++) {
            double t = ColosseumBowl.out(x, z);
            if (t < 7 || t > TIER + 2) continue;
            double turn = ColosseumBowl.turn(x, z, t), s = turn * 36, in = s - Math.floor(s);
            int sector = (int) Math.floor(s);
            if (sector % 3 == 2 || Math.abs(z) < 11 && t < 16) continue;
            double from = 11 - 4 * Math.pow(Math.abs(in - .5) * 2, 2); // the inner edge hangs in a curve
            if (t < from) continue;
            double k = (t - 7) / (TIER + 2 - 7.0), y = 33 + 8 * k - 2.4 * Math.sin(k * Math.PI);
            c.fill(x, (int) Math.round(y), z, Math.floorMod((int) Math.floor(turn * 144), 2) == 0 ? "magenta_wool" : "white_wool");
        }
        for (int i = 0; i < 36; i++) {
            double[] rim = ColosseumBowl.at(i / 36.0, TIER + 3), in = ColosseumBowl.at(i / 36.0, 9);
            int x = (int) Math.round(rim[0]), z = (int) Math.round(rim[1]);
            for (int y = ROOF; y < ROOF + 9; y++) c.set(x, y, z, "stripped_jungle_log[axis=y]");
            c.set(x, ROOF + 9, z, "gold_block");
            if (Math.abs(in[1]) > 11) c.beam(rim[0], ROOF + 7, rim[1], in[0], 34, in[1], .1, .1, (a, b, d) -> "stripped_jungle_log[axis=" + (Math.abs(rim[0]) > Math.abs(rim[1]) ? "x" : "z") + "]");
        }
    }

    private static void obelisk(ArenaCanvas c, int x, int z) {
        for (int y = 0; y < 27; y++) {
            int r = y < 7 ? 2 : 1;
            for (int i = -r; i <= r; i++) for (int k = -r; k <= r; k++) c.set(x + i, y, z + k, y == 6 || y == 18 ? "lapis_block" : y % 6 == 3 ? CARVED : SMOOTH);
        }
        for (int i = -1; i <= 1; i++) for (int k = -1; k <= 1; k++) c.set(x + i, 27, z + k, "gold_block");
        c.set(x, 28, z, "gold_block");
        c.set(x, 29, z, "gold_block");
    }

    /** The head and paws of a stone beast that lies over a gate, looking at the sand. */
    private static void beast(ArenaCanvas c, int s) {
        double x0 = s * (LONG + 9);
        ArenaCanvas.Brush skin = (x, y, z) -> c.noise(x + y * 3, z, .3, 8) > .7 ? CUT : SMOOTH;
        for (int y = 0; y < 13; y++) for (int z = -8; z <= 8; z++) for (int d = 4; d < 22; d++) {
            int x = (int) (s * (LONG + d));
            if (Math.abs(z) > 4 || y > 8) c.set(x, y, z, y == 12 ? CARVED : CUT);
        }
        for (int y = 13; y < 34; y++) for (int z = -9; z <= 9; z++) for (int d = 2; d < 24; d++) if (!(d > 16 && y > 26)) {
            int x = (int) (s * (LONG + d));
            if (y > 13 + (d - 2) * .5) c.set(x, y, z, AIR);
        }
        c.ball(x0 + s * 5, 19, 0, 8.5, 9, 0, true, skin);
        c.ball(x0, 20, 0, 6.5, 6.5, 0, true, skin);
        c.ball(x0 - s * 5, 17.6, 0, 4.4, 3.4, 0, true, skin); // the snout
        for (int z = -8; z <= 8; z++) for (int y = 14; y < 31; y++) for (int d = 0; d < 3; d++) { // the cloth behind its cheeks, in stripes
            double w = 10.5 - Math.abs(y - 21) * .28;
            if (Math.abs(z) > w || Math.abs(z) < 6 && y < 26) continue;
            c.fill((int) Math.round(x0 + s * (4 + d)), y, z, y % 3 == 0 ? "gold_block" : "lapis_block");
        }
        for (int e = -1; e <= 1; e += 2) {
            for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) for (int d = -7; d < 0; d++) {
                int x = (int) Math.round(x0 + s * d), y = 22 + j, z = e * (3 + i);
                if (c.free(x, y, z)) continue;
                c.set(x, y, z, i == 0 && j == 0 ? "shroomlight" : "black_concrete");
                break;
            }
            c.beam(x0 + s * 3, 26, e * 5, x0 + s * 1, 33, e * 8, 1.8, .4, (x, y, z) -> "gold_block"); // horns
            for (int d = 0; d < 11; d++) for (int y = 9; y < 12; y++) for (int z = 5; z <= 8; z++) c.set((int) (s * (LONG + 1 + d)), y, e * z, d == 0 && y < 11 && z % 2 == 0 ? "black_concrete" : SMOOTH);
        }
        for (int z = -3; z <= 3; z++) for (int d = -11; d < 0; d++) { // the mouth
            int x = (int) Math.round(x0 + s * d);
            if (c.free(x, 16, z)) continue;
            c.set(x, 16, z, Math.abs(z) % 2 == 1 ? "bone_block[axis=y]" : "black_concrete");
            break;
        }
    }

    /** The ruler's box: steps, a floor of blue tiles, gold posts and a canopy. */
    private static void box(ArenaCanvas c, ColosseumBowl bowl) {
        int z0 = -(int) SHORT, w = ColosseumBowl.BOX;
        for (int x = -w; x <= w; x++) for (int d = 0; d < 10; d++) {
            int z = z0 - d;
            for (int y = 0; y < 7; y++) c.set(x, y, z, d == 0 && y > 1 && Math.abs(x) % 3 != 0 ? "lapis_block" : d == 0 ? "gold_block" : CUT);
            for (int y = 7; y < 20; y++) c.set(x, y, z, AIR);
            c.set(x, 6, z, d == 0 || Math.abs(x) == w ? "gold_block" : (x + d) % 2 == 0 ? "lapis_block" : SMOOTH);
            if (d == 0) c.set(x, 7, z, "sandstone_wall");
            if (d == 9) for (int y = 7; y < 17; y++) c.set(x, y, z, y == 12 || Math.abs(x) % 4 == 0 ? "gold_block" : "magenta_terracotta");
            if (d >= 1 && Math.abs(x) <= 1 && d < 7) c.set(x, 7, z, "magenta_carpet");
            c.set(x, 16 + (Math.abs(x) < 3 ? 2 : Math.abs(x) < 5 ? 1 : 0), z, Math.floorMod(x, 2) == 0 ? "magenta_wool" : "white_wool");
        }
        for (int x : new int[]{-w, w}) for (int d : new int[]{0, 9}) for (int y = 7; y < 17; y++) c.set(x, y, z0 - d, y == 7 || y == 16 ? "gold_block" : "stripped_jungle_log[axis=y]");
        for (int x = -w; x <= w; x++) c.set(x, 15, z0, Math.floorMod(x, 2) == 0 ? "gold_block" : AIR);
        for (int x = -1; x <= 1; x++) c.set(x, 7, z0 - 6, "gold_block");
        for (int x = -1; x <= 1; x++) for (int y = 8; y < 12; y++) c.set(x, y, z0 - 7, y == 11 && x != 0 ? AIR : "gold_block");
        bowl.throne = new ColosseumPlan.Seat(0, 8, z0 - 6, 0);
    }
}
