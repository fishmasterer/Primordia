package dev.primordia.core.arena;

import static dev.primordia.core.arena.ArenaCanvas.AIR;
import static dev.primordia.core.arena.ColosseumBowl.LONG;
import static dev.primordia.core.arena.ColosseumBowl.SHORT;

/** The taiga's colosseum: terraces of stone and turf in a hollow of the fir woods, inside a ring of giant standing stones with lit runes. */
final class StoneRing {
    private StoneRing() {}

    private static final int STONES = 27, WALK = 21;
    private static final ColosseumBowl.Stands STANDS = new ColosseumBowl.Stands(4, 10, 18, StoneRing::rock, "mossy_cobblestone_wall",
            (x, y, z) -> Math.floorMod(x * 7 + z * 3, 5) < 2 ? "mossy_cobblestone" : y % 3 == 0 ? "cobblestone" : "spruce", "stone_brick");

    private static String rock(int x, int y, int z) {
        int n = Math.floorMod(x * 31 + y * 17 + z * 13 + x * z, 10);
        return n < 4 ? "mossy_cobblestone" : n < 7 ? "cobblestone" : n < 9 ? "andesite" : "moss_block";
    }

    static void lay(ArenaCanvas c, ColosseumBowl bowl) {
        c.land((x, z) -> {
            double t = ColosseumBowl.out(x, z);
            return t < STANDS.rows() + 1 ? 0 : STANDS.top() + (t > WALK ? Math.pow(t - WALK, 1.1) * (.15 + .75 * c.noise(x, z, .05, 1)) : 0);
        }, (x, y, z) -> c.noise(x, z, .15, 2) > .6 ? "podzol" : c.noise(x, z, .3, 3) > .7 ? "coarse_dirt" : "grass_block", "dirt", "stone");
        bowl.rise = (x, z) -> ColosseumGround.hill(x, z, 19, -13, 15, 5) + ColosseumGround.hill(x, z, -23, -12, 11, 3) + ColosseumGround.ridge(x, z, -27, 14, -8, 18, 11, 3.4) + ColosseumGround.ridge(x, z, 5, 20, 27, 12, 7, -1.4);
        for (int x = -ColosseumBowl.HALF; x < ColosseumBowl.HALF; x++) for (int z = -ColosseumBowl.HALF; z < ColosseumBowl.HALF; z++) {
            double t = ColosseumBowl.out(x, z);
            if (t > 0) { bowl.stands(c, STANDS, x, z, t); continue; }
            double d = Math.hypot(x / LONG, z / SHORT), n = c.noise(x, z, .18, 4), a = Math.atan2(z / SHORT, x / LONG);
            double knot = .46 + .11 * Math.sin(a * 5), other = .46 - .11 * Math.sin(a * 5); // two bands that cross, laid in stone
            bowl.wet(c, x, z, (Math.abs(d - knot) < .028 || Math.abs(d - other) < .028 || d < .1) && c.noise(x, z, .6, 5) > .2 ? "polished_andesite" : n > .7 ? "moss_block" : n < .3 ? "podzol" : c.noise(x, z, .4, 6) > .6 ? "gravel" : "coarse_dirt", "dirt", "gravel", "water");
        }
        for (int i = 0; i < STONES; i++) {
            double turn = (i + .5) / STONES;
            slab(c, turn, i);
            if (i % 3 != 2) lintel(c, turn, (i + 1.5) / STONES);
        }
        ColosseumGround g = new ColosseumGround(c, bowl);
        ArenaCanvas.Brush old = (x, y, z) -> c.noise(x + y, z, .4, 20) > .55 ? "mossy_cobblestone" : "stone";
        c.beam(19, bowl.floor(19, -13) - 1, -13, 21, bowl.floor(19, -13) + 11, -13, 2.4, 1.4, old); // one stone still up, one down
        c.beam(9, bowl.floor(9, -17) + 1, -17, 1, bowl.floor(1, -20) + 1, -20, 1.8, 1.4, old);
        g.log(-25, 11, -10, 17, 1.8, "spruce_wood", "moss_carpet");
        g.rocks(-24, -12, 3.2, old);
        g.deadTree(9, 14, 15, 5.2, "spruce_wood");
        g.rocks(29, 8, 1.8, old);
        g.strew(8, "podzol", "fern", "fern", "brown_mushroom", "short_grass");
        ColosseumBowl.gates(c, 34, "mossy_stone_bricks", "gravel");
        for (int s = -1; s <= 1; s += 2) elk(c, s);
        box(c, bowl);
        for (double t : new double[]{.075, .425, .575, .925}) totem(c, t);
        for (int i = 0; i < 12; i++) {
            double[] p = ColosseumBowl.at((i + .5) / 12, 13.5);
            fire(c, (int) Math.round(p[0]), STANDS.top(), (int) Math.round(p[1]));
        }
        c.plants(4, "grass_block", (x, z) -> ColosseumBowl.out(x, z) < 11 ? 1 : 0, "short_grass", "fern", "fern");
        for (int i = 0; i < 850; i++) {
            double a = c.roll(0, Math.PI * 2), r = c.roll(62, 102);
            int x = (int) (Math.cos(a) * r), z = (int) (Math.sin(a) * r);
            if (ColosseumBowl.out(x, z) > WALK + 5 && Math.abs(z) > 6 && c.dice.nextInt(3) > 0) LakeLand.spruce(c, x, c.ground(x, z), z, 13 + c.dice.nextInt(13));
        }
    }

    /** One standing stone, broad side to the middle and leaning a little, with a rune cut into it. */
    private static void slab(ArenaCanvas c, double turn, int i) {
        double[] p = ColosseumBowl.at(turn, 17.5), out = ColosseumBowl.away(turn);
        double lean = (i * 7 % 5 - 2) * .025;
        int foot = STANDS.top() - 2, tall = 21;
        for (int y = 0; y < tall; y++) for (double u = -4; u <= 4; u += .5) for (double d = -1.6; d <= 1.6; d += .5) {
            double wide = 3.7 - y * .045 + c.noise(y, i * 9, .4, 7) * .7;
            if (Math.abs(u) > wide || y == tall - 1 && i % 3 == 2 && u > i % 4 - 2) continue;
            double q = u + y * lean;
            int x = (int) Math.round(p[0] - out[1] * q + out[0] * d), z = (int) Math.round(p[1] + out[0] * q + out[1] * d), h = y - 5;
            boolean cut = d < -1.2 && h > 0 && h < 11 && (Math.abs(u) < .6 || switch (i % 4) {
                case 0 -> Math.abs(Math.abs(u) - (h - 6) * .8) < .5 && h > 6;
                case 1 -> Math.abs(Math.abs(u) - (5 - h) * .8) < .5 && h < 5 || h == 9 && Math.abs(u) < 2.4;
                case 2 -> Math.abs(Math.hypot(u, h - 6) - 2.4) < .5;
                default -> (h == 3 || h == 8) && Math.abs(u) < 2.4;
            });
            c.set(x, foot + y, z, cut ? "sea_lantern" : y < 3 || c.noise(x + y, z, .3, 8) > .68 ? "mossy_cobblestone" : c.noise(x, z + y * 2, .35, 9) > .55 ? "andesite" : "stone");
        }
    }

    private static void lintel(ArenaCanvas c, double from, double to) {
        for (int i = 0; i <= 60; i++) {
            double[] p = ColosseumBowl.at(from + (to - from) * (i / 60.0 * 1.2 - .1), 17.5), out = ColosseumBowl.away(from + (to - from) * i / 60.0);
            for (double d = -2; d <= 2; d += .5) for (int y = 0; y < 4; y++) {
                int x = (int) Math.round(p[0] + out[0] * d), z = (int) Math.round(p[1] + out[1] * d);
                c.set(x, STANDS.top() + 18 + y, z, y == 3 ? "moss_block" : c.noise(x + y, z, .4, 10) > .6 ? "mossy_cobblestone" : "stone");
            }
        }
    }

    /** The head of an elk in dark wood over a gate, with antlers as wide as the stands. */
    private static void elk(ArenaCanvas c, int s) {
        double x0 = LONG + 5;
        ArenaCanvas.Brush fur = (x, y, z) -> c.noise(x + y, z, .5, 11) > .5 ? "spruce_wood[axis=y]" : "dark_oak_wood[axis=y]";
        c.ball(s * (x0 + 3), 15, 0, 6, 7, 0, true, fur);
        c.ball(s * (x0 - 1), 14, 0, 4.6, 5, 0, true, fur);
        c.ball(s * (x0 - 5), 11.6, 0, 3.4, 3, 0, true, (x, y, z) -> "stripped_spruce_wood[axis=y]");
        c.ball(s * (x0 - 8), 12.5, 0, 1.7, 1.5, 0, true, (x, y, z) -> "black_concrete");
        for (int e = -1; e <= 1; e += 2) {
            c.ball(s * (x0 - 3), 16.5, e * 3.6, 1.3, 1.3, 0, true, (x, y, z) -> "sea_lantern");
            c.beam(s * (x0 + 2), 19, e * 5, s * (x0 + 3), 21, e * 9, 1.6, .5, fur); // ears
            double[] was = {s * (x0 + 2), 21, e * 2};
            for (int i = 1; i <= 9; i++) {
                double[] p = {s * (x0 + 2 - i * .5), 21 + i * 1.7 + (i > 5 ? (i - 5) * .8 : 0), e * (2 + Math.sin(i / 9.0 * 2.2) * 15)};
                c.beam(was[0], was[1], was[2], p[0], p[1], p[2], 1.9 - i * .12, 1.8 - i * .12, (x, y, z) -> "stripped_birch_wood[axis=y]");
                if (i % 2 == 0) c.beam(p[0], p[1], p[2], p[0] - s * 5, p[1] + 5, p[2] + e * 1.5, 1.1, .2, (x, y, z) -> "stripped_birch_wood[axis=y]");
                was = p;
            }
        }
    }

    private static void totem(ArenaCanvas c, double turn) {
        double[] p = ColosseumBowl.at(turn, 3);
        int x = (int) Math.round(p[0]), z = (int) Math.round(p[1]), s = x > 0 ? -1 : 1;
        String[] paint = {"red_terracotta", "cyan_terracotta", "yellow_terracotta", "white_terracotta"};
        for (int y = 0; y < 26; y++) for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) {
            if (Math.abs(a) == 2 && Math.abs(b) == 2) continue;
            int h = y % 6, face = y / 6;
            boolean front = a == s * 2;
            c.set(x + a, y, z + b, front && h == 4 && Math.abs(b) == 1 ? "black_concrete" : front && h == 2 && face % 2 == 0 ? "white_concrete" : front && h == 3 && b == 0 ? "orange_terracotta" : h == 0 || h == 5 ? "spruce_wood[axis=y]" : front || h == 1 ? paint[(face + (h == 1 ? 1 : 0)) % 4] : "stripped_spruce_wood[axis=y]");
        }
        for (int i = -7; i <= 7; i++) for (int h = 0; h < 4 - Math.abs(i) / 3; h++) if (Math.abs(i) > 2) c.set(x, 20 + h + Math.abs(i) / 3, z + i, paint[(h + 1) % 4]); // wings
    }

    private static void fire(ArenaCanvas c, int x, int y, int z) {
        c.disc(x, y - 1, z, 2, "cobblestone");
        c.disc(x, y, z, 1.4, "netherrack");
        c.set(x, y + 1, z, "fire");
        for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) c.set(x + o[0], y + 1, z + o[1], "fire");
    }

    private static void box(ArenaCanvas c, ColosseumBowl bowl) {
        int z0 = -(int) SHORT, w = ColosseumBowl.BOX;
        for (int x = -w; x <= w; x++) for (int d = 0; d < 11; d++) {
            int z = z0 - d, a = Math.abs(x);
            for (int y = 0; y < 6; y++) c.set(x, y, z, y == 5 ? "spruce_planks" : rock(x, y, z));
            for (int y = 6; y < 20; y++) c.set(x, y, z, AIR);
            if (d == 0) c.set(x, 6, z, "spruce_fence");
            if (d == 10) for (int y = 6; y < 15; y++) c.set(x, y, z, a % 3 == 0 ? "spruce_wood[axis=y]" : "mossy_cobblestone");
            if (d > 0 && d < 9 && a < 3) c.set(x, 6, z, a == 2 ? "brown_carpet" : "green_carpet");
            if (a > w - 2 && (d < 2 || d > 8)) for (int y = 6; y < 15; y++) c.set(x, y, z, c.noise(x + y, z, .5, 12) > .5 ? "mossy_cobblestone" : "stone");
        }
        for (int x = -w - 2; x <= w + 2; x++) for (int d = -2; d < 13; d++) for (int y = 0; y < 4; y++) // one flat stone for a roof
            if (Math.abs(x) + Math.abs(d - 5) < 15 - (y == 3 ? 1 : 0) + c.noise(x, d, .5, 13) * 1.5) c.set(x, 15 + y, z0 - d, y == 3 ? "moss_block" : c.noise(x + y, d, .3, 14) > .6 ? "mossy_cobblestone" : "stone");
        c.set(-4, 14, z0 - 5, "lantern[hanging=true]");
        c.set(4, 14, z0 - 5, "lantern[hanging=true]");
        for (int x = -1; x <= 1; x++) for (int y = 6; y < 11; y++) c.set(x, y, z0 - 8, y == 10 && x == 0 ? AIR : "stripped_spruce_wood[axis=y]");
        c.set(0, 6, z0 - 7, "spruce_slab[type=bottom]");
        bowl.throne = new ColosseumPlan.Seat(0, 7, z0 - 7, 0);
    }
}
