package dev.primordia.core.arena;

import static dev.primordia.core.arena.ArenaCanvas.AIR;
import static dev.primordia.core.arena.ColosseumBowl.LONG;
import static dev.primordia.core.arena.ColosseumBowl.SHORT;

/** The plains' colosseum: painted timber stands under striped roofs, round towers with pennants between them, and a fair of tents on the hills. */
final class TiltYard {
    private TiltYard() {}

    private static final int TOWERS = 14, BACK = 19, EAVES = 22;
    private static final String[] PAINT = {"red_wool", "blue_wool", "yellow_wool", "lime_wool", "orange_wool"};
    private static final ColosseumBowl.Stands STANDS = new ColosseumBowl.Stands(4, 11, 28,
            (x, y, z) -> y < 1 ? "stone_bricks" : y == 3 ? "stripped_oak_wood[axis=y]" : Math.floorMod(x + z, 6) < 3 ? "white_terracotta" : "red_terracotta", "oak_fence",
            (x, y, z) -> y % 2 == 0 ? "oak" : "spruce", "cobblestone");

    static void lay(ArenaCanvas c, ColosseumBowl bowl) {
        c.land((x, z) -> {
            double t = ColosseumBowl.out(x, z);
            return t < BACK + 2 ? 0 : Math.min(1, (t - BACK - 2) / 14) * (c.noise(x, z, .04, 1) * 13 - 1) + Math.max(0, t - 40) * .3;
        }, (x, y, z) -> "grass_block", "dirt", "stone");
        bowl.rise = (x, z) -> ColosseumGround.hill(x, z, -21, 12, 15, 4.8) + ColosseumGround.ridge(x, z, 13, -17, 29, -11, 12, 3.8) + ColosseumGround.hill(x, z, -17, -18, 10, 2.4) + ColosseumGround.ridge(x, z, 6, 23, 24, 13, 7, -1.4);
        for (int x = -ColosseumBowl.HALF; x < ColosseumBowl.HALF; x++) for (int z = -ColosseumBowl.HALF; z < ColosseumBowl.HALF; z++) column(c, bowl, x, z);
        ColosseumGround g = new ColosseumGround(c, bowl);
        g.deadTree(-22, 11, 16, .4, "oak_wood");
        g.ruin(21, -13, 5, 4, 4, (x, y, z) -> c.noise(x + y, z, .5, 20) > .5 ? "mossy_cobblestone" : "cobblestone");
        g.rocks(-25, -14, 2.4, (x, y, z) -> c.noise(x + y, z, .5, 21) > .6 ? "mossy_cobblestone" : "stone");
        for (int[] p : new int[][]{{-6, -22}, {-3, -21}, {28, 9}, {5, 17}}) c.ball(p[0], bowl.floor(p[0], p[1]) + 1, p[1], 2, 1.7, 0, true, (x, y, z) -> "hay_block[axis=x]");
        for (int i = 0; i < 9; i++) { // a jousting rail, half of it gone
            int x = -14 + i * 2, y = bowl.floor(x, 1);
            if (i != 4 && i != 5) for (int k = 0; k < 2; k++) for (int h = 0; h < 2; h++) c.set(x + k, y + h, -4, h == 1 ? i % 2 == 0 ? "red_wool" : "white_wool" : "oak_fence");
        }
        g.strew(7, "grass_block", "short_grass", "short_grass", "dandelion", "poppy", "cornflower");
        ColosseumBowl.gates(c, BACK + 3, "stone_bricks", "coarse_dirt");
        for (int i = 0; i < TOWERS; i++) {
            double turn = (i + .5) / TOWERS;
            double[] p = ColosseumBowl.at(turn, 15);
            tower(c, (int) Math.round(p[0]), (int) Math.round(p[1]), 4, 27, i % 2 == 0 ? "red_terracotta" : "blue_terracotta", PAINT[i % PAINT.length]);
        }
        for (int s = -1; s <= 1; s += 2) gatehouse(c, s);
        box(c, bowl);
        for (int i = 0; i < 46; i++) { // the fair, and hay for the beasts
            double[] p = ColosseumBowl.at((i + c.roll(.2, .8)) / 46, c.roll(27, 46));
            int x = (int) p[0], z = (int) p[1];
            if (Math.abs(z) < 8 || Math.abs(x) > 94 || Math.abs(z) > 94) continue;
            if (i % 3 == 2) c.ball(x, c.ground(x, z) + 1, z, 2.2, 2, 0, true, (q, w, e) -> "hay_block[axis=x]");
            else tent(c, x, c.ground(x, z), z, 5 + c.dice.nextInt(3), PAINT[i % PAINT.length]);
        }
        for (int i = 0; i < 150; i++) {
            double a = c.roll(0, Math.PI * 2), r = c.roll(85, 101);
            int x = (int) (Math.cos(a) * r), z = (int) (Math.sin(a) * r), y = c.ground(x, z);
            if (Math.abs(z) < 7) continue;
            c.trunk("oak_log", x, y, z, x, y + 7, z, .7, .6);
            c.ball(x, y + 10, z, 5, 4.4, .4, false, (p, q, s) -> "oak_leaves[persistent=true]");
        }
    }

    private static void column(ArenaCanvas c, ColosseumBowl bowl, int x, int z) {
        double t = ColosseumBowl.out(x, z);
        if (t > BACK + 1) return;
        int k = (int) Math.ceil(t);
        if (k == 0) {
            double d = Math.hypot(x / LONG, z / SHORT), n = c.noise(x, z, .2, 2);
            bowl.wet(c, x, z, Math.abs(d - .72) < .09 && n > .25 ? "coarse_dirt" : d < .2 || Math.abs(d - .3) < .025 ? "white_concrete_powder" : n > .75 ? "coarse_dirt" : n > .55 ? "dirt_path" : "grass_block", "dirt", "gravel", "water");
            return;
        }
        double turn = ColosseumBowl.turn(x, z, t);
        int top = STANDS.top();
        long post = Math.floorMod((long) Math.floor(turn * 225), 5);
        if (!bowl.stands(c, STANDS, x, z, t)) { // a gallery behind the seats, in timber and plaster
            for (int y = -4; y < top; y++) c.set(x, y, z, y < 4 ? "stone_bricks" : y == top - 1 ? "oak_planks" : k < BACK ? "spruce_planks" : post == 0 || y % 6 == 3 ? "dark_oak_wood[axis=y]" : "white_terracotta");
            if (k >= BACK) for (int y = top; y < EAVES + 2; y++) c.set(x, y, z, post == 0 || y == top || (y + post) % 7 == 0 ? "dark_oak_wood[axis=y]" : "white_terracotta");
            else if (k == STANDS.rows() + 2 && post == 0) for (int y = top; y < EAVES; y++) c.set(x, y, z, "stripped_oak_wood[axis=y]");
            else if (k == STANDS.rows() + 2) c.set(x, top, z, "oak_fence");
        }
        if (k < 8) return; // the roof: stripes that change at every tower, with a scalloped edge
        int part = Math.floorMod((int) Math.floor(turn * TOWERS - .5), TOWERS), y = EAVES + (k < 15 ? (k - 8) / 2 : (BACK + 1 - k) / 2 + 1);
        String cloth = Math.floorMod((long) Math.floor(turn * 150), 2) == 0 ? PAINT[part % PAINT.length] : "white_wool";
        c.set(x, y, z, cloth);
        if (k == 8 && Math.floorMod((long) Math.floor(turn * 300), 2) == 0) c.set(x, y - 1, z, cloth);
    }

    private static void tower(ArenaCanvas c, int x, int z, int wide, int tall, String band, String cloth) {
        for (int y = -2; y < tall; y++) {
            boolean head = y > tall - 7;
            double r = head ? wide + .9 : wide;
            for (int dx = -wide - 1; dx <= wide + 1; dx++) for (int dz = -wide - 1; dz <= wide + 1; dz++) {
                double d = Math.hypot(dx, dz);
                if (d > r + .3) continue;
                boolean skin = d > r - 1, hole = head && y > tall - 5 && y < tall - 1 && (Math.abs(dx) < 2 || Math.abs(dz) < 2);
                c.set(x + dx, y, z + dz, skin ? hole ? AIR : y == tall - 7 || y == tall - 1 ? "dark_oak_wood[axis=y]" : head ? "white_terracotta" : y % 9 == 7 ? band : "stone_bricks" : y == tall - 6 ? "oak_planks" : head ? AIR : "stone_bricks");
            }
        }
        c.set(x, tall - 5, z, "lantern");
        for (int y = 0; y < 11; y++) c.disc(x, tall + y, z, (wide + 1.6) * (1 - y / 11.0), y % 4 == 3 ? "white_wool" : cloth);
        for (int y = 0; y < 7; y++) c.set(x, tall + 11 + y, z, "oak_fence");
        for (int i = 1; i < 7; i++) for (int h = 0; h < 3; h++) if (h * 2 < 7 - i) c.set(x + i, tall + 17 - h - i / 3, z, h == 1 ? "white_wool" : cloth); // a pennant
    }

    private static void gatehouse(ArenaCanvas c, int s) {
        int x0 = (int) LONG;
        for (int d = 0; d < 9; d++) for (int z = -5; z <= 5; z++) for (int y = ColosseumBowl.GATE_HEIGHT; y < 20; y++) {
            boolean skin = d == 0 || d == 8;
            int a = Math.abs(z);
            c.set(s * (x0 + d), y, z, y < 9 ? "stone_bricks" : skin && y > 10 && y < 17 && a < 4 ? a + Math.abs(y - 13) < 2 ? "gold_block" : z < 0 == y < 14 ? "red_wool" : "white_wool" : skin && (a == 4 || y == 17) ? "dark_oak_wood[axis=y]" : "white_terracotta");
        }
        for (int d = -1; d < 10; d++) for (int z = -6; z <= 6; z++) for (int y = 20; y < 23; y++) c.set(s * (x0 + d), y, z, y == 20 ? "stone_bricks" : (d < 1 || d > 7 || Math.abs(z) > 4) && Math.floorMod(d + z, 4) < 2 ? "stone_bricks" : AIR);
        for (int e = -1; e <= 1; e += 2) tower(c, s * (x0 + 4), e * 9, 4, 25, "yellow_terracotta", s > 0 ? "red_wool" : "blue_wool");
    }

    private static void tent(ArenaCanvas c, int x, int y, int z, int wide, String cloth) {
        for (int h = -1; h < wide + 7; h++) {
            double r = h < 4 ? wide : wide * (1 - (h - 3) / (wide + 3.0));
            for (int dx = -wide; dx <= wide; dx++) for (int dz = -wide; dz <= wide; dz++) {
                double d = Math.hypot(dx, dz);
                if (d <= r + .2 && (d > r - 1.3 || h > wide + 3)) c.set(x + dx, y + h, z + dz, Math.floorMod((int) Math.floor(Math.atan2(dz, dx) * 8 / Math.PI), 2) == 0 ? cloth : "white_wool");
            }
        }
        c.set(x, y + wide + 7, z, "gold_block");
    }

    private static void box(ArenaCanvas c, ColosseumBowl bowl) {
        int z0 = -(int) SHORT, w = ColosseumBowl.BOX;
        for (int x = -w; x <= w; x++) for (int d = 0; d < 11; d++) {
            int z = z0 - d, a = Math.abs(x);
            boolean post = a == w || a == 3;
            for (int y = 0; y < 6; y++) c.set(x, y, z, d == 0 && y > 0 ? Math.floorMod(x, 4) < 2 ? "blue_wool" : "yellow_wool" : "stone_bricks");
            for (int y = 6; y < 34; y++) c.set(x, y, z, AIR);
            c.set(x, 6, z, d == 0 ? "dark_oak_fence" : AIR);
            c.set(x, 5, z, d == 0 ? "gold_block" : "dark_oak_planks");
            if (d > 0 && d < 9 && a < 2) c.set(x, 6, z, "red_carpet");
            for (int y = 6; y < 15; y++) if (d == 10 || post && (d == 0 || a == w && d % 5 == 0)) c.set(x, y, z, post || y == 10 ? "dark_oak_wood[axis=y]" : "white_terracotta");
            int roof = 15 + (int) Math.round((w - a) * 1.5);
            for (int y = 15; y < roof; y++) if (d == 0 || d == 10) c.set(x, y, z, a < 3 && y > 16 && y < 22 ? a + Math.abs(y - 19) < 3 ? "gold_block" : "blue_wool" : (a + y) % 4 == 0 ? "dark_oak_wood[axis=y]" : "white_terracotta");
            c.set(x, roof, z, "blue_wool");
            c.set(x, roof + 1, z, d % 3 == 0 ? "yellow_wool" : "blue_wool");
        }
        for (int d = 0; d < 11; d += 10) for (int y = 27; y < 32; y++) c.set(0, y, z0 - d, y == 31 ? "gold_block" : "dark_oak_fence");
        for (int x = -1; x <= 1; x++) for (int y = 6; y < 11; y++) c.set(x, y, z0 - 8, y == 10 && x != 0 ? AIR : "gold_block");
        c.set(0, 6, z0 - 7, "dark_oak_slab[type=bottom]");
        bowl.throne = new ColosseumPlan.Seat(0, 7, z0 - 7, 0);
    }
}
