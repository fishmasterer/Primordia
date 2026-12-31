package dev.primordia.core.voyage.headquarters.station;

import dev.primordia.core.voyage.headquarters.HqModels;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqPlan;

import java.util.ArrayList;
import java.util.List;

/**
 * The Works, a Builder empire's headquarters: a scaffold with a great ship in it that is only half built. Nobody there minds
 * that it never will be done. The way from the dock leads in at the ship's open bow, between its bare ribs, through the Foundry
 * that is at work in its finished stern, and out to the block of homes and halls that they add to whenever they need a room.
 */
public final class WorksStation extends Kit {
    private static final String COPPER = MC + "waxed_cut_copper", GREY = MC + "smooth_stone", YELLOW = MC + "yellow_concrete";
    private static final Skin SKIN = new Skin(HULL, COPPER, RIB, PANEL), GREYER = new Skin(GREY, COPPER, RIB, PANEL);

    /** How high the ship's middle is, where it begins and ends, and where the scaffold's legs stand. */
    private static final int SHIP = 5, STERN = -20, BOW = 52, LEGS = 60, DOCK = 82;

    private WorksStation(String dye) {
        super(dye);
    }

    public static HqPlan plan(HqModels.Dress dress) {
        WorksStation p = new WorksStation(dress.colour());
        p.scaffold();
        p.ship();
        p.homes();
        p.dock();
        p.halls();
        p.foundry();
        p.exchange();
        p.workshop();
        p.seat();
        p.arrivals();
        p.cranes();
        p.guns();
        p.joinRails();
        HqPlan.Box seat = new HqPlan.Box(-66, 0, -14, -30, 20, 14), dock = new HqPlan.Box(62, 0, -47, 107, 12, 47), exchange = new HqPlan.Box(28, 0, -50, 50, 9, -24), yard = new HqPlan.Box(28, 0, 24, 50, 9, 46),
                row = new HqPlan.Box(-16, 0, -56, 6, 12, -25), own = new HqPlan.Box(-20, 0, -18, 13, 20, 18);
        List<HqPlan.Box> air = new ArrayList<>(List.of(seat, dock, exchange, yard, row, own, new HqPlan.Box(14, 0, -18, 61, 18, 18), new HqPlan.Box(37, 0, -24, 43, 5, -18), new HqPlan.Box(37, 0, 18, 43, 5, 24),
                new HqPlan.Box(-29, 0, -3, -21, 6, 3), new HqPlan.Box(-8, 0, -25, -2, 5, -18), new HqPlan.Box(-14, 0, 19, 8, 9, 46)));
        return p.plan(List.of(new HqPlan.Room(HqPlace.SEAT, seat), new HqPlan.Room(HqPlace.DOCK, dock), new HqPlan.Room(HqPlace.EXCHANGE, exchange), new HqPlan.Room(HqPlace.ROW, row),
                new HqPlan.Room(HqPlace.YARD, yard), new HqPlan.Room(HqPlace.OWN, own)), air);
    }

    // ---- the scaffold -----------------------------------------------------------------------------------------

    /** A square lattice beam along x, y or z: copper corners, a web between them and a light each eighth block. */
    private void beam(char axis, int from, int to, int a, int b, int r) {
        for (int i = from; i <= to; i++) for (int j = -r; j <= r; j++) for (int k = -r; k <= r; k++) {
            boolean p = Math.abs(j) == r, q = Math.abs(k) == r;
            if (!p && !q) continue;
            String is = p && q ? COPPER : Math.floorMod(i, 8) == 0 ? axis == 'y' ? POST : STRIP : TRUSS;
            if (axis == 'x') c.set(i, a + j, b + k, is);
            else if (axis == 'y') c.set(a + j, i, b + k, is);
            else c.set(a + j, b + k, i, is);
        }
    }

    private void scaffold() {
        int low = -32, top = 44;
        int[] at = {-22, 0, 21, 56};
        for (int i = 0; i < at.length; i++) {
            boolean begun = i == 3; // the next frame along isn't finished either
            for (int s = -1; s <= 1; s += 2) beam('y', low, begun ? 6 : top, at[i], LEGS * s, 2);
            beam('z', -LEGS, LEGS, at[i], low, 2);
            if (!begun) beam('z', -LEGS, LEGS, at[i], top, 2);
            for (int s = -1; s <= 1; s += 2) c.box(at[i] - 1, begun ? 7 : top + 3, LEGS * s - 1, at[i] + 1, begun ? 7 : top + 3, LEGS * s + 1, LAMP);
        }
        beam('z', 8, LEGS, 42, top, 2);
        for (int s = -1; s <= 1; s += 2) {
            beam('x', -34, 66, low, LEGS * s, 2);
            beam('x', -34, s > 0 ? 50 : 34, top, LEGS * s, 2);
            beam('x', -30, 34, top, 18 * s, 1);
        }
        // What holds the ship up, and what it hangs by.
        for (int x : new int[]{-12, 8, 28}) for (int s = -1; s <= 1; s += 2) {
            c.line(x, low + 2, 24 * s, x, SHIP - 9, 11 * s, 1, t -> COPPER);
            for (int y = SHIP + 13; y < top; y++) c.add(x, y, 6 * s, CHAIN);
        }
    }

    /** Half the ship's width at a place along it. It is about seven tenths as high. */
    private static double wide(int x) {
        return 18.5 * Math.pow(Math.sin(Math.PI * (0.24 + 0.58 * (x - STERN) / (BOW - STERN))), 0.6);
    }

    /** How far out a place in the ship is, 1 at its skin: it has the soft corners of a hull. */
    private static double out(double y, double z, double w, double h) {
        return Math.cbrt(Math.pow(Math.abs(z) / w, 3) + Math.pow(Math.abs(y - SHIP) / h, 3));
    }

    /** Plated astern, bare ribs forward, and between the two somebody is still at it. */
    private void ship() {
        for (int x = STERN; x <= BOW; x++) {
            double w = wide(x), h = w * 0.74;
            boolean rib = Math.floorMod(x, 6) == 0, plated = x < 12, end = x == STERN || x == STERN + 1;
            for (int z = -20; z <= 20; z++) for (int y = SHIP - 15; y <= SHIP + 15; y++) {
                if (out(y, z, w, h) > 1) continue;
                boolean in = out(y, z, w - 1.6, h - 1.6) <= 1;
                if (in && !end) {
                    if (plated && y == -1) c.set(x, y, z, Math.abs(z) < 2 ? DARK : Math.abs(z) == 2 ? GLOWX : DECK);
                    else if (plated && y >= 0) c.set(x, y, z, Canvas.AIR);
                    else if (plated && y == -2) c.set(x, y, z, HULL);
                    continue;
                }
                boolean patch = x < 32 && Math.floorMod(Math.floorDiv(x, 4) * 7 + (z + 40) / 5 * 3 + (y + 40) / 4 * 5, 5) < (x < 20 ? 3 : 1);
                if (rib || x == BOW) c.set(x, y, z, x == BOW ? COPPER : RIB);
                else if (end) c.set(x, y, z, HULL);
                else if (plated || patch) c.set(x, y, z, plated && y > SHIP + 1 && y < SHIP + 5 && x % 6 != 1 && x % 6 != -5 ? GLASS : y == SHIP || y == SHIP - 1 ? COPPER : y == SHIP - 6 && plated ? STRIP : HULL);
                else if (Math.abs(y - SHIP) < 1 || Math.abs(z) < 1) c.set(x, y, z, COPPER);
            }
        }
        // The engines, dark and cold as yet.
        for (int s = -1; s <= 1; s += 2) for (int e = -1; e <= 1; e += 2) for (int x = STERN - 7; x < STERN; x++) for (int y = -4; y <= 4; y++) for (int z = -4; z <= 4; z++) {
            double r = Math.hypot(y, z);
            if (r <= 4.2 && (r > 2.8 || x == STERN - 2)) c.set(x, SHIP + 7 * e + y, 10 * s + z, r > 2.8 ? x == STERN - 7 ? TRIM : COPPER : GRATE);
        }
        // The walk between the ribs, on a rail each side, with the way out to the halls beside the ship.
        for (int x = 12; x <= 64; x++) for (int z = -5; z <= 5; z++) {
            c.set(x, -1, z, Math.abs(z) == 5 ? COPPER : Math.abs(z) == 2 ? GLOWX : Math.abs(z) < 2 ? DARK : GRATE);
            if (Math.abs(z) == 5) {
                c.set(x, -2, z, RIBX);
                if (Math.abs(x - 40) > 3) c.set(x, 0, z, RAIL);
            }
            for (int y = 0; y <= 6; y++) if (Math.abs(z) < 5) c.set(x, y, z, Canvas.AIR);
        }
        for (int s = -1; s <= 1; s += 2) for (int z = 5; z <= 24; z++) for (int x = 36; x <= 44; x++) {
            boolean side = x == 36 || x == 44;
            c.set(x, -1, z * s, side ? COPPER : Math.abs(x - 40) == 2 ? GLOWZ : Math.abs(x - 40) < 2 ? DARK : GRATE);
            for (int y = 0; y <= 5; y++) c.set(x, y, z * s, side && y == 0 && z > 5 ? RAIL : Canvas.AIR);
        }
        // Lamps for whoever works there, on the ribs.
        for (int x = 18; x <= 48; x += 6) for (int s = -1; s <= 1; s += 2) c.set(x, SHIP + 5, (int) Math.round(wide(x) * 0.86) * s, LAMP);
        // Plates that wait to go on.
        for (int x : new int[]{16, 26, 48}) for (int j = 0; j < 3; j++) for (int i = 0; i < 4 - j; i++) c.set(x + i, j, x == 26 ? -4 : 4, j % 2 == 0 ? HULL : COPPER);
    }

    // ---- homes and halls --------------------------------------------------------------------------------------

    /** A block of rooms as seen from outside, or no more than its frame. */
    private void block(int x, int y, int z, int w, int h, int d, boolean done, String skin) {
        for (int i = 0; i < w; i++) for (int j = 0; j < h; j++) for (int k = 0; k < d; k++) {
            int e = (i == 0 || i == w - 1 ? 1 : 0) + (j == 0 || j == h - 1 ? 1 : 0) + (k == 0 || k == d - 1 ? 1 : 0);
            if (e == 0) continue;
            if (e >= 2) c.set(x + i, y + j, z + k, done ? RIB : COPPER);
            else if (done) c.set(x + i, y + j, z + k, j % 7 > 1 && j % 7 < 5 && (i + k) % 5 > 1 ? (i / 5 + j / 7 + k / 5) % 3 == 0 ? LAMP : GLASS : j % 7 == 6 ? COPPER : skin);
            else if ((i + j + k) % 6 == 0) c.add(x + i, y + j, z + k, TRUSS);
        }
    }

    /** They stack up round the great hall, no two alike, with frames set out for the next. */
    private void homes() {
        block(-64, -26, -16, 30, 22, 30, true, HULL);
        block(-90, -18, -26, 22, 16, 26, true, GREY);
        block(-88, -12, 16, 20, 30, 22, true, HULL);
        block(-60, 24, -12, 26, 16, 22, true, HULL);
        block(-82, 20, 14, 20, 16, 20, true, PANEL);
        block(-52, 41, -6, 16, 14, 14, true, GREY);
        block(-78, 8, -36, 18, 16, 20, true, HULL);
        block(-80, 36, 14, 18, 14, 18, false, HULL);
        block(-86, -38, -18, 22, 18, 24, false, HULL);
        block(-60, -44, -8, 20, 16, 20, false, HULL);
    }

    private void halls() {
        hall(-66, 0, -14, -30, 20, 14, SKIN, true);
        hall(28, 0, -50, 50, 9, -24, GREYER, true);
        hall(28, 0, 24, 50, 9, 46, SKIN, true);
        hall(-16, 0, -56, 6, 12, -25, SKIN, false);
        hall(-14, 0, 24, 8, 9, 46, GREYER, true);
        hall(-54, 0, 16, -42, 8, 38, GREYER, true);
        hall(-54, 0, -38, -42, 8, -16, SKIN, true);
        way(-29, 0, -3, STERN + 1, 5, 3, true, SKIN);
        way(37, 0, -23, 43, 5, -23, false, SKIN);
        way(37, 0, 23, 43, 5, 23, false, SKIN);
        way(-8, 0, -24, -2, 5, -15, false, SKIN);
        way(-8, 0, 15, -2, 5, 23, false, SKIN);
        berth("waiting/1", -48, 0, -40, 0, -1, SKIN);
        berth("waiting/2", -48, 0, 40, 0, 1, SKIN);
        c.from(-5, 3, this::row);
        c.from(-3 - 37, 35 - 18, this::guests);
    }

    private void dock() {
        // A square deck: whoever builds everything else out of frames builds this so too.
        c.box(DOCK - 18, -4, -38, DOCK + 16, -2, 38, GREY);
        for (int x = DOCK - 18; x <= DOCK + 16; x++) for (int z = -38; z <= 38; z++) {
            boolean edge = x == DOCK - 18 || x == DOCK + 16 || Math.abs(z) == 38;
            c.set(x, -1, z, edge ? COPPER : Math.abs(x - DOCK) == 2 ? GLOWZ : Math.abs(z) < 3 || Math.abs(x - DOCK) < 2 ? DARK : Math.floorMod(x, 8) == 0 || z % 8 == 0 ? RIBX : DECK);
            if (edge && !(x == DOCK - 18 && Math.abs(z) < 5)) {
                c.set(x, 0, z, STRIP);
                c.set(x, 1, z, RAIL);
            }
            if (edge && (x + z) % 9 == 0) c.box(x, -6, z, x, -5, z, YELLOW);
        }
        for (int x = DOCK - 18; x <= DOCK + 16; x += 34) beam('z', -38, 38, x, -6, 1);
        // The frame where the air ends, square like the rest.
        for (int s = -1; s <= 1; s += 2) {
            for (int x = DOCK - 18; x <= DOCK + 16; x++) c.box(x, 14, 37 * s, x, 15, 38 * s, Math.floorMod(x, 6) == 0 ? COPPER : x % 2 == 0 ? STRIP : YELLOW);
            for (int z = -38; z <= 38; z++) c.box(DOCK - 1 + 17 * s, 14, z, DOCK - 1 + 17 * s, 15, z, Math.floorMod(z, 6) == 0 ? COPPER : z % 2 == 0 ? STRIP : YELLOW);
            for (int x : new int[]{DOCK - 18, DOCK + 16}) for (int z : new int[]{9, 38}) c.box(x, 0, z * s, x, 13, z * s, COPPER);
        }
        berth("berth/1", DOCK + 14, 0, -20, 1, 0, SKIN);
        berth("berth/2", DOCK + 14, 0, 20, 1, 0, SKIN);
        berth("berth/3", DOCK, 0, -36, 0, -1, SKIN);
        berth("berth/4", DOCK, 0, 36, 0, 1, SKIN);
        for (int s = -1; s <= 1; s += 2) {
            beam('x', DOCK + 17, 107, -4, 0, 1);
            if (s > 0) beam('z', 39, 88, DOCK - 19, -5, 1);
            else beam('z', -88, -39, DOCK - 19, -5, 1);
        }
    }

    // ---- what is in the rooms ----------------------------------------------------------------------------------

    /** The Foundry, in the stern: the furnace in the middle of it all is what the ship will fly by one day. */
    private void foundry() {
        for (int s = -1; s <= 1; s += 2) {
            // Two rows of furnaces with their hoods, each feeding a trough of light in the floor.
            for (int x = -15; x <= 9; x += 6) {
                if (s > 0 ? x > -12 && x < 2 : x > -12 && x < 2) continue;
                c.box(x - 1, 0, 11 * s, x + 1, 2, 12 * s, "minecraft:polished_deepslate");
                put(x, 0, 10 * s, "blast_furnace[facing=" + (s > 0 ? "north" : "south") + ",lit=true]");
                put(x, 1, 10 * s, "blast_furnace[facing=" + (s > 0 ? "north" : "south") + ",lit=true]");
                c.box(x - 1, 0, 10 * s, x - 1, 2, 10 * s, COPPER);
                c.box(x + 1, 0, 10 * s, x + 1, 2, 10 * s, COPPER);
                c.box(x, 3, 11 * s, x, 12, 11 * s, COPPER);
            }
            for (int x = -17; x <= 10; x++) c.set(x, -1, 8 * s, x % 7 == 0 ? COPPER : MC + "shroomlight");
            for (int x : new int[]{-16, -4, 8}) c.set(x, 13, 6 * s, LAMP);
            put(-14, 0, 6 * s, "anvil[facing=east]");
            put(-10, 0, 6 * s, s > 0 ? "smithing_table" : "stonecutter[facing=east]");
        }
        // The heart hangs over the way: a caged light, held by four arms. It turns: the client draws what is in the cage.
        for (int s = -1; s <= 1; s += 2) {
            c.line(-4, 12, 0, -4 + 9 * s, 17, 0, 0.7, t -> COPPER);
            c.line(-4, 12, 0, -4, 15, 9 * s, 0.7, t -> COPPER);
        }
        c.ring(-4, 0, 4, 4, 1, 12, TRIM);
        c.ring(-4, 0, 4, 4, 1, 8, TRIM);
        spot("keeper/own", -13, 0, 5, 200);
        person(3, 0, 5, 40);
        person(-10, 0, -5, 160);
    }

    /** One long bench and seven hoppers over it: whatever you bring is weighed, stamped and gone. */
    private void exchange() {
        for (int i = 0; i < 7; i++) {
            int x = 29 + 3 * i;
            c.box(x, 3, -50, x + 1, 5, -49, MC + SPICE[i] + "_concrete");
            c.box(x, 6, -50, x + 1, 6, -49, COPPER);
            c.box(x, 2, -50, x + 1, 2, -50, COPPER);
            put(x, 0, -50, SPICE[i] + "_concrete_powder");
            put(x + 1, 0, -50, "barrel[facing=up]");
            c.set(x + 2, 4, -50, LAMP);
        }
        for (int x = 30; x <= 48; x++) c.set(x, 0, -45, x % 6 == 0 ? COPPER : SKIRT);
        for (int x : new int[]{33, 45}) put(x, 1, -45, "lantern");
        put(39, 1, -45, "gold_block");
        spot("keeper/exchange", 39, 0, -47, 0);
        c.box(28, 5, -40, 28, 8, -32, PRICES);
        crates(46, 0, -34, 4, 3, 4, 3);
        crates(29, 0, -30, 3, 4, 3, 6);
        // The belt that brings it in, along the west wall.
        for (int z = -43; z <= -34; z++) {
            c.set(31, 0, z, MC + "polished_blackstone_slab[type=top]");
            if (z % 3 == 0) put(31, 1, z, z % 2 == 0 ? "barrel[facing=up]" : "orange_terracotta");
        }
        person(37, 0, -41, 180);
        person(42, 0, -38, 160);
    }

    private void workshop() {
        c.from(2, 53, this::yard);
        for (int z = 27; z <= 43; z += 4) {
            c.set(50, 0, z, COPPER);
            put(50, 1, z, z % 8 == 3 ? "lantern" : "lightning_rod[facing=up]");
        }
        person(34, 0, 27, 300);
    }

    private void seat() {
        // The window: square panes, west, and the drawing of the ship as it should be, over the leader's head.
        for (int y = 1; y <= 19; y++) for (int z = -13; z <= 13; z++) c.set(-67, y, z, Math.floorMod(z, 9) == 0 || y % 7 == 0 ? COPPER : GLASS);
        for (int x = -57; x <= -31; x++) for (int z = -2; z <= 2; z++) put(x, 0, z, Math.abs(z) == 2 ? "white_carpet" : dye + "_carpet");
        for (int i = 0; i < 3; i++) for (int x = -66; x <= -57 - i; x++) for (int z = -9 + i; z <= 9 - i; z++)
            put(x, i, z, x == -57 - i ? "quartz_stairs[facing=west,half=bottom,shape=straight]" : Math.abs(z) == 9 - i ? COPPER : DECK);
        // The desk is a plate off the ship on two blocks, with the ship itself on it, as big as a loaf.
        for (int s = -1; s <= 1; s += 2) {
            put(-61, 3, 3 * s, "polished_deepslate");
            put(-61, 3, 2 * s, COPPER);
            put(-61, 4, 3 * s, s > 0 ? "lantern" : "waxed_exposed_cut_copper_slab[type=bottom]");
        }
        put(-64, 3, 0, "quartz_stairs[facing=west,half=bottom,shape=straight]");
        c.box(-65, 3, -1, -65, 6, 1, COPPER);
        c.box(-65, 4, 0, -65, 7, 0, BAND);
        spot("leader", -63, 3, 0, 270);
        // The ship as it will be: a frame of light, hung over the hall.
        for (int x = -56; x <= -34; x++) {
            double w = 4.4 * Math.pow(Math.sin(Math.PI * (0.16 + 0.8 * (x + 56) / 22.0)), 0.7);
            int z = (int) Math.round(w), up = (int) Math.round(w * 0.6);
            for (int s = -1; s <= 1; s += 2) {
                c.set(x, 14, z * s, x % 4 == 0 ? COPPER : COOL);
                c.set(x, 14 + up * s, 0, x % 4 == 0 ? COPPER : COOL);
            }
        }
        for (int x : new int[]{-52, -38}) c.box(x, 17, 0, x, 20, 0, CHAIN);
        for (int s = -1; s <= 1; s += 2) {
            // Legs of the hall like the scaffold's, each with its lamp, and the cloth between them.
            for (int x = -54; x <= -34; x += 10) {
                c.box(x, 0, 11 * s, x + 1, 20, 12 * s, COPPER);
                c.box(x, 1, 11 * s, x + 1, 19, 11 * s, TRUSS);
                c.set(x, 7, 10 * s, LAMP);
                c.set(x + 1, 7, 10 * s, LAMP);
                if (x < -34) flag(x + 5, 18, 10 * s, 9, true);
            }
            spot("banner/seat" + (s < 0 ? 1 : 2), -65, 14, 7 * s, 270);
            spot("guard/seat" + (s < 0 ? 1 : 2), -55, 0, 4 * s, 270);
            spot("courtier/" + (s < 0 ? 1 : 2), -50, 0, 4 * s, 270);
        }
        // The board, and what is on the drawing tables.
        for (int x = -43; x <= -37; x++) for (int y = 0; y <= 5; y++) {
            boolean edge = x == -43 || x == -37 || y == 0 || y == 5;
            c.set(x, y, -14, edge ? COPPER : PRICES);
        }
        spot("board", -40, 0, -12.5, 180);
        for (int x : new int[]{-48, -43, -38}) {
            put(x, 0, 13, "cartography_table");
            put(x + 1, 0, 13, "dark_oak_slab[type=top]");
            put(x + 1, 1, 13, "candle[candles=2,lit=true]");
        }
    }

    private void arrivals() {
        desk("dockmaster", DOCK - 9, 0, 10, 270, SKIN);
        for (int s = -1; s <= 1; s += 2) {
            crates(DOCK - 15, 0, 26 * s - 3, 5, 7, 5, 4 + s);
            crates(DOCK + 6, 0, 31 * s - 2, 5, 4, 4, 9 + s);
            bench(DOCK + 5, 0, 8 * s, 1, 0, 4, s > 0 ? "south" : "north");
            for (int z : new int[]{8, 24}) {
                post(DOCK + 4, 0, z * s, 4);
                post(DOCK - 4, 0, z * s, 4);
            }
            flagpole(DOCK - 14, 0, 8 * s);
            spot("guard/dock" + (s < 0 ? 1 : 2), DOCK - 15, 0, 5 * s, 270);
        }
        person(DOCK + 1, 0, -5, 90);
        person(DOCK - 6, 0, 17, 200);
        person(DOCK + 9, 0, 13, 60);
        person(56, 0, -3, 90);
        person(30, 0, 3, 270);
    }

    // ---- cranes and guns ---------------------------------------------------------------------------------------

    /** A crane's leg and cab. The jib that turns on it is drawn by the client. */
    private void crane(int x, int from, int top, int z) {
        beam('y', from, top, x, z, 2);
        c.box(x - 3, top, z - 3, x + 3, top + 1, z + 3, COPPER);
        c.box(x - 3, top + 2, z - 3, x + 3, top + 4, z + 3, YELLOW);
        c.box(x - 3, top + 3, z - 2, x + 3, top + 3, z + 2, GLASS);
        c.box(x - 2, top + 5, z - 2, x + 2, top + 5, z + 2, RIB);
    }

    static final int[][] CRANES = {{0, 60, -40}, {-44, 72, 0}, {56, 26, 50}};

    private void cranes() {
        crane(CRANES[0][0], 46, CRANES[0][1], CRANES[0][2]);
        crane(CRANES[1][0], 55, CRANES[1][1], CRANES[1][2]);
        crane(CRANES[2][0], -30, CRANES[2][1], CRANES[2][2]);
        c.box(-64, 40, 24, -64, 86, 24, RIB);
        spot("flag", -64, 87, 24, 270);
    }

    private void guns() {
        for (int s = -1; s <= 1; s += 2) {
            gun("gun/" + (s < 0 ? 1 : 2), -22, 48, LEGS * s);
            gun("gun/" + (s < 0 ? 3 : 4), 21, 48, LEGS * s);
        }
    }
}
