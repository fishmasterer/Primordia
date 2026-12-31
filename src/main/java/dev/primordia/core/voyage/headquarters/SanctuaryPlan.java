package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.voyage.headquarters.HqPlan.Box;
import dev.primordia.core.voyage.headquarters.HqPlan.Room;
import dev.primordia.core.voyage.headquarters.HqPlan.Use;
import dev.primordia.core.voyage.headquarters.Mason.Mix;

import java.util.List;
import java.util.Set;

/**
 * The capital of a devout empire (docs/headquarters.md, "The Sanctuary"): a hill they built themselves, in three terraces, with one
 * stair up the middle of it and a line of light that runs down that stair from the Seat to the landing field. The Seat is a
 * spire of twelve fins that carries a ring; the Shrine is a flower of stone round a well of light. There is no wall round it.
 *
 * <p>It is white stone, sea-green roofs and a little gold. Its light is cold and even, and the empire's own colour is on cloth.
 */
public final class SanctuaryPlan extends Capital {
    /** How high each terrace lies, and the rows it runs between. The landing field and the ships' houses lie at 0. */
    private static final int L1 = 6, L2 = 12, L3 = 20, S1 = 46, S2 = 13, S3 = -25;
    /** The middle of the Seat and of the Shrine. */
    private static final int SEAT = -56, SHX = -44, SHZ = -6;

    private static final String LIGHT = "sea_lantern", LAMP = "soul_lantern", GOLD = "gold_block", GLASS = "light_blue_stained_glass";
    private static final Mix WALL = (x, y, z) -> {
        double r = Mason.chance(x, y, z, 21);
        return r < .62 ? "calcite" : r < .9 ? "smooth_quartz" : "polished_diorite";
    };
    private static final Mix SMOOTH = (x, y, z) -> "smooth_quartz";
    private static final Mix PILLAR = (x, y, z) -> "quartz_pillar";
    private static final Mix ROOF = (x, y, z) -> Mason.chance(x / 2, y, z / 2, 22) < .72 ? "dark_prismarine" : "prismarine_bricks";
    private static final Mix PAVE = (x, y, z) -> {
        double r = Mason.chance(x, 0, z, 23);
        return r < .5 ? "polished_diorite" : r < .8 ? "polished_andesite" : "smooth_stone";
    };
    private static final Mix FOOT = (x, y, z) -> y % 6 == 5 ? "quartz_bricks" : Mason.chance(x, y, z, 24) < .75 ? "calcite" : "diorite";

    private SanctuaryPlan(HqModels.Dress dress, String other, State state, Set<Integer> gunsOut) {
        super(dress, other, state, gunsOut);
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
        SanctuaryPlan k = new SanctuaryPlan(dress, other, state, gunsOut);
        k.terraces();
        k.gardens();
        k.homes();
        k.seat(L3);
        k.shrine();
        k.cloisterGarden();
        k.exchange();
        k.row();
        k.shipHouses();
        k.gate();
        k.guns();
        k.stair();
        k.field();
        k.alarm(LIGHT, LAMP);
        return new HqPlan(HqKind.Form.CITY, k.m.p, k.spots, List.of(
                new Room(HqPlace.DOCK, new Box(-HALF, 1, FRONT + 1, HALF, 40, FIELD)),
                new Room(HqPlace.SEAT, new Box(-14, L3 + 1, -71, 14, L3 + 23, -39)),
                new Room(HqPlace.EXCHANGE, new Box(-52, L1 + 1, 14, -10, L1 + 16, 45)),
                new Room(HqPlace.YARD, new Box(18, 1, 49, 43, 20, FRONT)),
                new Room(HqPlace.ROW, new Box(10, L1 + 1, 14, 73, L1 + 18, 45)),
                new Room(HqPlace.OWN, new Box(-62, L2 + 1, -24, -26, L2 + 30, 12))), List.of());
    }

    /** The Seat by itself on a low step, for a world where the old city stays: counted from the middle of its own floor, whose ground is y 0. */
    public static CityBuilder.Plan seatAlone(HqModels.Dress dress, String other, State state) {
        SanctuaryPlan k = new SanctuaryPlan(dress, other, state, Set.of());
        k.m.ring(0, SEAT, 0, 26, 0, 0, PAVE);
        k.seat(0);
        return k.m.p;
    }

    /** What the Seat by itself takes up; one walks up to it from the south. */
    public static final Box SEAT_GROUND = new Box(-27, 0, SEAT - 27, 27, 75, SEAT + 27);

    // ---- the hill ----------------------------------------------------------------------------------------------------------

    /** Three terraces, hollow, each with a front of tall niches. */
    private void terraces() {
        for (int x = -HALF; x <= HALF; x++) for (int z = S1 + 1; z <= FRONT; z++) m.set(x, 0, z, PAVE);
        int[][] t = {{L1, S2 + 1, S1, 0}, {L2, S3 + 1, S2, L1}, {L3, -HALF, S3, L2}};
        for (int[] s : t) {
            int top = s[0], z0 = s[1], z1 = s[2], foot = s[3];
            for (int x = -HALF; x <= HALF; x++) for (int z = z0; z <= z1; z++) {
                m.set(x, top, z, PAVE);
                m.set(x, top - 1, z, "diorite");
                // Lit under its floor, where nobody comes, so that nothing breeds there.
                if (top > 6 && Math.floorMod(x, 11) == 5 && Math.floorMod(z, 11) == 5) m.set(x, 1, z, "light[level=15]");
            }
            for (int x = -HALF; x <= HALF; x++) front(x, z1, foot + 1, top, x, true);
            for (int z = z0; z < z1; z++) for (int side : new int[] {-1, 1}) front(side * HALF, z, 1, top, z, false);
            if (z0 == -HALF) for (int x = -HALF; x <= HALF; x++) front(x, -HALF, 1, top, x, true);
        }
    }

    /** One column of a terrace's face, {@code i} along it: a niche with a light in it, or a pier that ends in a pinnacle. */
    private void front(int x, int z, int y0, int top, int i, boolean alongX) {
        int r = Math.floorMod(i, 8), d = Math.min(r, 8 - r), high = top - y0; // a pier at 0
        int in = z == -HALF ? 1 : -1, bx = alongX ? x : x - Integer.signum(x), bz = alongX ? z + in : z;
        for (int y = y0; y <= top; y++) {
            boolean open = d >= 2 && y > y0 && y < top - (d == 2 ? 3 : d == 3 ? 2 : 1);
            m.set(bx, y, bz, open && d == 4 && y == y0 + 2 ? LIGHT : FOOT.at(bx, y, bz));
            m.set(x, y, z, open ? "air" : d == 0 ? "quartz_pillar" : y == top ? "smooth_quartz" : FOOT.at(x, y, z));
        }
        m.set(x, top + 1, z, d == 0 ? "quartz_pillar" : d == 1 ? "smooth_quartz" : "smooth_quartz_slab");
        if (d == 0) {
            m.set(x, top + 2, z, "quartz_pillar");
            m.set(x, top + 3, z, Math.floorMod(i, 16) == 0 ? "end_rod[facing=up]" : "diorite_wall");
        }
    }

    /** The one way up: from the ships' houses to the forecourt of the Seat, 17 wide, with light down the middle of it. */
    private void stair() {
        int[][] flights = {{S1 + 6, 0, L1}, {S2 + 6, L1, L2}, {S3 + 8, L2, L3}};
        for (int[] f : flights) {
            for (int i = 0; i < f[2] - f[1]; i++) for (int x = -8; x <= 8; x++) for (int y = f[1] + 1; y <= f[2] + 6; y++) m.set(x, y, f[0] - i, "air");
            for (int x = -8; x <= 8; x++) for (int y = f[2] + 1; y <= f[2] + 4; y++) m.set(x, y, f[0] - f[2] + f[1], "air");
            m.steps("north", -8, 8, f[0], f[1] + 1, f[2] - f[1], "smooth_quartz_stairs", (x, y, z) -> "calcite");
            for (int i = 0; i < f[2] - f[1]; i++) for (int x = -1; x <= 1; x++) m.set(x, f[1] + 1 + i, f[0] - i, x == 0 ? LIGHT : "prismarine_bricks");
            // Low walls beside it, with a lamp at each end.
            for (int side : new int[] {-1, 1}) {
                for (int i = -1; i <= f[2] - f[1]; i++) for (int y = f[1] + 1; y <= f[1] + 2 + Math.max(0, i); y++) m.set(side * 9, y, f[0] - i, "smooth_quartz");
                for (int[] e : new int[][] {{f[0] + 1, f[1]}, {f[0] - f[2] + f[1], f[2]}}) post(side * 9, e[1] + 1, e[0], 4);
            }
        }
        for (int z = FIELD; z >= SEAT + 18; z--) {
            int y = z > S1 + 6 ? 0 : z > S1 ? -1 : z > S2 + 6 ? L1 : z > S2 ? -1 : z > S3 + 8 ? L2 : z > S3 ? -1 : L3;
            if (y < 0) continue;
            for (int x = -8; x <= 8; x++) {
                int a = Math.abs(x);
                m.set(x, y, z, a == 0 ? LIGHT : a == 1 ? "prismarine_bricks" : a == 8 || a == 2 ? "quartz_bricks" : Math.floorMod(z, 6) == 0 ? "quartz_bricks" : (x + z) % 2 == 0 ? "smooth_quartz" : "polished_diorite");
            }
        }
    }

    /** A slim white post with a lamp on it. */
    private void post(int x, int y, int z, int high) {
        m.set(x, y, z, "chiseled_quartz_block");
        for (int h = 1; h < high; h++) m.set(x, y + h, z, "quartz_pillar");
        m.set(x, y + high, z, LIGHT);
        m.set(x, y + high + 1, z, "smooth_quartz_slab");
    }

    // ---- what grows there ----------------------------------------------------------------------------------------------------

    private void cypress(int x, int y, int z, int high) {
        if (!m.empty(x, y, z)) return;
        for (int h = 0; h < high; h++) {
            double r = h == 0 ? 0 : h < high * .45 ? 1.3 : h < high - 2 ? 1 : 0;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                if (Math.hypot(dx, dz) <= r + .15 && m.empty(x + dx, y + h, z + dz)) m.set(x + dx, y + h, z + dz, "spruce_leaves[persistent=true]");
            if (h < high - 2) m.set(x, y + h, z, "spruce_log");
        }
        m.set(x, y - 1, z, "grass_block");
    }

    private void bed(int x0, int y, int z0, int x1, int z1) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            m.set(x, y, z, "grass_block");
            double r = Mason.chance(x, y, z, 25);
            if (m.empty(x, y + 1, z)) m.set(x, y + 1, z, r < .3 ? "cornflower" : r < .55 ? "white_tulip" : r < .75 ? "azure_bluet" : "short_grass");
        }
    }

    /** Cypresses in pairs beside the way, and beds between them. */
    private void gardens() {
        for (int side : new int[] {-1, 1}) {
            for (int z = 40; z >= 24; z -= 16) cypress(side * 11, L1 + 1, z, 9);
            for (int z = 8; z >= -14; z -= 11) {
                bed(side * 11, L2, z - 3, side * 11, z + 3);
                cypress(side * 11, L2 + 1, z, 10);
            }
            for (int[] at : new int[][] {{29, -44}, {30, -52}, {30, -62}, {28, -71}, {20, -77}, {36, -56}}) cypress(side * at[0], L3 + 1, at[1], 11 + at[0] % 3);
        }
        // The Field of Names: a lamp for each of them who died away from home.
        for (int x = -56; x <= -36; x += 4) for (int z = -76; z <= -58; z += 3) {
            m.set(x, L3 + 1, z, "quartz_pillar");
            m.set(x, L3 + 2, z, (x + z) % 5 == 0 ? "white_candle[lit=true,candles=3]" : LAMP);
            m.set(x + 1, L3, z, "grass_block");
            m.set(x + 1, L3 + 1, z, "cornflower");
        }
        // Over against it an orchard round a pool.
        for (int x = 38; x <= 54; x++) for (int z = -76; z <= -58; z++) {
            double r = Math.hypot(x - 46, (z + 67) * .9);
            if (r < 4) {
                m.set(x, L3, z, "water");
                m.set(x, L3 - 1, z, r < 2 ? LIGHT : "prismarine");
            } else if (r < 5) m.set(x, L3, z, "smooth_quartz");
            else if (r > 6) m.set(x, L3, z, "grass_block");
        }
        for (int[] at : new int[][] {{39, -74}, {53, -74}, {39, -60}, {53, -60}}) blossom(at[0], L3 + 1, at[1]);
    }

    private void blossom(int x, int y, int z) {
        for (int h = 0; h < 4; h++) m.set(x, y + h, z, "birch_log");
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = 0; dy <= 3; dy++)
            if (Math.hypot(Math.hypot(dx, dz), (dy - 1) * 1.4) < 2.9 + Mason.chance(x + dx, dy, z + dz, 26) * .5 && m.empty(x + dx, y + 3 + dy, z + dz))
                m.set(x + dx, y + 3 + dy, z + dz, Mason.chance(x + dx, dy, z + dz, 27) < .3 ? "flowering_azalea_leaves[persistent=true]" : "azalea_leaves[persistent=true]");
    }

    // ---- the Seat --------------------------------------------------------------------------------------------------------------

    /** How far out the spire's fins reach at a height over its floor. */
    private static double reach(int h) {
        return 1.4 + 22 * Math.pow(Math.max(0, 71 - h) / 71.0, 1.6);
    }

    /** The spire: twelve fins from the ground to one point, a room 28 across between them, and the ring it carries. */
    private void seat(int y0) {
        int top = 71;
        for (int h = 1; h <= top; h++) {
            double r = Math.min(17, reach(h) - .9), in = h <= 22 ? Math.min(14.3, r - 2.4) : -1;
            for (int x = -18; x <= 18; x++) for (int z = -18; z <= 18; z++) {
                double d = Math.hypot(x, z);
                if (d > r) continue;
                boolean solid = h > 26 && d < r - 1.6;
                if (d <= in) m.set(x, y0 + h, SEAT + z, "air");
                else if (solid) continue;
                else m.set(x, y0 + h, SEAT + z, h % 12 == 0 ? "quartz_bricks" : h > 48 ? "smooth_quartz" : WALL.at(x, h, z));
            }
        }
        m.ring(0, SEAT, 0, 17, y0, y0, (x, y, z) -> "polished_diorite");
        m.ring(0, SEAT, 0, 12, y0 + 23, y0 + 23, WALL);
        // Tall windows, a pair of panes in each bay, with gold over them.
        for (int k = 0; k < 12; k++) {
            double a = Math.toRadians(k * 30);
            if (k == 3) continue; // the door's bay; south is a quarter turn on from east
            for (int h = 5; h <= 21; h++) for (double r = 11; r <= 17.6; r += .4) for (double o = -.8; o <= .8; o += .4) {
                if (h > 19 && Math.abs(o) > .5) continue;
                int x = (int) Math.round(Math.cos(a) * r - Math.sin(a) * o), z = (int) Math.round(Math.sin(a) * r + Math.cos(a) * o);
                String b = m.get(x, y0 + h, SEAT + z);
                if (b != null && !b.equals("air")) m.set(x, y0 + h, SEAT + z, h == 21 ? GOLD : GLASS);
            }
        }
        // The fins.
        for (int k = 0; k < 12; k++) {
            double a = Math.toRadians(15 + k * 30), c = Math.cos(a), s = Math.sin(a);
            for (int h = 0; h <= top - 6; h++) {
                double out = reach(h) + .8, in = Math.max(h < 23 ? 15 : 0, out - (h < 40 ? 5 : 3));
                in = Math.min(in, h < 30 ? Math.min(17, reach(h) - .9) - .5 : in);
                for (double r = in; r <= out; r += .35) for (double o = h < 14 ? -.5 : 0; o <= .5; o += .5)
                    m.set((int) Math.round(c * r - s * o), y0 + h, SEAT + (int) Math.round(s * r + c * o), r > out - .7 && h % 9 == 8 ? h % 18 == 8 ? GOLD : LIGHT : r > out - 1.3 ? "smooth_quartz" : "quartz_pillar");
            }
        }
        for (int h = top - 6; h <= top + 1; h++) m.set(0, y0 + h, SEAT, h > top - 2 ? GOLD : "quartz_pillar");
        halo(y0 + 46);
        door(y0);
        seatInside(y0);
    }

    /** The ring round the spire, that faces whoever comes, and a smaller one that lies flat under it. */
    private void halo(int y) {
        double r = 15;
        for (int x = -18; x <= 18; x++) for (int h = -18; h <= 18; h++) {
            double d = Math.hypot(x, h);
            if (d < r - 1.6 || d > r + 1.4) continue;
            boolean core = d > r - .8 && d < r + .5;
            for (int z = -1; z <= 1; z++) {
                String b = z == 0 && core || !core ? "smooth_quartz" : won() ? other + "_stained_glass" : LIGHT;
                if (z == 0 && core && won()) b = LIGHT;
                if (d > r + .5) b = Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(h, x))), 30) < 4 ? GOLD : z == 0 ? GOLD : "smooth_quartz";
                m.set(x, y + h, SEAT + z, b);
            }
        }
        // Six spokes of gold hold it.
        for (int side : new int[] {-1, 1}) for (int x = 2; x < 14; x++) if (m.empty(side * x, y, SEAT)) m.set(side * x, y, SEAT, x % 4 == 0 ? GOLD : "smooth_quartz");
        m.ring(0, SEAT, 11.6, 13.2, y - 21, y - 21, (a, b, c) -> Math.floorMod(a * 3 + c, 5) == 0 ? GOLD : "smooth_quartz");
        if (attacked() && guns.size() == 4) {
            // With the last gun gone the ring goes out, and is filled with white cloth.
            for (int x = -13; x <= 13; x++) for (int h = -13; h <= 13; h++) if (Math.hypot(x, h) < 13.4) m.set(x, y + h, SEAT + 4 + (int) Math.round(Math.sin(x * .5 + h * .2)), "white_wool");
            for (int side : new int[] {-1, 1}) for (int z = 1; z <= 4; z++) m.set(side * 13, y + 3, SEAT + z, "chain[axis=z]");
        }
    }

    private void door(int y0) {
        for (int z = SEAT + 12; z <= SEAT + 21; z++) for (int x = -6; x <= 6; x++) {
            int a = Math.abs(x);
            double in = 6 + arch(4.5, 4, a), out = 6 + arch(6.5, 4, a);
            for (int h = 1; h <= 17; h++) {
                if (a <= 4 && h <= in) m.set(x, y0 + h, z, "air");
                else if (h <= out && z <= SEAT + 20) m.set(x, y0 + h, z, z == SEAT + 20 && (a == 5 || h > in && h <= in + 1.3) ? GOLD : a == 6 ? "quartz_pillar" : "smooth_quartz");
            }
            m.set(x, y0, z, a <= 1 ? a == 0 ? LIGHT : "prismarine_bricks" : "polished_diorite");
        }
        for (int side : new int[] {-1, 1}) hanging(side * 9, y0 + 14, SEAT + 18, 1, 10, side);
        spot(Use.GUARD, -5, y0 + 1, SEAT + 26, 0);
        spot(Use.GUARD, 5, y0 + 1, SEAT + 26, 0);
        for (int side : new int[] {-1, 1}) spot(Use.BANNER, side * 9, y0 + 14, SEAT + 19, 0);
        spot(Use.FLAG, 0, y0 + 46, SEAT + 4, 0);
    }

    /** Height over its springing of a pointed arch {@code half} wide to each side, whose two arcs are struck {@code c} beyond its middle. */
    private static double arch(double half, double c, double dx) {
        double r = half + c, a = Math.abs(dx) + c;
        return a >= r ? 0 : Math.sqrt(r * r - a * a);
    }

    /** A cloth with a ring and a spire on it. */
    private void hanging(int x, int top, int z, int half, int long_, int i) {
        String c = cloth(i) + "_wool", mark = c.startsWith("white") ? "light_gray_wool" : "white_wool";
        for (int a = -half; a <= half; a++) {
            m.set(x + a, top + 1, z, GOLD);
            for (int d = 0; d < long_; d++) {
                if (half > 1 && d >= long_ - half && Math.abs(a) > long_ - 1 - d) continue; // it ends in a point
                double r = Math.hypot(a, d - half - 1);
                m.set(x + a, top - d, z, half > 1 && (Math.abs(r - half + .3) < .6 || a == 0 && d > 1 && d < long_ - 3) || half == 1 && a == 0 && d > 1 && d < long_ - 2 ? mark : c);
            }
        }
    }

    private void seatInside(int y0) {
        // The floor: rings of light round the middle, and the line that comes in from the stair ends at the foot of the seat.
        for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) {
            double d = Math.hypot(x, z);
            if (d > 14.4) continue;
            m.set(x, y0, SEAT + z, x == 0 && z > -6 ? LIGHT : Math.abs(x) == 1 && z > -6 ? "prismarine_bricks" : Math.abs(d - 9) < .5 ? LIGHT : Math.abs(d - 9) < 1.4 ? "quartz_bricks" : (x + z) % 2 == 0 ? "smooth_quartz" : "polished_diorite");
        }
        // Slim piers between the windows meet overhead.
        for (int k = 0; k < 12; k++) {
            double a = Math.toRadians(15 + k * 30);
            for (int h = 1; h <= 22; h++) {
                double r = h < 12 ? 13.6 : 13.6 - Math.pow((h - 12) / 10.0, 2) * 12;
                int x = (int) Math.round(Math.cos(a) * r), z = (int) Math.round(Math.sin(a) * r);
                if (Math.abs(x) < 5 && z > 8 && h < 14) continue;
                m.set(x, y0 + h, SEAT + z, h == 1 ? "chiseled_quartz_block" : h == 12 ? GOLD : "quartz_pillar");
                if (h > 14) m.set(x, y0 + h - 1, SEAT + z, "quartz_pillar");
            }
        }
        // Three round steps and the seat, before a ring of light as wide as they are.
        for (int i = 0; i < 3; i++) for (int x = -8; x <= 8; x++) for (int z = -14; z <= -3; z++)
            if (Math.hypot(x, z + 12) < 8.3 - i * 1.7 && Math.hypot(x, z) < 14.2) m.set(x, y0 + 1 + i, SEAT + z, Math.hypot(x, z + 12) > 7.2 - i * 1.7 ? "smooth_quartz_slab[type=bottom]" : "smooth_quartz");
        for (int x = -7; x <= 7; x++) for (int h = -7; h <= 7; h++) {
            double d = Math.hypot(x, h);
            if (d < 5.4 || d > 7.3 || h + 11 < 4) continue;
            m.set(x, y0 + 11 + h, SEAT - 12, d < 6.4 ? LIGHT : GOLD);
        }
        m.box(-1, y0 + 4, SEAT - 12, 1, y0 + 7, SEAT - 12, "smooth_quartz");
        m.box(0, y0 + 8, SEAT - 12, 0, y0 + 10, SEAT - 12, "quartz_pillar");
        for (int side : new int[] {-1, 1}) m.set(side, y0 + 4, SEAT - 11, "smooth_quartz_stairs[facing=" + (side < 0 ? "west" : "east") + "]");
        for (int h = 5; h <= 7; h++) m.set(0, y0 + h, SEAT - 12, cloth(0) + "_wool");
        // Where the choir stands: two rows on each side.
        for (int side : new int[] {-1, 1}) for (int z = -3; z <= 5; z++) for (int r = 0; r < 2; r++) {
            int x = side * (11 + r);
            if (Math.hypot(x, z) > 13) continue;
            m.box(x, y0 + 1, SEAT + z, x, y0 + 1 + r, SEAT + z, "smooth_quartz");
            if (z % 3 == 0 && r == 1) m.set(x, y0 + 3, SEAT + z, "white_candle[lit=true,candles=4]");
        }
        for (int z = 1; z <= 11; z++) for (int side : new int[] {-1, 1}) m.set(side * 3, y0 + 1, SEAT + z, cloth(side) + "_carpet");
        // A ring of lamps hangs in the middle.
        for (int k = 0; k < 10; k++) {
            int x = (int) Math.round(5 * Math.cos(k * Math.PI / 5)), z = (int) Math.round(5 * Math.sin(k * Math.PI / 5));
            m.set(x, y0 + 15, SEAT + z, GOLD);
            m.set(x, y0 + 14, SEAT + z, LAMP + "[hanging=true]");
        }
        for (int[] c : new int[][] {{5, 0}, {-5, 0}, {0, 5}, {0, -5}}) for (int h = 16; h <= 22; h++) if (m.empty(c[0], y0 + h, SEAT + c[1])) m.set(c[0], y0 + h, SEAT + c[1], "chain");
        // The board, on the east side: every ship that is out is a light on a dark sky.
        for (int z = 4; z <= 8; z++) for (int h = 1; h <= 6; h++) {
            boolean rim = z == 4 || z == 8 || h == 1 || h == 6;
            m.set(9, y0 + h, SEAT + z, rim ? h == 6 ? GOLD : "smooth_quartz" : "blue_concrete");
            if (!rim && Mason.chance(z, h, 5, 33) < .5) m.set(8, y0 + h, SEAT + z, "end_rod[facing=west]");
        }
        spot(Use.LEADER, 0, y0 + 4, SEAT - 10, 0);
        spot(Use.BOARD, 6, y0 + 1, SEAT + 6, 270);
        for (int side : new int[] {-1, 1}) spot(Use.PERSON, side * 8, y0 + 1, SEAT + 3, side < 0 ? 270 : 90);
    }

    // ---- the Shrine --------------------------------------------------------------------------------------------------------------

    /** A flower of stone, two rows of eight petals, round a dome with a well of light under it. */
    private void shrine() {
        int y0 = L2;
        String light = won() ? "gray_concrete" : LIGHT, pane = won() ? "gray_stained_glass" : GLASS;
        for (int x = -19; x <= 19; x++) for (int z = -19; z <= 19; z++) {
            double d = Math.hypot(x, z), a = Math.toDegrees(Math.atan2(z, x));
            double toOuter = Math.abs(((a + 720) % 45) - 22.5), toInner = Math.min((a + 720) % 45, 45 - (a + 720) % 45);
            if (d < 18.6) m.set(SHX + x, y0, SHZ + z, d < 13 ? (int) (d / 3) % 2 == 0 ? "smooth_quartz" : "polished_diorite" : "quartz_bricks");
            for (int h = 1; h <= 31; h++) {
                String b = null;
                double t = h / 30.0;
                double ri = 14.2 * (1 - Math.pow(t, 2.4) * .72), tip = 30 * (1 - Math.pow(toInner / 23.5, 1.8));
                if (h <= tip && Math.abs(d - ri) < .8) b = h > 27 ? GOLD : toInner < 3 || h > tip - 1.5 ? "smooth_quartz" : ROOF.at(x, h, z);
                double ro = 15.6 + 2.6 * Math.sin(Math.PI * Math.min(1, h / 17.0)), tipo = 17 * (1 - Math.pow(toOuter / 23, 2));
                if (h <= tipo && Math.abs(d - ro) < .8) b = h > 15 ? GOLD : toOuter < 2.5 ? "quartz_pillar" : WALL.at(x, h, z);
                if (h <= 4 && d > 13.2 && d < 15) b = WALL.at(x, h, z);
                double dome = Math.hypot(d, h * .82);
                if (b == null && dome < 13.2 && dome > 12.2) b = toInner < 3 || h % 6 == 5 ? "smooth_quartz" : pane;
                if (b == null && dome <= 12.2) b = "air";
                if (b != null) m.set(SHX + x, y0 + h, SHZ + z, b);
            }
        }
        // The way in, on the side of the main way.
        for (int x = 11; x <= 19; x++) for (int z = -3; z <= 3; z++) {
            int a = Math.abs(z);
            double in = 4 + arch(2.5, 2, a);
            for (int h = 1; h <= 9; h++) if (a <= 2 && h <= in) m.set(SHX + x, y0 + h, SHZ + z, "air");
            else if (x >= 13 && x <= 18 && h <= 5 + arch(3.5, 2, a)) m.set(SHX + x, y0 + h, SHZ + z, x == 18 ? GOLD : "smooth_quartz");
        }
        for (int x = SHX + 19; x <= -9; x++) for (int z = -2; z <= 2; z++) m.set(x, y0, SHZ + z, z == 0 ? "prismarine_bricks" : "smooth_quartz");
        // The well: light in the floor, under glass, inside a low rim; and over it lamps let down on chains, each by its own length.
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            double d = Math.hypot(x, z);
            if (d < 3.3) {
                m.set(SHX + x, y0 - 1, SHZ + z, light);
                m.set(SHX + x, y0, SHZ + z, pane);
            } else if (d < 4.5) m.set(SHX + x, y0 + 1, SHZ + z, (x + z) % 2 == 0 ? "smooth_quartz" : "quartz_bricks");
        }
        for (int k = 0; k < 9; k++) {
            double a = k * 2.4, r = 1 + k * .75;
            int x = SHX + (int) Math.round(Math.cos(a) * r), z = SHZ + (int) Math.round(Math.sin(a) * r), low = y0 + 5 + k * 5 % 7;
            for (int y = low; y <= y0 + 18 && m.empty(x, y, z); y++) m.set(x, y, z, y == low ? won() ? "iron_bars" : LAMP + "[hanging=true]" : "chain");
        }
        // Benches in rings, open along the four ways.
        for (int r : new int[] {7, 10}) for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (Math.round(Math.hypot(x, z)) != r || Math.abs(x) < 2 || Math.abs(z) < 2) continue;
            m.set(SHX + x, y0 + 1, SHZ + z, "smooth_quartz_stairs[facing=" + (Math.abs(x) > Math.abs(z) ? x < 0 ? "west" : "east" : z < 0 ? "north" : "south") + "]");
        }
        for (int[] c : new int[][] {{0, 11}, {0, -11}, {-11, 0}}) {
            m.set(SHX + c[0], y0 + 1, SHZ + c[1], "chiseled_quartz_block");
            m.set(SHX + c[0], y0 + 2, SHZ + c[1], won() ? "white_candle[lit=false,candles=4]" : "white_candle[lit=true,candles=4]");
        }
        spot(Use.KEEPER, SHX + 6, y0 + 1, SHZ - 1, 270);
        spot(Use.PERSON, SHX - 5, y0 + 1, SHZ - 1, 270);
        spot(Use.PERSON, SHX, y0 + 1, SHZ + 5, 180);
        spot(Use.PERSON, SHX + 1, y0 + 1, SHZ - 5, 0);
    }

    // ---- roofed walks: the Exchange and the garden -----------------------------------------------------------------------------------

    /** A walk 5 deep round a court, on pointed arches, under a green roof that falls outward. Its outer side is walled where its letter is in {@code walled}. */
    private void walk(int x0, int z0, int x1, int z1, int y0, String walled) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            int dw = x - x0, de = x1 - x, dn = z - z0, ds = z1 - z, d = Math.min(Math.min(dw, de), Math.min(dn, ds));
            if (d > 5) continue;
            m.set(x, y0, z, d == 5 || d == 0 ? "quartz_bricks" : (x + z) % 2 == 0 ? "smooth_quartz" : "polished_diorite");
            boolean alongX = Math.min(dn, ds) == d, corner = Math.min(dw, de) == Math.min(dn, ds);
            int i = alongX ? Math.min(dw, de) - 5 : Math.min(dn, ds) - 5, r = Math.floorMod(i, 5), a = Math.min(r, 5 - r); // a post at 0
            String side = alongX ? dn < ds ? "n" : "s" : dw < de ? "w" : "e";
            boolean wall = d == 0 && walled.contains(side);
            if (d == 5 || d == 0) for (int h = 1; h <= 6; h++) {
                boolean post = a == 0 || corner;
                if (wall) m.set(x, y0 + h, z, post ? "quartz_pillar" : a == 2 && h >= 3 && h <= 4 ? GLASS : WALL.at(x, h, z));
                else if (post) m.set(x, y0 + h, z, h == 1 || h == 4 ? "chiseled_quartz_block" : "quartz_pillar");
                else if (h == 6 || h == 5 && a == 1) m.set(x, y0 + h, z, "smooth_quartz");
            }
            int up = 7 + Math.min(d, 5) / 2;
            m.set(x, y0 + up, z, d == 5 ? "smooth_quartz" : ROOF.at(x, up, z));
            if (d == 0 || d == 5) for (int h = 7; h < up; h++) m.set(x, y0 + h, z, "smooth_quartz");
            if (d == 3 && a == 0 && !corner) m.set(x, y0 + up - 1, z, LAMP + "[hanging=true]");
        }
    }

    private void exchange() {
        int x0 = -51, x1 = -13, z0 = 15, z1 = 44, y0 = L1;
        walk(x0, z0, x1, z1, y0, "nw");
        for (int x = x0 + 6; x <= x1 - 6; x++) for (int z = z0 + 6; z <= z1 - 6; z++) m.set(x, y0, z, Math.floorMod(x, 6) == 0 || Math.floorMod(z, 6) == 0 ? "quartz_bricks" : "polished_diorite");
        String[] ware = {"honeycomb_block", "purple_wool", "hay_block", "amethyst_block", "melon", "blue_glazed_terracotta"};
        for (int i = 0; i < 6; i++) {
            int x = -43 + i % 3 * 9, z = i < 3 ? 23 : 33;
            // A stall: a table of goods under a cloth on four thin posts.
            for (int dx = 0; dx <= 4; dx++) for (int dz = 0; dz <= 3; dz++) {
                boolean post = (dx == 0 || dx == 4) && (dz == 0 || dz == 3);
                if (post) for (int h = 1; h <= 3; h++) m.set(x + dx, y0 + h, z + dz, "birch_fence");
                m.set(x + dx, y0 + (dx == 0 || dx == 4 ? 4 : 5), z + dz, (dx + i) % 2 == 0 ? cloth(i) + "_wool" : "white_wool");
            }
            for (int dx = 1; dx <= 3; dx++) m.set(x + dx, y0 + 1, z + (i < 3 ? 2 : 1), dx == 2 ? "barrel[facing=up]" : ware[(i + dx) % 6]);
            m.set(x + 1, y0 + 2, z + (i < 3 ? 2 : 1), LAMP);
        }
        // The keeper's counter, at the end of the court; scales hang over it.
        m.box(-34, y0 + 1, 41, -30, y0 + 1, 41, "smooth_quartz");
        m.set(-34, y0 + 2, 41, LAMP);
        m.set(-31, y0 + 2, 41, "gold_block");
        for (int x = -37; x <= -27; x += 5) m.set(x, y0 + 1, 43, "barrel[facing=north]");
        spot(Use.KEEPER, -32, y0 + 1, 42, 180);
        spot(Use.PERSON, -36, y0 + 1, 28, 0);
        spot(Use.PERSON, -26, y0 + 1, 30, 180);
    }

    /** East of the way, on the Shrine's own terrace: a garden with a walk round it, a school's tables under the trees, and the bell. */
    private void cloisterGarden() {
        int x0 = 15, x1 = 47, z0 = -22, z1 = 9, y0 = L2;
        walk(x0, z0, x1, z1, y0, "ne");
        for (int x = x0 + 6; x <= x1 - 6; x++) for (int z = z0 + 6; z <= z1 - 6; z++) {
            boolean path = Math.abs(x - 31) <= 1 || Math.abs(z + 6) <= 1;
            m.set(x, y0, z, path ? "smooth_quartz" : "grass_block");
            if (!path && Mason.chance(x, 3, z, 28) < .3) m.set(x, y0 + 1, z, Mason.chance(x, 4, z, 28) < .5 ? "cornflower" : "white_tulip");
        }
        for (int x = 27; x <= 35; x++) for (int z = -10; z <= -2; z++) {
            double r = Math.hypot(x - 31, z + 6);
            if (r < 3.5) {
                m.set(x, y0 - 1, z, r < 1.6 ? LIGHT : "prismarine");
                m.set(x, y0, z, "water");
                m.set(x, y0 + 1, z, r < 1 ? "air" : r > 2.6 && (x + z) % 3 == 0 ? "lily_pad" : "air");
            } else if (r < 4.6) m.set(x, y0, z, "quartz_bricks");
        }
        for (int[] at : new int[][] {{24, -13}, {38, -13}, {24, 1}, {38, 1}}) blossom(at[0], y0 + 1, at[1]);
        for (int z = -18; z <= 4; z += 6) {
            m.set(x1 - 1, y0 + 1, z, "bookshelf");
            m.set(x1 - 1, y0 + 2, z, "bookshelf");
            m.set(x1 - 2, y0 + 1, z + 2, "lectern[facing=east]");
        }
        // The bell stands by itself: four legs, a cap, and gold in it.
        int bx = 52, bz = 4;
        for (int h = 1; h <= 30; h++) for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            int a = Math.max(Math.abs(x), Math.abs(z)), b = Math.min(Math.abs(x), Math.abs(z)), w = h < 24 ? 2 : 3 - (h - 24) / 2;
            if (h >= 24) {
                if (a <= w) m.set(bx + x, y0 + h, bz + z, h == 24 ? "smooth_quartz" : ROOF.at(x, h, z));
            } else if (a == 2 && b == 2) m.set(bx + x, y0 + h, bz + z, "quartz_pillar");
            else if (a == 2 && (h == 8 || h == 15 || h == 23)) m.set(bx + x, y0 + h, bz + z, "smooth_quartz");
        }
        for (int h = 18; h <= 21; h++) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (h < 21 || x == 0 && z == 0) m.set(bx + x, y0 + h, bz + z, h == 18 && x == 0 && z == 0 ? LIGHT : GOLD);
        for (int h = 22; h <= 23; h++) m.set(bx, y0 + h, bz, "chain");
        m.set(bx, y0 + 31, bz, "end_rod[facing=up]");
    }

    // ---- houses ----------------------------------------------------------------------------------------------------------------------

    /** Envoys' Row: eight small halls, four a side, each with its own people's cloth, and a plot at the end. */
    private void row() {
        for (int x = 9; x <= 56; x++) for (int z = 27; z <= 34; z++) m.set(x, L1, z, z == 27 || z == 34 ? "quartz_bricks" : Math.floorMod(x, 6) == 0 ? "quartz_bricks" : "smooth_quartz");
        for (int i = 0; i < 8; i++) {
            boolean north = i % 2 == 0;
            House h = new House(13 + i / 2 * 11, north ? 18 : 35, north ? "south" : "north", 9, 9, L1);
            hall(h, 1, GUESTS[i], GUESTS[i], i);
            // To receive in: a desk, two seats, a carpet and stores.
            for (int u = 2; u <= 6; u++) for (int v = 2; v <= 6; v++) h.set(u, 1, v, GUESTS[i] + "_carpet");
            for (int u = 3; u <= 5; u++) h.set(u, 1, 6, "smooth_quartz_slab[type=top]");
            h.set(3, 2, 6, LAMP);
            for (int u : new int[] {1, 7}) {
                h.set(u, 1, 4, "smooth_quartz_stairs[facing=" + h.toward(u == 1 ? "left" : "right") + "]");
                h.set(u, 1, 7, "bookshelf");
                h.set(u, 2, 7, u == 1 ? "flower_pot" : "bookshelf");
            }
            int[] at = h.at(4, 4);
            spot(Use.ENVOY, at[0], L1 + 1, at[1], north ? 0 : 180);
        }
        for (int x = 57; x <= 72; x++) for (int z = 14; z <= 29; z++) {
            boolean edge = x == 57 || x == 72 || z == 14 || z == 29;
            m.set(x, L1, z, edge ? "quartz_bricks" : "smooth_stone");
            if (edge && !(z == 29 && x < 64)) m.set(x, L1 + 1, z, "diorite_wall");
        }
        for (int x : new int[] {57, 72}) for (int z : new int[] {14, 29}) post(x, L1 + 1, z, 3);
        spot(Use.KEEPER, 11, L1 + 1, 30, 90);
        spot(Use.EMBASSY, 65, L1 + 1, 22, 0);
    }

    /** A white hall under a steep green roof, its gable to the street. {@code storeys} of 5 each; what is in it is laid after. */
    private void hall(House h, int storeys, String left, String right, int n) {
        int w = h.wide - 1, d = h.deep - 1, top = storeys * 5, mid = w / 2;
        for (int u = 0; u <= w; u++) for (int v = 0; v <= d; v++) {
            int up = Math.min(u, w - u), roof = top + 2 * up + 1;
            boolean edge = u == 0 || u == w || v == 0 || v == d, corner = (u == 0 || u == w) && (v == 0 || v == d);
            h.set(u, 0, v, edge ? "quartz_bricks" : "birch_planks");
            for (int y = 1; y < roof; y++) {
                boolean floor = y % 5 == 0 && y <= top && storeys > 1 && y < top + 1;
                int[] at = h.at(u, v);
                h.set(u, y, v, corner ? "quartz_pillar" : edge ? WALL.at(at[0], y, at[1]) : floor && y < top ? "birch_planks" : "air");
            }
        }
        // The roof, two up for each one in, out over the walls by one.
        for (int u = -1; u <= w + 1; u++) for (int v = -1; v <= d + 1; v++) {
            int up = Math.min(u, w - u), y = top + 2 * up + 1;
            int[] at = h.at(u, v);
            for (int k = 0; k < 2; k++) h.set(u, y + k, v, v == -1 || v == d + 1 ? "smooth_quartz" : ROOF.at(at[0], y + k, at[1]));
        }
        for (int v = -1; v <= d + 1; v++) h.set(mid, top + 2 * mid + 3, v, v == -1 || v == d + 1 ? "quartz_pillar" : "dark_prismarine_slab");
        h.set(mid, top + 2 * mid + 4, -1, GOLD);
        // The front: a pointed door, a window over it, and a cloth each side.
        for (int u = mid - 1; u <= mid + 1; u++) for (int y = 1; y <= (u == mid ? 4 : 3); y++) h.set(u, y, 0, "air");
        for (int v : new int[] {0, d}) {
            for (int y = top + 2; y <= top + 5; y++) h.set(mid, y, v, GLASS);
            for (int y = top + 2; y <= top + 3; y++) for (int u : new int[] {mid - 1, mid + 1}) h.set(u, y, v, GLASS);
        }
        for (int s = 0; s < storeys; s++) {
            for (int y = s * 5 + 2; y <= s * 5 + 3; y++) {
                for (int v = 2; v < d; v += 3) for (int u : new int[] {0, w}) h.set(u, y, v, GLASS);
                h.set(2, y, d, GLASS);
                h.set(w - 2, y, d, GLASS);
                if (s > 0) for (int u = mid - 1; u <= mid + 1; u += 2) h.set(u, y, 0, GLASS);
            }
            h.set(mid, s * 5 + 4, d - 2, LAMP + "[hanging=true]");
            if (storeys > 1 && s == 0) h.set(mid, 5, d - 2, "birch_planks");
        }
        if (storeys == 1) for (int y = 5; y <= 12; y++) h.set(mid, y, d - 2, "chain");
        for (int y = 2; y <= 4; y++) {
            h.set(1, y, -1, left + "_wool");
            h.set(w - 1, y, -1, right + "_wool");
        }
        h.set(mid - 2, 1, -1, "chiseled_quartz_block");
        h.set(mid + 2, 1, -1, "chiseled_quartz_block");
        h.set(mid + 2, 2, -1, LAMP);
    }

    /** Homes stand along the outer edges of all three terraces, two and three floors high. */
    private void homes() {
        int n = 0;
        home(-78, 15, "east", L1, 2, n++);
        for (int z : new int[] {15, 25, 35}) home(-62, z, "west", L1, 2, n++);
        for (int z : new int[] {-22, -11, 0}) {
            home(-78, z, "east", L2, 2 + n % 2, n++);
            home(70, z, "west", L2, 2 + n % 2, n++);
            home(57, z, "east", L2, 2, n++);
        }
        for (int side : new int[] {-1, 1}) {
            for (int x : new int[] {32, 43, 54, 65}) home(side < 0 ? -x - 8 : x, -40, "south", L3, 2 + n % 2, n++);
            for (int x : new int[] {41, 52}) home(side < 0 ? -x - 8 : x, -53, "south", L3, 2, n++);
        }
    }

    private void home(int x, int z, String door, int base, int storeys, int n) {
        House h = new House(x, z, door, 9, 8, base);
        hall(h, storeys, cloth(n), "white", n);
        // Downstairs they cook and eat; upstairs they sleep, and there is always a candle by the window.
        h.set(1, 1, 6, "smoker[facing=" + h.toward("out") + ",lit=true]");
        h.set(2, 1, 6, "barrel[facing=up]");
        h.set(1, 1, 5, n % 2 == 0 ? "crafting_table" : "loom[facing=" + h.toward("right") + "]");
        for (int u = 3; u <= 5; u++) h.set(u, 1, 4, "birch_slab[type=top]");
        h.set(4, 2, 4, n % 2 == 0 ? "white_candle[lit=true,candles=3]" : "flower_pot");
        for (int u : new int[] {2, 6}) h.set(u, 1, 4, "birch_stairs[facing=" + h.toward(u == 2 ? "left" : "right") + "]");
        for (int y = 1; y < storeys * 5; y++) h.set(7, y, 6, "ladder[facing=" + h.toward("out") + "]");
        for (int s = 1; s < storeys; s++) {
            int y = s * 5 + 1;
            for (int u : s == 1 ? new int[] {1, 3} : new int[] {1}) {
                h.set(u, y, 6, own + "_bed[part=head,facing=" + h.toward("in") + "]");
                h.set(u, y, 5, own + "_bed[part=foot,facing=" + h.toward("in") + "]");
            }
            h.set(2, y, 6, "bookshelf");
            h.set(4, y, 1, "chiseled_quartz_block");
            h.set(4, y + 1, 1, "white_candle[lit=true,candles=" + (1 + n % 4) + "]");
            for (int u = 3; u <= 5; u++) for (int v = 2; v <= 3; v++) h.set(u, y, v, own + "_carpet");
            h.set(1, y, 1, "barrel[facing=up]");
        }
    }

    // ---- the ships' houses, the gate and the field ---------------------------------------------------------------------------------------

    /** Four long houses with pointed vaults, open to the field: three for the empire's waiting ships and one that is the Yard. */
    private void shipHouses() {
        int[] at = {-31, -61, 61, 31};
        for (int n = 0; n < 4; n++) {
            int cx = at[n], z0 = S1 + 3;
            boolean yard = n == 3;
            for (int z = z0; z <= FRONT; z++) {
                int r = Math.floorMod(z - FRONT, 6);
                boolean rib = r == 0, end = z == FRONT, back = z == z0;
                for (int dx = -14; dx <= 14; dx++) {
                    int a = Math.abs(dx);
                    double in = 2 + arch(12, 4, a), out = 2 + arch(14.6, 4, a) + (rib ? 1 : 0);
                    for (int y = 1; y <= out; y++) {
                        boolean open = a < 12 && y <= in;
                        String b = !open ? end ? y > out - 1.2 ? GOLD : "smooth_quartz" : rib ? "smooth_quartz" : y > in + 1.2 || a >= 13 ? y <= 3 ? FOOT.at(cx + dx, y, z) : ROOF.at(cx + dx, y, z) : "calcite"
                                : back ? rose(dx, y, 11) : "air";
                        m.set(cx + dx, y, z, b);
                    }
                    m.set(cx + dx, 0, z, a >= 12 ? "quartz_bricks" : a == 9 ? Math.floorMod(z, 4) == 0 ? LIGHT : "prismarine_bricks" : a == 0 ? "prismarine_bricks" : (dx + z) % 2 == 0 ? "polished_diorite" : "polished_andesite");
                }
                // A line of light where the two arcs meet, under the ridge.
                if (z > z0 && z < FRONT && r != 0) for (int dx = -5; dx <= 5; dx += 10) m.set(cx + dx, (int) (2 + arch(12, 4, 5)) + 1, z, r >= 2 && r <= 4 ? LIGHT : "smooth_quartz");
            }
            for (int h = 1; h <= 5; h++) m.set(cx, (int) (2 + arch(14.6, 4, 0)) + 1 + h, FRONT, h < 4 ? "quartz_pillar" : h == 4 ? GOLD : "end_rod[facing=up]");
            if (attacked()) for (int dx = -11; dx <= 11; dx++) for (int y = 1; y <= 2 + arch(12, 4, dx); y++)
                m.set(cx + dx, y, FRONT - 1, dx == 0 ? GOLD : y == 1 ? "quartz_bricks" : Math.floorMod(Math.abs(dx) + y, 6) == 0 || Math.floorMod(Math.abs(dx) - y, 6) == 0 ? "smooth_quartz" : "dark_prismarine");
            if (yard) {
                yard(cx);
                continue;
            }
            spot(Use.WAITING, cx, 1, 65, 0);
            for (int side : new int[] {-1, 1}) for (int z = z0 + 4; z < FRONT - 4; z += 9) {
                m.set(cx + side * 10, 1, z, "barrel[facing=up]");
                m.set(cx + side * 10, 1, z + 1, "chiseled_quartz_block");
                m.set(cx + side * 10, 2, z + 1, LAMP);
            }
        }
    }

    /** A wall with a round window in it, whose light is behind it. */
    private String rose(int dx, int y, int cy) {
        double r = Math.hypot(dx, y - cy), a = Math.toDegrees(Math.atan2(y - cy, dx));
        if (r > 5.6) return WALL.at(dx, y, 3);
        if (r > 4.6) return GOLD;
        return r < 1.2 ? LIGHT : Math.abs(((a + 720) % 60) - 30) < (r < 3 ? 14 : 7) ? "smooth_quartz" : GLASS;
    }

    /** The Yard: a ship's frame stands in it half covered, and there is a way through from the gate. */
    private void yard(int cx) {
        for (int x = 9; x <= cx - 11; x++) for (int z = 61; z <= 65; z++) {
            for (int y = 1; y <= 5; y++) m.set(x, y, z, y > 3 + arch(2.5, 1.5, Math.abs(z - 63)) ? "smooth_quartz" : z == 61 || z == 65 ? "smooth_quartz" : "air");
            m.set(x, 0, z, "smooth_quartz");
        }
        for (int z = 54; z <= 68; z++) {
            double w = 3.6 * Math.sin(Math.PI * (z - 52) / 19.0);
            m.set(cx + 2, 3, z, "stripped_birch_log[axis=z]");
            for (int k = 0; k <= 16; k++) {
                double a = Math.PI * k / 16;
                int x = cx + 2 + (int) Math.round(Math.cos(a) * w), y = 3 + (int) Math.round(Math.sin(a) * w * 1.1);
                if (z % 3 == 0) m.set(x, y, z, "stripped_birch_log[axis=y]");
                else if (z < 61 && k > 1 && k < 15) m.set(x, y, z, k == 8 ? GLASS : z % 3 == 1 && k % 4 == 0 ? GOLD : "smooth_quartz");
            }
            if (z % 5 == 0) for (int side : new int[] {-1, 1}) m.box(cx + 2 + side * 2, 1, z, cx + 2 + side * 2, 2, z, "birch_fence");
        }
        for (int z = 53; z <= 74; z += 7) {
            m.set(cx + 10, 1, z, "smithing_table");
            m.set(cx + 10, 1, z + 1, "blast_furnace[facing=west,lit=true]");
            m.set(cx + 10, 1, z + 2, "barrel[facing=west]");
            m.set(cx + 10, 2, z + 2, LAMP);
        }
        for (int z = 68; z <= 72; z++) m.set(cx - 8, 1, z, z == 70 ? "chiseled_quartz_block" : "smooth_quartz");
        m.set(cx - 8, 2, 70, LAMP);
        spot(Use.KEEPER, cx - 10, 1, 70, 270);
        spot(Use.PERSON, cx - 4, 1, 58, 270);
        spot(Use.PERSON, cx + 7, 1, 64, 90);
    }

    /** Two slim towers and a pointed arch between them, that frames the spire. */
    private void gate() {
        for (int side : new int[] {-1, 1}) {
            int cx = side * 13;
            for (int y = 1; y <= 27; y++) for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
                int a = Math.max(Math.abs(dx), Math.abs(dz)), b = Math.min(Math.abs(dx), Math.abs(dz)), w = y < 14 ? 3 : 2;
                if (a > w || a == w && b == w && y > 3) continue;
                boolean slit = b == 0 && a == w && (y > 6 && y < 13 || y > 16 && y < 24);
                m.set(cx + dx, y, 77 + dz, slit ? LIGHT : a == w && b == w - 1 ? "quartz_pillar" : y == 14 || y == 26 ? "quartz_bricks" : WALL.at(cx + dx, y, dz));
            }
            for (int h = 0; h <= 11; h++) for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++)
                if (Math.hypot(dx, dz) <= 3.2 * (1 - h / 12.0)) m.set(cx + dx, 28 + h, 77 + dz, ROOF);
            m.set(cx, 39, 77, GOLD);
            m.set(cx, 40, 77, "end_rod[facing=up]");
            hanging(cx, 13, 81, 2, 10, side);
            spot(Use.GUARD, side * 8, 1, FRONT + 4, 0);
        }
        for (int x = -10; x <= 10; x++) for (int z = 75; z <= 79; z++) {
            double in = 8 + arch(9.4, 5, x), out = 8 + arch(11.4, 5, x);
            for (int y = 1; y <= out; y++) if (y > in || Math.abs(x) == 10) m.set(x, y, z, z == 79 && y > out - 1.3 ? GOLD : "smooth_quartz");
            if (attacked() && z == 77) for (int y = 1; y <= in; y++) if (Math.abs(x) < 10)
                m.set(x, y, z, x == 0 ? GOLD : Math.floorMod(Math.abs(x) + y, 6) == 0 || Math.floorMod(Math.abs(x) - y, 6) == 0 ? "smooth_quartz" : "dark_prismarine");
        }
    }

    private void field() {
        for (int x = -HALF; x <= HALF; x++) for (int z = FRONT + 1; z <= FIELD; z++) if (Math.abs(x) > 8) m.set(x, 0, z, Mason.chance(x, 0, z, 29) < .8 ? "polished_andesite" : "smooth_stone");
        for (int cx : new int[] {-61, -24, 24, 61}) {
            int x0 = cx - 18 + (cx == -24 ? -1 : cx == 24 ? 3 : 0), x1 = cx + 17 + (cx == -24 ? -3 : 0), z0 = 84, z1 = 143, cz = 114;
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
                int d = Math.min(Math.min(x - x0, x1 - x), Math.min(z - z0, z1 - z));
                double r = Math.hypot(x - cx + .5, z - cz);
                String b = d == 0 ? "quartz_bricks" : r > 11 && r < 13 ? "white_concrete" : r > 9 && r < 10 ? "prismarine_bricks" : Math.abs(x - cx) < 1 && (z - cz > 13 || cz - z > 13) && d > 3 ? "white_concrete" : null;
                if (b != null) m.set(x, 0, z, b);
            }
            for (int z = z0; z <= z1; z += 12) for (int x : new int[] {x0, x1}) m.set(x, 0, z, LIGHT);
            spot(Use.PAD, cx, 1, cz, 180);
            // At the head of a pad stand its stores, and a basin to wash off the road.
            int sx = cx + (cx < 0 ? -9 : 9);
            m.set(sx, 1, 82, "barrel[facing=up]");
            m.set(sx + 1, 1, 82, "barrel[facing=south]");
            m.set(sx + 3, 1, 82, "water_cauldron[level=3]");
        }
        for (int side : new int[] {-1, 1}) for (int z = 88; z <= 140; z += 13) {
            // Along the way a tall thin cloth on a white post, and a lamp under it.
            int x = side * 9;
            m.set(x, 1, z, "chiseled_quartz_block");
            for (int y = 2; y <= 11; y++) m.set(x, y, z, "quartz_pillar");
            m.set(x, 12, z, LIGHT);
            m.set(x, 13, z, "end_rod[facing=up]");
            for (int y = 4; y <= 10; y++) m.set(x + side, y, z, cloth(z / 13) + "_wool");
            m.set(x + side, 11, z, GOLD);
        }
        m.box(9, 1, 83, 11, 1, 83, "smooth_quartz");
        m.set(9, 2, 83, LAMP);
        spot(Use.KEEPER, 10, 1, 85, 0);
    }

    // ---- guns ---------------------------------------------------------------------------------------------------------------------------

    /** Four lances of light, each on a tower of its own: two before the Shrine's terrace and two at the back of the hill. */
    private void guns() {
        for (int i = 0; i < 4; i++) {
            int side = i % 2 == 0 ? -1 : 1, x = side * 70, z = i < 2 ? 38 : -68, y0 = i < 2 ? L1 : L3, y = i < 2 ? 30 : 41;
            for (int h = y0 + 1; h <= y; h++) {
                double t = (h - y0) / (double) (y - y0), r = h >= y - 2 ? 6.6 - (y - h) * 1.1 : 6 - 2.2 * Math.sin(Math.PI / 2 * t);
                for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) {
                    double d = Math.hypot(dx, dz);
                    if (d > r || d < r - 2.2 && h < y - 2) continue;
                    double a = (Math.toDegrees(Math.atan2(dz, dx)) + 720) % 45;
                    boolean flute = Math.min(a, 45 - a) < 9;
                    m.set(x + dx, h, z + dz, h == y ? d > r - 1.2 ? "quartz_bricks" : "polished_diorite" : flute ? "quartz_pillar" : h % 9 == 4 && d > r - 1.1 && Math.min(a, 45 - a) > 17 ? LIGHT : WALL.at(x + dx, h, z + dz));
                }
            }
            lance(x, y, z, i < 2 ? 1 : -1, guns.contains(i));
            spot(Use.GUN, x, y + 1, z, i < 2 ? 0 : 180);
        }
    }

    /** A long green body in a fork, and out of it four rails round a line of light, that spread at the end: 27 long, and tilted up. */
    private void lance(int x, int y, int z, int dir, boolean out) {
        m.ring(x, z, 0, 4.4, y + 1, y + 1, (a, b, c) -> "smooth_quartz");
        for (int side : new int[] {-1, 1}) for (int h = 2; h <= 7; h++) for (int d = -1; d <= 1; d++) m.set(x + side * 3, y + h, z + d, out && h > 5 ? "air" : h == 7 ? GOLD : "smooth_quartz");
        for (int d = -7; d <= (out ? 5 : 20); d++) {
            int by = y + 7 + (out ? -Math.max(0, d) / 3 : (int) Math.round(d * .4)), w = d < -5 ? 1 : d < 7 ? 2 : d < 16 ? 1 : 2;
            for (int a = -w; a <= w; a++) for (int b = -w; b <= w; b++) {
                boolean rail = Math.abs(a) == w && Math.abs(b) == w, body = d < 7 && !(rail && w == 2), core = a == 0 && b == 0 && d < 18, collar = (d == -3 || d == 6) && !rail;
                if (!rail && !body && !core) continue;
                if (d < 7 && rail && w == 2) continue;
                if (out && Mason.chance(x + a, by + b, z + d, 30) < .25) continue;
                boolean slit = d > -2 && d < 5 && b == 0 && Math.abs(a) == w;
                m.set(x + a, by + b, z + dir * d, out ? Mason.chance(a, b, d, 31) < .5 ? "coal_block" : "black_concrete" : core && d > 6 || slit ? LIGHT : collar ? GOLD : body ? "dark_prismarine" : "smooth_quartz");
            }
        }
        if (out) {
            smoke(x, y + 9, z);
            smoke(x + 3, y + 3, z + 3);
            smoke(x - 4, y + 3, z - 1);
        }
    }
}
