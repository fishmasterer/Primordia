package dev.primordia.core.arena;

import static dev.primordia.core.arena.ArenaCanvas.AIR;
import static dev.primordia.core.arena.ColosseumBowl.LONG;
import static dev.primordia.core.arena.ColosseumBowl.SHORT;

/** The caves' colosseum: stands of deepslate inside a hollow stone as big as a hill, its walls all amethyst, with giant crystals leaning in. */
final class GeodeHall {
    private GeodeHall() {}

    private static final int WALK = 17, DOME = 56;
    private static final String GEM = "amethyst_block", GLOW = "pearlescent_froglight[axis=y]";
    private static final ColosseumBowl.Stands STANDS = new ColosseumBowl.Stands(4, 13, 20,
            (x, y, z) -> y == 3 ? "polished_deepslate" : y == 1 && Math.floorMod(x + z, 7) == 0 ? "sea_lantern" : "deepslate_bricks", "polished_deepslate_wall",
            (x, y, z) -> y % 5 == 0 ? "polished_tuff" : "deepslate_tile", "tuff_brick");

    static void lay(ArenaCanvas c, ColosseumBowl bowl) {
        bowl.rise = (x, z) -> ColosseumGround.hill(x, z, -20, 13, 15, 4.8) + ColosseumGround.ridge(x, z, 13, 18, 28, 10, 11, 3.4) + ColosseumGround.hill(x, z, -22, -15, 11, 3) + ColosseumGround.hill(x, z, 19, -14, 14, -3);
        for (int x = -ColosseumBowl.HALF; x < ColosseumBowl.HALF; x++) for (int z = -ColosseumBowl.HALF; z < ColosseumBowl.HALF; z++) {
            double t = ColosseumBowl.out(x, z);
            if (t > 46) continue; // nobody sees past the rock
            for (int y = ArenaPlan.LOW; y <= ArenaPlan.HIGH; y++) {
                double q = Math.hypot(t / 31, (y - 10) / (double) (DOME - 10)) + (c.noise(x + y * .6, z - y * .4, .11, 1) - .5) * .1;
                if (y < 0 || y < STANDS.top() && t <= WALK + 1) q = y < 0 ? 2 : 0;
                if (q > 1) c.set(x, y, z, y < 0 ? "deepslate" : q < 1.05 ? c.noise(x + y, z - y, .3, 2) > .92 ? GLOW : c.noise(x - y, z + y, .25, 3) > .4 ? GEM : "purple_terracotta" : q < 1.09 ? "calcite" : q < 1.2 ? "smooth_basalt" : "deepslate");
            }
            column(c, bowl, x, z, t);
        }
        for (int i = 0; i < 22; i++) {
            double turn = (i + .5) / 22;
            double[] p = ColosseumBowl.at(turn, WALK + 7);
            if (Math.abs(p[1]) < 13) continue;
            cluster(c, p[0], STANDS.top() - 1, p[1], ColosseumBowl.away(turn), 15 + i * 7 % 5 * 2.6, i);
        }
        ColosseumGround g = new ColosseumGround(c, bowl);
        for (int[] p : new int[][]{{-21, 13, 11}, {19, -14, 9}, {26, 12, 7}}) for (int k = 0; k < 5; k++) crystal(c, p[0], bowl.floor(p[0], p[1]) - 1, p[1], k == 0 ? .1 : Math.cos(k * 1.57) * .7, 1, k == 0 ? .1 : Math.sin(k * 1.57) * .7, p[2] * (k == 0 ? 1 : .6), k == 0 ? 1.6 : 1, k == 0 ? "magenta_concrete" : GEM);
        for (int[] p : new int[][]{{-23, -15, 9}, {-19, -18, 5}, {2, 21, 8}, {6, 23, 4}}) c.beam(p[0], bowl.floor(p[0], p[1]) - 1, p[1], p[0], bowl.floor(p[0], p[1]) + p[2], p[1], 2.3, .1, (x, y, z) -> "dripstone_block");
        g.rocks(0, -19, 2.8, (x, y, z) -> c.noise(x + y, z, .4, 20) > .5 ? "calcite" : "smooth_basalt");
        g.strew(60, "polished_tuff", "brown_mushroom");
        for (int i = 0; i < 44; i++) hanging(c, (i + .5) / 44, c.roll(2, 20), i);
        ColosseumBowl.gates(c, 38, "polished_deepslate", "polished_tuff");
        for (int s = -1; s <= 1; s += 2) maw(c, s);
        box(c, bowl);
        for (int i = 0; i < 26; i++) {
            double[] p = ColosseumBowl.at((i + .1) / 26, WALK - 1);
            if (Math.abs(p[1]) > 12 && !(p[1] < 0 && Math.abs(p[0]) < 12)) WoodLand.mushroom(c, (int) p[0], STANDS.top(), (int) p[1], 4 + c.dice.nextInt(6), 2 + c.dice.nextInt(3), i % 2 == 0);
        }
        for (int i = 0; i < 18; i++) {
            double[] p = ColosseumBowl.at((i + .5) / 18, 1);
            if (p[1] < 0 && Math.abs(p[0]) < ColosseumBowl.BOX + 2 || Math.abs(p[1]) < 6) continue;
            int x = (int) Math.round(p[0]), z = (int) Math.round(p[1]);
            for (int y = 5; y < 8; y++) c.set(x, y, z, y == 7 ? "soul_lantern" : "polished_deepslate_wall");
        }
    }

    private static void column(ArenaCanvas c, ColosseumBowl bowl, int x, int z, double t) {
        if (t <= 0) { // a cut stone, facet by facet
            double d = Math.hypot(x / LONG, z / SHORT), a = Math.atan2(z / SHORT, x / LONG), face = a / (Math.PI / 4), off = (face - Math.floor(face) - .5) * Math.PI / 4, hex = d * Math.cos(off) / Math.cos(Math.PI / 8);
            boolean line = Math.abs(hex - .52) < .026 || Math.abs(hex - .26) < .026 || hex > .26 && hex < .52 && Math.abs(Math.abs(off) - Math.PI / 8) < .035 / d;
            bowl.sand(c, x, z, (x + 200) % 8 == 4 && (z + 200) % 8 == 4 ? GLOW : line ? GEM : c.noise(x, z, .2, 4) > .7 ? "tuff" : c.noise(x, z, .5, 5) > .8 ? "calcite" : "polished_tuff", "deepslate");
            return;
        }
        if (bowl.stands(c, STANDS, x, z, t)) {
            if (t > 2 && (x + 200) % 7 == 0 && (z + 200) % 7 == 0) c.set(x, STANDS.wall() + (int) Math.ceil(t) - 2, z, "sea_lantern");
            return;
        }
        if (t < 33) for (int y = 0; y < STANDS.top(); y++) c.set(x, y, z, y < STANDS.top() - 1 ? "deepslate_bricks" : t < WALK ? "polished_deepslate" : c.noise(x, z, .25, 6) > .55 ? "moss_block" : "tuff");
    }

    /** Crystals out of one foot, the longest leaning in over the seats. */
    private static void cluster(ArenaCanvas c, double x, double y, double z, double[] away, double tall, int i) {
        for (int k = 0; k < 6; k++) {
            double in = k == 0 ? .55 : c.roll(-.1, .6), side = k == 0 ? 0 : c.roll(-.6, .6), len = k == 0 ? tall : tall * c.roll(.35, .7), thick = k == 0 ? 2.5 : 1.6;
            double dx = -away[0] * in - away[1] * side, dz = -away[1] * in + away[0] * side;
            crystal(c, x + dz * k * .7, y, z - dx * k * .7, dx, 1, dz, len, thick, k == 0 ? "magenta_concrete" : i % 2 == 0 ? "purple_concrete" : GEM);
        }
    }

    /** One crystal: a lit heart in a skin, drawn to a point. */
    private static void crystal(ArenaCanvas c, double x, double y, double z, double dx, double dy, double dz, double len, double thick, String skin) {
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double ex = x + dx / d * len, ey = y + dy / d * len, ez = z + dz / d * len, f = .72;
        double mx = x + (ex - x) * f, my = y + (ey - y) * f, mz = z + (ez - z) * f;
        c.beam(x, y, z, mx, my, mz, thick, thick, (p, q, r) -> c.noise(p + q, r, .5, 7) > .6 ? GEM : skin);
        c.beam(mx, my, mz, ex, ey, ez, thick, .1, (p, q, r) -> skin.equals(GEM) ? "purple_concrete" : skin);
        c.beam(x, y, z, mx, my, mz, thick > 2 ? .9 : .2, .2, (p, q, r) -> GLOW);
    }

    private static void hanging(ArenaCanvas c, double turn, double out, int i) {
        double[] p = ColosseumBowl.at(turn, i % 4 == 0 ? -12 : out);
        int x = (int) p[0], z = (int) p[1], y = 24;
        while (y < ArenaPlan.HIGH - 2 && c.free(x, y, z)) y++;
        if (y > 36) crystal(c, x, y + 1, z, c.roll(-.2, .2), -1, c.roll(-.2, .2), 7 + c.dice.nextInt(12), 1.2 + c.dice.nextInt(2) * .7, i % 3 == 0 ? "magenta_concrete" : GEM);
    }

    /** The gate is the mouth of a blind mole in polished stone, with crystal claws. */
    private static void maw(ArenaCanvas c, int s) {
        double x0 = LONG + 8;
        ArenaCanvas.Brush hide = (x, y, z) -> c.noise(x + y, z, .4, 8) > .55 ? "polished_deepslate" : "deepslate_tiles";
        for (int d = 0; d < 12; d++) for (int z = -8; z <= 8; z++) for (int y = 0; y < 12; y++) if (Math.abs(z) > 3 || y > 6) c.set((int) (s * (LONG + d)), y, z, y == 11 ? "chiseled_deepslate" : "deepslate_bricks");
        c.ball(s * (x0 + 4), 18, 0, 10, 9, 0, true, hide);
        c.ball(s * (x0 - 3), 15.5, 0, 7, 5.6, 0, true, hide);
        for (int i = 0; i < 11; i++) { // a star of feelers for a nose
            double a = i * Math.PI * 2 / 11;
            c.beam(s * (x0 - 9), 15.5, 0, s * (x0 - 12), 15.5 + Math.sin(a) * 4.6, Math.cos(a) * 4.6, 1.2, .5, (x, y, z) -> "pink_terracotta");
        }
        c.ball(s * (x0 - 10.5), 15.5, 0, 1.6, 1.6, 0, true, (x, y, z) -> "magenta_terracotta");
        for (int e = -1; e <= 1; e += 2) for (int i = 0; i < 4; i++) c.beam(s * (x0 + 1), 14 + i * 2.2, e * 9, s * (x0 - 10 + i * 1.2), 5 + i * 3.4, e * (8 + i * 1.6), 1.5, .3, (x, y, z) -> (x + y) % 5 == 0 ? GLOW : GEM);
    }

    private static void box(ArenaCanvas c, ColosseumBowl bowl) {
        int z0 = -(int) SHORT, w = ColosseumBowl.BOX;
        for (int x = -w; x <= w; x++) for (int d = 0; d < 11; d++) {
            int z = z0 - d, a = Math.abs(x);
            for (int y = 0; y < 20; y++) c.set(x, y, z, y > 5 ? AIR : y == 5 ? "polished_tuff" : d == 0 && a % 3 != 0 ? GEM : "polished_deepslate");
            if (d == 0) c.set(x, 6, z, "polished_deepslate_wall");
            if (d == 10) for (int y = 6; y < 17; y++) c.set(x, y, z, a % 3 == 0 ? "chiseled_deepslate" : "deepslate_tiles");
            if (d > 0 && d < 9 && a < 3) c.set(x, 6, z, a == 2 ? "magenta_carpet" : "purple_carpet");
        }
        for (int i = -7; i <= 7; i++) crystal(c, i * 1.1, 5, z0 - 10, i * .09, 1, .12, 22 - Math.abs(i) * 1.7, 1, i % 2 == 0 ? "magenta_concrete" : GEM); // a fan behind the throne
        for (int e = -1; e <= 1; e += 2) crystal(c, e * w, 0, z0, e * -.05, 1, .1, 15, 1, "purple_concrete");
        for (int x = -1; x <= 1; x++) for (int y = 6; y < 11; y++) c.set(x, y, z0 - 8, y == 10 && x != 0 ? AIR : GEM);
        c.set(0, 6, z0 - 7, "polished_deepslate_slab[type=bottom]");
        bowl.throne = new ColosseumPlan.Seat(0, 7, z0 - 7, 0);
    }
}
