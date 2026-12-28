package dev.primordia.core.arena;

import static dev.primordia.core.arena.ArenaCanvas.AIR;
import static dev.primordia.core.arena.ColosseumBowl.LONG;
import static dev.primordia.core.arena.ColosseumBowl.SHORT;

/** The savanna's colosseum: a bowl of red earth, mud towers bristling with beams along its rim, and pairs of great tusks that curve in over the sand. */
final class TuskRing {
    private TuskRing() {}

    private static final String MUD = "packed_mud", BRICK = "mud_bricks", IVORY = "bone_block[axis=y]", POLE = "stripped_acacia_log";
    private static final int WALK = 18, RIM = 23, TOWERS = 20;
    private static final ColosseumBowl.Stands STANDS = new ColosseumBowl.Stands(4, 13, 20,
            (x, y, z) -> y < 1 ? "granite" : y == 2 && Math.floorMod(x + z, 4) < 2 ? "white_terracotta" : y == 2 ? "red_terracotta" : y == 3 ? BRICK : MUD, "mud_brick_wall",
            (x, y, z) -> y % 4 == 0 ? "granite" : "mud_brick", "acacia");

    static void lay(ArenaCanvas c, ColosseumBowl bowl) {
        c.land((x, z) -> {
            double t = ColosseumBowl.out(x, z), n = c.noise(x, z, .05, 1);
            if (t < RIM + 1) return 0;
            double far = Math.max(0, t - 34);
            return Math.min(1, (t - RIM - 1) / 5) * (12 + n * 5) + (n > .55 && far > 4 ? Math.min(22, far * 1.6) * Math.min(1, (n - .55) * 9) : 0);
        }, (x, y, z) -> y > 20 ? "terracotta" : c.noise(x, z, .2, 2) > .55 ? "coarse_dirt" : "grass_block", "terracotta", "red_terracotta");
        bowl.rise = (x, z) -> ColosseumGround.hill(x, z, 20, 13, 15, 5) + ColosseumGround.ridge(x, z, -29, -10, -13, -19, 12, 3.8) + ColosseumGround.hill(x, z, 22, -16, 10, 2.4) + ColosseumGround.hill(x, z, -17, 15, 11, -1.4);
        for (int x = -ColosseumBowl.HALF; x < ColosseumBowl.HALF; x++) for (int z = -ColosseumBowl.HALF; z < ColosseumBowl.HALF; z++) column(c, bowl, x, z);
        for (int i = 0; i < TOWERS; i++) tower(c, (i + .5) / TOWERS, 13 + i * 5 % 4 * 2, 4.2);
        ColosseumGround g = new ColosseumGround(c, bowl);
        g.rocks(21, 13, 4, (x, y, z) -> c.noise(x, z + y * 1.5, .3, 20) > .55 ? "terracotta" : "granite");
        g.deadTree(-20, -15, 17, 1.1, "acacia_wood");
        for (int[] p : new int[][]{{22, -17}, {27, -13}, {-4, 22}, {-29, 9}}) SavannaLand.mound(c, p[0], bowl.floor(p[0], p[1]), p[1]);
        g.bones(-3, -20, .1, 3.2);
        g.strew(60, "red_sand", "dead_bush");
        ColosseumBowl.gates(c, RIM + 9, BRICK, "red_sand");
        for (int s = -1; s <= 1; s += 2) gate(c, s);
        box(c, bowl);
        for (int i = 0; i < 14; i++) if (i != 10 && i != 3) shade(c, (i + .5) / 14);
        for (double t : new double[]{.09, .165, .335, .41, .59, .665, .835, .91}) tusk(c, t);
        for (int i = 0; i < 64; i++) {
            double[] p = ColosseumBowl.at((i + c.roll(0, 1)) / 64, c.roll(31, 54));
            int x = (int) p[0], z = (int) p[1], y = c.ground(x, z);
            if (Math.abs(z) > 9 && y < 34 && Math.abs(x) < 96 && Math.abs(z) < 96) SavannaLand.acacia(c, x, y, z, 9 + c.dice.nextInt(5));
        }
    }

    private static void column(ArenaCanvas c, ColosseumBowl bowl, int x, int z) {
        double t = ColosseumBowl.out(x, z);
        if (t > RIM + 1) return;
        int k = (int) Math.ceil(t);
        double turn = ColosseumBowl.turn(x, z, t);
        if (k == 0) { // a sun of white clay in red sand
            double d = Math.hypot(x / LONG, z / SHORT), ray = Math.abs(Math.sin(turn * Math.PI * 12));
            boolean sun = d < .16 || d > .22 && d < .27 || d > .3 && d < .62 && ray < .36 * (.66 - d) / .36;
            bowl.wet(c, x, z, sun && c.noise(x, z, .6, 3) > .18 ? "smooth_sandstone" : c.noise(x, z, .22, 4) > .72 ? "orange_terracotta" : "red_sand", "red_sandstone", "packed_mud", "water");
            return;
        }
        if (bowl.stands(c, STANDS, x, z, t)) return;
        int top = STANDS.top(), post = Math.floorMod((int) Math.floor(turn * 390), 4);
        if (k <= WALK) {
            for (int y = -4; y < top; y++) c.set(x, y, z, y == top - 1 ? "terracotta" : MUD);
            return;
        }
        int high = top + 7 + (k == WALK + 1 ? 0 : 1); // the wall between the towers, with rounded teeth and beams through it
        for (int y = -4; y < high; y++) c.set(x, y, z, y == top + 4 && k == WALK + 1 ? Math.floorMod((int) Math.floor(turn * 390), 2) == 0 ? "white_terracotta" : "red_terracotta" : c.noise(x + y, z, .4, 5) > .55 ? "terracotta" : MUD);
        if (k == WALK + 1 && post < 2) for (int y = high; y < high + 3 - post; y++) c.set(x, y, z, MUD);
    }

    /** A tower of mud, narrower to the top, with rows of beams that stick out of it. */
    private static void tower(ArenaCanvas c, double turn, int tall, double wide) {
        double[] p = ColosseumBowl.at(turn, WALK + 2);
        int foot = STANDS.top() + 1;
        for (int y = -2; y < tall + foot; y++) {
            double r = wide * (y < foot ? 1 : 1 - Math.pow((y - foot) / (double) tall, 2.6) * .75);
            for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) if (Math.hypot(x, z) <= r + .2) {
                boolean window = y == foot + 5 && Math.min(Math.abs(x), Math.abs(z)) == 0 && Math.hypot(x, z) > r - 1;
                c.set((int) Math.round(p[0]) + x, y, (int) Math.round(p[1]) + z, window ? "shroomlight" : c.noise(x + y * 1.4, z + p[0], .4, 6) > .6 ? "terracotta" : MUD);
            }
            if (y > foot && (y - foot) % 4 == 3 && y < tall + foot - 3) for (int i = 0; i < 6; i++) {
                double a = i * Math.PI / 3 + y;
                c.trunk(POLE, p[0], y, p[1], p[0] + Math.cos(a) * (r + 2), y, p[1] + Math.sin(a) * (r + 2), 0, 0);
            }
        }
        for (int y = 0; y < 4; y++) c.set((int) Math.round(p[0]), tall + foot + y, (int) Math.round(p[1]), y == 3 ? IVORY : POLE + "[axis=y]");
    }

    private static void tusk(ArenaCanvas c, double turn) {
        double[] was = null;
        for (int i = 0; i <= 24; i++) {
            double f = i / 24.0, a = f * Math.PI * .62, out = 16 + 2.5 * Math.sin(a * 1.6) - 17 * Math.pow(f, 1.9), y = 13 + Math.sin(a) * 30;
            double[] q = ColosseumBowl.at(turn, out), p = {q[0], y, q[1]};
            if (was != null) {
                boolean ring = i == 3 || i == 7;
                c.beam(was[0], was[1], was[2], p[0], p[1], p[2], (ring ? 3.1 : 2.7) - f * 2, 2.6 - f * 2, (x, h, z) -> ring ? "gold_block" : f > .3 && c.noise(x + h, z, .5, 7) > .75 ? "smooth_quartz" : IVORY);
            }
            was = p;
        }
    }

    /** A round roof of thatch on poles over the upper seats. */
    private static void shade(ArenaCanvas c, double turn) {
        double[] p = ColosseumBowl.at(turn, 10.5);
        int x = (int) Math.round(p[0]), z = (int) Math.round(p[1]);
        if (Math.abs(z) < 13) return;
        for (int[] o : new int[][]{{-4, -4}, {4, -4}, {-4, 4}, {4, 4}}) for (int y = 23; y > 4 && !ArenaCanvas.solid(c.get(x + o[0], y, z + o[1])); y--) c.set(x + o[0], y, z + o[1], POLE + "[axis=y]");
        for (int h = 0; h < 5; h++) c.disc(x, 23 + h, z, 7.4 - h * 1.7, h == 1 ? "stripped_acacia_wood[axis=y]" : "hay_block[axis=y]");
    }

    /** Two thick towers with a painted face of clay between them. */
    private static void gate(ArenaCanvas c, int s) {
        int x0 = (int) LONG;
        for (int d = 0; d < 9; d++) for (int z = -10; z <= 10; z++) for (int y = 0; y < 27; y++) {
            int a = Math.abs(z);
            if (a <= 3 && y < ColosseumBowl.GATE_HEIGHT) continue;
            if (y > 25 - a * a * .05 - (d > 6 ? (d - 6) * 3 : 0)) { c.set(s * (x0 + d), y, z, AIR); continue; }
            boolean eye = Math.hypot(a - 5, y - 17) < 2.4, pupil = Math.hypot(a - 5, y - 17) < 1.3, nose = a < 2 && y > 11 && y < 19, stripe = !eye && (y == 21 || y == 22) && a > 1, tooth = y > 6 && y < 10 && a < 6 && a % 2 == 1;
            c.set(s * (x0 + d - (nose ? 1 : 0)), y, z, d > 1 ? MUD : pupil ? "black_concrete" : eye || tooth ? "white_concrete" : stripe ? "yellow_terracotta" : a > 7 && y % 4 < 2 ? "white_terracotta" : nose ? "orange_terracotta" : y < 11 && a < 7 ? "black_terracotta" : "red_terracotta");
        }
        for (int i = -8; i <= 8; i++) c.beam(s * (x0 + 4), 23 - i * i * .05, i, s * (x0 + 4 + Math.abs(i) * .3), 33 - i * i * .1, i * 1.6, .6, .1, (x, y, z) -> z % 3 == 0 ? "orange_wool" : "hay_block[axis=y]"); // a mane of straw
        for (int e = -1; e <= 1; e += 2) c.beam(s * (x0 + 1), 9, e * 7, s * (x0 - 7), 15, e * 9, 1.8, .3, (x, y, z) -> IVORY);
    }

    private static void box(ArenaCanvas c, ColosseumBowl bowl) {
        int z0 = -(int) SHORT, w = ColosseumBowl.BOX;
        for (int x = -w; x <= w; x++) for (int d = 0; d < 11; d++) {
            int z = z0 - d, a = Math.abs(x);
            for (int y = 0; y < 6; y++) c.set(x, y, z, y == 5 ? "terracotta" : (a + y) % 4 == 0 ? "white_terracotta" : y == 3 ? "yellow_terracotta" : "red_terracotta");
            for (int y = 6; y < 30; y++) c.set(x, y, z, AIR);
            if (d == 0) c.set(x, 6, z, "acacia_fence");
            if (d == 10) for (int y = 6; y < 16; y++) c.set(x, y, z, a % 3 == 0 ? POLE + "[axis=y]" : "orange_terracotta");
            if (d > 0 && d < 9 && a < 3) c.set(x, 6, z, a == 2 ? "yellow_carpet" : "orange_carpet");
            if (a == w && (d == 0 || d == 10)) for (int y = 6; y < 16; y++) c.set(x, y, z, POLE + "[axis=y]");
        }
        for (int h = 0; h < 9; h++) for (int x = -10; x <= 10; x++) for (int d = -2; d < 13; d++) if (Math.max(Math.abs(x) - 2.5, Math.abs(d - 5) + 0.0) <= 7.4 - h * .9) c.set(x, 15 + h, z0 - d, h == 2 ? "stripped_acacia_wood[axis=y]" : "hay_block[axis=y]");
        for (int e = -1; e <= 1; e += 2) c.beam(e * 2, 8, z0 - 8, e * 5, 13, z0 - 8, 1, .2, (x, y, z) -> IVORY);
        for (int x = -1; x <= 1; x++) for (int y = 6; y < 10; y++) c.set(x, y, z0 - 8, "gold_block");
        c.set(0, 6, z0 - 7, "acacia_slab[type=bottom]");
        bowl.throne = new ColosseumPlan.Seat(0, 7, z0 - 7, 0);
    }
}
