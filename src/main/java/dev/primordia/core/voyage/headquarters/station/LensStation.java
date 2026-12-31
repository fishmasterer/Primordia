package dev.primordia.core.voyage.headquarters.station;

import dev.primordia.core.voyage.headquarters.HqModels;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.core.voyage.headquarters.HqState;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.DoubleFunction;

/**
 * The Lens, a Scholar empire's headquarters: one great eye that looks west over their home world, with everything they have ever
 * seen kept in a tall house of books behind it. It is pale and quiet, and its few lights are cool.
 *
 * <p>From the dock in the east the way leads through the house of books and down the eye's own tube to the Seat, where the leader
 * sits before the lens. {@link #EYE} is how high the eye's middle is over the floor.
 */
public final class LensStation extends Kit {
    private static final String PALE = MC + "calcite", WHITE = MC + "smooth_quartz", INK = MC + "deepslate_tiles", GREEN = MC + "waxed_oxidized_cut_copper", COOL_LINE = S + "strip_cool[upright=false]";
    private static final Skin SKIN = new Skin(WHITE, GREEN, INK, PALE);

    private static final int EYE = 8, BOOKS = 46, DOCK = 84;

    private LensStation(Look look) {
        super(look);
    }

    public static HqPlan plan(HqModels.Dress dress) {
        return plan(new Look(dress));
    }

    /** The same station as it looks when things stand otherwise: see {@link Look}. */
    public static HqPlan plan(HqModels.Dress dress, String other, HqState state, Set<Integer> gunsOut) {
        return plan(new Look(dress.colour(), other, state, gunsOut));
    }

    private static HqPlan plan(Look look) {
        LensStation p = new LensStation(look);
        p.eye();
        p.tube();
        p.books();
        p.capsule(BOOKS, 12, 52, -1, 11, SKIN, false);
        p.capsule(BOOKS, 12, 52, 1, 10, SKIN, true);
        p.pods();
        p.dock();
        p.ways();
        p.c.from(BOOKS, 9, p::row);
        p.exchange();
        p.c.from(18 - 37, -25 + 18, p::yard);
        p.c.from(18 - 37, 25 - 18, p::guests);
        p.library();
        p.seat();
        p.arrivals();
        p.guns();
        p.shut(60, 0, -5, 60, 8, 5);
        p.shut(32, 0, -5, 32, 8, 5);
        p.joinRails();
        HqPlan.Box seat = new HqPlan.Box(-27, 0, -28, 1, 36, 28), dock = new HqPlan.Box(62, 0, -44, 107, 12, 44), exchange = new HqPlan.Box(BOOKS - 10, 0, 16, BOOKS + 10, 12, 51),
                row = new HqPlan.Box(BOOKS - 10, 0, -51, BOOKS + 10, 12, -16), yard = new HqPlan.Box(8, 0, -35, 28, 8, -16), own = new HqPlan.Box(BOOKS - 13, 0, -14, BOOKS + 13, 44, 14);
        List<HqPlan.Box> air = new ArrayList<>(List.of(seat, dock, exchange, row, yard, own, new HqPlan.Box(2, 0, -13, 32, 24, 13), new HqPlan.Box(59, 0, -4, 62, 7, 4), new HqPlan.Box(8, 0, 13, 28, 14, 35), new HqPlan.Box(8, 9, -35, 28, 14, -13),
                new HqPlan.Box(8, 0, -16, 28, 8, -13), new HqPlan.Box(BOOKS - 10, 0, 14, BOOKS + 10, 12, 16), new HqPlan.Box(BOOKS - 10, 0, -16, BOOKS + 10, 12, -14)));
        return p.plan(List.of(new HqPlan.Room(HqPlace.SEAT, seat), new HqPlan.Room(HqPlace.DOCK, dock), new HqPlan.Room(HqPlace.EXCHANGE, exchange), new HqPlan.Room(HqPlace.ROW, row),
                new HqPlan.Room(HqPlace.YARD, yard), new HqPlan.Room(HqPlace.OWN, own)), air);
    }

    // ---- the eye ----------------------------------------------------------------------------------------------

    /** A ring that stands on its edge and faces along the way. */
    private void hoop(int x0, int x1, double from, double to, DoubleFunction<String> paint) {
        int r1 = (int) Math.ceil(to);
        for (int y = -r1; y <= r1; y++) for (int z = -r1; z <= r1; z++) {
            double r = Math.hypot(y, z);
            if (r > to || r <= from) continue;
            String b = paint.apply(Canvas.angle(z, y));
            for (int x = x0; x <= x1; x++) c.set(x, EYE + y, z, b);
        }
    }

    private void eye() {
        hoop(-37, -29, 58, 66, a -> rib(a, 24, 3) ? INK : WHITE);
        hoop(-39, -38, 60, 64.5, a -> rib(a, 24, 6) ? TRIM : PALE);
        hoop(-28, -27, 60, 64, a -> PALE);
        hoop(-34, -32, 66, 67.2, a -> rib(a, 12, 4) ? LAMP : GREEN);
        hoop(-36, -36, 57, 58.2, a -> COOL_LINE);
        // The blades that close it, each a little behind the next.
        for (int y = -58; y <= 58; y++) for (int z = -58; z <= 58; z++) {
            double r = Math.hypot(y, z), turn = (Canvas.angle(z, y) + r * 1.5) % 30;
            if (r <= 58 && r >= 31) c.set(-33 + (int) (turn / 10), EYE + y, z, turn < 1.6 ? GREEN : turn > 28 ? TRIM : INK);
        }
        hoop(-37, -28, 28.5, 32, a -> TRIM);
        hoop(-38, -38, 29.5, 31, a -> COOL_LINE);
        for (int y = -31; y <= 31; y++) for (int z = -31; z <= 31; z++) if (Math.hypot(y, z) > 29.5 && Math.hypot(y, z) <= 31) white(-38, EYE + y, z);
        // The lens: clear glass that bulges out over the world, with a darker ring drawn on it.
        for (int y = -30; y <= 30; y++) for (int z = -30; z <= 30; z++) {
            double r = Math.hypot(y, z);
            if (r > 29) continue;
            int b = (int) Math.round(Math.sqrt(1 - r * r / 900) * 13), next = (int) Math.round(Math.sqrt(Math.max(0, 1 - (r + 1) * (r + 1) / 900)) * 13);
            for (int x = -37 - b; x <= -37 - Math.min(b, next); x++) {
                if (r < 9 && r >= 8 || r >= 20 && r < 21) white(x, EYE + y, z);
                c.set(x, EYE + y, z, r < 9 && r >= 8 || r >= 20 && r < 21 ? COOL_LINE : r < 8 ? MC + "light_blue_stained_glass" : r > 21 ? MC + "blue_stained_glass" : GLASS);
            }
        }
        // A little eye on each side, for the rest of the sky.
        for (int s = -1; s <= 1; s += 2) for (int x = -6; x <= 6; x++) for (int y = -6; y <= 6; y++) for (int z = -6; z <= 6; z++) {
            double r = Math.sqrt(x * x + y * y + z * z);
            if (r <= 6.2 && r > 4.5) c.set(-33 + x, EYE + y, 72 * s + z, x < -4 ? MC + "blue_stained_glass" : x == -4 ? TRIM : PALE);
        }
        c.box(-33, EYE + 67, 0, -33, 88, 0, RIB);
        spot("flag", -33, 89, 0, 90);
    }

    /** How wide the tube is inside at a place along it. */
    private static double tube(int x) {
        return x < 0 ? 29 - (x + 27) * 0.5 : 15.5 - x * 0.05;
    }

    private void tube() {
        for (int x = -27; x <= 34; x++) {
            double r1 = tube(x);
            for (int y = -31; y <= 31; y++) for (int z = -31; z <= 31; z++) {
                double r = Math.hypot(y, z), a = Canvas.angle(z, y);
                int up = EYE + y;
                if (r > r1 + 1.6) continue;
                if (r > r1) c.set(x, up, z, Math.floorMod(x, 12) == 4 ? GREEN : rib(a, 12, 5) ? INK : Math.floorMod(x, 12) == 10 && rib(a + 15, 12, 12) && up > 1 ? COOL_LINE : (Math.floorMod(x, 12) > 5 && Math.floorMod(x, 12) < 9) && rib(a + 15, 12, 14) && up > 1 ? GLASS : x < 0 ? WHITE : PALE);
                else if (up == -1) c.set(x, up, z, Math.abs(z) < 2 ? DARK : Math.abs(z) == 2 ? GLOWX : r > r1 - 2 ? INK : DECK);
                else if (up == -2 || up < -2 && r > r1 - 1) c.set(x, up, z, PALE);
                else if (up >= 0) c.set(x, up, z, Canvas.AIR);
            }
        }
        for (int s = -1; s <= 1; s += 2) for (int e = -1; e <= 1; e += 2) c.line(-29, EYE + 43 * s, 43 * e, 40, EYE + 8 * s, 11 * e, 1.3, t -> (int) (t * 90) % 15 == 0 ? COOL_LINE : INK);
    }

    // ---- the house of books -----------------------------------------------------------------------------------

    private void books() {
        c.turned(BOOKS, 0, -40, 58, y -> y > 44 ? 13 * Math.sqrt(Math.max(0, 1 - Math.pow((y - 44) / 14.5, 2))) : y < -26 ? 13 * Math.sqrt(Math.max(0, 1 - Math.pow((-26 - y) / 14.5, 2))) : 13, 1, 1.2,
                (a, y) -> Math.floorMod(y, 14) == 7 ? GREEN : rib(a, 12, 6) ? INK : Math.floorMod(y, 14) == 0 && y > 6 ? COOL_LINE : Math.floorMod(y, 14) > 8 && y > 6 && rib(a + 15, 12, 9) ? GLASS : y % 7 == 3 ? PALE : WHITE, null);
        c.turned(BOOKS, 0, 0, 55, y -> y > 44 ? 11.5 * Math.sqrt(Math.max(0, 1 - Math.pow((y - 44) / 12.5, 2))) : 11.5, 1, 20, (a, y) -> Canvas.AIR, Canvas.AIR);
        c.disc(BOOKS, 0, 12, 12, -1, DECK);
        c.ring(BOOKS, 0, 9, 9, 1, -1, GREEN);
        c.disc(BOOKS, 0, 3, 3, -1, DARK);
    }

    /** Books to the ceiling, with a walk that winds up past them, and one great globe of the sky in the middle. */
    private void library() {
        for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) {
            double r = Math.hypot(x, z), a = Canvas.angle(x, z);
            if (r > 11.9 || r < 10.6) continue;
            boolean door = Math.abs(x) <= 4 || Math.abs(z) <= 4;
            for (int y = 0; y <= 34; y++) {
                if (door && y <= 7) continue;
                c.set(BOOKS + x, y, z, rib(a, 24, 3) ? MC + "stripped_birch_log[axis=y]" : y % 8 == 7 ? GREEN : y % 8 == 3 && rib(a + 7.5, 12, 4) ? LAMP : (x * 5 + y * 3 + z * 7 & 7) == 0 ? MC + "chiseled_bookshelf" : MC + "bookshelf");
            }
        }
        // The winding walk: a step up for each eleven degrees, once and a half round.
        for (int x = -11; x <= 11; x++) for (int z = -11; z <= 11; z++) {
            double r = Math.hypot(x, z), a = Canvas.angle(x, z);
            if (r > 10.6 || r < 7.6) continue;
            for (int round = 0; round < 2; round++) {
                double at = a + round * 360 - 25;
                int up = (int) Math.floor(at / 12);
                if (up < 0 || up > 40) continue;
                c.set(BOOKS + x, up, z, r < 8.4 ? GREEN : MC + "smooth_quartz");
                if (r < 8.4 && up > 0) c.set(BOOKS + x, up + 1, z, RAIL);
            }
        }
        // The globe hangs over the way, clear of the sight of the Seat. It and what goes round it are drawn by the client.
        for (int i = 0; i < 4; i++) {
            int dx = i < 2 ? 1 : -1, dz = i % 2 == 0 ? 1 : -1;
            put(BOOKS + 5 * dx, 0, 5 * dz, i % 2 == 0 ? "lectern[facing=west]" : "cartography_table");
            put(BOOKS + 4 * dx, 0, 5 * dz, "dark_oak_slab[type=top]");
            put(BOOKS + 4 * dx, 1, 5 * dz, "candle[candles=3,lit=true]");
        }
        spot("keeper/own", BOOKS - 4, 0, 4, 270);
        for (int y = 20; y <= 54; y++) c.set(BOOKS, y, 0, CHAIN);
        c.box(BOOKS - 1, 38, -1, BOOKS + 1, 39, 1, LAMP);
        person(BOOKS + 4, 0, -4, 200);
        person(BOOKS + 3, 0, 6, 30);
    }

    // ---- pods, the dock and the ways ---------------------------------------------------------------------------

    /** Two round rooms beside the tube: the Yard to the north and rooms for guests to the south. */
    private void pods() {
        for (int s = -1; s <= 1; s += 2) {
            int cx = 18, cz = 25 * s;
            c.turned(cx, cz, -9, -2, y -> 3 + 7 * Math.sqrt(Math.max(0, 1 - Math.pow((-2 - y) / 7.6, 2))), 1, 1.4, (a, y) -> y == -2 ? GREEN : rib(a, 8, 9) ? INK : WHITE, null);
            c.disc(cx, cz, 10, 10, -1, DECK);
            c.turned(cx, cz, 0, 8, y -> 10, 1, 1, (a, y) -> y == 8 ? GREEN : rib(a, 8, 9) ? INK : y == 0 || y == 7 ? WHITE : GLASS, Canvas.AIR);
            c.turned(cx, cz, 9, 15, y -> 1 + 9 * Math.sqrt(Math.max(0, 1 - Math.pow((y - 9) / 6.4, 2))), 1, 1.3, (a, y) -> rib(a, 8, 9) ? INK : y == 11 ? COOL_LINE : WHITE, Canvas.AIR);
        }
    }

    private void dock() {
        double sq = 1.7;
        c.turned(DOCK, 0, -12, -2, y -> 4 + 16 * Math.sqrt(Math.max(0, 1 - Math.pow((-2 - y) / 11.0, 2))), sq, 1.4, (a, y) -> y == -2 ? GREEN : rib(a, 16, 4) ? INK : y == -6 ? COOL_LINE : WHITE, null);
        c.disc(DOCK, 0, 20, 34, -1, INK);
        c.disc(DOCK, 0, 16, 29, -1, DECK);
        c.ring(DOCK, 0, 16, 29, 1, -1, GREEN);
        for (int x = -21; x <= 21; x++) for (int z = -35; z <= 35; z++) {
            if (Canvas.oval(x, z, 20.35, 34.35) > 1 || Canvas.oval(x, z, 19.35, 33.35) <= 1) continue;
            c.set(DOCK + x, 0, z, COOL_LINE);
            c.set(DOCK + x, 1, z, RAIL);
        }
        // The hoop where the air ends, on eight slim ribs.
        c.ring(DOCK, 0, 15, 26, 1, 14, GREEN);
        c.ring(DOCK, 0, 15, 26, 1, 15, COOL_LINE);
        for (int i = 0; i < 8; i++) {
            double a = Math.toRadians(i * 45 + 22.5);
            c.line(DOCK + Math.cos(a) * 19.5, 0, Math.sin(a) * 33, DOCK + Math.cos(a) * 14.6, 14, Math.sin(a) * 25.4, 0.5, t -> INK);
        }
        berth("berth/1", DOCK + 16, 0, -18, 1, 0, SKIN);
        berth("berth/2", DOCK + 16, 0, 18, 1, 0, SKIN);
        berth("berth/3", DOCK, 0, -32, 0, -1, SKIN);
        berth("berth/4", DOCK, 0, 32, 0, 1, SKIN);
        berth("waiting/1", BOOKS, 0, -50, 0, -1, SKIN);
        berth("waiting/2", BOOKS, 0, 50, 0, 1, SKIN);
        for (int s = -1; s <= 1; s += 2) c.line(DOCK - 17, -3, 20 * s, DOCK - 19, -3, 84 * s, 0.9, t -> t > 0.96 ? LAMP : t > 0.9 ? TRIM : INK);
        c.line(DOCK + 19, -3, 0, 107, -3, 0, 0.9, t -> t > 0.8 ? LAMP : INK);
    }

    private void ways() {
        way(BOOKS - 14, 0, -3, BOOKS - 10, 5, 3, true, SKIN);
        way(BOOKS + 10, 0, -3, DOCK - 17, 5, 3, true, SKIN);
        for (int x = BOOKS + 13; x <= DOCK - 20; x++) {
            c.box(x, -3, -3, x, -2, 3, x % 4 == 0 ? INK : WHITE);
            c.set(x, 7, 0, COOL_LINE);
        }
        for (int s = -1; s <= 1; s += 2) {
            int a = 10 * s, b = 15 * s;
            way(BOOKS - 3, 0, Math.min(a, b), BOOKS + 3, 5, Math.max(a, b), false, SKIN);
            a = 12 * s;
            b = 17 * s;
            way(16, 0, Math.min(a, b), 20, 4, Math.max(a, b), false, SKIN);
        }
    }

    // ---- what is in the rooms ----------------------------------------------------------------------------------

    private void arrivals() {
        desk("dockmaster", DOCK - 8, 0, 9, 270, SKIN);
        for (int s = -1; s <= 1; s += 2) {
            tree(DOCK - 4, 0, 18 * s);
            planter(DOCK + 6, 0, 20 * s - 2, 0, 1, 5);
            bench(DOCK - 9, 0, 14 * s, 1, 0, 3, s > 0 ? "south" : "north");
            for (int z : new int[]{7, 25}) post(DOCK + 1, 0, z * s, 3);
            spot("guard/dock" + (s < 0 ? 1 : 2), DOCK - 14, 0, 5 * s, 270);
            flagpole(DOCK - 13, 0, 8 * s);
        }
        crates(DOCK + 8, 0, 3, 2, 3, 2, 5);
        person(DOCK + 3, 0, -5, 90);
        person(DOCK - 3, 0, 5, 200);
        person(DOCK + 8, 0, -12, 60);
    }

    /** Few things, each under its own light: the spices stand in seven tall jars, and one asks for them at a long table. */
    private void exchange() {
        for (int z = 18; z <= 48; z += 6) {
            c.set(BOOKS, 11, z, LAMP);
            c.set(BOOKS, 10, z, CHAIN);
            c.set(BOOKS, 9, z, LANTERN);
        }
        for (int z = 16; z <= 49; z++) for (int x = -2; x <= 2; x++) c.set(BOOKS + x, -1, z, Math.abs(x) == 2 ? GLOWZ : DARK);
        for (int i = 0; i < 7; i++) {
            int z = 20 + 4 * i, x = BOOKS - 8;
            c.box(x - 1, 0, z - 1, x + 1, 0, z + 1, GREEN);
            c.box(x - 1, 1, z - 1, x + 1, 4, z + 1, GLASS);
            c.box(x, 1, z, x, 1 + (i * 5 + 2) % 3, z, MC + SPICE[i] + "_concrete_powder");
            c.box(x - 1, 5, z - 1, x + 1, 5, z + 1, GREEN);
            c.set(x, 4, z, LAMP);
        }
        for (int z = 24; z <= 40; z++) c.set(BOOKS + 5, 0, z, z % 8 == 0 ? GREEN : SKIRT);
        for (int z = 26; z <= 40; z += 6) put(BOOKS + 5, 1, z, z == 32 ? "gold_block" : "candle[candles=3,lit=true]");
        spot("keeper/exchange", BOOKS + 7, 0, 32, 90);
        for (int z : new int[]{20, 43}) bench(BOOKS + 9, 0, z, 0, 1, 3, "east");
        person(BOOKS + 2, 0, 31, 270);
        person(BOOKS - 4, 0, 40, 90);
    }

    private void seat() {
        // Down the way: what they are proudest of, under glass, and lamps on slim stems.
        for (int x = 5; x <= 29; x += 6) for (int s = -1; s <= 1; s += 2) {
            if (x > 12 && x < 24) continue;
            put(x, 0, 6 * s, "polished_deepslate");
            put(x, 1, 6 * s, x % 4 == 1 ? "amethyst_cluster[facing=up]" : "decorated_pot");
            post(x + 3, 0, 6 * s, 3);
        }
        for (int x = -18; x <= 1; x++) for (int z = -2; z <= 2; z++) put(x, 0, z, Math.abs(z) == 2 ? "white_carpet" : dye + "_carpet");
        // The dais, round like all the rest, with the lens behind it.
        for (int i = 0; i < 2; i++) for (int x = -27; x <= -18; x++) for (int z = -10; z <= 10; z++) if (Math.hypot(x + 27, z) <= 9.4 - i) c.set(x, i, z, Math.hypot(x + 27, z) > 8.4 - i ? GREEN : DECK);
        c.box(-20, 0, -2, -19, 0, 2, DECK);
        for (int z = -2; z <= 2; z++) {
            c.set(-18, 0, z, MC + "quartz_stairs[facing=west,half=bottom,shape=straight]");
            c.set(-19, 1, z, MC + "quartz_stairs[facing=west,half=bottom,shape=straight]");
        }
        put(-26, 2, 0, "quartz_stairs[facing=west,half=bottom,shape=straight]");
        for (int s = -1; s <= 1; s += 2) {
            c.set(-22, 2, 3 * s, GREEN);
            put(-22, 3, 3 * s, s > 0 ? "lectern[facing=east]" : "amethyst_cluster[facing=up]");
            c.set(-25, 2, 4 * s, GREEN);
            c.set(-25, 3, 4 * s, LAMP);
            // Rows of seats that look up at the lens, and the cloth.
            for (int row = 0; row < 3; row++) bench(-13 + 5 * row, 0, s > 0 ? 6 : -13 + row, 0, 1, 8 - row, "east");
            for (int x : new int[]{-20, -10}) {
                int top = EYE + (int) Math.sqrt(Math.pow(tube(x), 2) - 225) - 1;
                flag(x, Math.min(top, 24), 15 * s, 11, true);
            }
            spot("banner/seat" + (s < 0 ? 1 : 2), -20, 14, 14 * s, 270);
            spot("guard/seat" + (s < 0 ? 1 : 2), -16, 0, 4 * s, 270);
            spot("courtier/" + (s < 0 ? 1 : 2), -11, 0, 4 * s, 270);
        }
        spot("leader", -24, 2, 0, 270);
        // The board, north, and their longest shelf, south.
        for (int x = -8; x <= -1; x++) for (int y = 0; y <= 5; y++) {
            boolean edge = x == -8 || x == -1 || y == 0 || y == 5;
            c.set(x, y, -15, edge ? GREEN : PRICES);
            put(x, y, 15, edge ? "stripped_birch_log[axis=y]" : "bookshelf");
        }
        spot("board", -4, 0, -13.5, 180);
        // Lamps round the hall, in a ring that echoes the eye.
        for (int i = 0; i < 24; i++) {
            double a = Math.toRadians(i * 15), r = tube(-14) - 0.2;
            int y = EYE + (int) Math.round(Math.sin(a) * r);
            if (y > 3) c.set(-14, y, (int) Math.round(Math.cos(a) * r), LAMP);
        }
    }

    private void guns() {
        gun("gun/1", BOOKS, 59, 0);
        gun("gun/2", 6, 25, 0);
        gun("gun/3", BOOKS, 15, -34);
        gun("gun/4", BOOKS, 15, 34);
    }
}
