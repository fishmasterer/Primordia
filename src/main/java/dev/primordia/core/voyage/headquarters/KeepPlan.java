package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.voyage.headquarters.HqPlan.Box;
import dev.primordia.core.voyage.headquarters.HqPlan.Room;
import dev.primordia.core.voyage.headquarters.HqPlan.Spot;
import dev.primordia.core.voyage.headquarters.HqPlan.Use;
import dev.primordia.core.voyage.headquarters.Mason.Lean;
import dev.primordia.core.voyage.headquarters.Mason.Mix;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The capital of a warlike empire (docs/headquarters.md, "The Keep"). One straight way runs north from the landing field,
 * through a cleft in the great wall, over the parade ground and up the stair to the Seat, between two horns. What gives the
 * place its outline is the blade: its people fight with scythes for arms, and everything they are proud of is one.
 *
 * <p>It is made of deepslate, of blackstone for whatever bears weight and of copper for roofs and engines. Honed steel is its
 * trim, its light is a forge's, and the empire's own colour is on cloth alone.
 */
public final class KeepPlan {
    /** How it stands with the empire that lives there: a look of the same place, whose spots and walls are the same in all of them. */
    public enum State { BUSY, ATTACKED, CONQUERED, PARTNERED }

    /** Half the city's width and depth, and where the landing field before it ends. */
    public static final int HALF = 80, FIELD = 146;
    /** The top of the great wall, of the Seat's rock and of the wall round the rest. */
    static final int DECK = 18, ROCK = 14, WALL = 13;
    private static final int WAY = 5, FRONT = 80, BACK = 46;

    private static final String STEEL = "iron_block", SLIT = "shroomlight", BULB = "waxed_copper_bulb[lit=true]", DARK = "waxed_copper_bulb[lit=false]", ALARM = "primordia:carnelite_lamp";
    private static final Mix BODY = (x, y, z) -> {
        if (Math.floorMod(y, 6) == 5) return "polished_deepslate";
        double r = Mason.chance(x, y, z, 3);
        return y <= 3 ? r < .8 ? "deepslate_tiles" : "cracked_deepslate_tiles" : r < .84 ? "deepslate_bricks" : r < .93 ? "cobbled_deepslate" : "cracked_deepslate_bricks";
    };
    private static final Mix RIB = (x, y, z) -> Math.floorMod(y, 6) == 5 ? "chiseled_polished_blackstone" : "polished_blackstone";
    private static final Mix BLADE = (x, y, z) -> Mason.chance(x, y, z, 7) < .85 ? "polished_blackstone" : "blackstone";
    private static final Mix ROOF = (x, y, z) -> Mason.chance(x / 2, y, z / 2, 9) < .7 ? "waxed_exposed_cut_copper" : "waxed_cut_copper";
    private static final Mix CORE = (x, y, z) -> "deepslate";
    private static final Mix ROAD = (x, y, z) -> {
        double r = Mason.chance(x, 0, z, 4);
        return r < .5 ? "tuff_bricks" : r < .8 ? "polished_tuff" : "tuff";
    };
    private static final Lean LEAN = new Lean(5, 7, BODY, RIB), STEEP = new Lean(7, 6, BODY, RIB), PLAIN = new Lean(99, 0, BODY, RIB);

    /** The mark on their cloth, from where to where in each row out from its middle: a pair of horns on one stem. */
    private static final int[][] MARK = {{2, 2}, {2, 2}, {1, 2}, {0, 1}, {0, 0}, {0, 0}};

    private final Mason m = new Mason(new CityBuilder.Plan(FIELD));
    private final List<Spot> spots = new ArrayList<>();
    private final String own, other;
    private final State state;
    private final Set<Integer> guns;
    private final int seed;

    private KeepPlan(String own, String other, State state, Set<Integer> gunsOut, int seed) {
        this.own = own;
        this.other = other;
        this.state = state;
        this.guns = gunsOut;
        this.seed = seed;
    }

    /** The city as it is with nothing amiss. */
    public static HqPlan plan(HqModels.Dress dress) {
        return plan(dress, dress.colour(), State.BUSY, Set.of());
    }

    /**
     * @param other   the colour of the town it is won by or partnered with; unused while it is neither
     * @param gunsOut which of the four guns are knocked out, by their order among the spots
     */
    public static HqPlan plan(HqModels.Dress dress, String other, State state, Set<Integer> gunsOut) {
        KeepPlan k = new KeepPlan(dress.colour(), other, state, gunsOut, (int) dress.seed());
        k.ground();
        k.rock();
        k.seat();
        k.wall();
        k.homes();
        k.greatWall();
        k.gate();
        k.exchange();
        k.row();
        k.parade();
        k.warHall();
        k.pit();
        k.barracks();
        k.guns();
        k.mainWay();
        k.field();
        k.alarm();
        return new HqPlan(HqKind.Form.CITY, k.m.p, k.spots, List.of(
                new Room(HqPlace.DOCK, new Box(-HALF, 1, FRONT + 1, HALF, 40, FIELD)),
                new Room(HqPlace.SEAT, new Box(-14, ROCK + 1, -74, 14, 46, -45)),
                new Room(HqPlace.EXCHANGE, new Box(-46, 1, 13, -11, 18, 40)),
                new Room(HqPlace.YARD, new Box(19, 1, BACK + 5, 43, 12, FRONT)),
                new Room(HqPlace.ROW, new Box(10, 1, 11, 73, 12, 42)),
                new Room(HqPlace.OWN, new Box(-71, 1, -33, -17, 24, -6))), List.of());
    }

    /**
     * The Seat by itself, on its rock with the stair before it, for a world where the old city stays and the whole Keep has no room.
     * It is counted from the same middle as the city is, so its ground is {@link #SEAT_GROUND}.
     */
    public static CityBuilder.Plan seatAlone(HqModels.Dress dress, String other, State state) {
        KeepPlan k = new KeepPlan(dress.colour(), other, state, Set.of(), (int) dress.seed());
        k.rock();
        k.seat();
        return k.m.p;
    }

    /** What the Seat by itself takes up, blades and all; one walks up to it from the south. */
    public static final Box SEAT_GROUND = new Box(-50, 0, -80, 50, 100, -22);

    /** While it is attacked every light in it burns red: the light of the forges, the lamps, and whatever guns still stand. */
    private void alarm() {
        if (state != State.ATTACKED) return;
        List<int[]> lit = new ArrayList<>();
        m.p.forEach((x, y, z, b) -> {
            if (b.endsWith(SLIT) || b.endsWith(BULB)) lit.add(new int[] {x, y, z});
        });
        for (int[] at : lit) m.set(at[0], at[1], at[2], ALARM);
    }

    private void spot(Use use, double x, int y, double z, int yaw) {
        spots.add(new Spot(use, x + .5, y, z + .5, yaw));
    }

    /** The cloth of a banner: the empire's, the winner's, or each by turns where they are partners. */
    private String cloth(int i) {
        return switch (state) {
            case BUSY, ATTACKED -> own;
            case CONQUERED -> other;
            case PARTNERED -> Math.floorMod(i, 2) == 0 ? own : other;
        };
    }

    /** A long cloth down a wall: {@code dx, dz} is along it. The mark on it is a blade's. */
    private void hanging(int x, int top, int z, boolean alongX, int half, int long_, int i) {
        String c = cloth(i) + "_wool", mark = c.startsWith("black") ? "light_gray_wool" : "black_wool";
        for (int a = -half; a <= half; a++)
            for (int d = 0; d < long_; d++) {
                if (d >= long_ - 2 && Math.abs(a) < half - (long_ - 1 - d)) continue; // two tails
                boolean on = half >= 2 && d >= 3 && d <= 8 && Math.abs(a) >= MARK[d - 3][0] && Math.abs(a) <= MARK[d - 3][1];
                m.set(alongX ? x + a : x, top - d, alongX ? z : z + a, on ? mark : c);
            }
        for (int a = -half - 1; a <= half + 1; a++) m.set(alongX ? x + a : x, top + 1, alongX ? z : z + a, STEEL);
    }

    // ---- the ground and the wall round it --------------------------------------------------------------------------

    private void ground() {
        for (int x = -HALF; x <= HALF; x++)
            for (int z = -HALF; z <= FRONT; z++) {
                double r = Mason.chance(x, 0, z, 5);
                m.set(x, 0, z, r < .5 ? "tuff" : r < .85 ? "tuff_bricks" : "andesite");
            }
    }

    /** Whether a spot is in one of the city's own streets behind the great wall. */
    private void wall() {
        for (int[] s : new int[][] {{-HALF, -HALF, -HALF + 6, BACK}, {HALF - 6, -HALF, HALF, BACK}, {-HALF, -HALF, HALF, -HALF + 6}}) {
            boolean north = s[3] == -HALF + 6;
            m.mass(s[0], s[1], s[2], s[3], 1, WALL, north ? "n" : s[0] < 0 ? "w" : "e", LEAN, CORE, 0);
        }
        // The walk on it: a parapet of low fins outside, a rail inside.
        for (int i = -HALF + 3; i <= HALF - 3; i++) {
            fin(i, WALL + 1, -HALF + 2, i);
            if (Math.abs(i) < HALF - 6) m.set(i, WALL + 1, -HALF + 6, "polished_blackstone_wall");
        }
        for (int z = -HALF + 3; z <= BACK; z++)
            for (int side : new int[] {-1, 1}) {
                fin(side * (HALF - 2), WALL + 1, z, z);
                if (z > -HALF + 6) m.set(side * (HALF - 6), WALL + 1, z, "polished_blackstone_wall");
            }
        // Blades lean out of it all the way round, and it is from these one knows it for this people's.
        for (int i = -56; i <= 56; i += 16)
            m.blade(false, i, new double[] {-HALF - 1, 0}, new double[] {-HALF - 6, 8}, new double[] {-HALF - 5, 16}, new double[] {-HALF + 3, 23}, 4, 1, 3, BLADE, STEEL);
        for (int z = -52; z <= 28; z += 16)
            for (int side : new int[] {-1, 1})
                m.blade(true, z, new double[] {side * (HALF + 1), 0}, new double[] {side * (HALF + 6), 8}, new double[] {side * (HALF + 5), 16}, new double[] {side * (HALF - 3), 23}, 4, 1, 3, BLADE, STEEL);
        for (int i = -64; i <= 64; i += 16) for (int d = -1; d <= 1; d++) for (int y = 6; y <= 9; y++) {
            String b = d == 0 ? y == 9 ? "waxed_exposed_copper_grate" : SLIT : "polished_blackstone";
            m.set(i + d, y, -HALF + (y - 1) / 5, b);
            if (i > -60 && i < 44) for (int side : new int[] {-1, 1}) m.set(side * (HALF - (y - 1) / 5), y, i + d - 4, b);
        }
        // Two ways up to the walk.
        for (int side : new int[] {-1, 1}) m.steps("north", side * (HALF - 9), side * (HALF - 7), 8, 1, WALL, "deepslate_tile_stairs", BODY);
        for (int side : new int[] {-1, 1}) for (int z = -8; z <= -5; z++) for (int x = HALF - 9; x <= HALF - 6; x++) {
            m.set(side * x, WALL, z, "polished_deepslate");
            m.set(side * x, WALL + 1, z, "air");
        }
    }

    private void fin(int x, int y, int z, int i) {
        m.set(x, y, z, "polished_blackstone");
        if (Math.floorMod(i, 4) < 2) m.set(x, y + 1, z, Math.floorMod(i, 4) == 0 ? "polished_blackstone" : "polished_blackstone_slab");
    }

    // ---- the landing field -----------------------------------------------------------------------------------------

    /** Four pads for the largest ship there is, 36 by 60, two on each side of the way in. */
    private void field() {
        for (int x = -HALF; x <= HALF; x++)
            for (int z = FRONT + 1; z <= FIELD; z++) {
                boolean way = Math.abs(x) <= WAY;
                if (way) continue;
                m.set(x, 0, z, Mason.chance(x, 0, z, 6) < .8 ? "polished_deepslate" : "deepslate_tiles");
            }
        int n = 0;
        for (int cx : new int[] {-61, -24, 24, 61}) {
            int x0 = cx - 18, x1 = cx + 17, z0 = 84, z1 = 143, cz = 114;
            for (int x = x0; x <= x1; x++)
                for (int z = z0; z <= z1; z++) {
                    int d = Math.min(Math.min(x - x0, x1 - x), Math.min(z - z0, z1 - z));
                    boolean corner = Math.min(x - x0, x1 - x) < 8 && Math.min(z - z0, z1 - z) < 8;
                    String b = d == 0 && corner ? "yellow_concrete" : d == 1 ? "polished_blackstone" : null;
                    // The mark of a pad: a blade each side of the line a nose follows.
                    int ax = Math.abs(2 * x - x0 - x1) / 2, az = z - cz;
                    if (ax <= 0 && az > -24 && az < 24) b = "light_gray_concrete";
                    double r = Math.hypot(x - cx + .5, az);
                    if (r > 10.4 && r < 12.4 && Math.abs(az) > 2) b = "light_gray_concrete";
                    if (b != null) m.set(x, 0, z, b);
                }
            for (int z = z0; z <= z1; z += 59) for (int x : new int[] {x0, x1}) m.set(x, 0, z, BULB);
            for (int z = z0 + 12; z < z1; z += 12) for (int x : new int[] {x0, x1}) m.set(x, 0, z, BULB);
            spot(Use.PAD, cx, 1, cz, 180);
            // What serves a ship stands at the head of its pad: a fuel post with its hose, and crates.
            int sx = cx < 0 ? x1 - 2 : x0 + 2;
            fuel(sx, 82);
            crates(cx + (cx < 0 ? -10 : 10), 82, n);
            n++;
        }
        // Masts at the outer corners, with lamps that look down on the field.
        for (int x : new int[] {-HALF + 1, HALF - 1, -9, 9})
            for (int z : new int[] {FIELD - 1}) mast(x, z, Math.abs(x) < 20 ? 13 : 18);
        // The dock master stands where the way comes off the field.
        m.box(7, 1, 82, 9, 1, 82, "polished_blackstone");
        m.set(7, 2, 82, "waxed_exposed_cut_copper_slab");
        m.set(8, 2, 82, "lantern");
        m.set(9, 2, 82, "waxed_exposed_cut_copper_slab");
        spot(Use.KEEPER, 8, 1, 84, 0);
        spot(Use.GUARD, -7, 1, 88, 0);
        spot(Use.GUARD, 7, 1, 88, 0);
        for (int side : new int[] {-1, 1})
            for (int z = 90; z <= 138; z += 16) standard(side * 6, z, side * z);
    }

    private void fuel(int x, int z) {
        m.box(x, 1, z, x, 3, z, "waxed_exposed_copper");
        m.set(x, 4, z, "waxed_copper_bulb[lit=true]");
        m.set(x + 1, 1, z, "waxed_exposed_copper_grate");
        m.set(x + 1, 2, z, "chain");
        m.set(x - 1, 1, z, "waxed_exposed_copper_grate");
    }

    private void crates(int x, int z, int s) {
        m.set(x, 1, z, "barrel[facing=up]");
        m.set(x + 1, 1, z, "barrel[facing=south]");
        m.set(x + 1, 2, z, "barrel[facing=up]");
        m.set(x + 2, 1, z, s % 2 == 0 ? "smithing_table" : "blast_furnace[facing=south]");
        m.set(x - 1, 1, z, "polished_blackstone_slab");
    }

    private void mast(int x, int z, int high) {
        int foot = high > 20 ? DECK + 1 : 1;
        m.box(x, foot, z, x, foot + 1, z, "chiseled_polished_blackstone");
        for (int y = foot + 2; y < high; y++) m.set(x, y, z, "polished_blackstone_wall");
        m.set(x, high, z, "polished_blackstone");
        for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) m.set(x + d[0], high, z + d[1], BULB);
        m.set(x, high + 1, z, "lightning_rod");
    }

    /** A standard on its own post: cloth as tall as a man between two bars of steel. */
    private void standard(int x, int z, int i) {
        m.set(x, 1, z, "chiseled_polished_blackstone");
        for (int y = 2; y <= 8; y++) m.set(x, y, z, "polished_blackstone_wall");
        int out = x < 0 ? -1 : 1;
        m.set(x, 9, z, "polished_blackstone");
        for (int a = 1; a <= 2; a++) {
            m.set(x + out * a, 9, z, "iron_bars");
            for (int y = 4 + a % 2; y <= 8; y++) m.set(x + out * a, y, z, cloth(i / 16) + "_wool");
        }
        if (z == 90) spot(Use.BANNER, x, 8, z, 0);
    }

    // ---- the great wall: hangars, the Yard and the way through --------------------------------------------------------

    private void greatWall() {
        for (int side : new int[] {-1, 1}) {
            int x0 = side < 0 ? -HALF : 11, x1 = side < 0 ? -11 : HALF;
            m.mass(x0, BACK, x1, FRONT, 1, DECK, "s" + (side < 0 ? "w" : "e"), new Lean(6, 0, BODY, RIB), CORE, 0);
            for (int x = x0 + 3; x <= x1 - 3; x++) for (int z = BACK + 1; z <= FRONT - 4; z++) m.set(x, DECK, z, Math.floorMod(x, 8) == 0 || Math.floorMod(z, 8) == 0 ? "polished_deepslate" : "deepslate_tiles");
            bay(side * 31, side < 0 ? 0 : -1);
            bay(side * 61, side < 0 ? 1 : 2);
            // Buttress blades on the piers, from the ground to well over the deck.
            for (int px : new int[] {45, 46, 76, 77}) {
                int px1 = side * px;
                if (px % 2 == 0) m.blade(false, px1, new double[] {FRONT + 6, 0}, new double[] {FRONT + 7, 10}, new double[] {FRONT + 2, 18}, new double[] {FRONT - 6, 25}, 7, 1, 4, BLADE, null);
            }
            // The parapet.
            for (int x = x0; x <= x1; x++) if (Math.abs(x) > 17) fin(x, DECK + 1, FRONT - 3, x);
            for (int z = BACK; z <= FRONT - 3; z++) fin(side * (HALF - 3), DECK + 1, z, z);
            for (int x = x0; x <= x1; x++) if (Math.abs(x) < 30 || Math.abs(x) > 34) m.set(x, DECK + 1, BACK, "polished_blackstone_wall");
            // A stair to the deck along its back, in the city.
            m.steps(side < 0 ? "east" : "west", BACK - 3, BACK - 1, side * (33 + DECK - 1), 1, DECK, "deepslate_tile_stairs", BODY);
            for (int x = 30; x <= 33; x++) for (int z = BACK - 3; z <= BACK - 1; z++) {
                m.set(side * x, DECK, z, "polished_deepslate");
                for (int y = DECK + 1; y < DECK + 5; y++) m.set(side * x, y, z, "air");
                for (int y = 1; y < DECK; y++) if (z == BACK - 1 || x == 30 && z == BACK - 3 || x == 33 && z == BACK - 3) m.set(side * x, y, z, RIB);
            }
            for (int z = BACK + 3; z < FRONT - 4; z += 7) for (int y = 1; y <= DECK; y++) {
                int in = (y - 1) / 6;
                m.set(side * (HALF + 1 - in), y, z, RIB);
                if (y >= 7 && y <= 11 && z < FRONT - 8) m.set(side * (HALF - in), y, z + 3, SLIT);
            }
            // Slits of light in the piers and over the bays.
            for (int x : new int[] {46, 77}) for (int y = 6; y <= 12; y++) m.set(side * (x - 3), y, FRONT - (y - 1) / 6, y % 3 == 0 ? RIB.at(x, y, 0) : SLIT);
        }
        deck();
        deckStores();
    }

    /** One hangar in the wall, 24 wide, 13 high and 30 deep; {@code n} is which waiting berth it is, and the one below 0 is the Yard. */
    private void bay(int cx, int n) {
        int high = 13;
        for (int x = cx - 12; x <= cx + 12; x++)
            for (int z = BACK + 4; z <= FRONT + 1; z++) {
                int dx = Math.abs(x - cx);
                boolean jamb = dx == 12;
                for (int y = 1; y <= high; y++) {
                    int cut = Math.max(0, y - (high - 4)); // its upper corners are cut off
                    if (dx + cut > 12) continue;
                    boolean frame = dx + cut == 12 || y == high;
                    boolean rib = Math.floorMod(z - BACK, 6) == 4;
                    if (frame && z == FRONT - 1 && dx + cut == 12) m.set(x, y, z, STEEL);
                    else if (frame) m.set(x, y, z, rib ? "polished_blackstone" : y == high && dx == 5 ? BULB : BODY.at(x, y, z));
                    else m.set(x, y, z, "air");
                }
                m.set(x, 0, z, jamb ? "polished_blackstone" : dx == 9 ? Math.floorMod(z, 4) < 2 ? "yellow_concrete" : "black_concrete" : Math.floorMod(z, 8) == 0 ? "polished_andesite" : "polished_deepslate");
            }
        int back = BACK + 4;
        for (int x = cx - 11; x <= cx + 11; x++) for (int y = 1; y < high; y++) if (Math.abs(x - cx) + Math.max(0, y - 9) < 12) m.set(x, y, back, Math.floorMod(x - cx, 6) == 0 ? RIB.at(x, y, back) : y == 7 ? SLIT : BODY.at(x, y, back));
        // Its door comes down when the city is attacked.
        if (state == State.ATTACKED) for (int x = cx - 11; x <= cx + 11; x++) for (int y = 1; y < high; y++) {
            int dx = Math.abs(x - cx);
            if (dx + Math.max(0, y - (high - 4)) >= 12) continue;
            m.set(x, y, FRONT - 2, y == 1 ? Math.floorMod(x, 4) < 2 ? "yellow_concrete" : "black_concrete" : y % 4 == 0 || dx % 6 == 5 ? "polished_blackstone" : y % 4 == 2 ? "waxed_exposed_copper" : "waxed_exposed_cut_copper");
        }
        if (n >= 0) {
            spot(Use.WAITING, cx, 1, 65, 0);
            // A gallery along its back wall, and what a crew leaves lying.
            for (int side : new int[] {-1, 1}) {
                crates(cx + side * 8, back + 2, n + side);
                m.set(cx + side * 10, 1, back + 5, "anvil[facing=north]");
                m.box(cx + side * 10, 1, back + 9, cx + side * 11, 2, back + 10, "waxed_exposed_copper");
                m.set(cx + side * 10, 3, back + 9, "waxed_exposed_copper_grate");
            }
            // Light low on both walls, so that a ship stands out against it.
            for (int z = back + 3; z < FRONT - 2; z += 6) for (int side : new int[] {-1, 1}) for (int d = 0; d < 3; d++) m.set(cx + side * 12, 3, z + d, SLIT);
            for (int z = back + 5; z < FRONT - 4; z += 8) for (int side : new int[] {-1, 1}) m.set(cx + side * 9, 0, z, BULB);
            // A crane on rails under the roof.
            for (int z = back + 2; z < FRONT - 4; z++) for (int side : new int[] {-1, 1}) m.set(cx + side * 6, 12, z, "polished_blackstone_slab[type=top]");
            for (int x = cx - 6; x <= cx + 6; x++) m.set(x, 11, back + 8, "waxed_exposed_cut_copper");
            for (int y = 8; y <= 10; y++) m.set(cx + 2, y, back + 8, "chain");
            m.set(cx + 2, 7, back + 8, "waxed_exposed_copper");
        } else yard(cx, back);
    }

    /** The Yard: one bay of the wall, open to the field on one side and to the main way on the other. */
    private void yard(int cx, int back) {
        // The door to the main way, in the cleft.
        for (int x = 10; x <= cx - 12; x++) for (int z = 60; z <= 66; z++) {
            for (int y = 1; y <= 6; y++) m.set(x, y, z, z == 60 || z == 66 || y == 6 ? RIB.at(x, y, z) : "air");
            m.set(x, 0, z, ROAD);
        }
        // Forges down the far side, each under its own hood, with a flue.
        for (int i = 0; i < 3; i++) {
            int z = back + 5 + i * 7, x = cx + 10;
            m.box(x - 1, 1, z - 1, x + 1, 1, z + 1, "polished_blackstone");
            m.set(x, 1, z, "magma_block");
            m.set(x - 1, 1, z, "waxed_copper_grate");
            m.set(x, 2, z, "campfire[lit=true]");
            m.box(x, 5, z - 1, x + 1, 5, z + 1, ROOF);
            m.box(x + 1, 6, z, x + 1, 11, z, "waxed_exposed_copper");
            m.set(x - 3, 1, z, "anvil[facing=north]");
            m.set(x - 3, 1, z + 2, "water_cauldron[level=3]");
            m.set(x - 3, 1, z - 2, "grindstone[face=floor,facing=north]");
        }
        // A ship's engine on its cradle, half taken apart, under the crane.
        int ex = cx - 2, ez = back + 12;
        for (int z = ez - 6; z <= ez + 6; z++) {
            double r = z < ez - 3 ? 2.3 : z > ez + 3 ? 3.3 : 2.8;
            for (int dx = -3; dx <= 3; dx++) for (int dy = -3; dy <= 3; dy++) {
                double d = Math.hypot(dx, dy);
                if (d > r || d < r - 1.1 && z > ez + 2) continue;
                boolean open = z >= ez - 1 && z <= ez + 1 && dy > 0;
                m.set(ex + dx, 5 + dy, z, open ? d < 1.5 ? SLIT : "air" : z == ez + 6 ? STEEL : z % 3 == 0 ? "waxed_exposed_copper" : "waxed_copper_block");
            }
        }
        for (int z : new int[] {ez - 4, ez + 4}) for (int dx : new int[] {-3, 3}) m.box(ex + dx, 1, z, ex + dx, 3, z, "polished_blackstone");
        for (int x = cx - 8; x <= cx + 6; x++) m.set(x, 11, ez, "waxed_exposed_cut_copper");
        for (int y = 9; y <= 10; y++) for (int z : new int[] {ez}) m.set(ex, y, z, "chain");
        // Racks of parts at the back, and the yard master's counter by the door.
        for (int x = cx - 10; x <= cx + 6; x++)
            for (int y : new int[] {1, 3}) {
                m.set(x, y, back + 1, Math.floorMod(x * 7 + y, 5) < 2 ? "barrel[facing=south]" : Math.floorMod(x + y, 3) == 0 ? "waxed_copper_block" : "blast_furnace[facing=south]");
                m.set(x, y + 1, back + 1, "polished_blackstone_slab[type=top]");
            }
        for (int z = 68; z <= 73; z++) m.set(cx - 9, 1, z, z == 68 || z == 73 ? "polished_blackstone" : "waxed_exposed_cut_copper");
        m.set(cx - 9, 2, 69, "lantern");
        m.set(cx - 9, 2, 72, "flower_pot");
        spot(Use.KEEPER, cx - 11, 1, 71, 270);
        spot(Use.PERSON, cx + 5, 1, back + 12, 270);
        spot(Use.PERSON, cx + 3, 1, back + 18, 90);
    }

    /** On top of the great wall: low quarters for its watch. */
    private void deck() {
        for (int side : new int[] {-1, 1}) {
            int x0 = side < 0 ? -52 : 30, z0 = 54, y = DECK;
            for (int i = 0; i < 2; i++) {
                int a = x0 + i * 12;
                m.mass(a, z0, a + 9, z0 + 11, y + 1, y + 6, "nsew", new Lean(6, 3, BODY, RIB), null, 1);
                m.box(a - 1, y + 7, z0 - 1, a + 10, y + 7, z0 + 12, ROOF);
                m.box(a + 1, y + 8, z0 + 1, a + 8, y + 8, z0 + 10, ROOF);
                m.air(a + 4, y + 1, z0 - 1, a + 5, y + 3, z0);
                bunks(a + 1, y, z0 + 2, a + 8, z0 + 10);
                m.set(a + 4, y + 6, z0 + 5, BULB);
            }
            spot(Use.GUARD, side * 26, DECK + 1, 74, 0);
        }
    }

    /** What stands about on the deck: masts, stores for the guns, and vents of the works below. */
    private void deckStores() {
        for (int side : new int[] {-1, 1}) {
            for (int x : new int[] {24, 58}) for (int z = 51; z <= 57; z += 3) {
                m.box(side * x, DECK + 1, z, side * (x + 1), DECK + 1, z + 1, "waxed_exposed_copper");
                m.box(side * x, DECK + 2, z, side * (x + 1), DECK + 2, z + 1, "waxed_exposed_copper_grate");
            }
            for (int z = 60; z <= 74; z += 7) for (int x : new int[] {21, 54}) {
                m.box(side * x, DECK + 1, z, side * (x + 1), DECK + 2, z + 2, "waxed_exposed_cut_copper");
                m.set(side * x, DECK + 3, z + 1, "polished_blackstone_slab");
            }
            for (int z = 50; z <= 76; z += 13) for (int x : new int[] {21, 72}) {
                m.set(side * x, DECK, z, BULB);
            }
        }
        mast(74, 52, 34);
        mast(-74, 52, 40);
    }

    private void bunks(int x0, int y, int z0, int x1, int z1) {
        for (int z = z0 + 1; z < z1; z += 2)
            for (int side : new int[] {0, 1}) {
                int x = side == 0 ? x0 : x1;
                String f = side == 0 ? "west" : "east";
                int in = side == 0 ? 1 : -1;
                m.set(x, y + 1, z, own + "_bed[part=head,facing=" + f + "]");
                m.set(x + in, y + 1, z, own + "_bed[part=foot,facing=" + f + "]");
            }
    }

    /** The cleft in the great wall, twice as wide as the way, so that the Seat stands in it whole; a tower each side. */
    private void gate() {
        int high = 27;
        for (int side : new int[] {-1, 1}) {
            int x0 = side < 0 ? -18 : 10, x1 = side < 0 ? -10 : 18;
            m.mass(x0, 68, x1, FRONT + 4, 1, high, "ns" + (side < 0 ? "w" : "e"), new Lean(8, 0, BODY, RIB), CORE, 0);
            // Ribs up its front, with light between them.
            for (int y = 1; y <= high; y++) {
                int z = FRONT + 4 - (y - 1) / 8;
                for (int x : new int[] {10, 14, 18}) if (x < 18 || y < 9) m.set(side * x, y, z + 1, RIB);
                if (y > 14 && y < 25) for (int x : new int[] {12, 16}) if (x < 16 || y < 17) m.set(side * x, y, z, y % 5 == 0 ? RIB.at(x, y, z) : SLIT);
            }
            hanging(side * 14, 12, FRONT + 6, true, 2, 10, side);
            m.box(Math.min(side * 10, side * 15), high + 1, 71, Math.max(side * 10, side * 15), high + 1, FRONT, "polished_blackstone");
            for (int x = 10; x <= 15; x++) for (int z : new int[] {71, FRONT}) fin(side * x, high + 2, z, x);
            // A short thick blade on each looks outward: the ones that meet are the Seat's alone.
            m.blade(true, 76, new double[] {side * 19, 0}, new double[] {side * 22, 14}, new double[] {side * 21, 28}, new double[] {side * 13, 39}, 7, 1, 6, BLADE, STEEL);
            // The walls of the cleft: ribs, a line of light between them, and a ledge to sit on.
            for (int z = BACK; z <= FRONT + 3; z++) {
                if (z >= 60 && z <= 66) continue;
                boolean rib = Math.floorMod(z, 7) == 0;
                for (int y = 1; y <= DECK; y++) {
                    if (rib) m.set(side * 10, y, z, RIB);
                    else if ((y == 7 || y == 8) && Math.floorMod(z, 7) != 1 && Math.floorMod(z, 7) != 6) m.set(side * (z < 68 ? 11 : 10), y, z, SLIT);
                }
                if (!rib && z < 68) m.set(side * 10, 1, z, "polished_blackstone_stairs[facing=" + (side < 0 ? "west" : "east") + "]");
            }
            hanging(side * 10, 16, 53, false, 1, 7, side);
            // Those who held it before, in steel and stone, on both sides of the way in.
            for (int z : new int[] {50, 57, 74}) champion(side * 8, z, side, z);
        }
        // A guardroom opposite the Yard.
        m.air(-20, 1, 58, -12, 4, 64);
        m.air(-11, 1, 60, -10, 4, 62);
        for (int x = -20; x <= -11; x++) for (int z = 58; z <= 64; z++) m.set(x, 0, z, "polished_deepslate");
        m.set(-16, 5, 61, BULB);
        for (int z = 59; z <= 63; z += 2) m.set(-20, 1, z, "barrel[facing=east]");
        m.set(-16, 1, 61, "polished_blackstone_slab[type=top]");
        m.set(-15, 1, 61, "polished_blackstone_slab[type=top]");
        for (int x = -19; x <= -13; x += 2) m.set(x, 1, 58, "polished_blackstone_stairs[facing=north]");
        spot(Use.GUARD, -8, 1, FRONT + 5, 0);
        spot(Use.GUARD, 9, 1, FRONT + 5, 0);
        // It shuts when the city is attacked: two leaves of copper and steel.
        if (state == State.ATTACKED) for (int x = -9; x <= 9; x++) for (int y = 1; y <= 15; y++) m.set(x, y, 72, x == 0 ? STEEL : y % 5 == 0 ? "polished_blackstone" : Math.abs(x) % 3 == 0 ? "waxed_exposed_copper" : "waxed_exposed_cut_copper");
    }

    // ---- the main way ------------------------------------------------------------------------------------------------

    private void mainWay() {
        for (int z = -23; z <= FIELD; z++)
            for (int x = -WAY; x <= WAY; x++) {
                int a = Math.abs(x);
                m.set(x, 0, z, a == WAY ? Math.floorMod(z, 6) == 0 ? BULB : "polished_blackstone" : a == 4 ? "polished_deepslate" : a <= 1 ? "polished_andesite" : ROAD.at(x, 0, z));
            }
    }

    // ---- the Exchange ------------------------------------------------------------------------------------------------

    /** An open hall west of the way: spoils and spice under one long copper roof on blades. */
    private void exchange() {
        int x0 = -46, x1 = -12, z0 = 13, z1 = 39;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) m.set(x, 0, z, Math.floorMod(x, 6) == 0 || Math.floorMod(z, 6) == 0 ? "polished_deepslate" : "polished_tuff");
        for (int x = x0; x <= x1; x++) for (int z : new int[] {z0, z1}) if (z == z0 || x < -42) for (int y = 1; y <= 9; y++) m.set(x, y, z, y >= 6 && y <= 7 && Math.floorMod(x, 6) != 0 ? "orange_stained_glass" : BODY.at(x, y, z));
        for (int z = z0; z <= z1; z++) for (int y = 1; y <= 9; y++) m.set(x0, y, z, BODY);
        // Each pair of blades holds up a stretch of the roof, which is open along the ridge.
        for (int x = x0; x <= x1; x += 6)
            for (int side : new int[] {-1, 1}) {
                double cz = 26;
                m.blade(false, x, new double[] {cz + side * 14, 0}, new double[] {cz + side * 17, 10}, new double[] {cz + side * 11, 15}, new double[] {cz + side * 1.5, 20}, 3, 1.4, 2, BLADE, x == x1 ? STEEL : null);
            }
        for (int x = x0 - 1; x <= x1 + 2; x++)
            for (int side : new int[] {-1, 1})
                for (int d = 3; d <= 16; d++) {
                    int y = 17 - (int) Math.round(d * d / 32.0), z = 26 + side * d;
                    if (Math.floorMod(x - x0, 6) != 0 || y > 14) m.set(x, y, z, d == 3 || d == 16 ? "polished_blackstone" : ROOF.at(x, y, z));
                }
        // Rows of stalls, each its own trade, and the keeper's counter at the far end under the board of prices.
        String[] goods = {"red_sand", "blue_ice", "raw_gold_block", "amethyst_block", "raw_copper_block", "honeycomb_block"};
        for (int i = 0; i < 6; i++) {
            int x = -19 - (i % 3) * 8, z = i < 3 ? 18 : 32;
            for (int dx = -2; dx <= 2; dx++) {
                m.set(x + dx, 1, z, Math.abs(dx) == 2 ? "polished_blackstone" : "waxed_exposed_cut_copper_slab[type=top]");
                m.set(x + dx, 1, z + (i < 3 ? -2 : 2), dx % 2 == 0 ? "barrel[facing=up]" : goods[i]);
                m.set(x + dx, 5, z, cloth(i) + "_wool");
                m.set(x + dx, 5, z + (i < 3 ? -1 : 1), cloth(i) + "_wool");
                m.set(x + dx, 4, z + (i < 3 ? 1 : -1), cloth(i) + "_wool");
            }
            for (int dx : new int[] {-2, 2}) for (int y = 2; y <= 4; y++) m.set(x + dx, y, z, "polished_blackstone_wall");
            m.set(x - 1, 2, z, i % 2 == 0 ? "lantern" : "flower_pot");
            m.set(x + 1, 2, z, i % 2 == 0 ? "waxed_chiseled_copper" : "lantern");
        }
        for (int z = 21; z <= 31; z++) m.set(-41, 1, z, z % 5 == 1 ? "polished_blackstone" : "waxed_exposed_cut_copper");
        m.set(-41, 2, 23, "lantern");
        m.set(-41, 2, 29, "lantern");
        m.set(-41, 2, 26, "waxed_chiseled_copper");
        for (int z = 20; z <= 32; z++) for (int y = 3; y <= 8; y++) {
            m.set(-45, y, z, z == 20 || z == 32 || y == 3 || y == 8 ? STEEL : "black_concrete");
            if (z > 20 && z < 32 && y > 3 && y < 8 && Mason.chance(z, y, 0, 21) < .4) m.set(-44, y, z, "end_rod[facing=east]");
        }
        for (int x = -40; x <= -16; x += 12) for (int y = 13; y <= 16; y++) m.set(x, y, 26, y == 13 ? BULB : "chain");
        spot(Use.KEEPER, -43, 1, 26, 270);
        spot(Use.PERSON, -27, 1, 17, 0);
        spot(Use.PERSON, -19, 1, 33, 180);
        hanging(x1 + 2, 9, 14, false, 1, 7, 1);
        hanging(x1 + 2, 9, 38, false, 1, 7, 2);
    }

    // ---- Envoys' Row ---------------------------------------------------------------------------------------------------

    private static final String[] GUESTS = {"yellow", "light_blue", "purple", "lime", "orange", "white", "cyan", "pink"};

    /** A side street with eight doors, four a side, and at its end a plot where an Embassy may be set down. */
    private void row() {
        for (int x = 6; x <= 73; x++) for (int z = 23; z <= 30; z++) m.set(x, 0, z, z == 23 || z == 30 ? "polished_blackstone" : ROAD.at(x, 0, z));
        Mix pale = (x, y, z) -> y == 1 ? "polished_deepslate" : y % 5 == 0 ? "chiseled_tuff_bricks" : Mason.chance(x, y, z, 15) < .8 ? "tuff_bricks" : "polished_tuff";
        for (int i = 0; i < 8; i++) {
            boolean north = i < 4;
            int x0 = 11 + (i % 4) * 11, x1 = x0 + 9, z0 = north ? 11 : 32, z1 = z0 + 10, front = north ? z1 : z0, out = north ? 1 : -1;
            int high = 7 + (i * 5 % 3);
            m.mass(x0, z0, x1, z1, 1, high, "ew", new Lean(99, 0, i % 2 == 0 ? pale : BODY, RIB), null, 1);
            m.box(x0, 0, z0, x1, 0, z1, "polished_tuff");
            m.box(x0, high + 1, z0, x1, high + 1, z1, ROOF);
            for (int x : new int[] {x0, x1}) {
                for (int y = 1; y <= high + 3; y++) m.set(x, y, front + out, RIB);
                m.set(x, high + 2, front, RIB);
            }
            for (int x = x0; x <= x1; x++) for (int z : new int[] {z0, z1}) m.set(x, high + 2, z, x % 2 == 0 ? "polished_blackstone" : "polished_blackstone_slab");
            m.box(x0 + 3, high + 2, z0 + 2, x0 + 6, high + 2, z1 - 2, (x, y, z) -> x == x0 + 3 || x == x0 + 6 ? Math.floorMod(z, 3) == 0 ? "polished_blackstone" : SLIT : "polished_blackstone");
            m.box(x0 + 2, high + 3, z0 + 1, x0 + 7, high + 3, z1 - 1, ROOF);
            // Its door, with its people's own colour over it: these are the only cloths in the city that aren't the empire's.
            m.air(x0 + 4, 1, front, x0 + 5, 3, front);
            for (int x = x0 + 3; x <= x0 + 6; x++) {
                m.set(x, 4, front + out, GUESTS[i] + "_wool");
                for (int y = 5; y <= high - 1; y++) if (x == x0 + 4 || x == x0 + 5) m.set(x, y, front + out, GUESTS[i] + "_wool");
            }
            for (int x : new int[] {x0 + 2, x0 + 7}) {
                for (int y = 2; y <= 4; y++) m.set(x, y, front, "orange_stained_glass");
                m.set(x, 5, front, "polished_blackstone");
                m.set(x, 1, front + out, "polished_blackstone_stairs[facing=" + (north ? "north" : "south") + "]");
                m.set(x, 6, front, BULB);
            }
            // A room to be received in: a desk, two seats, a carpet and a lamp, and its people's chest of gifts.
            for (int x = x0 + 3; x <= x0 + 6; x++) {
                m.set(x, 1, z0 + (north ? 3 : 7), "polished_blackstone_slab[type=top]");
                for (int z = z0 + 2; z <= z0 + 8; z++) if (m.empty(x, 1, z)) m.set(x, 1, z, GUESTS[i] + "_carpet");
            }
            m.set(x0 + 3, 2, z0 + (north ? 3 : 7), "lantern");
            for (int x : new int[] {x0 + 2, x0 + 7}) {
                m.set(x, 1, z0 + 5, "polished_blackstone_stairs[facing=" + (x < x0 + 5 ? "west" : "east") + "]");
                m.set(x, 1, north ? z0 + 1 : z1 - 1, x < x0 + 5 ? "barrel[facing=up]" : "bookshelf");
                m.set(x, 2, north ? z0 + 1 : z1 - 1, x < x0 + 5 ? "flower_pot" : "bookshelf");
            }
            m.set(x0 + 4, high, z0 + 5, BULB);
            spot(Use.ENVOY, x0 + 4, 1, north ? z0 + 2 : z1 - 2, north ? 0 : 180);
        }
        // The plot: paved and ringed, with nothing on it.
        for (int x = 57; x <= 72; x++) for (int z = 19; z <= 34; z++) {
            boolean edge = x == 57 || x == 72 || z == 19 || z == 34;
            m.set(x, 0, z, edge ? "polished_blackstone" : "smooth_stone");
            if (edge && !(x == 57 && z >= 23 && z <= 30)) m.set(x, 1, z, (x + z) % 5 == 0 ? "polished_blackstone" : "polished_blackstone_wall");
        }
        for (int x : new int[] {57, 72}) for (int z : new int[] {19, 34}) {
            m.set(x, 1, z, "chiseled_polished_blackstone");
            m.set(x, 2, z, "lantern");
        }
        spot(Use.KEEPER, 10, 1, 25, 90);
        spot(Use.EMBASSY, 65, 1, 27, 90);
    }

    // ---- the parade ground, the War Hall and the pit ------------------------------------------------------------------------

    private void parade() {
        for (int x = -36; x <= 36; x++) for (int z = -22; z <= 9; z++) {
            boolean line = Math.floorMod(x, 9) == 0 || Math.floorMod(z, 9) == 0;
            m.set(x, 0, z, line ? "polished_deepslate" : ROAD.at(x, 0, z));
        }
        for (int side : new int[] {-1, 1}) for (int z = -16; z <= 8; z += 12) {
            m.blade(true, z, new double[] {side * 9, 0}, new double[] {side * 13, 6}, new double[] {side * 12, 11}, new double[] {side * 7, 15}, 3.4, 1, 3, BLADE, STEEL);
            m.box(side * 8, 1, z - 2, side * 10, 1, z + 2, "polished_blackstone");
            m.set(side * 8, 2, z - 2, BULB);
            m.set(side * 8, 2, z + 2, BULB);
        }
    }

    /**
     * The hall that gives the city its back: 60 long and 30 wide, lying west of the way with its door on the parade ground. Its ribs
     * come out through the roof and stand over it, tallest in the middle.
     */
    private void warHall() {
        int x0 = -72, x1 = -16, z0 = -34, z1 = -5, cz = (z0 + z1) / 2;
        boolean dark = state == State.CONQUERED;
        String lamp = dark ? DARK : BULB, slit = dark ? "black_concrete" : SLIT;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) m.set(x, 0, z, "polished_deepslate");
        for (int y = 1; y <= 13; y++) {
            int in = (y - 1) / 5;
            for (int x = x0; x <= x1; x++)
                for (int z = z0 + in; z <= z1 - in; z++) {
                    int deep = Math.min(z - z0 - in, z1 - in - z);
                    boolean end = x <= x0 + 1 || x >= x1 - 1;
                    m.set(x, y, z, deep <= 1 || end ? BODY.at(x, y, z) : "air");
                }
        }
        // Its roof is an upturned hull: copper, from wall to ridge in one curve.
        for (int x = x0 - 1; x <= x1 + 1; x++)
            for (int d = 0; d <= 13; d++) {
                int y = 14 + (int) Math.round(11 * Math.sqrt(1 - d * d / 182.0)) - 1;
                int below = d == 13 ? 14 : 14 + (int) Math.round(11 * Math.sqrt(Math.max(0, 1 - (d + 1) * (d + 1) / 182.0))) - 1;
                for (int side : new int[] {-1, 1}) {
                    int z = side < 0 ? cz - d : cz + 1 + d;
                    boolean end = x <= x0 + 1 || x >= x1 - 1;
                    for (int yy = 14; yy <= y; yy++) {
                        if (yy >= Math.min(y, below + 1) || yy == y) m.set(x, yy, z, d == 0 ? "polished_blackstone" : ROOF.at(x, yy, z));
                        else if (end) m.set(x, yy, z, x == x0 - 1 || x == x1 + 1 ? "air" : BODY.at(x, yy, z));
                        else m.set(x, yy, z, "air");
                    }
                }
            }
        // The ribs: up each wall, through the roof, and on into the air.
        int n = 0;
        for (int x = x0 + 4; x <= x1 - 3; x += 9, n++) {
            double mid = 1 - Math.abs(n - 2.5) / 4.2, top = 27 + 17 * mid;
            for (int side : new int[] {-1, 1}) {
                double c = cz + .5;
                m.blade(false, x, new double[] {c + side * 17, 0}, new double[] {c + side * 18.5, 16}, new double[] {c + side * 12, 25}, new double[] {c + side * 2, 26}, 4, 3, 3, BLADE, null);
            }
            m.blade(true, cz, new double[] {x + 2, 24}, new double[] {x + 3, 24 + (top - 24) * .5}, new double[] {x, 24 + (top - 24) * .8}, new double[] {x - 6, top}, 5, 1, 3, BLADE, STEEL);
            m.blade(true, cz + 1, new double[] {x + 2, 24}, new double[] {x + 3, 24 + (top - 24) * .5}, new double[] {x, 24 + (top - 24) * .8}, new double[] {x - 6, top}, 5, 1, 3, BLADE, STEEL);
            // Inside, each is a pillar against the wall with a light at its foot, and between two of them hangs a trophy.
            for (int side : new int[] {-1, 1}) {
                int z = side < 0 ? z0 + 3 : z1 - 3;
                for (int y = 1; y <= 13; y++) m.set(x, y, z, y == 4 ? lamp : RIB.at(x, y, z));
                m.set(x, 14, z, "polished_blackstone");
            }
        }
        // Slits of light between the ribs.
        for (int x = x0 + 5; x <= x1 - 4; x++) {
            int r = Math.floorMod(x - x0 - 4, 9);
            if (r >= 3 && r <= 6) for (int y = 6; y <= 9; y++) for (int z : new int[] {z0 + 1, z1 - 1}) {
                m.set(x, y, z, dark ? "black_stained_glass" : "orange_stained_glass");
                m.set(x, y, z == z0 + 1 ? z + 1 : z - 1, r == 3 || r == 6 ? RIB.at(x, y, z) : "air");
            }
        }
        // The door on the parade ground, between two blades, and the great cloth over it.
        for (int z = cz - 3; z <= cz + 4; z++) for (int y = 1; y <= 9; y++) {
            boolean frame = z == cz - 3 || z == cz + 4 || y == 9;
            for (int x = x1 - 1; x <= x1; x++) m.set(x, y, z, frame ? STEEL : "air");
        }
        for (int side : new int[] {-1, 1})
            m.blade(false, x1 + 2, new double[] {cz + .5 + side * 7, 0}, new double[] {cz + .5 + side * 12, 11}, new double[] {cz + .5 + side * 9, 20}, new double[] {cz + .5 + side * 1.5, 24}, 4, 1, 3, BLADE, STEEL);
        for (int z = cz - 1; z <= cz + 2; z++) for (int y = 11; y <= 19; y++) m.set(x1 + 1, y, z, y == 11 && (z == cz || z == cz + 1) ? "air" : cloth(0) + "_wool");
        warHallInside(x0, x1, z0, z1, cz, lamp, slit);
    }

    private void warHallInside(int x0, int x1, int z0, int z1, int cz, String lamp, String slit) {
        // Down the middle a floor of dark stone between two channels of light under gratings.
        for (int x = x0 + 3; x <= x1 - 2; x++) {
            for (int z = cz - 4; z <= cz + 5; z++) m.set(x, 0, z, "polished_blackstone_bricks");
            for (int z : new int[] {cz - 5, cz + 6}) m.set(x, 0, z, Math.floorMod(x, 3) == 0 ? slit : "waxed_exposed_copper_grate");
        }
        // The war table: a world in relief, 13 by 6, with a pin wherever a fleet is.
        int tx = -44;
        for (int x = tx - 8; x <= tx + 8; x++) for (int z = cz - 3; z <= cz + 4; z++) m.set(x, 0, z, "polished_deepslate");
        for (int x = tx - 7; x <= tx + 7; x++)
            for (int z = cz - 3; z <= cz + 4; z++) {
                boolean rim = Math.abs(x - tx) == 7 || z == cz - 3 || z == cz + 4;
                m.set(x, 1, z, rim ? "polished_blackstone" : "deepslate_tiles");
                if (rim) {
                    if ((x + z) % 4 == 0) m.set(x, 1, z, lamp);
                    continue;
                }
                double h = Math.sin(x * .7) + Math.cos(z * 1.1 + x * .3);
                m.set(x, 1, z, h > .9 ? "calcite" : h > 0 ? "packed_mud" : h > -.8 ? "moss_block" : "blue_concrete");
                if (h > .9) m.set(x, 2, z, h > 1.4 ? "calcite" : "andesite_slab");
            }
        m.set(tx - 4, 2, cz, "lightning_rod");
        m.set(tx + 3, 2, cz + 2, "lightning_rod");
        m.set(tx + 5, 2, cz - 1, "lightning_rod");
        // Over it hang the bones of a ship they broke, on chains.
        for (int x = tx - 9; x <= tx + 9; x++) {
            double w = 3.2 * Math.sqrt(1 - Math.pow((x - tx) / 10.0, 2));
            m.set(x, 16, cz, "light_gray_concrete");
            m.set(x, 16, cz + 1, "light_gray_concrete");
            if (Math.floorMod(x - tx, 3) == 0) for (int d = 1; d <= Math.round(w); d++) for (int side : new int[] {-1, 1}) {
                int z = side < 0 ? cz - d : cz + 1 + d;
                m.set(x, 16 + d / 2, z, "smooth_stone");
                if (d == Math.round(w)) m.set(x, 17 + d / 2, z, "smooth_stone");
            }
            if (Math.abs(x - tx) == 6) for (int y = 17; y <= 23; y++) m.set(x, y, cz, "chain");
        }
        for (int x = tx - 9; x <= tx - 4; x++) for (int side : new int[] {-1, 1}) m.set(x, 17, side < 0 ? cz - 2 : cz + 3, "light_gray_concrete");
        // Between the pillars, by turns: the arms of someone they beat, and a bench under a cloth.
        int n = 0;
        for (int x = x0 + 8; x <= x1 - 8; x += 9, n++)
            for (int side : new int[] {-1, 1}) {
                int z = side < 0 ? z0 + 3 : z1 - 3, in = side < 0 ? 1 : -1;
                String f = side < 0 ? "south" : "north", back = side < 0 ? "north" : "south";
                if (Math.floorMod(n + (side + 1) / 2, 2) == 0) {
                    m.box(x - 1, 1, z, x + 2, 1, z + in, "polished_blackstone");
                    m.set(x, 2, z, STEEL);
                    m.set(x, 3, z, "chiseled_polished_blackstone");
                    m.set(x, 4, z, "waxed_chiseled_copper");
                    m.set(x + 1, 2, z, GUESTS[(n + 3) % 8] + "_wool");
                    m.set(x + 1, 3, z, GUESTS[(n + 3) % 8] + "_wool");
                    m.set(x + 1, 4, z, GUESTS[(n + 3) % 8] + "_wool");
                    m.set(x - 1, 2, z + in, "lantern");
                } else for (int d = -1; d <= 2; d++) {
                    m.set(x + d, 1, z + in, "polished_blackstone_stairs[facing=" + back + "]");
                    m.set(x + d, 1, z, "polished_blackstone");
                }
            }
        // The far end: the skull of the beast their first leader killed, over a fire.
        int sx = x0 + 3;
        for (int z = cz - 6; z <= cz + 7; z++) for (int x = sx - 1; x <= sx + 4; x++) m.set(x, 1, z, x == sx + 4 ? "polished_blackstone_stairs[facing=west]" : "polished_blackstone");
        for (int y = 2; y <= 13; y++)
            for (int z = cz - 5; z <= cz + 6; z++) {
                double dz = Math.abs(z - cz - .5), w = y < 5 ? 2.6 : y < 8 ? 3.6 : 5.6 - Math.max(0, y - 11) * 1.4;
                if (dz > w) continue;
                boolean eye = y >= 8 && y <= 10 && dz > 1.6 && dz < 4.4, nose = y >= 5 && y <= 6 && dz < 1;
                boolean teeth = y <= 3;
                if (teeth && Math.floorMod(z - cz, 2) == 0) continue;
                for (int x = sx - 1; x <= sx + (teeth ? 2 : y < 8 ? 2 : 1); x++) m.set(x, y, z, eye || nose ? x == sx - 1 ? slit : "air" : "bone_block[axis=y]");
            }
        for (int side : new int[] {-1, 1})
            m.blade(false, sx, new double[] {cz + .5 + side * 5, 11}, new double[] {cz + .5 + side * 10, 11}, new double[] {cz + .5 + side * 11, 16}, new double[] {cz + .5 + side * 7, 20}, 2.4, 1, 1, (x, y, z) -> "bone_block[axis=y]", null);
        // Two lines of long lights under the ridge, and the keeper's own place by the table.
        for (int x = x0 + 9; x < x1 - 4; x += 9) for (int side : new int[] {-1, 1}) {
            int z = side < 0 ? cz - 6 : cz + 7;
            for (int y = 13; y <= 20; y++) m.set(x, y, z, y == 13 ? lamp : "chain");
        }
        spot(Use.KEEPER, tx + 9, 1, cz, 270);
        spot(Use.PERSON, tx - 2, 1, cz - 5, 0);
        spot(Use.PERSON, tx + 3, 1, cz + 6, 180);
        spot(Use.PERSON, x1 - 8, 1, cz + 3, 270);
    }

    /** Where a quarrel is settled: a ring with tiers round it, east of the way. */
    private void pit() {
        int cx = 38, cz = -9;
        for (int x = cx - 17; x <= cx + 17; x++)
            for (int z = cz - 17; z <= cz + 17; z++) {
                double r = Math.hypot(x - cx, z - cz);
                if (r > 17.3) continue;
                boolean gap = z >= cz - 1 && z <= cz + 1 || x >= cx - 1 && x <= cx + 1 && z > cz;
                if (r < 8.6) {
                    m.set(x, 0, z, Mason.chance(x, 0, z, 8) < .6 ? "packed_mud" : "red_sandstone");
                    continue;
                }
                int tier = r > 16.2 ? 8 : 1 + (int) ((r - 8.6) / 1.9);
                if (gap && r <= 17.3) {
                    m.set(x, 0, z, "polished_blackstone");
                    continue;
                }
                for (int y = 1; y <= tier; y++) m.set(x, y, z, r > 16.2 ? BODY.at(x, y, z) : y == tier ? "deepslate_tile_slab[type=top]" : "deepslate_tiles");
                if (r <= 16.2 && tier < 5) m.set(x, tier, z, "deepslate_tiles");
                if (r < 9.7) m.set(x, 2, z, "iron_bars");
            }
        for (int i = 0; i < 8; i++) {
            double a = Math.PI / 8 + i * Math.PI / 4;
            int x = cx + (int) Math.round(16.8 * Math.cos(a)), z = cz + (int) Math.round(16.8 * Math.sin(a));
            for (int y = 1; y <= 12; y++) m.set(x, y, z, RIB);
            int ix = x - (int) Math.signum(Math.cos(a)), iz = z - (int) Math.signum(Math.sin(a));
            m.set(ix, 12, iz, BULB);
            m.set(x, 13, z, "polished_blackstone_wall");
        }
        for (int side : new int[] {-1, 1}) spot(Use.PERSON, cx + 4 * side, 1, cz, side < 0 ? 270 : 90);
    }

    /** Barracks east of the pit, for the soldiers of whoever holds the city. */
    private void barracks() {
        for (int i = 0; i < 2; i++) {
            int x0 = 59, x1 = 70, z0 = -26 + i * 18, z1 = z0 + 14;
            m.mass(x0, z0, x1, z1, 1, 7, "nsew", new Lean(5, 5, BODY, RIB), null, 1);
            for (int x = x0 + 1; x < x1; x++) for (int z = z0 + 1; z < z1; z++) m.set(x, 0, z, "polished_deepslate");
            for (int d = 0; d <= 5; d++) for (int z = z0 - 1; z <= z1 + 1; z++) for (int x : new int[] {x0 + d, x1 - d}) m.set(x, 8 + d / 2, z, d == 5 ? "polished_blackstone" : ROOF.at(x, 8 + d / 2, z));
            for (int d = 2; d <= 5; d++) for (int z : new int[] {z0 + 1, z1 - 1}) for (int x : new int[] {x0 + d, x1 - d}) for (int y = 8; y < 8 + d / 2; y++) m.set(x, y, z, BODY);
            m.air(x0 - 1, 1, z0 + 6, x0 + 1, 3, z0 + 8);
            bunks(x0 + 2, 0, z0 + 1, x1 - 2, z0 + 6);
            bunks(x0 + 2, 0, z0 + 9, x1 - 2, z1 - 1);
            m.set(x0 + 5, 7, z0 + 4, BULB);
            m.set(x0 + 5, 7, z0 + 10, BULB);
        }
    }

    // ---- the Seat ----------------------------------------------------------------------------------------------------------

    /** The rock the Seat stands on, and the stair up to it. */
    private void rock() {
        m.mass(-36, -78, 36, -38, 1, ROCK, "sew", new Lean(4, 6, BODY, RIB), CORE, 0);
        for (int x = -33; x <= 33; x++) for (int z = -77; z <= -40; z++) m.set(x, ROCK, z, Math.abs(x) <= 1 ? "polished_andesite" : Math.floorMod(x, 6) == 0 || Math.floorMod(z, 6) == 0 ? "polished_deepslate" : ROAD.at(x, 0, z));
        for (int x = -33; x <= 33; x++) if (Math.abs(x) > 11) fin(x, ROCK + 1, -41, x);
        for (int z = -76; z <= -41; z++) for (int side : new int[] {-1, 1}) fin(side * 33, ROCK + 1, z, z);
        // The stair, 17 wide, between two walls that carry fires.
        m.steps("north", -8, 8, -26, 1, ROCK, "deepslate_tile_stairs", CORE);
        for (int x = -1; x <= 1; x++) for (int i = 0; i < ROCK; i++) m.set(x, 1 + i, -26 - i, "andesite_stairs[facing=north]");
        for (int side : new int[] {-1, 1}) {
            for (int z = -42; z <= -24; z++) {
                int top = Math.min(ROCK + 2, 3 + Math.max(0, -25 - z));
                for (int x = 9; x <= 11; x++) for (int y = 1; y <= top; y++) m.set(side * x, y, z, x == 10 ? BODY.at(x, y, z) : RIB.at(x, y, z));
                m.set(side * 9, Math.max(1, top - 1), z, Math.floorMod(z, 3) == 0 ? BULB : RIB.at(0, top, z));
            }
            for (int z : new int[] {-24, -41}) {
                int y = z == -24 ? 4 : ROCK + 3;
                m.box(side * 9, y, z - 1, side * 11, y, z + 1, "polished_blackstone");
                m.set(side * 10, y + 1, z, "campfire[lit=true]");
                for (int[] c : new int[][] {{9, -1}, {11, -1}, {9, 1}, {11, 1}}) m.set(side * c[0], y + 1, z + c[1], STEEL);
            }
        }
        for (int x = -8; x <= 8; x++) for (int z = -42; z <= -40; z++) {
            m.set(x, ROCK, z, Math.abs(x) <= 1 ? "polished_andesite" : ROAD.at(x, 0, z));
            for (int y = ROCK + 1; y <= ROCK + 4; y++) m.set(x, y, z, "air");
        }
    }

    /** The Seat itself: one leaning block split down the middle by light, with a room in it 27 across and 20 high, and the horns. */
    private void seat() {
        int x0 = -21, x1 = 21, z0 = -77, z1 = -46, y0 = ROCK + 1, top = 48, cz = -60;
        m.mass(x0, z0, x1, z1, y0, top, "sew", new Lean(5, 6, BODY, RIB), CORE, 0);
        // Its crown steps in twice, and a fire burns on it.
        m.mass(-13, -70, 13, -53, top + 1, top + 4, "", new Lean(99, 6, BODY, RIB), CORE, 0);
        m.box(-9, top + 5, -66, 9, top + 5, -57, ROOF);
        m.box(-4, top + 6, -63, 4, top + 6, -58, "polished_blackstone");
        m.box(-2, top + 7, -62, 2, top + 7, -59, "magma_block");
        for (int x = -2; x <= 2; x += 2) m.set(x, top + 8, -60, "campfire[lit=true,signal_fire=true]");
        for (int x = -15; x <= 15; x++) for (int z : new int[] {-52, -71}) fin(x, top + 1, z, x);
        // The room. Its walls lean in to the vault, and each rib of the vault is a blade.
        for (int x = -13; x <= 13; x++)
            for (int z = -73; z <= -49; z++) {
                int a = Math.abs(x), high = a <= 7 ? 35 : 35 - (a - 7) * 2;
                m.set(x, ROCK, z, a <= 2 ? "polished_blackstone_bricks" : a == 3 ? Math.floorMod(z, 3) == 0 ? SLIT : "waxed_exposed_copper_grate" : Math.floorMod(x + z, 6) == 0 ? "polished_deepslate" : "deepslate_tiles");
                for (int y = y0; y <= high; y++) if (z <= z1 - 3 - (y - y0) / 5) m.set(x, y, z, "air"); // its front wall leans in
                m.set(x, high + 1, z, a <= 7 && Math.floorMod(x, 7) == 0 ? "polished_blackstone" : "deepslate_tiles");
            }
        for (int z = -72; z <= -50; z += 5)
            for (int side : new int[] {-1, 1})
                m.blade(true, z, new double[] {side * 13, ROCK}, new double[] {side * 12, 26}, new double[] {side * 9, 34}, new double[] {side * 1.5, 34.5}, 2.6, 1, 1, BLADE, z == -72 || z == -52 ? null : STEEL);
        for (int z = -70; z <= -54; z += 5) for (int side : new int[] {-1, 1}) for (int y : new int[] {ROCK + 5, ROCK + 6, ROCK + 7, ROCK + 11}) for (int d = 0; d < 2; d++)
            m.set(side * 14, y, z + d, y == ROCK + 11 ? BULB : SLIT);
        // The split: the door at its foot, and over that light all the way up.
        for (int y = y0; y <= 45; y++) {
            int face = z1 - (y - y0) / 5, half = y <= y0 + 10 ? 4 : y <= y0 + 20 ? 3 : 2;
            for (int x = -half; x <= half; x++)
                for (int z = -51; z <= face + 1; z++) {
                    boolean frame = Math.abs(x) == half;
                    if (y <= y0 + 9 && z < -48) continue;
                    if (y <= y0 + 9) m.set(x, y, z, frame ? RIB.at(x, y, z) : "air");
                    else if (y == y0 + 10) m.set(x, y, z, z < -48 ? "air" : RIB.at(x, y, z));
                    else if (z == face - 2 && !frame && state == State.CONQUERED) m.set(x, y, z, "sea_lantern"); // white behind the winner's own colour
                    else if (z < face - 1) m.set(x, y, z, z == -51 && y <= 34 ? "air" : "polished_blackstone");
                    else if (z == face - 1) m.set(x, y, z, frame ? RIB.at(x, y, z) : state == State.CONQUERED ? other + "_stained_glass" : SLIT);
                    else if (z >= face) m.set(x, y, z, frame && z == face + 1 ? STEEL : frame ? RIB.at(x, y, z) : "air");
                }
        }
        for (int side : new int[] {-1, 1}) {
            for (int y = y0; y <= y0 + 10; y++) m.set(side * 4, y, z1 + 1, STEEL);
            for (int d = 0; d < 20; d++) for (int a = -2; a <= 2; a++) {
                int y = 42 - d, z = z1 + 2 - (y - y0) / 5;
                if (d >= 18 && Math.abs(a) < d - 17) continue;
                m.set(side * 10 + a, y, z, d >= 3 && d <= 8 && Math.abs(a) >= MARK[d - 3][0] && Math.abs(a) <= MARK[d - 3][1] ? "black_wool" : cloth(side < 0 ? 0 : 1) + "_wool");
                if (d == 0) m.set(side * 10 + a, y + 1, z, STEEL);
            }
            // The horns.
            m.blade(true, cz, new double[] {side * 26, ROCK - 2}, new double[] {side * 54, 34}, new double[] {side * 40, 74}, new double[] {side * 8, 90}, 11, 1, 9, BLADE, STEEL);
            m.blade(true, -48, new double[] {side * 24, ROCK - 1}, new double[] {side * 36, 26}, new double[] {side * 31, 42}, new double[] {side * 17, 52}, 6, 1, 5, BLADE, STEEL);
            m.blade(true, -73, new double[] {side * 24, ROCK - 1}, new double[] {side * 38, 28}, new double[] {side * 33, 48}, new double[] {side * 18, 60}, 6, 1, 5, BLADE, STEEL);
            spot(Use.GUARD, side * 7, y0, -43, 0);
            spot(Use.PERSON, side * 8, y0, -64, side < 0 ? 270 : 90);
        }
        seatInside(y0, top);
        if (state == State.ATTACKED && guns.size() == 4) surrender(cz);
    }

    /** With the last gun gone, a white cloth hangs between the horns, from a chain that runs from one to the other. */
    private void surrender(int z) {
        for (int side : new int[] {-1, 1}) for (int x = side < 0 ? 0 : 1; x <= 40 && m.empty(side * x, 80, z); x++) m.set(side * x, 80, z, "chain[axis=x]");
        for (int x = -10; x <= 10; x++) for (int y = 58; y <= 79; y++) {
            if (y < 62 && Math.abs(x) < 62 - y) continue; // two tails, as their own have
            m.set(x, y, z + (int) Math.round(Math.sin(x * .45 + y * .2)), y == 79 ? STEEL : "white_wool");
        }
    }

    private void seatInside(int y0, int top) {
        // Three steps, and the seat: two blades and a block, before a wall that glows.
        for (int i = 0; i < 3; i++) for (int x = -8 + i; x <= 8 - i; x++) for (int z = -73; z <= -67 - i; z++) m.set(x, y0 + i, z, z == -67 - i ? "polished_blackstone_stairs[facing=north]" : "polished_blackstone");
        for (int x = -6; x <= 6; x++) for (int y = y0 + 3; y <= 33; y++) {
            double d = Math.abs(x) - Math.max(0, 6 - Math.abs(y - 24) * .55);
            if (d <= -1.2) m.set(x, y, -74, Math.floorMod(x, 3) == 0 ? "polished_blackstone" : SLIT);
            else if (d <= 0) m.set(x, y, -74, STEEL);
        }
        for (int side : new int[] {-1, 1}) m.blade(true, -72, new double[] {side * 3, y0 + 2}, new double[] {side * 6, y0 + 7}, new double[] {side * 5, y0 + 11}, new double[] {side * 1.5, y0 + 14}, 2.2, 1, 1, BLADE, STEEL);
        m.box(-1, y0 + 3, -72, 1, y0 + 6, -72, "polished_blackstone");
        m.set(0, y0 + 3, -71, "polished_blackstone_stairs[facing=north]");
        for (int side : new int[] {-1, 1}) m.set(side, y0 + 3, -71, "polished_blackstone");
        for (int y = y0 + 4; y <= y0 + 6; y++) m.set(0, y, -72, cloth(0) + "_wool");
        for (int z = -66; z <= -49; z++) for (int x = -2; x <= 2; x++) m.set(x, y0, z, Math.abs(x) == 2 ? "black_carpet" : cloth(0) + "_carpet");
        // The board, on the east wall: every ship that is out is a light on it.
        for (int z = -63; z <= -57; z++) for (int y = y0 + 1; y <= y0 + 6; y++) {
            boolean rim = z == -63 || z == -57 || y == y0 + 1 || y == y0 + 6;
            m.set(12, y, z, rim ? STEEL : "black_concrete");
            if (!rim && Mason.chance(z, y, 5, 31) < .45) m.set(11, y, z, "end_rod[facing=west]");
        }
        for (int z = -62; z <= -58; z += 2) m.set(10, y0, z, "polished_blackstone_slab[type=top]");
        // Over against it the blades of whoever held the Seat before, each on its own stand.
        for (int z = -64; z <= -56; z += 2) {
            m.set(-12, y0, z, "polished_blackstone");
            m.set(-12, y0 + 1, z, "polished_blackstone_wall");
            m.set(-12, y0 + 2, z, STEEL);
            m.set(-12, y0 + 3, z, "lightning_rod");
        }
        for (int side : new int[] {-1, 1}) for (int z : new int[] {-69, -54}) {
            m.set(side * 6, y0, z, "chiseled_polished_blackstone");
            m.set(side * 6, y0 + 1, z, "campfire[lit=true]");
        }
        for (int z = -64; z <= -54; z += 5) for (int y = 29; y <= 34; y++) m.set(0, y, z, y == 29 ? BULB : "chain");
        spot(Use.LEADER, 0, y0 + 3, -70, 0);
        for (int side : new int[] {-1, 1}) spot(Use.BANNER, side * 9, top - 6, -44, 0);
        spot(Use.FLAG, 0, top + 9, -58, 0);
        spot(Use.BOARD, 9, y0, -60, 270);
    }

    // ---- guns -----------------------------------------------------------------------------------------------------------------

    /** Four great guns, on the two ends of the great wall and on two towers at the back; each stands clear, to be shot at by itself. */
    private void guns() {
        for (int i = 0; i < 4; i++) {
            int sx = i % 2 == 0 ? -1 : 1, x = sx * 66, z = i < 2 ? 66 : -64, y = i < 2 ? DECK : 25;
            if (i >= 2) {
                m.mass(x - 10, z - 10, x + 10, z + 10, 1, y, "nsew", new Lean(8, 5, BODY, RIB), CORE, 0);
                for (int a = -7; a <= 7; a++) for (int s : new int[] {-7, 7}) {
                    fin(x + a, y + 1, z + s, a);
                    fin(x + s, y + 1, z + a, a);
                }
            }
            gun(x, y, z, i < 2 ? 1 : -1, sx, guns.contains(i));
            spot(Use.GUN, x, y + 1, z, i < 2 ? 0 : 180);
        }
    }

    /** A turning ring, a wedge of armour, and two barrels that reach 20 blocks that look out and up. */
    private void gun(int x, int y, int z, int dir, int side, boolean out) {
        m.ring(x, z, 0, 6.4, y + 1, y + 1, (a, b, c) -> "polished_blackstone");
        m.ring(x, z, 4.6, 5.6, y + 2, y + 2, (a, b, c) -> out ? "coal_block" : Math.floorMod(a + c, 3) == 0 ? BULB : "waxed_exposed_copper");
        m.ring(x, z, 0, 4.5, y + 2, y + 2, (a, b, c) -> "polished_deepslate");
        for (int h = 3; h <= 8; h++)
            for (int dx = -5; dx <= 5; dx++)
                for (int dz = -5; dz <= 4; dz++) {
                    int in = h <= 5 ? 0 : h - 5;
                    if (Math.abs(dx) > 5 - in || dz < -5 + in || dz > 4 - in * 2 + 1) continue;
                    if (out && Mason.chance(x + dx, h, z + dz, 12) < .12 * (h - 2)) continue;
                    boolean seam = Math.abs(dx) == 2 || h == 5;
                    m.set(x + dx, y + h, z + dir * dz, out ? Mason.chance(dx, h, dz, 13) < .4 ? "coal_block" : "cobbled_deepslate" : seam ? "polished_blackstone" : Math.abs(dx) <= 1 && h == 8 ? BULB : "waxed_exposed_cut_copper");
                }
        // One light on its back, by which the four can be counted at night.
        if (!out) {
            m.box(x - 1, y + 9, z - dir * 2, x + 1, y + 10, z - dir, SLIT);
            m.box(x - 1, y + 11, z - dir * 2, x + 1, y + 11, z - dir, "polished_blackstone");
        }
        int long_ = out ? 8 : 20;
        for (int bx : new int[] {-3, 3})
            for (int d = 3; d <= long_; d++) {
                int by = y + 5 + (out ? -(d / 4) : d * 2 / 5);
                boolean collar = d == 6 || d == 11 || d >= long_ - 1;
                for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                    if (!collar && Math.abs(a) + Math.abs(b) == 2) continue;
                    if (d == long_ && a == 0 && b == 0) continue;
                    m.set(x + bx + a, by + b, z + dir * d, collar ? "polished_blackstone" : "waxed_exposed_copper");
                }
                if (d == long_ - 1 && !out) m.set(x + bx, by, z + dir * d, "black_concrete");
            }
        if (out) for (int[] at : new int[][] {{0, 7, 0}, {-3, 4, 1}, {3, 5, -2}}) {
            m.set(x + at[0], y + at[1] - 1, z + at[2], "coal_block");
            m.set(x + at[0], y + at[1], z + at[2], "campfire[lit=true,signal_fire=true]");
            for (int h = at[1] + 1; h <= 9; h++) m.set(x + at[0], y + h, z + at[2], "air");
        }
    }

    /** A figure of one of theirs, twice a player's height: a plinth, a body bent forward and two scythes for arms. */
    private void champion(int x, int z, int side, int n) {
        int in = -side;
        m.box(x - 1, 1, z - 1, x + 1, 2, z + 1, "polished_blackstone");
        m.set(x + in, 2, z, "chiseled_polished_blackstone");
        for (int dz : new int[] {-1, 1}) m.box(x, 3, z + dz, x, 4, z + dz, "polished_deepslate_wall");
        m.box(x, 5, z - 1, x, 7, z + 1, "polished_deepslate");
        m.set(x + in, 7, z, "polished_deepslate");
        m.set(x + in, 8, z, "chiseled_deepslate");
        m.set(x, 8, z, "polished_deepslate_stairs[facing=" + (side < 0 ? "east" : "west") + "]");
        for (int dz : new int[] {-2, 2}) {
            m.box(x, 6, z + dz, x, 7, z + dz, "polished_deepslate");
            m.box(x + in, n % 2 == 0 ? 5 : 7, z + dz, x + in, n % 2 == 0 ? 6 : 9, z + dz, STEEL);
        }
        for (int dz : new int[] {-1, 1}) m.set(x + in, 9, z + dz, "lightning_rod");
    }

    // ---- homes ------------------------------------------------------------------------------------------------------------------

    /** One storey of a house, floor to floor. */
    private static final int STOREY = 5;

    /** Where the people live: tall narrow houses in what ground the great places leave, on lanes 4 wide, taller toward the back. */
    private void homes() {
        int n = 0;
        for (int z : new int[] {11, 22, 33}) {
            house(-72, z, "east", 2 + n % 2, n++);
            house(-57, z, "west", 2 + (n + 1) % 2, n++);
        }
        for (int side : new int[] {-1, 1}) {
            for (int x : new int[] {40, 51, 62}) house(side < 0 ? -x - 9 : x, -50, "south", 3 + (x + n) % 2, n++);
            for (int z : new int[] {-62, -73}) house(side < 0 ? -53 : 44, z, side < 0 ? "east" : "west", 4 + n % 2, n++);
        }
        house(60, 8, "west", 2, n++);
        lanes();
    }

    /** Ten across and nine deep. Written as seen from its door: {@code u} from left to right and {@code v} inward. */
    private void house(int x0, int z0, String door, int storeys, int n) {
        int kind = Math.floorMod(n + seed, 3);
        Mix wall = kind == 0 ? BODY : kind == 1 || n % 4 == 3 ? (x, y, z) -> Mason.chance(x, y, z, 14) < .8 ? "tuff_bricks" : "polished_tuff" : (x, y, z) -> y % STOREY == 1 ? "polished_deepslate" : "deepslate_tiles";
        House h = new House(x0, z0, door);
        int top = storeys * STOREY;
        for (int s = 0; s < storeys; s++) {
            int y0 = s * STOREY, back = s == storeys - 1 && storeys > 1 ? 3 : 0; // the top one stands back from the street, behind a terrace
            for (int u = 0; u <= 9; u++)
                for (int v = 0; v <= 8; v++) {
                    boolean corner = (u == 0 || u == 9) && (v == back || v == 8), edge = u == 0 || u == 9 || v == back || v == 8;
                    h.set(u, y0, v, s == 0 ? "polished_deepslate" : v < back ? "deepslate_tiles" : edge ? "polished_blackstone" : "tuff_bricks");
                    if (v < back) {
                        if (v == 0 || u == 0 || u == 9) h.set(u, y0 + 1, v, u == 0 || u == 9 ? "polished_blackstone" : "polished_blackstone_wall");
                        continue;
                    }
                    for (int y = y0 + 1; y < y0 + STOREY; y++) {
                        int[] at = h.at(u, v);
                        h.set(u, y, v, corner ? RIB.at(at[0], y, at[1]) : edge ? wall.at(at[0], y, at[1]) : "air");
                    }
                }
            // Tall slits for windows, two to a side, with a hood over those on the street.
            for (int y = y0 + 2; y <= y0 + 3; y++) {
                for (int u : new int[] {2, 7}) {
                    if (s > 0 || u == 7) h.set(u, y, back, "orange_stained_glass");
                    h.set(u, y, 8, "orange_stained_glass");
                }
                for (int v : new int[] {4, 6}) for (int u : new int[] {0, 9}) if (v > back) h.set(u, y, v, "orange_stained_glass");
            }
            for (int u : new int[] {2, 7}) if (s > 0 || u == 7) {
                h.set(u, y0 + 1, back - 1, s > 0 && back > 0 ? "air" : "polished_blackstone_stairs[facing=" + h.toward("in") + ",half=top]");
                if (y0 + 4 < top - 1) h.set(u, y0 + 4, back - 1, "waxed_exposed_cut_copper_slab[type=bottom]");
            }
            if (s > 0) h.set(4, y0 + 4, 5, "chain");
            h.set(4, y0 + (s > 0 ? 3 : 4), 5, s > 0 ? "lantern[hanging=true]" : "lantern[hanging=true]");
            // A ladder in the back corner goes through every floor.
            for (int y = y0 + 1; y <= y0 + STOREY && (s < storeys - 1 || y < y0 + STOREY); y++) h.set(8, y, 7, "ladder[facing=" + h.toward("right-in") + "]");
            if (s == 0) hearth(h, n); else room(h, y0, back, n + s);
        }
        // The way in, under a copper hood; on the upper street front a cloth or a rack of tools.
        for (int half = 0; half < 2; half++) h.set(4, 1 + half, 0, "waxed_exposed_copper_door[facing=" + h.toward("in") + ",half=" + (half == 0 ? "lower" : "upper") + "]");
        for (int u = 3; u <= 5; u++) h.set(u, 4, -1, "waxed_exposed_cut_copper_slab[type=bottom]");
        h.set(3, 3, -1, "polished_blackstone_wall");
        h.set(5, 3, -1, "polished_blackstone_wall");
        h.set(2, 3, 0, BULB);
        if (storeys > 2 || n % 2 == 0) for (int y = 6; y <= 9; y++) h.set(4 + n % 2, y, -1, storeys == 2 && y > 6 ? "air" : cloth(n) + "_wool");
        if (storeys > 1) {
            for (int u = 2; u <= 7; u++) h.set(u, top - 2, 2, u == 4 || u == 5 ? cloth(n) + "_wool" : "waxed_exposed_cut_copper_slab[type=top]");
            for (int v = 3; v <= 3; v++) for (int half = 0; half < 2; half++) h.set(5, top - STOREY + 1 + half, v, "waxed_exposed_copper_door[facing=" + h.toward("in") + ",half=" + (half == 0 ? "lower" : "upper") + "]");
            h.set(1, top - STOREY + 1, 1, n % 2 == 0 ? "barrel[facing=up]" : "water_cauldron[level=3]");
            h.set(8, top - STOREY + 1, 1, "waxed_exposed_copper");
        }
        // Its roof falls to one side, and its two back corners run up past it as blades.
        int front = storeys > 1 ? 3 : 0;
        for (int u = 0; u <= 9; u++)
            for (int v = front - 1; v <= 8; v++) {
                int y = top + (u + 1) / 4;
                h.set(u, y, v, u % 4 == 3 && v == front - 1 ? "polished_blackstone" : ROOF.at(u + n, y, v));
                if (v == front || v == 8) for (int yy = top; yy < y; yy++) h.set(u, yy, v, "polished_deepslate");
                if (u == 9) for (int yy = top; yy < y; yy++) if (v >= front) h.set(u, yy, v, "polished_deepslate");
            }
        for (int u : new int[] {0, 9}) for (int y = top; y <= top + 5 + n % 3; y++) h.set(u, y, 9, y >= top + 4 + n % 3 ? "polished_blackstone_wall" : "polished_blackstone");
        for (int u : new int[] {0, 9}) for (int y = 1; y < top; y++) h.set(u, y, 9, "polished_blackstone");
        // A flue, and a tank or a mast.
        for (int y = top + 1; y <= top + 5; y++) h.set(2, y, 6, y == top + 5 ? "waxed_exposed_copper_grate" : "waxed_exposed_copper");
        if (n % 3 == 0) for (int y = top + 2; y <= top + 8; y++) h.set(7, y + 1, 5, y == top + 8 ? "lightning_rod" : "polished_blackstone_wall");
        if (n % 3 == 1) for (int u = 5; u <= 7; u++) for (int v = 5; v <= 7; v++) for (int y = top + 2; y <= top + 4; y++) h.set(u, y, v, y == top + 4 ? "waxed_cut_copper" : "waxed_weathered_copper".replace("weathered", "exposed"));
    }

    /** The ground floor: a forge to cook on, a table with benches, and stores. */
    private void hearth(House h, int n) {
        h.set(1, 1, 7, "blast_furnace[facing=" + h.toward("out") + ",lit=true]");
        h.set(2, 1, 7, "smoker[facing=" + h.toward("out") + ",lit=true]");
        h.set(1, 2, 7, "waxed_exposed_copper");
        h.set(1, 3, 7, "waxed_exposed_copper_grate");
        h.set(1, 1, 5, "barrel[facing=up]");
        h.set(1, 1, 4, n % 2 == 0 ? "crafting_table" : "anvil[facing=north]");
        for (int v = 3; v <= 5; v++) h.set(5, 1, v, "polished_blackstone_slab[type=top]");
        h.set(5, 2, 4, n % 2 == 0 ? "flower_pot" : "candle[candles=3,lit=true]");
        for (int v = 3; v <= 5; v += 2) h.set(7, 1, v, "polished_blackstone_stairs[facing=" + h.toward("right") + "]");
        h.set(8, 1, 2, "barrel[facing=up]");
        h.set(8, 2, 2, "barrel[facing=" + h.toward("out") + "]");
        h.set(1, 1, 1, "polished_deepslate_wall");
        h.set(1, 2, 1, "iron_bars");
    }

    private void room(House h, int y0, int back, int n) {
        h.set(1, y0 + 1, 7, own + "_bed[part=head,facing=" + h.toward("in") + "]");
        h.set(1, y0 + 1, 6, own + "_bed[part=foot,facing=" + h.toward("in") + "]");
        h.set(2, y0 + 1, 7, "barrel[facing=up]");
        h.set(2, y0 + 2, 7, n % 2 == 0 ? "candle[candles=2,lit=true]" : "flower_pot");
        for (int u = 3; u <= 6; u++) for (int v = 5; v <= 6; v++) h.set(u, y0 + 1, v, u == 3 || u == 6 ? "black_carpet" : own + "_carpet");
        if (n % 3 == 0) {
            h.set(8, y0 + 1, back + 1, "bookshelf");
            h.set(8, y0 + 2, back + 1, "bookshelf");
        } else {
            h.set(8, y0 + 1, back + 1, "polished_blackstone_wall");
            h.set(8, y0 + 2, back + 1, STEEL);
        }
        if (back == 0) {
            h.set(1, y0 + 1, 2, "loom[facing=" + h.toward("right") + "]");
            h.set(1, y0 + 1, 3, "barrel[facing=up]");
        }
    }

    /** A house's own way of counting, turned to the world. */
    private final class House {
        final int x0, z0;
        final String door;

        House(int x0, int z0, String door) {
            this.x0 = x0;
            this.z0 = z0;
            this.door = door;
        }

        int[] at(int u, int v) {
            return switch (door) {
                case "south" -> new int[] {x0 + u, z0 + 8 - v};
                case "north" -> new int[] {x0 + 9 - u, z0 + v};
                case "east" -> new int[] {x0 + 8 - v, z0 + 9 - u};
                default -> new int[] {x0 + v, z0 + u};
            };
        }

        void set(int u, int y, int v, String b) {
            int[] at = at(u, v);
            m.set(at[0], y, at[1], b);
        }

        /** The compass name of a way: in from the door, out of it, to the right as one stands before it, and what a ladder on the wall behind {@code u} 9 faces. */
        String toward(String way) {
            int[] a = at(0, 0), b = switch (way) {
                case "in" -> at(0, 1);
                case "out" -> at(0, -1);
                case "right" -> at(1, 0);
                default -> at(-1, 0);
            };
            return b[0] > a[0] ? "east" : b[0] < a[0] ? "west" : b[1] > a[1] ? "south" : "north";
        }
    }

    /** What stands in the lanes: lamps, a cistern to draw water at, benches and stores. */
    private void lanes() {
        for (int z = 14; z <= 40; z += 13) for (int x : new int[] {-62, -58}) if (m.empty(x, 1, z)) post(x, z);
        for (int side : new int[] {-1, 1}) {
            for (int z : new int[] {-72, -58, -46}) post(side * 41, z);
            for (int x : new int[] {46, 57, 68}) post(side * x, -37);
        }
        cistern(-48, 4);
        cistern(64, -34);
        for (int[] at : new int[][] {{-60, 6}, {-40, 5}, {45, -36}, {56, -33}, {-41, -52}}) crates(at[0], at[1], at[0]);
    }

    private void post(int x, int z) {
        m.set(x, 1, z, "chiseled_polished_blackstone");
        for (int y = 2; y <= 4; y++) m.set(x, y, z, "polished_blackstone_wall");
        m.set(x, 5, z, BULB);
    }

    private void cistern(int cx, int cz) {
        m.ring(cx, cz, 0, 3.4, 0, 0, (x, y, z) -> "polished_blackstone");
        m.ring(cx, cz, 2.5, 3.4, 1, 1, (x, y, z) -> "polished_blackstone");
        m.ring(cx, cz, 0, 2.4, 1, 1, (x, y, z) -> "water");
        m.box(cx, 1, cz, cx, 4, cz, "waxed_exposed_copper");
        m.set(cx, 5, cz, BULB);
        for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) m.set(cx + d[0], 4, cz + d[1], "waxed_exposed_copper_grate");
    }
}
