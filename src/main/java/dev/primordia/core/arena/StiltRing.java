package dev.primordia.core.arena;

import static dev.primordia.core.arena.ArenaCanvas.AIR;
import static dev.primordia.core.arena.ColosseumBowl.LONG;
import static dev.primordia.core.arena.ColosseumBowl.SHORT;

/** The swamp's colosseum: an island of mud in black water, watched from decks on piles, from huts above them, and by a stone toad over each gate. */
final class StiltRing {
    private StiltRing() {}

    private static final int WATER = -2, HUTS = 15, BACK = 13;
    private static final String POST = "mangrove_log[axis=y]", PLANK = "mangrove_planks";
    private static final ColosseumBowl.Stands STANDS = new ColosseumBowl.Stands(4, 9, 20, (x, y, z) -> PLANK, "mangrove_fence", (x, y, z) -> y % 3 == 0 ? "bamboo" : "mangrove", "mud_brick");

    static void lay(ArenaCanvas c, ColosseumBowl bowl) {
        c.land((x, z) -> {
            double t = ColosseumBowl.out(x, z);
            return t <= 1 ? 0 : t < 30 ? -7 + c.noise(x, z, .1, 1) * 3 : Math.min(4, -6 + (t - 30) * .5) + c.noise(x, z, .12, 2) * 4;
        }, (x, y, z) -> y < WATER || c.noise(x, z, .3, 3) > .6 ? "mud" : c.noise(x, z, .2, 4) > .6 ? "moss_block" : "grass_block", "mud", "stone");
        bowl.rise = (x, z) -> ColosseumGround.hill(x, z, -19, -14, 13, 3.6) + ColosseumGround.hill(x, z, 23, 13, 13, 3.8) + ColosseumGround.hill(x, z, 20, -16, 12, -1.4) + ColosseumGround.ridge(x, z, -28, 11, -9, 17, 9, -1.4);
        for (int x = -ColosseumBowl.HALF; x < ColosseumBowl.HALF; x++) for (int z = -ColosseumBowl.HALF; z < ColosseumBowl.HALF; z++) column(c, bowl, x, z);
        for (int i = 0; i < HUTS; i++) hut(c, (i + .5) / HUTS, i);
        causeway(c);
        ColosseumGround g = new ColosseumGround(c, bowl);
        g.deadTree(-20, -14, 17, 2, "mangrove_wood");
        g.deadTree(24, 14, 12, 4.4, "mangrove_wood");
        g.log(5, 22, 17, 16, 1.8, "mangrove_wood", "moss_carpet");
        g.rocks(1, -20, 2.6, (x, y, z) -> c.noise(x + y, z, .4, 20) > .5 ? "moss_block" : "mossy_cobblestone");
        for (int d = -5; d <= 5; d++) for (int s = -1; s <= 1; s += 2) for (int h = -1; h < 2 - Math.abs(d) / 5; h++) c.set(21 + d, h, -16 + s * (Math.abs(d) == 5 ? 0 : Math.abs(d) > 3 ? 1 : 2), "spruce_planks"); // a boat, sunk to its sides
        g.strew(10, "moss_block", "fern", "moss_carpet", "brown_mushroom");
        ColosseumBowl.gates(c, 12, "mossy_stone_bricks", "mud_bricks");
        for (int s = -1; s <= 1; s += 2) toad(c, s);
        box(c, bowl);
        for (int i = 0; i < 60; i++) {
            double[] p = ColosseumBowl.at((i + .5) / 60, i % 2 == 0 ? c.roll(33, 38) : c.roll(44, 54));
            if (Math.abs(p[1]) > 11 && Math.abs(p[1]) < 94 && Math.abs(p[0]) < 94) HollowLand.mangrove(c, (int) p[0], (int) p[1], 24 + c.dice.nextInt(13));
        }
        for (int i = 0; i < 36; i++) { // glowing toadstools on the banks, out of the water
            double[] p = ColosseumBowl.at((i + .3) / 36, c.roll(24, 31));
            if (Math.abs(p[1]) > 9) toadstool(c, (int) p[0], (int) p[1], 7 + c.dice.nextInt(8), 3 + c.dice.nextInt(2));
        }
        for (int x = -ColosseumBowl.HALF; x < ColosseumBowl.HALF; x++) for (int z = -ColosseumBowl.HALF; z < ColosseumBowl.HALF; z++) {
            for (int y = WATER; y > ArenaPlan.LOW && c.free(x, y, z); y--) c.set(x, y, z, "water");
            if (c.get(x, WATER, z).equals("water") && c.free(x, WATER + 1, z) && c.noise(x, z, .2, 5) > .6 && c.dice.nextInt(3) == 0) c.set(x, WATER + 1, z, "lily_pad");
        }
    }

    private static void column(ArenaCanvas c, ColosseumBowl bowl, int x, int z) {
        double t = ColosseumBowl.out(x, z);
        if (t > BACK) return;
        int k = (int) Math.ceil(t);
        if (k == 0) {
            double d = Math.hypot(x / LONG, z / SHORT), a = Math.atan2(z / SHORT, x / LONG), n = c.noise(x, z, .17, 6), coil = d * 5 - a / Math.PI / 2;
            boolean spiral = d < .62 && d > .06 && coil - Math.floor(coil) < .26;
            bowl.wet(c, x, z, spiral && c.noise(x, z, .6, 7) > .2 ? "mud_bricks" : n > .7 ? "moss_block" : n > .5 ? "packed_mud" : "mud", "mud", "mud", "water");
            return;
        }
        if (k == 1) { // stakes of root round the island, uneven
            int top = STANDS.wall() + Math.floorMod(x * 5 + z * 11, 3) - 1;
            for (int y = -6; y <= top; y++) c.set(x, y, z, y > 0 && c.noise(x + y, z, .5, 8) > .7 ? "moss_block" : "mangrove_wood[axis=y]");
            return;
        }
        boolean pile = Math.floorMod(x, 5) == 0 && Math.floorMod(z, 5) == 0;
        if (!bowl.stands(c, STANDS, x, z, t)) {
            for (int y = 0; y < STANDS.top(); y++) c.set(x, y, z, y == STANDS.top() - 1 ? PLANK : AIR);
            if (k == BACK) c.set(x, STANDS.top(), z, "mangrove_fence");
        }
        int under = Math.min(STANDS.top() - 1, STANDS.wall() + k - 2) - 1;
        for (int y = -7; y < under; y++) if (y >= -1 || c.get(x, y, z).equals(PLANK)) c.set(x, y, z, pile ? POST : AIR); // only piles below the decks
        if (pile) for (int y = -9; y < 0; y++) c.set(x, y, z, POST);
    }

    /** A road of planks from each gate to the banks. */
    private static void causeway(ArenaCanvas c) {
        for (int s = -1; s <= 1; s += 2) for (int d = 0; d < 60; d++) for (int z = -4; z <= 4; z++) {
            int x = s * ((int) LONG + d);
            for (int y = 0; y < 8; y++) if (d > 12) c.set(x, y, z, AIR);
            c.set(x, -1, z, PLANK);
            if (Math.abs(z) == 4 && d % 6 == 0) for (int y = -9; y < 3; y++) c.set(x, y, z, y == 2 ? "lantern" : POST);
        }
    }

    /** A hut on tall piles behind the seats, with a wide drooping roof. */
    private static void hut(ArenaCanvas c, double turn, int i) {
        double[] p = ColosseumBowl.at(turn, 17);
        int x = (int) Math.round(p[0]), z = (int) Math.round(p[1]), y = 17 + i * 3 % 5;
        if (z < 0 && Math.abs(x) < 14) return;
        for (int[] o : new int[][]{{-4, -4}, {4, -4}, {-4, 4}, {4, 4}, {0, 0}}) c.trunk("mangrove_log", x + o[0], y, z + o[1], x + o[0] * 1.3, -9, z + o[1] * 1.3, .5, .5);
        for (int a = -5; a <= 5; a++) for (int b = -5; b <= 5; b++) {
            c.set(x + a, y, z + b, PLANK);
            int m = Math.max(Math.abs(a), Math.abs(b));
            if (m == 5) c.set(x + a, y + 1, z + b, "mangrove_fence");
            if (m == 4) for (int h = 1; h < 6; h++) c.set(x + a, y + h, z + b, Math.abs(a) == 4 && Math.abs(b) == 4 ? POST : h > 1 && h < 5 && Math.min(Math.abs(a), Math.abs(b)) < 3 ? AIR : "bamboo_mosaic");
        }
        c.set(x, y + 5, z, "ochre_froglight[axis=y]");
        for (int h = 0; h < 9; h++) for (int a = -8; a <= 8; a++) for (int b = -8; b <= 8; b++) {
            double r = 7.6 * Math.pow(1 - h / 9.0, 1.5) + .4;
            if (Math.abs(a) + Math.abs(b) <= r * 1.5 && Math.max(Math.abs(a), Math.abs(b)) <= r) c.set(x + a, y + 6 + h, z + b, c.noise(x + a, z + b + h, .4, 9) > .6 ? "moss_block" : "mud_bricks");
        }
        c.trunk("mangrove_log", x, y + 14, z, x, y + 17, z, .3, .1);
        for (int[] o : new int[][]{{-6, -6}, {6, -6}, {-6, 6}, {6, 6}}) for (int h = 0; h < 5; h++) c.fill(x + o[0], y + 5 - h, z + o[1], h == 4 ? "verdant_froglight[axis=y]" : "chain[axis=y]");
    }

    /** A toad of mossy stone squats over the gate, with lamps for eyes. */
    private static void toad(ArenaCanvas c, int s) {
        double x0 = s * (LONG + 9);
        ArenaCanvas.Brush skin = (x, y, z) -> c.noise(x + y, z, .35, 10) > .62 ? "moss_block" : c.noise(x, z + y, .8, 11) > .74 ? "slime_block" : "mossy_stone_bricks";
        for (int d = 1; d < 13; d++) for (int z = -9; z <= 9; z++) for (int y = -7; y < 9; y++) if (Math.abs(z) > 3 || y > 6 || y < -1) c.set((int) (s * (LONG + d)), y, z, y == 8 ? "chiseled_stone_bricks" : "mossy_stone_bricks");
        c.ball(x0 + s * 3, 15, 0, 11, 8, 0, true, skin);
        c.ball(x0 - s * 3, 13.5, 0, 9, 5.4, 0, true, skin);
        for (int z = -9; z <= 9; z++) for (int d = -14; d < 2; d++) for (int y = 12; y < 14; y++) { // the wide mouth
            int x = (int) Math.round(x0 + s * d);
            if (c.free(x, y, z)) continue;
            c.set(x, y, z, y == 12 ? "black_concrete" : "lime_terracotta");
            break;
        }
        c.beam(x0 - s * 9, 12, 0, x0 - s * 14, 13, 2, 1, .8, (x, y, z) -> "pink_concrete");
        for (int e = -1; e <= 1; e += 2) {
            c.ball(x0 - s * 3, 21, e * 6, 3.6, 3.6, 0, true, skin);
            c.ball(x0 - s * 5, 21.5, e * 6, 2.7, 2.7, 0, true, (x, y, z) -> "ochre_froglight[axis=y]");
            c.ball(x0 - s * 7, 21.5, e * 6, 1.1, 1.6, 0, true, (x, y, z) -> "black_concrete");
            c.ball(x0 + s * 1, 11, e * 11, 4, 4.4, 0, true, skin);
            c.beam(x0, 9, e * 12, x0 - s * 7, 8, e * 10, 2.2, 1.6, skin);
            for (int i = -1; i <= 1; i++) c.beam(x0 - s * 7, 8, e * 10, x0 - s * 10, 6, e * (10 + i * 3), 1, .7, skin); // toes over the rim
        }
    }

    private static void toadstool(ArenaCanvas c, int x, int z, int tall, int wide) {
        for (int y = -8; y < tall; y++) c.disc(x, y, z, .9, "mushroom_stem");
        for (int h = 0; h < 4; h++) c.disc(x, tall + h, z, wide * Math.sqrt(1 - h * h / 16.0) + .3, h == 0 ? "shroomlight" : "warped_wart_block");
    }

    /** The ruler sits under the shell of a giant turtle. */
    private static void box(ArenaCanvas c, ColosseumBowl bowl) {
        int z0 = -(int) SHORT, w = ColosseumBowl.BOX;
        for (int x = -w; x <= w; x++) for (int d = 0; d < 11; d++) {
            int z = z0 - d, a = Math.abs(x);
            for (int y = -7; y < 24; y++) c.set(x, y, z, y > 5 ? AIR : y == 5 ? "bamboo_mosaic" : d == 0 ? y % 3 == 0 ? "mud_bricks" : "bamboo_block[axis=y]" : a % 4 == 3 && d % 4 == 2 ? POST : y < -1 ? c.get(x, y, z) : AIR);
            if (d == 0) c.set(x, 6, z, "mangrove_fence");
            if (d > 0 && d < 9 && a < 3) c.set(x, 6, z, "green_carpet");
            if (a == w - 1 && (d == 1 || d == 9)) for (int y = -7; y < 14; y++) c.set(x, y, z, POST);
        }
        for (int x = -11; x <= 11; x++) for (int d = -6; d <= 17; d++) for (int y = 0; y < 9; y++) {
            double q = Math.pow(x / 10.5, 2) + Math.pow((d - 5) / 9.5, 2) + Math.pow(y / 8.0, 2);
            if (q > 1 || q < .62 && y < 7) continue;
            boolean seam = Math.floorMod(x + (Math.floorMod(Math.floorDiv(d + 60, 5), 2) == 0 ? 0 : 3), 6) == 0 || Math.floorMod(d + 60, 5) == 0;
            c.set(x, 13 + y, z0 - d, y == 0 ? "yellow_terracotta" : seam ? "brown_terracotta" : c.noise(x, d, .4, 12) > .6 ? "moss_block" : "green_terracotta");
        }
        c.ball(0, 14, z0 + 7, 2.6, 2.4, 0, true, (x, y, z) -> "lime_terracotta"); // its head looks out at the sand
        for (int e = -1; e <= 1; e += 2) c.set(e * 2, 15, z0 + 9, "black_concrete");
        c.set(0, 14, z0 - 5, "ochre_froglight[axis=y]");
        for (int x = -1; x <= 1; x++) for (int y = 6; y < 10; y++) c.set(x, y, z0 - 8, "stripped_mangrove_wood[axis=y]");
        c.set(0, 6, z0 - 7, "mangrove_slab[type=bottom]");
        bowl.throne = new ColosseumPlan.Seat(0, 7, z0 - 7, 0);
    }
}
