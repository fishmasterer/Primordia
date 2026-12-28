package dev.primordia.core.arena;

import static dev.primordia.core.arena.ArenaCanvas.AIR;
import static dev.primordia.core.arena.ColosseumBowl.LONG;
import static dev.primordia.core.arena.ColosseumBowl.SHORT;

/** The sea's colosseum: a court of prismarine on the sea floor, giant shells standing open round it, and lit jellyfish over it. All of it is under water. */
final class ShellCourt {
    private ShellCourt() {}

    /** The highest block of the sea. */
    static final int SURFACE = 62;
    private static final int WALK = 17, SHELLS = 17;
    private static final String BRICK = "prismarine_bricks", DARK = "dark_prismarine", PEARL = "pearlescent_froglight[axis=y]";
    private static final String[][] LIPS = {{"pink_concrete", "white_concrete"}, {"purpur_block", "pink_terracotta"}, {"orange_terracotta", "smooth_sandstone"}, {"light_blue_concrete", "white_concrete"}};
    private static final ColosseumBowl.Stands STANDS = new ColosseumBowl.Stands(4, 12, 24,
            (x, y, z) -> y < 1 ? DARK : y == 3 ? DARK : Math.floorMod(x + z, 9) == 0 && y == 2 ? "sea_lantern" : BRICK, DARK, (x, y, z) -> y % 4 == 0 ? "dark_prismarine" : "prismarine_brick", "purpur");

    static void lay(ArenaCanvas c, ColosseumBowl bowl) {
        c.drowned = true;
        c.land((x, z) -> {
            double t = ColosseumBowl.out(x, z);
            return t < WALK + 1 ? 0 : Math.min(1, (t - WALK) / 8) * (6 + c.noise(x, z, .07, 1) * 6) + Math.pow(Math.max(0, t - 32), 1.25) * (.2 + c.noise(x, z, .06, 2) * .8);
        }, (x, y, z) -> y > 24 ? "stone" : c.noise(x, z, .2, 3) > .7 ? "gravel" : "sand", "sandstone", "stone");
        bowl.rise = (x, z) -> ColosseumGround.ridge(x, z, -29, -10, -10, -18, 12, 4) + ColosseumGround.hill(x, z, 21, 14, 14, 4.4) + ColosseumGround.hill(x, z, -20, 15, 11, 3) + ColosseumGround.hill(x, z, 18, -15, 13, -3);
        for (int x = -ColosseumBowl.HALF; x < ColosseumBowl.HALF; x++) for (int z = -ColosseumBowl.HALF; z < ColosseumBowl.HALF; z++) column(c, bowl, x, z);
        for (int i = 0; i < SHELLS; i++) shell(c, (i + .5) / SHELLS, i);
        ColosseumGround g = new ColosseumGround(c, bowl);
        g.column(-21, 14, 9, .3, BRICK, DARK);
        g.column(27, -9, 6, 2.4, BRICK, DARK);
        g.bones(-3, -20, .15, 3.8);
        for (int[] p : new int[][]{{21, 14, 0}, {25, 17, 1}, {17, 17, 2}, {-22, -14, 3}, {-26, -11, 4}, {2, 21, 1}}) {
            String kind = new String[]{"fire_coral_block", "tube_coral_block", "horn_coral_block", "brain_coral_block", "bubble_coral_block"}[p[2]];
            for (int k = 0; k < 6; k++) c.beam(p[0], bowl.floor(p[0], p[1]) - 1, p[1], p[0] + Math.cos(k * 1.05) * 3.4, bowl.floor(p[0], p[1]) + 4 + k % 3 * 1.5, p[1] + Math.sin(k * 1.05) * 3.4, 1, .4, (x, y, z) -> kind);
        }
        g.strew(16, "sand", "seagrass");
        ColosseumBowl.gates(c, 26, DARK, "sandstone");
        for (int s = -1; s <= 1; s += 2) nautilus(c, s);
        box(c, bowl);
        reef(c);
        for (int i = 0; i < 10; i++) {
            double a = i * Math.PI * 2 / 10;
            jelly(c, (int) (Math.cos(a) * 36 + 3), 32 + i * 5 % 11, (int) (Math.sin(a) * 29), 4 + i % 3);
        }
        for (int x = -ColosseumBowl.HALF; x < ColosseumBowl.HALF; x++) for (int z = -ColosseumBowl.HALF; z < ColosseumBowl.HALF; z++) for (int y = ArenaPlan.LOW; y <= SURFACE; y++) {
            String b = c.get(x, y, z);
            if (b.equals(AIR)) c.set(x, y, z, "water");
            else if (b.contains("_stairs[") || b.contains("_slab[")) c.set(x, y, z, b.replace("]", ",waterlogged=true]"));
            else if (b.startsWith("iron_bars[") || b.startsWith("chain[")) c.set(x, y, z, b.replace("]", ",waterlogged=true]"));
        }
    }

    private static void column(ArenaCanvas c, ColosseumBowl bowl, int x, int z) {
        double t = ColosseumBowl.out(x, z);
        if (t > WALK + 1) return;
        if (t <= 0) { // a star of the sea in the sand
            double d = Math.hypot(x / LONG, z / SHORT), a = Math.atan2(z / SHORT, x / LONG), arm = Math.abs(Math.cos(a * 2.5));
            boolean star = d < .14 + .42 * Math.pow(arm, 3), edge = star && d > .14 + .42 * Math.pow(arm, 3) - .06, ring = Math.abs(d - .7) < .02;
            bowl.sand(c, x, z, (x + 200) % 8 == 4 && (z + 200) % 8 == 4 ? "sea_lantern" : edge ? DARK : star ? BRICK : ring && c.noise(x, z, .5, 4) > .3 ? BRICK : c.noise(x, z, .25, 5) > .75 ? "gravel" : "sand", "sandstone");
            return;
        }
        if (bowl.stands(c, STANDS, x, z, t)) {
            if (t > 2 && (x + 200) % 7 == 0 && (z + 200) % 7 == 0) c.set(x, STANDS.wall() + (int) Math.ceil(t) - 2, z, "sea_lantern");
            return;
        }
        for (int y = -4; y < STANDS.top(); y++) c.set(x, y, z, y == STANDS.top() - 1 ? (x + z) % 5 == 0 ? "sea_lantern" : DARK : BRICK);
    }

    /** A fan of a shell on the rim, taller than a house, that leans in over the seats. */
    private static void shell(ArenaCanvas c, double turn, int i) {
        double[] p = ColosseumBowl.at(turn, WALK), out = ColosseumBowl.away(turn);
        String[] lip = LIPS[i % LIPS.length];
        double tall = 23 + i * 5 % 3 * 2, half = 1.02;
        for (double r = 0; r <= tall; r += .5) for (double a = -half; a <= half; a += .4 / Math.max(2, r)) {
            double rib = Math.cos(a * 22), edge = tall - 1.2 + rib * 1.1;
            if (r > edge) continue;
            double f = r / tall, back = 2.5 + 5 * Math.sin(f * Math.PI * .8) - 9 * f * f + rib * .55 + Math.abs(a) * -3 * f, u = Math.sin(a) * r * .92, y = STANDS.top() + Math.cos(a) * r;
            String b = r < 3 ? PEARL : r > edge - 1.6 ? lip[1] : Math.floorMod((int) (r / 4), 3) == 2 ? lip[1] : rib < -.55 ? lip[1] : lip[0];
            for (double d = 0; d < 1.6; d += .5) c.set((int) Math.round(p[0] - out[1] * u + out[0] * (back + d)), (int) Math.round(y), (int) Math.round(p[1] + out[0] * u + out[1] * (back + d)), b);
        }
        c.ball(p[0], STANDS.top() + 1, p[1], 1.8, 1.8, 0, true, (x, y, z) -> PEARL);
    }

    /** A great coiled shell over the gate. */
    private static void nautilus(ArenaCanvas c, int s) {
        double x0 = LONG + 9;
        for (int d = 0; d < 14; d++) for (int z = -8; z <= 8; z++) for (int y = 0; y < 11; y++) if (Math.abs(z) > 3 || y > 6) c.set((int) (s * (LONG + d)), y, z, y == 10 || y == 7 ? DARK : BRICK);
        for (int i = 0; i <= 150; i++) {
            double f = i / 150.0, a = -.4 + f * Math.PI * 4.2, r = 13.5 * Math.pow(1 - f, 1.1) + .4, thick = 5.6 * (1 - f) + .9;
            boolean stripe = Math.floorMod(i, 14) < 6;
            c.ball(s * (x0 + (1 - f) * 1.5 - f * 5), 25 + Math.sin(a) * r * .85, Math.cos(a) * r, thick, thick, 0, true, (x, y, z) -> stripe ? "orange_terracotta" : "white_concrete");
        }
        c.ball(s * (x0 - 7), 25, 0, 1.8, 1.8, 0, true, (x, y, z) -> PEARL);
    }

    private static void jelly(ArenaCanvas c, int x, int y, int z, int wide) {
        for (int h = 0; h <= wide; h++) for (int a = -wide; a <= wide; a++) for (int b = -wide; b <= wide; b++) {
            double q = (a * a + b * b + h * h * 1.6) / (wide * wide + .5);
            if (q <= 1 && q > .5) c.set(x + a, y + h, z + b, (a + b) % 3 == 0 ? "magenta_stained_glass" : "pink_stained_glass");
        }
        c.ball(x, y + 1, z, 1.2, 1.2, 0, true, (p, q, r) -> PEARL);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            int px = x + (int) Math.round(Math.cos(a) * (wide - 1)), pz = z + (int) Math.round(Math.sin(a) * (wide - 1));
            for (int h = 1; h < 5 + (i * 3 + x & 3) * 2; h++) c.fill(px + (h > 5 ? i % 2 : 0), y - h, pz, h % 2 == 0 ? "pink_stained_glass" : "magenta_stained_glass");
        }
    }

    private static void reef(ArenaCanvas c) {
        String[] kinds = {"tube_coral_block", "brain_coral_block", "bubble_coral_block", "fire_coral_block", "horn_coral_block"};
        for (int i = 0; i < 330; i++) {
            double[] p = ColosseumBowl.at(c.roll(0, 1), c.roll(24, 50));
            int x = (int) p[0], z = (int) p[1], y = c.ground(x, z);
            if (Math.abs(z) < 9 || y > 40) continue;
            String kind = kinds[i % 5];
            if (i % 3 == 0) c.ball(x, y, z, c.roll(2, 4.5), c.roll(1.8, 3.6), .25, false, (q, w, e) -> kind);
            else for (int k = 0; k < 6; k++) {
                double b = c.roll(0, Math.PI * 2), tall = c.roll(4, 11);
                c.beam(x, y, z, x + Math.cos(b) * tall * .6, y + tall, z + Math.sin(b) * tall * .6, .9, .4, (q, w, e) -> kind);
            }
        }
        for (int i = 0; i < 950; i++) {
            double[] p = ColosseumBowl.at(c.noise(i, 0, .11, 6) + c.roll(0, .25), c.roll(27, 52));
            int x = (int) p[0], z = (int) p[1], y = c.ground(x, z), tall = 10 + c.dice.nextInt(20);
            if (Math.abs(z) < 8 || y > 34 || !c.get(x, y - 1, z).matches("sand|gravel|stone")) continue;
            for (int h = 0; h < tall && c.free(x, y + h, z); h++) c.set(x, y + h, z, h == tall - 1 || !c.free(x, y + h + 1, z) ? "kelp" : "kelp_plant");
        }
    }

    /** The ruler sits in an open clam. */
    private static void box(ArenaCanvas c, ColosseumBowl bowl) {
        int z0 = -(int) SHORT, w = ColosseumBowl.BOX;
        for (int x = -w; x <= w; x++) for (int d = 0; d < 11; d++) for (int y = 0; y < 26; y++) c.set(x, y, z0 - d, y > 5 ? AIR : y == 5 ? "smooth_quartz" : d == 0 && Math.abs(x) % 3 == 0 ? "gold_block" : d == 0 ? DARK : BRICK);
        for (double a = -1.35; a <= 1.35; a += .02) for (double r = 0; r < 14; r += .5) {
            double rib = Math.cos(a * 16), edge = 12.6 + rib;
            if (r > edge) continue;
            double u = Math.sin(a) * r * .85, up = Math.cos(a) * r, curl = 5 * Math.sin(r / 13 * 2.6);
            String b = r > edge - 1.5 ? "gold_block" : rib < -.4 ? "pink_concrete" : "white_concrete";
            for (int d = 0; d < 2; d++) c.set((int) Math.round(u), (int) Math.round(6 + up), (int) Math.round(z0 - 6 - curl - d + r * .35), b);
            if (r * Math.cos(a) < 9 && Math.abs(u) <= w) c.set((int) Math.round(u), 5, (int) Math.round(z0 - 9 + up * .7), r > edge - 1.5 ? "gold_block" : "pink_concrete");
        }
        for (int x = -1; x <= 1; x++) for (int y = 6; y < 9; y++) c.set(x, y, z0 - 8, PEARL);
        c.set(0, 6, z0 - 7, "purpur_slab[type=bottom]");
        bowl.throne = new ColosseumPlan.Seat(0, 7, z0 - 7, 0);
    }
}
