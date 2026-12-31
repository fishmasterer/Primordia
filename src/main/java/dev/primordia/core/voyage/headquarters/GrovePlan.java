package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.voyage.headquarters.HqPlan.Box;
import dev.primordia.core.voyage.headquarters.HqPlan.Room;
import dev.primordia.core.voyage.headquarters.HqPlan.Use;
import dev.primordia.core.voyage.headquarters.Mason.Mix;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The capital of a warden empire (docs/headquarters.md, "The Grove"): a city that was planted. Its Seat is the hollow of one great
 * tree on a rise of its own roots, its Garden a cage of living wood with a bed for each kind of world, and its ships wait under
 * the first trees of the forest. Where the houses stop the trees go on, so there is no edge to it.
 *
 * <p>It is bark, mud and leaves, with old green copper where they need an engine. Its light is a soft green one that grows.
 */
public final class GrovePlan extends Capital {
    /** The rise the Seat stands on, and the middles of the Seat and of the Garden. */
    private static final int RISE = 8, SEAT = -57, GX = -44, GZ = -10;

    private static final String LIGHT = "verdant_froglight", TRIM = "stripped_oak_wood", COPPER = "waxed_oxidized_copper", PLATE = "waxed_oxidized_cut_copper", GLASS = "lime_stained_glass";
    private static final Mix BARK = (x, y, z) -> Mason.chance(x, y / 4, z, 41) < .45 ? "spruce_wood" : Mason.chance(x, y / 4, z, 61) < .85 ? "oak_wood" : "dark_oak_wood";
    private static final Mix MUD = (x, y, z) -> {
        return "packed_mud";
    };
    private static final Mix LEAF = (x, y, z) -> {
        double r = Mason.chance(x, y, z, 43), big = Mason.chance(x >> 2, y >> 2, z >> 2, 44);
        return (big < .3 ? r < .8 ? "azalea_leaves" : "flowering_azalea_leaves" : r < .86 ? "oak_leaves" : "azalea_leaves") + "[persistent=true]";
    };
    /** What they have trained to grow as a cage: paler than any tree of the wood. */
    private static final Mix BOUGH = (x, y, z) -> Mason.chance(x, y / 3, z, 65) < .75 ? "birch_wood" : "stripped_birch_wood";
    private static final Mix EARTH = (x, y, z) -> {
        double big = Mason.chance(x >> 2, 0, z >> 2, 45), r = Mason.chance(x, 0, z, 46);
        return big < .3 ? r < .7 ? "moss_block" : "grass_block" : big > .85 && r < .6 ? "podzol" : r < .92 ? "grass_block" : "moss_block";
    };
    private static final Mix PATH = (x, y, z) -> {
        return "mud_bricks";
    };

    private GrovePlan(HqModels.Dress dress, String other, HqState state, Set<Integer> gunsOut) {
        super(dress, other, state, gunsOut);
    }

    /** The city as it is with nothing amiss. */
    public static HqPlan plan(HqModels.Dress dress) {
        return plan(dress, dress.colour(), HqState.BUSY, Set.of());
    }

    /**
     * @param other   the colour of the town it is won by or partnered with; unused while it is neither
     * @param gunsOut which of the four guns are knocked out, by their order among the spots
     */
    public static HqPlan plan(HqModels.Dress dress, String other, HqState state, Set<Integer> gunsOut) {
        GrovePlan k = new GrovePlan(dress, other, state, gunsOut);
        k.ground();
        k.rise();
        k.mainWay();
        k.seat(RISE);
        k.garden();
        k.exchange();
        k.row();
        k.berths();
        k.treeHomes();
        k.homes();
        k.guns();
        k.field();
        k.forest();
        k.dress();
        k.alarm("grove_lamp");
        return new HqPlan(HqKind.Form.CITY, k.m.p, k.spots, List.of(
                new Room(HqPlace.DOCK, new Box(-HALF, 1, FRONT + 1, HALF, 40, FIELD)),
                new Room(HqPlace.SEAT, new Box(-13, RISE + 1, SEAT - 13, 13, RISE + 21, SEAT + 15)),
                new Room(HqPlace.EXCHANGE, new Box(-52, 1, 14, -10, 14, 45)),
                new Room(HqPlace.YARD, new Box(18, 1, 48, 43, 15, FRONT)),
                new Room(HqPlace.ROW, new Box(9, 1, 14, 73, 14, 45)),
                new Room(HqPlace.OWN, new Box(GX - 22, 1, GZ - 22, GX + 22, 36, GZ + 22))), List.of());
    }

    /** The Seat by itself, for a world where the old city stays: the great tree, whose floor is one above the ground at y 0. */
    public static CityBuilder.Plan seatAlone(HqModels.Dress dress, String other, HqState state) {
        GrovePlan k = new GrovePlan(dress, other, state, Set.of());
        k.m.ring(0, SEAT, 0, 24, 0, 0, EARTH);
        k.seat(0);
        k.dress();
        k.alarm("grove_lamp");
        return k.m.p;
    }

    /** What the Seat by itself takes up, crown and all; one walks up to it from the south. */
    public static final Box SEAT_GROUND = new Box(-50, 0, SEAT - 50, 50, 84, SEAT + 50);

    // ---- what grows ----------------------------------------------------------------------------------------------------------------

    private interface Say {
        void at(int x, int y, int z, double far);
    }

    /** Everything within {@code r0} to {@code r1} of a curve through three points. */
    private void limb(double[] a, double[] b, double[] c, double r0, double r1, Mix mix) {
        int n = (int) (2.2 * (dist(a, b) + dist(b, c))) + 1;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n, u = 1 - t, r = Math.max(.55, r0 + (r1 - r0) * t);
            double x = u * u * a[0] + 2 * u * t * b[0] + t * t * c[0], y = u * u * a[1] + 2 * u * t * b[1] + t * t * c[1], z = u * u * a[2] + 2 * u * t * b[2] + t * t * c[2];
            ball(x, y, z, r, r, r, (px, py, pz, far) -> {
                if (py > 0 && Math.abs(px) <= EDGE + 1) m.set(px, py, pz, mix);
            });
        }
    }

    private static double dist(double[] a, double[] b) {
        return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
    }

    private static void ball(double x, double y, double z, double rx, double ry, double rz, Say say) {
        for (int i = (int) Math.floor(x - rx); i <= Math.ceil(x + rx); i++)
            for (int j = (int) Math.floor(y - ry); j <= Math.ceil(y + ry); j++)
                for (int k = (int) Math.floor(z - rz); k <= Math.ceil(z + rz); k++) {
                    double a = (i - x) / rx, b = (j - y) / ry, c = (k - z) / rz, d = a * a + b * b + c * c;
                    if (d <= 1) say.at(i, j, k, Math.sqrt(d));
                }
    }

    /** A cloud of leaves two thick, flat underneath, that fills only what is empty. */
    private void crown(double x, double y, double z, double r, double high) {
        double thin = 1 - 2.2 / Math.min(r, high);
        ball(x, y, z, r, high, r, (px, py, pz, far) -> {
            if (Math.abs(px) > EDGE || pz < -EDGE || py < y - high * .45) return;
            double ragged = far + (Mason.chance(px, py, pz, 48) - .5) * .22;
            if (ragged > 1 || far < thin && py > y - high * .45 + 1.5) return;
            if (m.empty(px, py, pz)) m.set(px, py, pz, LEAF);
        });
    }

    /** A tree of the forest, one trunk and three clouds. */
    private void tree(int x, int z, int high, double r) {
        limb(new double[] {x, 0, z}, new double[] {x + 1.2, high * .5, z}, new double[] {x, high, z + .8}, high > 15 ? 1.5 : .9, .6, BARK);
        crown(x, high + 1, z, r, r * .75);
        crown(x + r * .6, high - 2, z + r * .3, r * .7, r * .55);
        crown(x - r * .5, high - 3, z - r * .4, r * .7, r * .5);
    }

    /** How far out the wood goes, past the city proper. */
    private static final int EDGE = 87;

    /** Out of the common blocks it is drawn in and into its own. */
    private void dress() {
        Livery.dress(m, "grove", false, Map.ofEntries(
                Map.entry("packed_mud", "wall"),
                Map.entry("mud_bricks", "paving"),
                Map.entry("nether_bricks", "roof"),
                Map.entry("stripped_oak_wood", "column"),
                Map.entry("waxed_oxidized_cut_copper", "trim"),
                Map.entry("waxed_oxidized_copper", "trim"),
                Map.entry("waxed_weathered_copper", "band"),
                Map.entry("dark_oak_planks", "floor"),
                Map.entry("lime_stained_glass", "window"),
                Map.entry("verdant_froglight", "lamp"),
                Map.entry("waxed_copper_bulb[lit=true]", "lamp")));
    }

    private void ground() {
        // Its edge is ragged, as a wood's is.
        for (int x = -EDGE; x <= EDGE; x++) for (int z = -EDGE; z <= FIELD; z++) {
            double in = inside(x, z);
            // Past it the grass goes on in patches, and fewer of them the farther out.
            if (z > FRONT ? Math.abs(x) <= HALF : in > 0 || Mason.chance(x >> 1, 0, z >> 1, 62) * .7 + Mason.chance(x, 0, z, 63) * .3 < .62 + in / 26) m.set(x, 0, z, EARTH);
        }
    }

    /** How far within the edge of the wood a place is; below 0 it is outside. The edge winds in and out, and has no corners. */
    private static double inside(int x, int z) {
        double back = Math.min(0, z), d = Math.pow(Math.pow(x, 4) + Math.pow(back, 4), .25), t = z >= 0 ? z : x < 0 ? -(back + x) * .8 : back - x;
        return 83 + 4 * Math.sin(t * .13 + 1) + 3 * Math.sin(t * .31 + (x < 0 ? 2 : 0)) - d;
    }

    /** The rise under the great tree: it slopes to the ground on every side, and a flight of roots goes up the front of it. */
    private void rise() {
        for (int x = -40; x <= 40; x++) for (int z = -EDGE; z <= -16; z++) {
            double d = Math.hypot(x, z - SEAT) + 2 * Math.sin(x * .3) * Math.cos(z * .23);
            int h = (int) Math.round(RISE * Math.max(0, Math.min(1, (39 - d) / 14)));
            h = Math.min(h, (int) Math.round((z + EDGE) * .62 + Math.sin(x * .4))); // it runs out at the back as well
            for (int y = 1; y <= h; y++) m.set(x, y, z, y == h ? EARTH.at(x, y, z) : y == h - 1 ? "dirt" : "rooted_dirt");
        }
        for (int i = 0; i < RISE; i++) for (int x = -7; x <= 7; x++) {
            int z = -24 - i;
            for (int y = 1; y <= RISE + 5; y++) m.set(x, y, z, y <= i ? "rooted_dirt" : y == i + 1 ? Math.abs(x) < 6 ? "dark_oak_stairs[facing=north]" : BARK.at(x, y, z) : "air");
        }
        for (int z = -32; z >= SEAT + 13; z--) for (int x = -7; x <= 7; x++) {
            m.set(x, RISE, z, Math.abs(x) < 6 ? PATH.at(x, 0, z) : BARK.at(x, 0, z));
            for (int y = RISE + 1; y <= RISE + 6; y++) m.set(x, y, z, "air");
        }
    }

    private void mainWay() {
        for (int z = -23; z <= FIELD; z++) for (int x = -6; x <= 6; x++) {
            int a = Math.abs(x);
            m.set(x, 0, z, a == 6 ? Math.floorMod(z, 8) == 0 ? LIGHT : BARK.at(x, 0, z) : a <= 1 ? Math.floorMod(z, 3) == 2 ? "stripped_dark_oak_wood[axis=x]" : TRIM + "[axis=x]" : PATH.at(x, 0, z));
        }
        // A stream runs along each side of it, in a bed of its own, and flat stones cross it where the ways go off.
        for (int side : new int[] {-1, 1}) for (int z = -14; z <= 44; z++) for (int d = 0; d < 2; d++) {
            int x = side * (8 + d);
            boolean cross = z >= 25 && z <= 32 || z >= GZ - 3 && z <= GZ + 3;
            m.set(x, 0, z, cross ? "mossy_stone_bricks" : z == -14 || z == 44 || (z == 24 || z == 33 || z == GZ - 4 || z == GZ + 4) ? "mossy_cobblestone" : "water");
            if (!cross) m.set(x, -1, z, Math.floorMod(z, 7) == 0 ? LIGHT : "clay");
        }
    }

    // ---- the Seat --------------------------------------------------------------------------------------------------------------------

    private static final int[] BOUGHS = {25, 72, 118, 160, 205, 250, 298, 338};

    /** How far the bark is from the tree's middle, at a height and a bearing: wide where the roots go in, and never quite round. */
    private static double bark(double h, double a) {
        double flare = 9 * Math.exp(-h / 4.5) * (.55 + .45 * Math.cos(7 * a + .6)), lean = h < 22 ? 0 : Math.min(8, (h - 22) * .42);
        return 15.8 + flare - lean + .9 * Math.cos(9 * a + h * .12) + .6 * Math.sin(5 * a - h * .2);
    }

    /** The great tree: a trunk 32 across with a hall in it, eight boughs, and a crown that covers the back of the city. */
    private void seat(int y0) {
        int top = 44;
        for (int h = 0; h <= top; h++) for (int x = -28; x <= 28; x++) for (int z = -28; z <= 28; z++) {
            double d = Math.hypot(x, z), a = Math.atan2(z, x), r = bark(h, a);
            if (d > r) continue;
            double in = h == 0 ? 0 : h <= 14 ? 13 : h <= 21 ? 13 - Math.pow((h - 14) / 7.0, 2) * 5 : 0;
            if (d < in) m.set(x, y0 + h, SEAT + z, "air");
            else if (h <= 23 || d > r - 2.5) m.set(x, y0 + h, SEAT + z, BARK);
        }
        // Boughs, and the crown they carry.
        for (int i = 0; i < BOUGHS.length; i++) {
            double a = Math.toRadians(BOUGHS[i]), c = Math.cos(a), s = Math.sin(a), out = 27 + i * 5 % 7, up = 50 + i * 7 % 9;
            limb(new double[] {c * 5, y0 + 30 + i % 3 * 3, SEAT + s * 5}, new double[] {c * 18, y0 + 36, SEAT + s * 18}, new double[] {c * out, y0 + up, SEAT + s * out * .92}, 4, 1.6, BARK);
        }
        limb(new double[] {0, y0 + 40, SEAT}, new double[] {2, y0 + 50, SEAT}, new double[] {-2, y0 + 62, SEAT + 2}, 5.5, 2, BARK);
        crown(0, y0 + 62, SEAT, 20, 11);
        for (int i = 0; i < BOUGHS.length; i++) {
            double a = Math.toRadians(BOUGHS[i]), out = 28 + i * 5 % 7, up = 53 + i * 7 % 9;
            crown(Math.cos(a) * out, y0 + up, SEAT + Math.sin(a) * out * .92, 13 + i % 3, 7.5);
        }
        // Lights let down from the boughs on vines of chain, and long cloths between them at the front.
        for (int i = 0; i < 40; i++) {
            double a = i * 2.4, r = 19 + Mason.chance(i, 1, 1, 49) * 17;
            int x = (int) Math.round(Math.cos(a) * r), z = SEAT + (int) Math.round(Math.sin(a) * r * .9), y = y0 + 56;
            while (y > y0 + 34 && m.empty(x, y, z)) y--;
            if (y <= y0 + 34) continue;
            while (y > y0 + 34 && !m.empty(x, y, z)) y--;
            int long_ = 3 + i % 6;
            for (int d = 0; d < long_; d++) if (m.empty(x, y - d, z)) m.set(x, y - d, z, d == long_ - 1 ? LIGHT : "chain");
        }
        fissures(y0);
        door(y0);
        seatInside(y0);
        if (attacked() && guns.size() == 4) for (int x = -13; x <= 13; x++) for (int h = 24; h <= 42; h++) {
            if (h < 28 && Math.abs(x) % 9 < 28 - h) continue;
            m.set(x, y0 + h, SEAT + 20 + (int) Math.round(Math.sin(x * .4 + h * .15)), h == 42 ? TRIM : "white_wool");
        }
    }

    /** Splits in the bark, where the light inside shows: one great one over the door, and others round the tree. */
    private void fissures(int y0) {
        int[] at = {90, 40, 140, 0, 180, 225, 270, 315};
        for (int i = 0; i < at.length; i++) {
            int low = i == 0 ? 15 : 8 + i * 3 % 5, high = i == 0 ? 36 : 20 + i * 5 % 9;
            for (int h = low; h <= high; h++) {
                double t = (h - low) / (double) (high - low), a = Math.toRadians(at[i]) + .05 * Math.sin(h * .5), half = (i == 0 ? 2.6 : 1.2) * Math.sin(Math.PI * Math.min(.97, t + .06)), r = bark(h, a);
                for (double o = -half; o <= half; o += .5) for (int d = 0; d < 4; d++) {
                    int x = (int) Math.round(Math.cos(a) * (r + 1 - d) - Math.sin(a) * o), z = (int) Math.round(Math.sin(a) * (r + 1 - d) + Math.cos(a) * o);
                    if (d < 2) m.set(x, y0 + h, SEAT + z, "air");
                    else if (i == 0) m.set(x, y0 + h, SEAT + z, d == 2 && won() ? other + "_stained_glass" : LIGHT);
                    else m.set(x, y0 + h, SEAT + z, d == 3 ? LIGHT : GLASS);
                }
            }
        }
    }

    private void door(int y0) {
        for (int z = SEAT + 10; z <= SEAT + 26; z++) for (int x = -8; x <= 8; x++) {
            double in = 11 * Math.sqrt(Math.max(0, 1 - Math.pow(x / 4.8, 2))), out = 13.5 * Math.sqrt(Math.max(0, 1 - Math.pow(x / 6.6, 2)));
            for (int h = 1; h <= 14; h++) {
                if (h <= in) m.set(x, y0 + h, z, "air");
                else if (h <= out && z >= SEAT + 14 && z <= SEAT + 18) m.set(x, y0 + h, z, z == SEAT + 18 ? TRIM : "stripped_dark_oak_wood");
            }
            if (Math.abs(x) <= 5) m.set(x, y0, z, Math.abs(x) <= 1 ? TRIM + "[axis=x]" : PATH.at(x, 0, z));
        }
        for (int side : new int[] {-1, 1}) {
            hanging(side * 11, y0 + 17, SEAT + 20, 1, 11, side);
            for (int z = SEAT + 15; z < SEAT + 20; z++) m.set(side * 11, y0 + 18, z, TRIM + "[axis=z]");
            spot(Use.GUARD, side * 5, y0 + 1, SEAT + 23, 0);
            spot(Use.BANNER, side * 11, y0 + 17, SEAT + 21, 0);
        }
        spot(Use.FLAG, 0, y0 + 42, SEAT + 20, 0);
    }

    /** A cloth with a leaf on it. */
    private void hanging(int x, int top, int z, int half, int long_, int i) {
        String c = cloth(i) + "_wool", mark = c.startsWith("white") || c.startsWith("lime") ? "green_wool" : "white_wool";
        for (int a = -half; a <= half; a++) {
            m.set(x + a, top + 1, z, TRIM + "[axis=x]");
            for (int d = 0; d < long_ - (Math.floorMod(a, 2) == 0 ? 0 : 1); d++) {
                double w = half > 1 ? 1.6 * Math.sin(Math.PI * (d - 1) / 6.0) : -1;
                m.set(x + a, top - d, z, d >= 1 && d <= 7 && Math.abs(a) <= w || half > 1 && a == 0 && d > 6 && d < 9 ? mark : c);
            }
        }
    }

    private void seatInside(int y0) {
        // The rings of the wood are its floor.
        for (int x = -13; x <= 13; x++) for (int z = -13; z <= 13; z++) {
            double d = Math.hypot(x, z);
            if (d > 13.4) continue;
            boolean way = Math.abs(x) <= 2 && z > 0;
            m.set(x, y0, SEAT + z, way ? "moss_block" : Math.round(d) % 4 == 0 ? "stripped_dark_oak_wood" : Math.round(d) == 10 && (x + z) % 2 == 0 ? LIGHT : "stripped_oak_wood");
            if (way && z < 10 && z > 2) m.set(x, y0 + 1, SEAT + z, Math.abs(x) == 2 ? cloth(0) + "_carpet" : "moss_carpet");
        }
        // The heartwood is pale: the inside of the trunk shows it, and takes the light.
        for (int x = -16; x <= 16; x++) for (int z = -16; z <= 16; z++) for (int h = 1; h <= 26; h++) {
            double d = Math.hypot(x, z);
            String b = m.get(x, y0 + h, SEAT + z);
            if (d < 9 && h < 22 || b == null || !b.endsWith("_wood")) continue;
            int in = (int) Math.round(x * (1 - 1.5 / d)), on = (int) Math.round(z * (1 - 1.5 / d));
            if (m.empty(in, y0 + h, SEAT + on)) m.set(x, y0 + h, SEAT + z, "packed_mud");
        }
        // Roots come down the inside of the wall and part again at the floor.
        for (int i = 0; i < 9; i++) {
            double a = Math.toRadians(-60 + i * 37.5 - 90 - 60 + 22), c = Math.cos(a), s = Math.sin(a);
            if (s > .8 && Math.abs(c) < .55) continue;
            limb(new double[] {c * 7, y0 + 21, SEAT + s * 7}, new double[] {c * 14, y0 + 13, SEAT + s * 14}, new double[] {c * 12.4, y0 + 1, SEAT + s * 12.4}, .7, 1.1, (x, y, z) -> "stripped_dark_oak_wood");
        }
        // The seat has grown: a low rise of moss, and a bough bent round whoever sits there, with the light behind them.
        for (int i = 0; i < 2; i++) for (int x = -8; x <= 8; x++) for (int z = -13; z <= -3; z++) {
            double d = Math.hypot(x, z + 11);
            if (Math.hypot(x, z) < 12.7 && d < 7.6 - i * 2) m.set(x, y0 + 1 + i, SEAT + z, d > 6.7 - i * 2 ? "moss_block" : EARTH.at(x, 1, z));
        }
        for (int h = 3; h <= 16; h++) for (int x = -5; x <= 5; x++) {
            double w = 4.6 * Math.sin(Math.PI * (h - 1) / 17.0);
            if (Math.abs(x) <= w) m.set(x, y0 + h, SEAT - 12, Math.abs(x) > w - 1.2 ? TRIM : (x + h) % 4 == 0 ? GLASS : LIGHT);
        }
        for (int side : new int[] {-1, 1}) limb(new double[] {side * 2.5, y0 + 3, SEAT - 10}, new double[] {side * 6, y0 + 8, SEAT - 10}, new double[] {side * .5, y0 + 12, SEAT - 9}, 1, .6, BARK);
        m.box(-1, y0 + 3, SEAT - 10, 1, y0 + 5, SEAT - 10, "dark_oak_wood");
        m.set(0, y0 + 4, SEAT - 10, cloth(0) + "_wool");
        m.set(0, y0 + 5, SEAT - 10, cloth(0) + "_wool");
        // Beds of what they tend, along both walls; and a spring.
        for (int side : new int[] {-1, 1}) for (int z = -5; z <= 6; z++) {
            int x = side * 11;
            if (Math.hypot(x, z) > 12.6 || side > 0 && z > 0) continue;
            m.set(x, y0 + 1, SEAT + z, "moss_block");
            m.set(x, y0 + 2, SEAT + z, z % 3 == 0 ? "azalea" : z % 3 == 1 ? "fern" : "flowering_azalea");
        }
        // The board is a disc of dark glass in a frame of root: each ship that is out glows on it.
        for (int z = 2; z <= 8; z++) for (int h = 1; h <= 7; h++) {
            double d = Math.hypot(z - 5, h - 4);
            if (d > 3.5) continue;
            m.set(9, y0 + h, SEAT + z, d > 2.6 ? TRIM : "black_concrete");
            if (d <= 2.6 && Mason.chance(z, h, 5, 50) < .4) m.set(8, y0 + h, SEAT + z, "end_rod[facing=west]");
        }
        for (int i = 0; i < 12; i++) {
            double far = i < 7 ? 5 : 9, turn = i < 7 ? i * .9 : i * 1.25;
            int x = (int) Math.round(Math.cos(turn) * far), z = SEAT + (int) Math.round(Math.sin(turn) * far), low = y0 + 9 + i * 3 % 6;
            for (int y = low; y <= y0 + 22 && m.empty(x, y, z); y++) m.set(x, y, z, y == low ? LIGHT : "chain");
        }
        spot(Use.LEADER, 0, y0 + 3, SEAT - 8, 0);
        spot(Use.BOARD, 6, y0 + 1, SEAT + 5, 270);
        for (int side : new int[] {-1, 1}) spot(Use.PERSON, side * 8, y0 + 1, SEAT - 1, side < 0 ? 270 : 90);
    }

    // ---- the Garden ------------------------------------------------------------------------------------------------------------------------

    /** A cage of living wood 44 across and 24 high, open to the wind, with eight beds round one tall flower. */
    private void garden() {
        String light = won() ? "moss_block" : LIGHT;
        String[][] bed = {{"warped_nylium", "warped_fungus", "warped_roots", "warped_stem"}, {"sand", "dead_bush", "cactus", "sandstone"}, {"moss_block", "azalea", "flowering_azalea", "oak_log"},
                {"snow_block", "white_tulip", "azure_bluet", "spruce_log"}, {"crimson_nylium", "crimson_fungus", "crimson_roots", "crimson_stem"}, {"mycelium", "red_mushroom", "brown_mushroom", "mushroom_stem"},
                {"mud", "fern", "blue_orchid", "mangrove_log"}, {"end_stone", "allium", "air", "purpur_pillar"}};
        for (int x = -22; x <= 22; x++) for (int z = -22; z <= 22; z++) {
            double d = Math.hypot(x, z), a = (Math.toDegrees(Math.atan2(z, x)) + 720) % 360;
            if (d > 21.6) continue;
            int k = (int) (a / 45) % 8;
            double off = Math.min(a % 45, 45 - a % 45);
            boolean path = d < 6.5 || d > 18.5 || off * d * Math.PI / 180 < 1.6 || Math.abs(d - 12.5) < .8;
            for (int y = 1; y <= 6; y++) m.set(GX + x, y, GZ + z, "air");
            if (path) {
                m.set(GX + x, 0, GZ + z, d < 4 ? "water" : d < 5 ? "mossy_cobblestone" : Math.round(d) == 18 && Math.round(a) % 9 == 0 ? light : PATH.at(x, 0, z));
                if (d < 4) m.set(GX + x, -1, GZ + z, light);
                continue;
            }
            m.set(GX + x, 0, GZ + z, bed[k][0]);
            if (bed[k][0].equals("sand")) m.set(GX + x, -1, GZ + z, "sandstone");
            double r = Mason.chance(x, 1, z, 51);
            String on = r < .22 ? bed[k][1] : r < .4 ? bed[k][2] : null;
            if (on != null && on.equals("cactus") && Math.floorMod(x, 3) + Math.floorMod(z, 3) != 0) on = "dead_bush";
            if (on != null) m.set(GX + x, 1, GZ + z, on);
        }
        // One tall thing grows in the middle of each bed.
        for (int k = 0; k < 8; k++) {
            double a = Math.toRadians(45 * k + 22.5);
            int x = GX + (int) Math.round(Math.cos(a) * 15.5), z = GZ + (int) Math.round(Math.sin(a) * 15.5);
            String[] cap = {"warped_wart_block", "", "azalea_leaves[persistent=true]", "spruce_leaves[persistent=true]", "nether_wart_block", "red_mushroom_block", "mangrove_leaves[persistent=true]", "purple_stained_glass"};
            int high = 6 + k * 3 % 4;
            for (int y = 1; y <= high; y++) m.set(x, y, z, k == 1 ? "sandstone_wall" : bed[k][3]);
            if (k == 1) {
                for (int[] c : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) m.set(x + c[0], high, z + c[1], "sandstone_slab");
                continue;
            }
            String top = cap[k];
            ball(x, high, z, 3.2, 2.4, 3.2, (px, py, pz, far) -> {
                if (py >= high - 1 && far > .4 && m.empty(px, py, pz)) m.set(px, py, pz, Mason.chance(px, py, pz, 52) < .07 && !won() ? LIGHT : top);
            });
        }
        // The flower: a stem from the water, five broad leaves, and a cup of light.
        limb(new double[] {GX, 0, GZ}, new double[] {GX + 2, 6, GZ}, new double[] {GX, 13, GZ}, 1.1, .8, (x, y, z) -> "moss_block");
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3, c = Math.cos(a), s = Math.sin(a);
            limb(new double[] {GX + c, 12, GZ + s}, new double[] {GX + c * 5, 13, GZ + s * 5}, new double[] {GX + c * 5.5, 18, GZ + s * 5.5}, 1.1, .7, (x, y, z) -> cloth(0) + "_concrete");
        }
        ball(GX, 14.5, GZ, 2.2, 2, 2.2, (x, y, z, far) -> m.set(x, y, z, light));
        // The cage: twelve ribs that cross as they climb, three hoops, and leaves where they meet the ground.
        for (int i = 0; i < 24; i++) {
            double way = i % 2 == 0 ? 1 : -1, a0 = Math.toRadians(i / 2 * 30);
            for (double t = 0; t <= 1; t += .004) {
                double el = t * Math.PI / 2, a = a0 + way * t * Math.toRadians(75), r = 21.4 * Math.cos(el);
                int x = GX + (int) Math.round(Math.cos(a) * r), y = (int) Math.round(Math.sin(el) * 32) + 1, z = GZ + (int) Math.round(Math.sin(a) * r);
                if (y < 8 && (Math.abs(z - GZ) < 4 && x > GX || Math.abs(x - GX) < 3)) continue;
                m.set(x, y, z, BOUGH);
                if (t < .5) m.set(x, y + 1, z, BOUGH);
            }
        }
        for (int y : new int[] {11, 21}) {
            double r = 21.4 * Math.cos(Math.asin((y - 1) / 32.0));
            m.ring(GX, GZ, r - .7, r + .6, y, y, (a, b, c) -> TRIM);
        }
        m.ring(GX, GZ, 0, 3, 33, 33, BOUGH);
        // The boughs are in blossom where they cross, most of all at the top: this is seen from the air before anything but the tree.
        for (int i = 0; i < 30; i++) {
            double h = i < 10 ? 32.5 : i < 20 ? 27 : 21, r = 21.4 * Math.cos(Math.asin(Math.min(1, (h - 1) / 32.0))) + (i < 10 ? 2.5 : 0), a = i * Math.PI / 5 + (i < 20 ? 0 : .3);
            ball(GX + Math.cos(a) * r, h, GZ + Math.sin(a) * r, 2.6, 1.7, 2.6, (x, y, z, far) -> {
                if (m.empty(x, y, z) && Mason.chance(x, y, z, 64) < .8) m.set(x, y, z, won() ? "dead_brain_coral_block" : "cherry_leaves[persistent=true]");
            });
        }
        for (int i = 0; i < 26; i++) {
            double a = i * 2.4;
            int x = GX + (int) Math.round(Math.cos(a) * 20.5), z = GZ + (int) Math.round(Math.sin(a) * 20.5);
            if (Math.abs(z - GZ) < 6 && x > GX || Math.abs(x - GX) < 5) continue;
            crown(x, 3 + i % 3, z, 2.6, 2.4);
        }
        // Its way in comes straight off the main way, over the stream.
        for (int x = GX + 19; x <= -7; x++) for (int z = GZ - 2; z <= GZ + 2; z++) m.set(x, 0, z, Math.abs(z - GZ) == 2 ? BARK.at(x, 0, z) : PATH.at(x, 0, z));
        for (int side : new int[] {-1, 1}) limb(new double[] {GX + 22, 0, GZ + side * 5}, new double[] {GX + 22, 9, GZ + side * 5}, new double[] {GX + 22, 9.5, GZ}, 1.2, .8, (x, y, z) -> TRIM);
        spot(Use.KEEPER, GX + 6, 1, GZ, 270);
        spot(Use.PERSON, GX - 12, 1, GZ - 2, 90);
        spot(Use.PERSON, GX + 2, 1, GZ + 12, 180);
        spot(Use.PERSON, GX + 1, 1, GZ - 12, 0);
    }

    // ---- where people live, trade and meet -----------------------------------------------------------------------------------------------------

    /**
     * A round house: mud walls that lean out a little, under a cap that is a hill of its own.
     *
     * @param dir which way its door faces: 0 east, 1 south, 2 west, 3 north
     */
    private void pod(int cx, int y0, int cz, double r, int dir, String door, Mix cap, int n) {
        int high = 4, w = (int) Math.ceil(r) + 2;
        int[] f = {dir == 0 ? 1 : dir == 2 ? -1 : 0, dir == 1 ? 1 : dir == 3 ? -1 : 0};
        for (int x = -w; x <= w; x++) for (int z = -w; z <= w; z++) {
            double d = Math.hypot(x, z);
            if (d <= r) m.set(cx + x, y0, cz + z, d > r - 1.1 ? "mud_bricks" : "stripped_oak_wood");
            int along = x * f[0] + z * f[1], across = x * f[1] + z * f[0];
            for (int h = 1; h <= high; h++) {
                double out = r + (h - 1) * .15;
                if (d <= out - 1.1) m.set(cx + x, y0 + h, cz + z, "air");
                else if (d <= out) {
                    boolean way = along > 0 && Math.abs(across) <= 1 && h <= 3, pane = (h == 2 || h == 3) && Math.abs(Math.abs(across) - Math.abs(along)) < 1.2;
                    m.set(cx + x, y0 + h, cz + z, way ? "air" : pane ? GLASS : along > 0 && Math.abs(across) == 2 || h == high ? "stripped_dark_oak_wood" : MUD.at(cx + x, h, cz + z));
                }
            }
            // The cap: a low dome that hangs over the wall by a block and a half.
            double R = r + 1.7, top = d < R ? high + 1 + Math.sqrt(1 - d * d / (R * R)) * (r * .8) : 0;
            for (int h = high; h <= top; h++) {
                if (h == high && d < R - 1.2) continue;
                if (h > high && h < top - 1.6) {
                    if (h < top - 2.4 || d < r - 1) m.set(cx + x, y0 + h, cz + z, "air");
                    else m.set(cx + x, y0 + h, cz + z, cap);
                } else m.set(cx + x, y0 + h, cz + z, cap);
            }
        }
        // Over the door a hood and a cloth, and beside it a light that grew there.
        for (int a = -1; a <= 1; a++) {
            int x = cx + (int) Math.round(f[0] * (r + 1)) + a * f[1], z = cz + (int) Math.round(f[1] * (r + 1)) + a * f[0];
            m.set(x, y0 + 4, z, door + "_wool");
            m.set(x, y0, z, "mossy_cobblestone");
        }
        for (int a = -2; a <= 2; a += 4) {
            int x = cx + (int) Math.round(f[0] * (r + .6)) + a * f[1], z = cz + (int) Math.round(f[1] * (r + .6)) + a * f[0];
            m.set(x, y0 + 1, z, "mushroom_stem");
            m.set(x, y0 + 2, z, a < 0 ? LIGHT : "potted_fern");
        }
    }

    /** What is in a home: a stove, a table, two beds on a loft of moss and something in flower. */
    private void homely(int cx, int y0, int cz, int dir, int n) {
        int fx = dir == 0 ? 1 : dir == 2 ? -1 : 0, fz = dir == 1 ? 1 : dir == 3 ? -1 : 0, sx = fz, sz = fx; // s is to one side
        String in = dir == 0 ? "west" : dir == 1 ? "north" : dir == 2 ? "east" : "south", out = dir == 0 ? "east" : dir == 1 ? "south" : dir == 2 ? "west" : "north";
        for (int s = -1; s <= 1; s += 2) {
            m.set(cx - 3 * fx + s * sx, y0 + 1, cz - 3 * fz + s * sz, own + "_bed[part=head,facing=" + in + "]");
            m.set(cx - 2 * fx + s * sx, y0 + 1, cz - 2 * fz + s * sz, own + "_bed[part=foot,facing=" + in + "]");
        }
        m.set(cx - 3 * fx, y0 + 1, cz - 3 * fz, "barrel[facing=up]");
        m.set(cx - 3 * fx, y0 + 2, cz - 3 * fz, n % 2 == 0 ? "potted_blue_orchid" : "potted_azalea_bush");
        m.set(cx + 3 * sx, y0 + 1, cz + 3 * sz, "smoker[facing=" + out + ",lit=true]");
        m.set(cx + 3 * sx + fx, y0 + 1, cz + 3 * sz + fz, "composter");
        m.set(cx - 3 * sx, y0 + 1, cz - 3 * sz, "dark_oak_slab[type=top]");
        m.set(cx - 3 * sx, y0 + 2, cz - 3 * sz, "candle[candles=3,lit=true]");
        m.set(cx - 3 * sx + fx, y0 + 1, cz - 3 * sz + fz, "barrel[facing=up]");
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (m.empty(cx + x, y0 + 1, cz + z)) m.set(cx + x, y0 + 1, cz + z, (x + z) % 2 == 0 ? own + "_carpet" : "moss_carpet");
        m.set(cx, y0 + 6, cz, LIGHT);
    }

    private static final Mix GREEN = (x, y, z) -> Mason.chance(x, y, z, 53) < .8 ? "moss_block" : "azalea_leaves[persistent=true]";
    private static final Mix BROWN = (x, y, z) -> "nether_bricks";

    private void homes() {
        int n = 0;
        int[][] at = {{-68, 20, 0}, {-59, 35, 3}, {-70, 6, 0}, {-73, -8, 0}, {-72, -24, 0}, {-60, -42, 1}, {-46, -44, 1}, {-71, -44, 0}, {-58, -58, 0}, {-46, -66, 1},
                {60, 4, 2}, {72, -6, 2}, {62, -20, 2}, {46, -46, 1}, {58, -44, 1}, {72, -34, 2}, {47, -66, 1}, {26, 4, 2}};
        for (int[] h : at) {
            pod(h[0], 0, h[1], 5 + n % 2 * .6, h[2], cloth(n), n % 3 == 1 ? BROWN : GREEN, n);
            homely(h[0], 0, h[1], h[2], n);
            n++;
        }
    }

    /** Three old trees east of the way, with houses in them, a stair round each trunk and bridges from one to the next. */
    private void treeHomes() {
        int[][] at = {{26, -14, 13}, {47, -4, 16}, {48, -29, 19}};
        for (int[] t : at) {
            int x = t[0], z = t[1], y = t[2];
            limb(new double[] {x, 0, z}, new double[] {x + 1, y, z}, new double[] {x, y + 15, z}, 3.4, 1.8, BARK);
            for (int i = 0; i < 6; i++) {
                double a = i * Math.PI / 3 + .4;
                limb(new double[] {x, 3, z}, new double[] {x + Math.cos(a) * 4, 2, z + Math.sin(a) * 4}, new double[] {x + Math.cos(a) * 6.5, 0, z + Math.sin(a) * 6.5}, 1.4, .7, BARK);
                limb(new double[] {x, y - 6, z}, new double[] {x + Math.cos(a) * 5, y - 4, z + Math.sin(a) * 5}, new double[] {x + Math.cos(a) * 7, y - 1, z + Math.sin(a) * 7}, 1, .7, BARK);
            }
            // The floor round it, a rail, and three sides of a house under a cap.
            m.ring(x, z, 3.2, 8.4, y, y, (a, b, c) -> "dark_oak_planks");
            m.ring(x, z, 7.6, 8.4, y + 1, y + 1, (a, b, c) -> "dark_oak_fence");
            for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) {
                double d = Math.hypot(dx, dz), a = (Math.toDegrees(Math.atan2(dz, dx)) + 360) % 360;
                if (d < 9) {
                    double cap = 5 + Math.sqrt(Math.max(0, 1 - d * d / 81)) * 3.4;
                    if (d < 8.6) for (int h = (int) cap; h <= cap + 1; h++) if (m.empty(x + dx, y + h, z + dz)) m.set(x + dx, y + h, z + dz, GREEN);
                }
                if (d > 5.4 && d <= 6.4 && a > 100 && a < 350) for (int h = 1; h <= 5; h++) if (!(a > 215 && a < 235 && h < 4)) m.set(x + dx, y + h, z + dz, h == 2 || h == 3 ? (int) a / 12 % 3 == 0 ? GLASS : MUD.at(dx, h, dz) : MUD.at(dx, h, dz));
            }
            m.set(x + 4, y + 1, z - 3, "barrel[facing=up]");
            m.set(x - 4, y + 1, z - 2, own + "_bed[part=foot,facing=west]");
            m.set(x - 5, y + 1, z - 2, own + "_bed[part=head,facing=west]");
            m.set(x - 4, y + 1, z + 1, "smoker[facing=east,lit=true]");
            for (int i = 0; i < 4; i++) m.set(x + (i < 2 ? -3 : 3), y + 5, z + (i % 2 == 0 ? -3 : 3), LIGHT);
            // The stair: planks on brackets, wound round the trunk.
            for (int i = 0; i < y * 5; i++) {
                double h = i / 5.0, turn = h * .42;
                for (double r = 4.2; r <= 6; r += .6) {
                    int sx = x + (int) Math.round(Math.cos(turn) * r), sz = z + (int) Math.round(Math.sin(turn) * r), sy = (int) Math.floor(h) + 1;
                    if (sy > y) continue;
                    m.set(sx, sy, sz, "dark_oak_slab[type=top]");
                    for (int up = 1; up <= 3; up++) if (sy + up <= y + 2) m.set(sx, sy + up, sz, "air");
                }
            }
            crown(x, y + 17, z, 11, 6);
            crown(x + 7, y + 13, z + 5, 7, 4);
            crown(x - 7, y + 14, z - 4, 7.5, 4);
        }
        bridge(new int[] {26, 13, -14}, new int[] {47, 16, -4});
        bridge(new int[] {47, 16, -4}, new int[] {48, 19, -29});
    }

    /** A bridge of planks that sags between two trees. */
    private void bridge(int[] a, int[] b) {
        double len = Math.hypot(b[0] - a[0], b[2] - a[2]), ux = (b[0] - a[0]) / len, uz = (b[2] - a[2]) / len;
        for (double t = 8; t <= len - 8; t += .4) {
            double k = t / len;
            int y = (int) Math.round(a[1] + (b[1] - a[1]) * k - 1.6 * Math.sin(Math.PI * (t - 8) / (len - 16)));
            for (double o = -2; o <= 2; o += .5) {
                int x = (int) Math.round(a[0] + ux * t - uz * o), z = (int) Math.round(a[2] + uz * t + ux * o);
                m.set(x, y, z, "dark_oak_planks");
                boolean rail = Math.abs(o) == 2;
                m.set(x, y + 1, z, rail ? "dark_oak_fence" : "air");
                if (!rail) m.set(x, y + 2, z, "air");
            }
        }
    }

    /** A market under great mushrooms, round a pond. */
    private void exchange() {
        for (int x = -51; x <= -11; x++) for (int z = 15; z <= 44; z++) {
            double d = Math.hypot((x + 31) / 1.35, z - 29.5);
            if (d < 14.5) m.set(x, 0, z, d < 4 ? "water" : d < 5 ? "mossy_cobblestone" : PATH.at(x, 0, z));
            if (d < 4) m.set(x, -1, z, d < 2 ? LIGHT : "clay");
        }
        for (int x = -14; x <= -7; x++) for (int z = 27; z <= 32; z++) m.set(x, 0, z, PATH);
        String[][] ware = {{"melon", "pumpkin"}, {"honeycomb_block", "honey_block"}, {"warped_wart_block", "sponge"}, {"hay_block", "dried_kelp_block"}, {"amethyst_block", "bone_block"}, {"purple_wool", "cyan_wool"}};
        for (int i = 0; i < 6; i++) {
            double a = Math.toRadians(30 + i * 60);
            int x = -31 + (int) Math.round(Math.cos(a) * 14.5), z = 29 + (int) Math.round(Math.sin(a) * 10.5), high = 6 + i * 5 % 4;
            // Each keeps shop round the stem of one, under its cap.
            limb(new double[] {x, 0, z}, new double[] {x + 1, high * .5, z}, new double[] {x, high, z}, 1.3, 1, (px, py, pz) -> "mushroom_stem");
            double r = 5.4;
            ball(x, high, z, r, 3.4, r, (px, py, pz, far) -> {
                if (py >= high && far > .62) m.set(px, py, pz, Mason.chance(px, py, pz, 55) < .1 ? "mushroom_stem" : "brown_mushroom_block");
            });
            for (int k = 0; k < 4; k++) m.set(x + (k == 0 ? 2 : k == 1 ? -2 : 0), high - 1, z + (k == 2 ? 2 : k == 3 ? -2 : 0), LIGHT);
            for (int k = 0; k < 8; k++) {
                int sx = x + (int) Math.round(Math.cos(k * Math.PI / 4) * 3), sz = z + (int) Math.round(Math.sin(k * Math.PI / 4) * 3);
                if (k == 2 || k == 6) continue;
                m.set(sx, 1, sz, k % 3 == 0 ? "barrel[facing=up]" : ware[i][k % 2]);
                if (k % 4 == 1) m.set(sx, 2, sz, "potted_fern");
            }
        }
        m.box(-34, 1, 37, -29, 1, 37, TRIM + "[axis=x]");
        m.set(-34, 2, 37, LIGHT);
        m.set(-30, 2, 37, "potted_azalea_bush");
        spot(Use.KEEPER, -32, 1, 39, 180);
        spot(Use.PERSON, -23, 1, 29, 90);
        spot(Use.PERSON, -38, 1, 25, 0);
    }

    /** Envoys' Row: eight round houses, each with its own people's cloth over the door. */
    private void row() {
        for (int x = 7; x <= 56; x++) for (int z = 26; z <= 32; z++) m.set(x, 0, z, z == 26 || z == 32 ? Math.floorMod(x, 9) == 0 ? LIGHT : "mossy_cobblestone" : PATH.at(x, 0, z));
        for (int i = 0; i < 8; i++) {
            boolean north = i % 2 == 0;
            int x = 17 + i / 2 * 12, z = north ? 20 : 38;
            pod(x, 0, z, 5, north ? 1 : 3, GUESTS[i], north ? GREEN : BROWN, i);
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (Math.abs(dx) + Math.abs(dz) < 4) m.set(x + dx, 1, z + dz, GUESTS[i] + "_carpet");
            int back = north ? -1 : 1;
            for (int dx = -1; dx <= 1; dx++) m.set(x + dx, 1, z + back * 3, "dark_oak_slab[type=top]");
            m.set(x - 1, 2, z + back * 3, "candle[candles=3,lit=true]");
            m.set(x + 3, 1, z, "barrel[facing=up]");
            m.set(x - 3, 1, z, "bookshelf");
            m.set(x, 6, z, LIGHT);
            spot(Use.ENVOY, x, 1, z, north ? 0 : 180);
        }
        for (int x = 59; x <= 72; x++) for (int z = 14; z <= 28; z++) {
            boolean edge = x == 59 || x == 72 || z == 14 || z == 28;
            m.set(x, 0, z, edge ? "mossy_cobblestone" : "moss_block");
            if (edge && !(z == 28 && x < 66)) m.set(x, 1, z, "mossy_cobblestone_wall");
        }
        for (int x = 55; x <= 65; x++) for (int z = 28; z <= 32; z++) if (z > 28 || x > 59) m.set(x, 0, z, PATH);
        spot(Use.KEEPER, 11, 1, 29, 90);
        spot(Use.EMBASSY, 65, 1, 21, 0);
    }

    // ---- the forest's edge: berths, the Yard, the gate and the field --------------------------------------------------------------------------------

    /** The first trees of the forest stand between the berths, and their crowns are the roof over them. */
    private void berths() {
        int[] at = {-31, -61, 61, 31};
        for (int n = 0; n < 4; n++) {
            int cx = at[n];
            for (int x = cx - 12; x <= cx + 12; x++) for (int z = 49; z <= FRONT; z++) {
                boolean rim = Math.abs(x - cx) == 12;
                m.set(x, 0, z, rim ? Math.floorMod(z, 6) == 0 ? LIGHT : BARK.at(x, 0, z) : Math.floorMod(z, 6) == 0 ? "stripped_dark_oak_wood[axis=x]" : PATH.at(x, 0, z));
            }
            if (n < 3) {
                spot(Use.WAITING, cx, 1, 65, 0);
                for (int side : new int[] {-1, 1}) for (int z = 53; z < 76; z += 9) {
                    m.set(cx + side * 10, 1, z, "barrel[facing=up]");
                    m.set(cx + side * 10, 1, z + 1, COPPER);
                    m.set(cx + side * 10, 2, z + 1, "potted_fern");
                }
            }
        }
        for (int side : new int[] {-1, 1}) for (int[] t : new int[][] {{15, 74}, {15, 55}, {46, 74}, {46, 55}, {77, 74}, {77, 55}}) {
            int x = side * t[0], z = t[1], high = t[0] == 15 ? 26 : 21;
            double r = t[0] == 15 ? 2.6 : 2.1;
            limb(new double[] {x, 0, z}, new double[] {x, high * .6, z}, new double[] {x + side, high, z}, r, 1.4, BARK);
            for (int i = 0; i < 5; i++) {
                double a = i * Math.PI * .4 + t[1];
                limb(new double[] {x, 3, z}, new double[] {x + Math.cos(a) * 2.6, 2, z + Math.sin(a) * 2.6}, new double[] {x + Math.cos(a) * 4, 0, z + Math.sin(a) * 4}, 1.1, .6, BARK);
            }
            if (t[0] > 15) for (int way : new int[] {-1, 1}) limb(new double[] {x, 11, z}, new double[] {x + way * 5, 16, z}, new double[] {x + way * 13, 17, z}, 1.4, .7, BARK);
            else limb(new double[] {x, 11, z}, new double[] {x + side * 5, 16, z}, new double[] {x + side * 14, 17, z}, 1.4, .7, BARK);
        }
        // Their crowns, kept off the main way so that the Seat is seen down it.
        for (int side : new int[] {-1, 1}) for (int[] c : new int[][] {{22, 76, 24, 9}, {23, 54, 25, 10}, {36, 65, 21, 11}, {46, 75, 23, 10}, {46, 54, 24, 11}, {60, 65, 21, 11}, {71, 74, 23, 9}, {70, 55, 24, 10}})
            crown(side * c[0], c[2] - (c[0] == 36 || c[0] == 60 ? 1 : 0), c[1], c[3] + (side + c[0]) % 2, 6);
        // Under them hang lights.
        for (int side : new int[] {-1, 1}) for (int i = 0; i < 18; i++) {
            int x = side * (22 + i * 13 % 54), z = 52 + i * 7 % 26, y = 14;
            while (y < 26 && m.empty(x, y, z)) y++;
            if (y < 26 && y > 14) for (int d = 1; d <= 2; d++) m.set(x, y - d, z, d == 2 ? LIGHT : "chain");
        }
        gate();
        yard(31);
        if (attacked()) for (int cx : at) thorns(cx - 13, cx + 13, 14);
    }

    /** What shuts a way when they are attacked: roots grown across it, thick with thorns. */
    private void thorns(int x0, int x1, int high) {
        for (int x = x0; x <= x1; x++) for (int y = 1; y <= high; y++) for (int z = 77; z <= 78; z++) {
            double a = Math.sin(x * .55 + y * .4), b = Math.sin(x * .4 - y * .6 + 2);
            if (!m.empty(x, y, z)) continue;
            m.set(x, y, z, Math.abs(a) < .35 || Math.abs(b) < .35 ? BARK.at(x, y, z) : z == 77 ? "mangrove_roots" : y % 4 == 1 && x % 3 == 0 ? "dark_oak_fence" : "mangrove_roots");
        }
    }

    /** Two of the trees lean together over the way in, and their cloths hang from where they meet. */
    private void gate() {
        for (int side : new int[] {-1, 1}) {
            limb(new double[] {side * 15, 6, 76}, new double[] {side * 13, 19, 77}, new double[] {0, 19.5, 77}, 1.9, 1, BARK);
            limb(new double[] {side * 15, 3, 76}, new double[] {side * 9, 15, 78}, new double[] {side * 3, 18, 78}, .9, .6, (x, y, z) -> TRIM);
            hanging(side * 6, 14, 78, 2, 9, side);
            m.box(side * 6, 16, 78, side * 6, 17, 78, "chain");
            spot(Use.GUARD, side * 7, 1, FRONT + 4, 0);
        }
        for (int d = 1; d <= 3; d++) m.set(0, 18 - d, 77, d == 3 ? LIGHT : "chain");
        if (attacked()) thorns(-13, 13, 13);
    }

    /** The Yard: a hull half grown on its frame, and benches between the roots. */
    private void yard(int cx) {
        for (int z = 53; z <= 69; z++) {
            double w = 3.8 * Math.sin(Math.PI * (z - 51) / 21.0);
            m.set(cx + 1, 3, z, "stripped_oak_wood[axis=z]");
            for (int k = 0; k <= 18; k++) {
                double a = Math.PI * 1.5 * k / 18 - Math.PI / 4;
                int x = cx + 1 + (int) Math.round(Math.cos(a) * w), y = 5 + (int) Math.round(Math.sin(a) * w);
                if (z % 4 == 0) m.set(x, y, z, "stripped_oak_wood");
                else if (z < 62) m.set(x, y, z, k == 9 ? GLASS : z % 4 == 2 ? COPPER : PLATE);
            }
            if (z % 6 == 0) for (int side : new int[] {-1, 1}) m.box(cx + 1 + side * 3, 1, z, cx + 1 + side * 3, 3, z, "dark_oak_fence");
        }
        for (int z = 54; z <= 74; z += 7) {
            m.set(cx + 10, 1, z, "smithing_table");
            m.set(cx + 10, 1, z + 1, "blast_furnace[facing=west,lit=true]");
            m.set(cx + 10, 1, z + 2, "barrel[facing=west]");
            m.set(cx + 10, 2, z + 2, LIGHT);
        }
        for (int z = 67; z <= 72; z++) m.set(cx - 8, 1, z, TRIM + "[axis=z]");
        m.set(cx - 8, 2, 68, LIGHT);
        for (int x = 7; x <= cx - 12; x++) for (int z = 62; z <= 66; z++) m.set(x, 0, z, PATH);
        spot(Use.KEEPER, cx - 10, 1, 70, 270);
        spot(Use.PERSON, cx - 5, 1, 58, 270);
        spot(Use.PERSON, cx + 7, 1, 64, 90);
    }

    /** Four clearings to land in. */
    private void field() {
        for (int cx : new int[] {-61, -24, 24, 61}) {
            for (int x = cx - 17; x <= cx + 17; x++) for (int z = 84; z <= 143; z++) {
                if (Math.abs(x) < 7) continue;
                double r = Math.hypot(x - cx, z - 114), q = Math.pow(Math.pow(Math.abs(x - cx) / 17.5, 4) + Math.pow(Math.abs(z - 113.5) / 30, 4), .25);
                String b = q > 1 ? null : q > .94 ? (x + z) % 5 == 0 ? LIGHT : "mossy_cobblestone" : r > 10.5 && r < 12.5 ? TRIM : r < 3 ? COPPER : Math.abs(x - cx) < 1 && r > 14 ? TRIM + "[axis=z]" : PATH.at(x, 0, z);
                if (b != null) m.set(x, 0, z, b);
            }
            spot(Use.PAD, cx, 1, 114, 180);
            m.set(cx + 6, 1, 82, "barrel[facing=up]");
            m.set(cx + 7, 1, 82, "composter");
            m.set(cx - 6, 1, 82, "water_cauldron[level=3]");
        }
        for (int side : new int[] {-1, 1}) for (int z = 88; z <= 140; z += 13) {
            // A bent bough on each side, with a cloth and a light on its end.
            int x = side * 8;
            limb(new double[] {x, 0, z}, new double[] {x, 10, z}, new double[] {side * 4.5, 11.5, z}, .8, .5, BARK);
            for (int y = 5; y <= 10; y++) m.set(side * 6, y, z, cloth(z / 13) + "_wool");
            m.set(side * 5, 10, z, LIGHT);
        }
        m.box(8, 1, 83, 10, 1, 83, TRIM + "[axis=x]");
        m.set(8, 2, 83, LIGHT);
        spot(Use.KEEPER, 9, 1, 85, 0);
    }

    /** Wherever nothing else stands, and only on open earth, the forest: thick at the edges and thin toward the middle. */
    private void forest() {
        for (int gx = -84; gx <= 84; gx += 5) for (int gz = -84; gz <= 80; gz += 5) {
            int x = Math.clamp(gx + (int) (Mason.chance(gx, 1, gz, 56) * 5) - 2, -84, 84), z = gz + (int) (Mason.chance(gx, 2, gz, 56) * 5) - 2;
            double in = inside(x, z), dice = Mason.chance(gx, 3, gz, 56), size = Mason.chance(gx, 4, gz, 56);
            if (Math.abs(x) < 14 && z > -34) continue;
            // High in the wood, lower toward its edge, and only bushes past it.
            if (in < 3) {
                if (dice < .55 + in / 24 && free(x, z, 0)) crown(x, 1.6, z, 1.6 + size, 1.6 + size * .6);
            } else if (in < 12) {
                if (dice < .9 && free(x, z, 1)) tree(x, z, 5 + (int) (in * .45 + size * 4), 2.8 + size * 1.4);
            } else if (dice < (in < 22 ? .85 : .6) && free(x, z, in < 22 ? 1 : 2)) tree(x, z, (in < 22 ? 11 : 8) + (int) (size * 7), in < 22 ? 4 + size * 1.6 : 3.8);
        }
        for (int x = -EDGE; x <= EDGE; x++) for (int z = -EDGE; z <= FIELD; z++) {
            if (!free(x, z, 0)) continue;
            int y = 1;
            double r = Mason.chance(x, 5, z, 57), big = Mason.chance(x >> 3, 5, z >> 3, 58);
            if (r < .16) m.set(x, y, z, big < .3 ? "fern" : "short_grass");
            else if (r < .19) m.set(x, y, z, big < .5 ? "blue_orchid" : "oxeye_daisy");
            else if (r < .2) m.set(x, y, z, "azalea");
        }
    }

    private boolean free(int x, int z, int r) {
        for (int i = x - r; i <= x + r; i++) for (int j = z - r; j <= z + r; j++) {
            String b = m.get(i, 0, j);
            if (b == null || !b.equals("grass_block") && !b.equals("moss_block") && !b.equals("podzol")) return false;
            for (int y = 1; y <= 4; y++) if (!m.empty(i, y, j)) return false;
        }
        return true;
    }

    // ---- guns ---------------------------------------------------------------------------------------------------------------------------

    /** Four thorns: each a bud of old copper on a stalk as high as the trees. */
    private void guns() {
        for (int i = 0; i < 4; i++) {
            int side = i % 2 == 0 ? -1 : 1, x = side * (i < 2 ? 70 : 68), z = i < 2 ? 40 : -63, y = 28;
            limb(new double[] {x, 0, z}, new double[] {x + side * 3, 14, z}, new double[] {x, y, z}, 3.4, 2.4, BARK);
            for (int k = 0; k < 6; k++) {
                double a = k * Math.PI / 3, c = Math.cos(a), s = Math.sin(a);
                limb(new double[] {x, 4, z}, new double[] {x + c * 4, 3, z + s * 4}, new double[] {x + c * 7, 0, z + s * 7}, 1.5, .7, BARK);
                limb(new double[] {x + c * 2, y - 4, z + s * 2}, new double[] {x + c * 6, y - 3, z + s * 6}, new double[] {x + c * 7.5, y + 1, z + s * 7.5}, 1, .6, GREEN);
            }
            m.ring(x, z, 0, 5.2, y, y, (a, b, c) -> "dark_oak_planks");
            thorn(x, y, z, i < 2 ? 1 : -1, guns.contains(i));
            spot(Use.GUN, x, y + 1, z, i < 2 ? 0 : 180);
        }
    }

    private void thorn(int x, int y, int z, int dir, boolean out) {
        for (int d = -7; d <= (out ? 6 : 20); d++) {
            double r = d < 6 ? 3.7 * Math.sqrt(Math.max(.05, 1 - Math.pow((d + 1) / 7.4, 2))) : d < 14 ? 2.1 : 2.1 + (d - 13) * .42;
            int by = y + 6 + (out ? -Math.max(0, d) / 2 : (int) Math.round(d * .42));
            for (int a = -5; a <= 5; a++) for (int b = -5; b <= 5; b++) {
                double e = Math.hypot(a, b);
                if (e > r + .2 || d >= 15 && e < r - 1.1 && d != 17) continue;
                if (out && Mason.chance(x + a, by + b, z + d, 59) < .22) continue;
                boolean seam = Math.abs(a) == Math.abs(b) && d < 6;
                m.set(x + a, by + b, z + dir * d, out ? Mason.chance(a, b, d, 60) < .5 ? "coal_block" : "black_concrete" : d == 6 || d == 12 ? "waxed_weathered_copper" : seam ? "waxed_weathered_copper" : d == 17 && e < r - 1.1 ? LIGHT : d == 20 ? "bone_block" : e > r - 1 && d > -3 && d < 3 && b == 0 ? LIGHT : d < 6 ? PLATE : COPPER);
            }
        }
        // Round the throat stand four thorns, as long as a man, that point where it does.
        if (!out) for (int d = 21; d <= 23; d++) for (int a : new int[] {-1, 1}) for (int b : new int[] {-1, 1}) {
            int w = d < 23 ? 3 : 2, by = y + 6 + (int) Math.round(d * .42);
            m.set(x + a * w, by + b * w, z + dir * d, "bone_block");
            if (d == 21) m.set(x + a * (w + 1), by + b * w, z + dir * d, "bone_block");
        }
        // One light on its back, by which the four can be counted at night.
        if (!out) m.box(x - 1, y + 9, z - dir * 3, x + 1, y + 10, z - dir * 2, LIGHT);
        else {
            smoke(x, y + 9, z);
            smoke(x + 3, y + 2, z + 3);
            smoke(x - 3, y + 2, z - 2);
        }
    }
}
