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
 * The capital of a minstrel empire (docs/headquarters.md, "The Festival"): a fair that never packed up. The one way in runs
 * under an arch of lamps, between the tents and straight over the Stage in the middle of its great bowl, so that whoever comes to
 * see the leader has been on it first. The Seat is a round hall before a fan of eleven plumes.
 *
 * <p>It is warm sandstone and painted plaster, with copper for trim. Its light is yellow and hangs in strings, and half of what
 * is overhead is cloth.
 */
public final class FestivalPlan extends Capital {
    /** The rise the Seat stands on, and the middles of the Seat and of the Stage. */
    private static final int RISE = 5, SEAT = -57, STAGE = -6, RIM = 25;

    private static final String LIGHT = "ochre_froglight", TRIM = "waxed_cut_copper", COPPER = "waxed_copper_block", GLASS = "yellow_stained_glass";
    /** The paints they use, and never two alike side by side. */
    private static final String[] PAINT = {"orange", "yellow", "magenta", "cyan", "white", "red", "light_blue"};
    private static final Mix STONE = (x, y, z) -> {
        return y % 7 == 6 ? "cut_sandstone" : "sandstone";
    };
    private static final Mix PAVE = (x, y, z) -> {
        return "red_sandstone";
    };

    private FestivalPlan(HqModels.Dress dress, String other, HqState state, Set<Integer> gunsOut) {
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
        FestivalPlan k = new FestivalPlan(dress, other, state, gunsOut);
        k.ground();
        k.rise();
        k.homes();
        k.bowl();
        k.mainWay();
        k.seat(RISE);
        k.wheel(47, -32);
        k.carousel(-45, -34);
        k.exchange();
        k.row();
        k.berths();
        k.gate();
        k.guns();
        k.field();
        k.strings();
        k.dress();
        k.alarm("festival_lamp");
        return new HqPlan(HqKind.Form.CITY, k.m.p, k.spots, List.of(
                new Room(HqPlace.DOCK, new Box(-HALF, 1, FRONT + 1, HALF, 40, FIELD)),
                new Room(HqPlace.SEAT, new Box(-14, RISE + 1, SEAT - 14, 14, RISE + 24, SEAT + 15)),
                new Room(HqPlace.EXCHANGE, new Box(-56, 1, 26, -9, 16, 47)),
                new Room(HqPlace.YARD, new Box(18, 1, 49, 44, 22, FRONT)),
                new Room(HqPlace.ROW, new Box(9, 1, 26, 72, 20, 47)),
                new Room(HqPlace.OWN, new Box(-30, 1, STAGE - 30, 30, 40, STAGE + 30))), List.of());
    }

    /** The Seat by itself, for a world where the old city stays: the hall and its fan, on a floor one above the ground at y 0. */
    public static CityBuilder.Plan seatAlone(HqModels.Dress dress, String other, HqState state) {
        FestivalPlan k = new FestivalPlan(dress, other, state, Set.of());
        for (int x = -22; x <= 22; x++) for (int z = SEAT - 24; z <= SEAT + 24; z++) k.m.set(x, 0, z, PAVE);
        k.seat(0);
        k.dress();
        k.alarm("festival_lamp");
        return k.m.p;
    }

    /** What the Seat by itself takes up; one walks up to it from the south. */
    public static final Box SEAT_GROUND = new Box(-64, 0, SEAT - 26, 64, 85, SEAT + 25);

    /** Out of the common blocks it is drawn in and into its own. */
    private void dress() {
        Livery.dress(m, "festival", true, Map.ofEntries(
                Map.entry("sandstone", "wall"),
                Map.entry("smooth_sandstone", "smooth|paving"),
                Map.entry("cut_sandstone", "band|paving"),
                Map.entry("red_sandstone", "paving"),
                Map.entry("smooth_red_sandstone", "floor"),
                Map.entry("chiseled_sandstone", "floor[inlay=true]"),
                Map.entry("acacia_planks", "floor"),
                Map.entry("waxed_cut_copper", "trim"),
                Map.entry("waxed_copper_block", "trim"),
                Map.entry("gold_block", "trim"),
                Map.entry("waxed_exposed_copper", "band"),
                Map.entry("waxed_exposed_cut_copper", "roof"),
                Map.entry("stripped_acacia_log", "column"),
                Map.entry("stripped_acacia_wood", "column"),
                Map.entry("yellow_stained_glass", "window"),
                Map.entry("ochre_froglight", "lamp"),
                Map.entry("waxed_copper_bulb[lit=true]", "lamp"),
                Map.entry("smooth_sandstone_stairs", "steps")));
    }

    private void ground() {
        for (int x = -HALF; x <= HALF; x++) for (int z = -HALF; z <= FRONT; z++) m.set(x, 0, z, PAVE);
    }

    private void rise() {
        for (int x = -40; x <= 40; x++) for (int z = -HALF; z <= -34; z++) {
            double d = Math.hypot(x / 1.5, z - SEAT + 4);
            int h = d < 23 ? RISE : d < 28 ? RISE - (int) (d - 22) : 0;
            for (int y = 1; y <= h; y++) m.set(x, y, z, y == h ? h < RISE ? "cut_sandstone" : PAVE.at(x, 0, z) : STONE.at(x, y, z));
        }
        m.steps("north", -9, 9, -34, 1, RISE, "smooth_sandstone_stairs", STONE);
        for (int z = -39; z >= SEAT + 15; z--) for (int x = -9; x <= 9; x++) m.set(x, RISE, z, PAVE);
    }

    /** One way, 13 wide: a carpet of paint down the middle of it and lamps in both its edges. */
    private void mainWay() {
        for (int z = FIELD; z >= SEAT + 14; z--) {
            int y = z > -34 ? 0 : z > -39 ? -1 : RISE;
            if (y < 0 || Math.hypot(0, z - STAGE) < 13) continue;
            for (int x = -6; x <= 6; x++) {
                int a = Math.abs(x), zig = Math.abs(Math.floorMod(z, 8) - 4);
                m.set(x, y, z, a == 6 ? Math.floorMod(z, 6) == 0 ? LIGHT : TRIM : a <= 3 ? a == zig || a == zig - 1 ? "yellow_terracotta" : a < zig ? "magenta_terracotta" : "orange_terracotta" : PAVE.at(x, 0, z));
            }
        }
    }

    // ---- cloth, and what holds it ------------------------------------------------------------------------------------------------------

    /** The cloth of a sail's stripe: the empire's own colour by turns with white and yellow. */
    private String stripe(int i) {
        return switch (Math.floorMod(i, 4)) {
            case 0, 2 -> cloth(i / 2) + "_wool";
            case 1 -> "white_wool";
            default -> "yellow_wool";
        };
    }

    /** A sail between two mast heads and an arc of the ring they are stayed to, let hang a little. */
    private void sail(double[] a, double[] b, double[] c, double[] d, int n) {
        for (double u = 0; u <= 1; u += .012) for (double v = 0; v <= 1; v += .015) {
            double[] p = new double[3];
            for (int k = 0; k < 3; k++) p[k] = (a[k] * (1 - u) + b[k] * u) * (1 - v) + (c[k] * (1 - u) + d[k] * u) * v;
            p[1] -= 22 * u * (1 - u) * (1 - v) + 3 * Math.sin(Math.PI * v);
            int x = (int) Math.round(p[0]), y = (int) Math.round(p[1]), z = (int) Math.round(p[2]);
            if (m.empty(x, y, z)) m.set(x, y, z, stripe((int) (u * 8) + n));
        }
    }

    /** A round tent: a drum of cloth with a peak on it, open on the side {@code dir} (0 east, 1 south, 2 west, 3 north). */
    private void tent(int cx, int cz, double r, int high, int peak, int dir, String a, String b) {
        int w = (int) Math.ceil(r) + 1;
        for (int x = -w; x <= w; x++) for (int z = -w; z <= w; z++) {
            double d = Math.hypot(x, z), turn = (Math.toDegrees(Math.atan2(z, x)) + 720) % 360;
            String c = (int) (turn / 22.5) % 2 == 0 ? a : b;
            if (d <= r + .3) m.set(cx + x, 0, cz + z, d > r - .8 ? TRIM : "orange_terracotta");
            double off = Math.abs((turn - dir * 90 + 540) % 360 - 180);
            if (d > r - .8 && d <= r + .3) for (int h = 1; h <= high; h++) {
                if (off < 32 && h < high) continue;
                m.set(cx + x, h, cz + z, off < 44 && off >= 32 ? "stripped_acacia_log" : c);
            }
            if (d <= r + 1.2) {
                int y = high + 1 + (int) Math.round(peak * Math.pow(1 - d / (r + 1.2), 1.5)), below = high + 1 + (int) Math.round(peak * Math.pow(Math.max(0, 1 - (d + 1) / (r + 1.2)), 1.5));
                for (int h = Math.min(y, below + 1); h <= y; h++) m.set(cx + x, h, cz + z, c);
                if (d > r + .3 && (int) (turn / 11.25) % 2 == 0) m.set(cx + x, high, cz + z, c);
            }
        }
        for (int h = 0; h < 4; h++) m.set(cx, high + peak + 1 + h, cz, h == 0 ? COPPER : "lightning_rod");
        m.set(cx, high + peak - 1, cz, "chain");
        m.set(cx, high + peak - 2, cz, LIGHT);
    }

    /** A pennant on a pole. */
    private void pennant(int x, int y, int z, int high, String colour) {
        m.set(x, y, z, "chiseled_sandstone");
        for (int h = 1; h <= high; h++) m.set(x, y + h, z, "stripped_acacia_log");
        m.set(x, y + high + 1, z, COPPER);
        for (int d = 1; d <= 3; d++) for (int h = 0; h < (d == 2 ? 6 : 8); h++) m.set(x + (x < 0 ? -d : d), y + high - h, z, banner(h == 2 && d == 2 ? "white" : colour, "x", h == 0 ? "rod" : h == (d == 2 ? 5 : 7) ? "end" : "middle"));
    }

    /** One of their paints as a wall of it: what is dull as clay is mixed brighter. */
    private static String paint(int i) {
        String c = PAINT[Math.floorMod(i, 7)];
        return c + (c.equals("orange") || c.equals("yellow") || c.equals("white") ? "_terracotta" : "_concrete");
    }

    /** A cloth with a star on it. */
    private void hanging(int x, int top, int z, int half, int long_, int i) {
        String c = cloth(i), mark = c.equals("yellow") ? "white" : "yellow";
        for (int a = -half; a <= half; a++) {
            m.set(x + a, top + 1, z, banner(c, "x", "rod"));
            int end = long_ - (Math.floorMod(a + half, 2) == 0 ? 0 : 2);
            for (int d = 0; d < end; d++) {
                int b = Math.abs(d - half - 1), e = Math.abs(a);
                m.set(x + a, top - d, z, banner(half > 1 && (b == 0 || e == 0 || b == e) && b + e <= half + 1 && b <= half ? mark : c, "x", d == end - 1 ? "end" : "middle"));
            }
        }
    }

    /** Lamps on a line between two posts, that hangs down in the middle. */
    private void line(double[] a, double[] b, double sag) {
        double len = Math.hypot(b[0] - a[0], b[2] - a[2]);
        String last = "";
        int n = 0;
        for (double t = 0; t <= 1; t += .5 / len) {
            int x = (int) Math.round(a[0] + (b[0] - a[0]) * t), y = (int) Math.round(a[1] + (b[1] - a[1]) * t - sag * 4 * t * (1 - t)), z = (int) Math.round(a[2] + (b[2] - a[2]) * t);
            String at = x + "," + z;
            if (at.equals(last)) continue;
            last = at;
            if (m.empty(x, y, z)) m.set(x, y, z, n % 4 == 2 ? LIGHT : "chain[axis=" + (Math.abs(b[0] - a[0]) > Math.abs(b[2] - a[2]) ? "x" : "z") + "]");
            n++;
        }
    }

    private void strings() {
        for (int z = 26; z <= 44; z += 9) line(new double[] {-9, 11, z}, new double[] {9, 11, z}, 2);
        for (int side : new int[] {-1, 1}) {
            for (int z = 26; z <= 44; z += 9) {
                m.set(side * 9, 0, z, TRIM);
                for (int y = 1; y <= 11; y++) m.set(side * 9, y, z, "stripped_acacia_log");
                m.set(side * 9, 12, z, COPPER);
            }
            for (int z = 12; z >= -40; z -= 13) line(new double[] {side * 70, 13, z}, new double[] {side * 63, 13, z}, 1);
        }
    }

    // ---- the Stage -----------------------------------------------------------------------------------------------------------------------

    /** The bowl: fourteen rows of seats round a floor of painted boards, open where the main way comes in and goes out, under six sails on eight masts. */
    private void bowl() {
        boolean dark = won();
        String light = dark ? "waxed_copper_bulb[lit=false]" : LIGHT;
        for (int x = -31; x <= 31; x++) for (int z = -31; z <= 31; z++) {
            double d = Math.hypot(x, z), a = (Math.toDegrees(Math.atan2(z, x)) + 720) % 360;
            if (d > 30.4) continue;
            if (d < 13) {
                // The boards: a star of eight points, footlights round it.
                double arm = Math.abs(a % 45 - 22.5) / 22.5, star = 5 + 6.4 * Math.pow(arm, 1.6);
                m.set(x, 0, STAGE + z, d > 11.6 && d < 12.6 ? (int) (a / 6) % 2 == 0 ? light : TRIM : d < 2 ? COPPER : d < star ? (int) (a / 22.5) % 2 == 0 ? "magenta_terracotta" : "yellow_terracotta" : "acacia_planks");
                continue;
            }
            if (Math.abs(x) <= 7) continue;
            int row = (int) (d - 13), h = Math.max(1, (int) Math.round(row * .86));
            if (d <= 28) {
                double off = Math.abs((a % 45) - 22.5);
                boolean aisle = off * d * Math.PI / 180 < 1.4;
                for (int y = Math.max(1, h - 1); y <= h; y++) m.set(x, y, STAGE + z, y < h ? STONE.at(x, y, z) : aisle ? "smooth_sandstone" : row % 3 == 2 ? "cut_sandstone" : row % 6 == 0 && row > 0 && off < 1.5 ? light : PAINT[(int) (a / 45) % 7] + "_wool");
                if (Math.abs(x) <= 9) for (int y = 1; y <= h + 1; y++) m.set(x, y, STAGE + z, STONE);
            } else {
                // Its outside is an arcade with painted panels in it.
                double off = Math.abs((a % 11.25) - 5.625);
                for (int y = 1; y <= RIM; y++) {
                    boolean pier = off > 4.2, open = !pier && (y < 5 || y == 5 && off < 2.8);
                    if (y > 14) { // a gallery of cloth on posts goes round the top, and shows over the tents
                        m.set(x, y, STAGE + z, y >= RIM - 1 ? y == RIM && off < 2.8 ? "air" : TRIM : pier ? "smooth_sandstone" : y > 17 && d > 28.9 ? y == 18 && off < 1.4 ? "air" : (int) (a / 5.625) % 2 == 0 ? cloth((int) (a / 11.25)) + "_wool" : "white_wool" : "air");
                        continue;
                    }
                    m.set(x, y, STAGE + z, y == 15 ? off < 2.8 ? "air" : TRIM : y == 14 || y == 6 ? "cut_sandstone" : open && d > 28.9 ? "air" : open ? STONE.at(x, y, z) : pier ? "smooth_sandstone" : y > 7 && y < 13 && d > 28.9 ? y == 10 && off < 1 ? light : paint((int) (a / 11.25)) : STONE.at(x, y, z));
                }
            }
        }
        // Hollow under the seats, and lit there so that nothing breeds.
        for (int k = 0; k < 16; k++) {
            int x = (int) Math.round(Math.cos(k * Math.PI / 8 + .2) * 23), z = STAGE + (int) Math.round(Math.sin(k * Math.PI / 8 + .2) * 23);
            if (Math.abs(x) > 10) m.set(x, 1, z, "light[level=15]");
        }
        double[][] head = new double[8][], low = new double[8][];
        for (int k = 0; k < 8; k++) {
            double a = Math.toRadians(22.5 + 45 * k), c = Math.cos(a), s = Math.sin(a);
            for (int y = 0; y <= 44; y++) {
                double r = 30 + y * .07;
                int x = (int) Math.round(c * r), z = STAGE + (int) Math.round(s * r);
                for (int i = 0; i < (y < 20 ? 4 : 1); i++) m.set(x + (i & 1), Math.max(1, y), z + (i >> 1), y % 8 < 4 ? "stripped_acacia_wood" : "white_terracotta");
            }
            int hx = (int) Math.round(c * 33), hz = STAGE + (int) Math.round(s * 33);
            m.box(hx - 1, 45, hz, hx + 1, 45, hz, COPPER);
            m.box(hx, 45, hz - 1, hx, 45, hz + 1, COPPER);
            for (int y = 46; y <= 48; y++) m.set(hx, y, hz, y == 48 ? "lightning_rod" : light);
            head[k] = new double[] {c * 33, 43, STAGE + s * 33};
            low[k] = new double[] {c * 14, 23, STAGE + s * 14};
        }
        for (int k = 0; k < 8; k++) if (k != 1 && k != 5) sail(head[k], head[(k + 1) % 8], low[k], low[(k + 1) % 8], k); // open to the south and the north
        // The ring they are stayed to carries the lamps that light the boards.
        m.ring(0, STAGE, 13.2, 14.6, 22, 22, (x, y, z) -> COPPER);
        m.ring(0, STAGE, 13.4, 14.4, 21, 21, (x, y, z) -> Math.floorMod(x * 3 + z * 5, 4) == 0 ? light : "air");
        for (int k = 0; k < 8; k++) {
            double a = Math.toRadians(45 * k);
            int x = (int) Math.round(Math.cos(a) * 10.5), z = STAGE + (int) Math.round(Math.sin(a) * 10.5);
            if (Math.abs(x) < 8) continue;
            m.set(x, 1, z, k % 2 == 0 ? "note_block" : "smooth_sandstone_slab");
            m.set(x, 2, z, k % 2 == 0 ? "flower_pot" : "air");
        }
        spot(Use.KEEPER, 9, 1, STAGE - 3, 90);
        spot(Use.PERSON, -9, 1, STAGE + 3, 270);
        spot(Use.PERSON, -8, 1, STAGE - 4, 270);
        spot(Use.PERSON, 8, 1, STAGE + 4, 90);
    }

    // ---- the Seat ------------------------------------------------------------------------------------------------------------------------

    /** The hall: a drum with a dome of many colours; and at its back the fan, each plume with an eye of light. */
    private void seat(int y0) {
        fan(y0);
        for (int x = -19; x <= 19; x++) for (int z = -19; z <= 19; z++) {
            double d = Math.hypot(x, z), a = (Math.toDegrees(Math.atan2(z, x)) + 720) % 360;
            if (d > 18.4) continue;
            m.set(x, y0, SEAT + z, "smooth_sandstone");
            for (int h = 1; h <= 14; h++) {
                if (d <= 14.4) m.set(x, y0 + h, SEAT + z, "air");
                else if (d <= 16.4 || h > 13) {
                    double off = Math.abs(a % 22.5 - 11.25);
                    boolean pier = off > 8, arch = !pier && h >= 3 && h <= 9 + (off < 4 ? 1 : 0);
                    m.set(x, y0 + h, SEAT + z, h == 14 ? TRIM : h == 13 ? d < 15.3 && !pier ? LIGHT : "cut_sandstone" : h == 1 ? "cut_sandstone" : pier ? "smooth_sandstone" : arch ? d > 15.4 ? GLASS : d > 14.9 ? GLASS : "air" : h > 10 ? paint((int) (a / 22.5)) : STONE.at(x, h, z));
                }
            }
            // The dome swells out over the wall before it closes.
            for (int h = 14; h <= 32; h++) {
                double t = (h - 14) / 18.0, r = 17.6 * Math.pow(Math.max(0, 1 - Math.pow(t, 2.1)), .62) + 1.1 * Math.sin(Math.PI * Math.min(1, t * 2.2)), twist = a + h * 3;
                if (d <= r && d > r - 1.7 || h > 29 && d <= r) m.set(x, y0 + h, SEAT + z, Math.floorMod((int) (twist / 15), 6) == 5 || Math.floorMod((int) (twist / 15), 6) == 2 ? "waxed_exposed_cut_copper" : paint(Math.floorMod((int) (twist / 45), 4)));
                else if (d <= r) m.set(x, y0 + h, SEAT + z, "air");
            }
        }
        for (int h = 32; h <= 38; h++) m.set(0, y0 + h, SEAT, h < 36 ? COPPER : h == 36 ? LIGHT : "lightning_rod");
        door(y0);
        seatInside(y0);
    }

    /** Eleven plumes from one point behind the hall, the middle one longest; and in each an eye. */
    private void fan(int y0) {
        int z0 = SEAT - 21, by = y0 + 11;
        for (int x = -62; x <= 62; x++) for (int h = 1; h <= 79; h++) {
            double dx = x, dy = y0 + h - by, d = Math.hypot(dx, dy), a = Math.toDegrees(Math.atan2(dy, dx));
            if (a < -8 || a > 188) continue;
            int k = Math.max(0, Math.min(10, (int) Math.round(a / 18)));
            double off = (a - k * 18) * Math.PI / 180 * d, len = 44 + 22 * Math.pow(Math.sin(Math.toRadians(k * 18)), 1.5), t = d / len;
            if (t > 1 || d < 9) continue;
            double half = t < .72 ? .6 + d * .118 : (.6 + .72 * len * .118) * Math.sqrt(Math.max(0, 1 - Math.pow((t - .72) / .28, 2)));
            if (Math.abs(off) > half) continue;
            double eye = Math.hypot(off, d - len * .76);
            String c = cloth(k / 2);
            boolean edge = Math.abs(off) > half - 1.1;
            String b = eye < 1.7 ? won() ? other + "_stained_glass" : LIGHT : eye < 2.9 ? "blue_concrete" : eye < 4 ? COPPER : edge ? TRIM : Math.abs(off) < .6 ? COPPER : (int) (d + Math.abs(off) * 1.2) % 6 < 2 ? k % 2 == 0 ? "white_concrete" : "yellow_concrete" : c + "_concrete";
            m.set(x, y0 + h, z0, b);
            m.set(x, y0 + h, z0 - 1, eye < 1.7 ? LIGHT : edge ? TRIM : "smooth_red_sandstone");
        }
        // What it stands on: a wall behind the hall, stepped down to each side.
        for (int x = -24; x <= 24; x++) for (int h = 1; h <= 20 - Math.abs(x) * 2 / 3; h++) for (int z = z0 - 1; z <= z0 + 1; z++) m.set(x, y0 + h, z, STONE);
        if (attacked() && guns.size() == 4) for (int x = -11; x <= 11; x++) for (int h = 38; h <= 64; h++) {
            if (h < 42 && Math.floorMod(x, 6) < 42 - h) continue;
            m.set(x, y0 + h, z0 + 3 + (int) Math.round(Math.sin(x * .5 + h * .15)), h == 64 ? COPPER : "white_wool");
        }
    }

    private void door(int y0) {
        for (int z = SEAT + 12; z <= SEAT + 18; z++) for (int x = -7; x <= 7; x++) {
            double in = 5 + Math.sqrt(Math.max(0, 20 - x * x)), out = 5 + Math.sqrt(Math.max(0, 49 - x * x));
            for (int h = 1; h <= 12; h++) {
                if (Math.abs(x) <= 4 && h <= in) m.set(x, y0 + h, z, "air");
                else if (h <= out && z >= SEAT + 14) m.set(x, y0 + h, z, z == SEAT + 18 ? (Math.abs(x) + h) % 3 == 0 ? LIGHT : COPPER : "smooth_sandstone");
            }
        }
        for (int side : new int[] {-1, 1}) {
            hanging(side * 11, y0 + 13, SEAT + 17, 2, 11, side);
            spot(Use.GUARD, side * 8, y0 + 1, SEAT + 18, 0);
            spot(Use.BANNER, side * 11, y0 + 13, SEAT + 18, 0);
        }
        spot(Use.FLAG, 0, y0 + 60, SEAT - 18, 0);
    }

    private void seatInside(int y0) {
        for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) {
            double d = Math.hypot(x, z), a = (Math.toDegrees(Math.atan2(z, x)) + 720) % 360;
            if (d > 14.4) continue;
            m.set(x, y0, SEAT + z, d < 3 ? COPPER : Math.abs(d - 9) < .6 ? (int) (a / 12) % 2 == 0 ? LIGHT : TRIM : d < 9 ? (int) ((a + d * 7) / 30) % 2 == 0 ? "magenta_terracotta" : "yellow_terracotta" : "acacia_planks");
            if (Math.abs(x) <= 1 && z > 4) m.set(x, y0 + 1, SEAT + z, cloth(0) + "_carpet");
        }
        // The seat stands on a round stage of its own, with a shell open behind it, ribbed like a fan.
        for (int i = 0; i < 2; i++) for (int x = -8; x <= 8; x++) for (int z = -14; z <= -3; z++) {
            double d = Math.hypot(x, z + 11);
            if (Math.hypot(x, z) < 14 && d < 7.6 - i * 2) m.set(x, y0 + 1 + i, SEAT + z, d > 6.6 - i * 2 ? (x + z) % 2 == 0 ? LIGHT : TRIM : "red_terracotta");
        }
        for (int x = -8; x <= 8; x++) for (int h = 3; h <= 14; h++) {
            double d = Math.hypot(x, h - 3), a = Math.toDegrees(Math.atan2(h - 3, x));
            if (d < 3 || d > 8.4 + Math.abs(Math.sin(Math.toRadians(a * 5)))) continue;
            m.set(x, y0 + h, SEAT - 12, d > 7.6 ? COPPER : Math.abs(a % 36 - 18) > 14 ? LIGHT : (int) (a / 36) % 2 == 0 ? cloth(0) + "_concrete" : "yellow_concrete");
        }
        m.box(-1, y0 + 3, SEAT - 11, 1, y0 + 5, SEAT - 11, "red_terracotta");
        m.box(0, y0 + 4, SEAT - 11, 0, y0 + 6, SEAT - 11, cloth(0) + "_wool");
        // Those who play for whoever sits there: a drum, a row of pipes, and stools.
        for (int side : new int[] {-1, 1}) {
            for (int z = -4; z <= 4; z++) {
                int x = side * 12, high = 3 + Math.abs(z);
                if (side < 0) for (int h = 1; h <= high; h++) m.set(x, y0 + h, SEAT + z, h == high ? TRIM : COPPER);
            }
            m.set(side * 10, y0 + 1, SEAT - 5, "note_block");
            m.set(side * 10, y0 + 1, SEAT + 8, "smooth_sandstone_slab");
        }
        m.ring(-9, SEAT + 6, 0, 1.6, y0 + 1, y0 + 2, (x, y, z) -> y == y0 + 1 ? "red_terracotta" : "white_wool");
        // The board, in a round frame of lamps: each ship that is out is a light.
        for (int z = -3; z <= 5; z++) for (int h = 1; h <= 9; h++) {
            double d = Math.hypot(z - 1, h - 5);
            if (d > 4.4) continue;
            m.set(12, y0 + h, SEAT + z, d > 3.4 ? (z + h) % 2 == 0 ? LIGHT : COPPER : "blue_concrete");
            if (d <= 3.4 && Mason.chance(z, h, 5, 73) < .35) m.set(11, y0 + h, SEAT + z, "end_rod[facing=west]");
        }
        // Cloths fall from the top of the dome to its foot, and lamps between them.
        for (int k = 0; k < 8; k++) {
            double a = Math.toRadians(22.5 + 45 * k);
            for (double t = 0; t <= 1; t += .03) {
                double r = 1.5 + 12 * t;
                int x = (int) Math.round(Math.cos(a) * r), z = (int) Math.round(Math.sin(a) * r), y = y0 + 25 - (int) Math.round(9 * Math.pow(t, .6) + 4 * Math.sin(Math.PI * t));
                for (int o = 0; o < 2; o++) if (m.empty(x + (k % 4 < 2 ? o : 0), y, SEAT + z + (k % 4 < 2 ? 0 : o))) m.set(x + (k % 4 < 2 ? o : 0), y, SEAT + z + (k % 4 < 2 ? 0 : o), stripe(k));
            }
            double b = Math.toRadians(45 * k);
            int x = (int) Math.round(Math.cos(b) * 7), z = (int) Math.round(Math.sin(b) * 7);
            for (int y = y0 + 11 + k % 2 * 2; y <= y0 + 26 && m.empty(x, y, SEAT + z); y++) m.set(x, y, SEAT + z, y == y0 + 11 + k % 2 * 2 ? LIGHT : "chain");
        }
        spot(Use.LEADER, 0, y0 + 3, SEAT - 9, 0);
        spot(Use.BOARD, 8, y0 + 1, SEAT + 1, 270);
        for (int side : new int[] {-1, 1}) spot(Use.PERSON, side * 8, y0 + 1, SEAT - 3, side < 0 ? 270 : 90);
    }

    // ---- the fair ---------------------------------------------------------------------------------------------------------------------------

    /** A wheel 30 high with a car on each of its spokes. */
    private void wheel(int cx, int cz) {
        int cy = 19;
        for (int z : new int[] {cz - 2, cz + 2}) {
            for (int x = -15; x <= 15; x++) for (int h = -15; h <= 15; h++) {
                double d = Math.hypot(x, h), a = (Math.toDegrees(Math.atan2(h, x)) + 720) % 360;
                double spoke = Math.min(a % 30, 30 - a % 30) * d * Math.PI / 180;
                if (Math.abs(d - 14.3) < .6) m.set(cx + x, cy + h, z, (int) (a / 7.5) % 2 == 0 ? LIGHT : COPPER);
                else if (d < 14 && spoke < .55) m.set(cx + x, cy + h, z, d < 2 ? COPPER : "white_terracotta");
            }
            for (int y = 1; y < cy; y++) for (int side : new int[] {-1, 1}) m.set(cx + side * (int) Math.round((cy - y) * .5), y, z + (z < cz ? -1 : 1), "stripped_acacia_wood");
        }
        m.box(cx, cy, cz - 3, cx, cy, cz + 3, COPPER);
        for (int k = 0; k < 12; k++) {
            double a = Math.toRadians(k * 30);
            int x = cx + (int) Math.round(Math.cos(a) * 14.3), y = cy + (int) Math.round(Math.sin(a) * 14.3) - 1;
            String c = PAINT[k % 7] + "_terracotta";
            for (int dx = -1; dx <= 1; dx++) {
                m.set(x + dx, y - 1, cz, c);
                m.set(x + dx, y - 1, cz + 1, c);
                m.set(x + dx, y - 1, cz - 1, c);
                m.set(x + dx, y + 2, cz, c);
            }
            for (int side : new int[] {-1, 1}) m.box(x + side, y, cz, x + side, y + 1, cz, "acacia_fence");
        }
        for (int x = cx - 6; x <= cx + 6; x++) for (int z = cz + 5; z <= cz + 9; z++) m.set(x, 0, z, Math.abs(x - cx) == 6 || z == cz + 9 ? TRIM : "acacia_planks");
        m.set(cx - 5, 1, cz + 6, LIGHT);
        m.set(cx + 5, 1, cz + 6, LIGHT);
    }

    /** A round that turns, with beasts to ride on it. */
    private void carousel(int cx, int cz) {
        m.ring(cx, cz, 0, 8.4, 1, 1, (x, y, z) -> (int) ((Math.toDegrees(Math.atan2(z - cz, x - cx)) + 720) / 22.5) % 2 == 0 ? "white_terracotta" : "orange_terracotta");
        m.ring(cx, cz, 8.4, 9.4, 1, 1, (x, y, z) -> "smooth_sandstone_slab");
        m.ring(cx, cz, 0, 1.6, 2, 8, (x, y, z) -> y % 2 == 0 ? COPPER : LIGHT);
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4;
            int x = cx + (int) Math.round(Math.cos(a) * 5.8), z = cz + (int) Math.round(Math.sin(a) * 5.8), up = k % 2;
            for (int y = 2; y <= 8; y++) m.set(x, y, z, "acacia_fence");
            boolean alongX = Math.abs(Math.sin(a)) > .6;
            String c = PAINT[k % 7] + "_wool";
            for (int d = -1; d <= 1; d++) m.set(alongX ? x + d : x, 3 + up, alongX ? z : z + d, c);
            m.set(alongX ? x + (Math.sin(a) > 0 ? 1 : -1) : x, 4 + up, alongX ? z : z + (Math.cos(a) > 0 ? -1 : 1), c);
        }
        for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++) {
            double d = Math.hypot(x, z);
            if (d > 9.6) continue;
            int y = 9 + (int) Math.round(5 * Math.pow(1 - d / 9.6, 1.3)), s = (int) ((Math.toDegrees(Math.atan2(z, x)) + 720) / 22.5) % 2;
            m.set(cx + x, y, cz + z, s == 0 ? cloth(0) + "_wool" : "white_wool");
            if (d > 8.6) m.set(cx + x, 8, cz + z, (x + z) % 2 == 0 ? LIGHT : COPPER);
        }
        for (int y = 14; y <= 17; y++) m.set(cx, y, cz, y == 14 ? COPPER : "lightning_rod");
    }

    /** The Exchange: tents round an open floor, each with what it sells laid out before it. */
    private void exchange() {
        for (int x = -55; x <= -10; x++) for (int z = 27; z <= 46; z++) m.set(x, 0, z, (Math.floorDiv(x, 3) + Math.floorDiv(z, 3)) % 2 == 0 ? "smooth_red_sandstone" : "smooth_sandstone");
        String[][] ware = {{"melon", "pumpkin"}, {"amethyst_block", "purpur_block"}, {"honeycomb_block", "hay_block"}, {"cyan_glazed_terracotta", "red_glazed_terracotta"}, {"sponge", "tube_coral_block"}};
        int[][] at = {{-49, 41, 0}, {-49, 31, 0}, {-36, 31, 1}, {-23, 31, 1}, {-36, 42, 3}};
        for (int i = 0; i < at.length; i++) {
            int x = at[i][0], z = at[i][1], dir = at[i][2];
            tent(x, z, 4.4, 4, 5, dir, i % 2 == 0 ? cloth(i) + "_wool" : PAINT[i % 7] + "_wool", "white_wool");
            m.box(x - 1, 1, z - 1, x + 1, 1, z + 1, "acacia_planks");
            m.set(x, 1, z, "barrel[facing=up]");
            m.set(x - 1, 2, z - 1, ware[i][0]);
            m.set(x + 1, 2, z + 1, ware[i][1]);
            int fx = dir == 0 ? 6 : 0, fz = dir == 1 ? 6 : dir == 3 ? -6 : 0;
            m.set(x + fx + (fx == 0 ? 3 : 0), 1, z + fz + (fz == 0 ? 3 : 0), ware[i][0]);
            m.set(x + fx - (fx == 0 ? 3 : 0), 1, z + fz - (fz == 0 ? 3 : 0), "barrel[facing=up]");
        }
        m.box(-24, 1, 41, -18, 1, 41, "acacia_planks");
        m.box(-24, 1, 42, -24, 1, 44, "acacia_planks");
        m.set(-24, 2, 41, LIGHT);
        m.set(-18, 2, 41, "gold_block");
        for (int x = -24; x <= -18; x += 6) for (int y = 2; y <= 5; y++) m.set(x, y, 45, "acacia_fence");
        for (int x = -25; x <= -17; x++) for (int z = 41; z <= 46; z++) m.set(x, 6 + (z - 41) / 3, z, stripe(x));
        spot(Use.KEEPER, -21, 1, 43, 180);
        spot(Use.PERSON, -30, 1, 37, 270);
        spot(Use.PERSON, -42, 1, 37, 90);
    }

    /** Envoys' Row: eight painted fronts, each in its own people's colour, along a street with awnings. */
    private void row() {
        for (int i = 0; i < 8; i++) {
            boolean north = i % 2 == 0;
            House h = new House(12 + i / 2 * 11, north ? 26 : 40, north ? "south" : "north", 9, 8, 0);
            townhouse(h, 1, GUESTS[i], GUESTS[i], i);
            for (int u = 2; u <= 6; u++) for (int v = 2; v <= 5; v++) h.set(u, 1, v, GUESTS[i] + "_carpet");
            for (int u = 3; u <= 5; u++) h.set(u, 1, 6, "smooth_sandstone_slab[type=top]");
            h.set(3, 2, 6, "candle[candles=3,lit=true]");
            h.set(1, 1, 6, "barrel[facing=up]");
            h.set(7, 1, 6, "bookshelf");
            h.set(1, 1, 3, "acacia_stairs[facing=" + h.toward("left") + "]");
            h.set(7, 1, 3, "acacia_stairs[facing=" + h.toward("right") + "]");
            int[] at = h.at(4, 4);
            spot(Use.ENVOY, at[0], 1, at[1], north ? 0 : 180);
        }
        for (int x = 57; x <= 71; x++) for (int z = 28; z <= 43; z++) {
            boolean edge = x == 57 || x == 71 || z == 28 || z == 43;
            m.set(x, 0, z, edge ? TRIM : "smooth_sandstone");
            if (edge && !(x == 57 && z > 33 && z < 40)) m.set(x, 1, z, "acacia_fence");
        }
        for (int z : new int[] {28, 43}) pennant(71, 1, z, 7, cloth(z));
        spot(Use.KEEPER, 10, 1, 37, 90);
        spot(Use.EMBASSY, 64, 1, 36, 90);
    }

    /** A narrow house with a painted front that stands up past its roof in a curve, and an awning over its door. */
    private void townhouse(House h, int storeys, String paint, String awning, int n) {
        int w = h.wide - 1, d = h.deep - 1, top = storeys * 5, mid = w / 2;
        String wall = paint + "_terracotta";
        for (int u = 0; u <= w; u++) for (int v = 0; v <= d; v++) {
            boolean edge = u == 0 || u == w || v == 0 || v == d, corner = (u == 0 || u == w) && (v == 0 || v == d);
            h.set(u, 0, v, edge ? "cut_sandstone" : "acacia_planks");
            for (int y = 1; y <= top; y++) {
                int[] at = h.at(u, v);
                h.set(u, y, v, corner ? "smooth_sandstone" : edge ? y % 5 == 0 ? "cut_sandstone" : v == 0 ? wall : y < 3 ? STONE.at(at[0], y, at[1]) : wall : y % 5 == 0 ? y == top ? "smooth_sandstone" : "acacia_planks" : "air");
            }
            // The roof lies flat behind the front, with a rim, a tank and a plant or two.
            if (edge) h.set(u, top + 1, v, "smooth_sandstone_slab");
        }
        for (int u = 0; u <= w; u++) {
            double r = Math.abs(u - mid) / (mid + .5);
            int up = n % 3 == 0 ? (int) Math.round(4 * Math.sqrt(1 - r * r)) : n % 3 == 1 ? 4 - Math.abs(u - mid) : Math.abs(u - mid) <= 2 ? 3 : 1;
            for (int y = 1; y <= up; y++) h.set(u, top + y, 0, y == up ? TRIM : wall);
        }
        h.set(mid, top + 2, 0, LIGHT);
        // Cloth is stretched over the back of it, for the shade.
        for (int u = 1; u < w; u++) for (int v = 3; v < d; v++) h.set(u, top + 3 + (v < 5 ? 1 : 0), v, u % 2 == 0 ? awning + "_wool" : "white_wool");
        for (int u : new int[] {1, w - 1}) for (int v : new int[] {3, d - 1}) for (int y = 1; y <= (v < 5 ? 3 : 2); y++) h.set(u, top + y, v, "acacia_fence");
        for (int s = 0; s < storeys; s++) {
            for (int y = s * 5 + 2; y <= s * 5 + 3; y++) {
                for (int u : new int[] {1, w - 1}) {
                    h.set(u, y, 0, GLASS);
                    h.set(u, y, d, GLASS);
                }
                if (s > 0) for (int u = mid - 1; u <= mid + 1; u++) h.set(u, y, 0, u == mid ? "air" : GLASS);
                for (int v = 3; v < d; v += 2) for (int u : new int[] {0, w}) h.set(u, y, v, GLASS);
            }
            if (s > 0) {
                h.set(mid, s * 5 + 1, 0, "air");
                for (int u = mid - 2; u <= mid + 2; u++) {
                    h.set(u, s * 5, -1, "acacia_planks");
                    h.set(u, s * 5 + 1, -1, "acacia_fence");
                }
            }
            h.set(mid, s * 5 + 4, 4, "lantern[hanging=true]");
        }
        for (int u = mid - 1; u <= mid + 1; u++) for (int y = 1; y <= 3; y++) h.set(u, y, 0, "air");
        for (int u = 0; u <= w; u++) for (int v = -1; v >= -2; v--) h.set(u, v == -1 ? 5 : 4, v, u % 2 == 0 ? awning + "_wool" : "white_wool");
        h.set(0, 1, -1, "chiseled_sandstone");
        h.set(0, 2, -1, "potted_red_tulip");
        h.set(w, 1, -1, "chiseled_sandstone");
        h.set(w, 2, -1, LIGHT);
        h.set(2, top + 1, d - 2, n % 2 == 0 ? COPPER : "barrel[facing=up]");
        h.set(2, top + 2, d - 2, n % 2 == 0 ? COPPER : "potted_orange_tulip");
    }

    private void homes() {
        int n = 0;
        for (int side : new int[] {-1, 1}) {
            for (int z : new int[] {13, 3, -7, -17, -27, -37}) {
                home(side < 0 ? -78 : 71, z, side < 0 ? "east" : "west", 2 + n % 2, n++);
                if (z > -30 && !(side > 0 && z < -10)) home(side < 0 ? -62 : 55, z, side < 0 ? "west" : "east", 2 + (n + 1) % 2, n++);
            }
            for (int x : new int[] {47, 58}) home(side < 0 ? -x - 8 : x, -56, "south", 2 + n % 2, n++);
            if (side < 0) home(-52, 9, "south", 2, n++);
            else home(43, 9, "south", 2, n++);
        }
    }

    private void home(int x, int z, String door, int storeys, int n) {
        House h = new House(x, z, door, 9, 8, 0);
        townhouse(h, storeys, PAINT[(n * 3 + seed) % 7], cloth(n), n);
        h.set(1, 1, 6, "smoker[facing=" + h.toward("out") + ",lit=true]");
        h.set(2, 1, 6, "barrel[facing=up]");
        h.set(1, 1, 4, n % 2 == 0 ? "loom[facing=" + h.toward("right") + "]" : "note_block");
        for (int u = 3; u <= 5; u++) h.set(u, 1, 4, "acacia_slab[type=top]");
        h.set(4, 2, 4, "candle[candles=3,lit=true]");
        for (int y = 1; y < storeys * 5; y++) h.set(7, y, 6, "ladder[facing=" + h.toward("out") + "]");
        for (int s = 1; s < storeys; s++) {
            int y = s * 5 + 1;
            for (int u : s == 1 ? new int[] {1, 3} : new int[] {1}) {
                h.set(u, y, 6, own + "_bed[part=head,facing=" + h.toward("in") + "]");
                h.set(u, y, 5, own + "_bed[part=foot,facing=" + h.toward("in") + "]");
            }
            h.set(2, y, 6, n % 2 == 0 ? "bookshelf" : "note_block");
            h.set(1, y, 1, "barrel[facing=up]");
            for (int u = 3; u <= 5; u++) for (int v = 2; v <= 3; v++) h.set(u, y, v, (u + v) % 2 == 0 ? own + "_carpet" : "yellow_carpet");
        }
    }

    // ---- the front --------------------------------------------------------------------------------------------------------------------------------

    /** Four great tents, open all round, for the empire's own ships to wait under; the fourth is the Yard. */
    private void berths() {
        int[] at = {-31, -61, 61, 31};
        for (int n = 0; n < 4; n++) {
            int cx = at[n], cz = 65;
            for (int x = cx - 13; x <= cx + 13; x++) for (int z = 50; z <= FRONT; z++) {
                double d = Math.hypot(x - cx, z - cz);
                boolean rim = Math.abs(x - cx) == 13 || z == 50;
                m.set(x, 0, z, rim ? Math.floorMod(x + z, 5) == 0 ? LIGHT : TRIM : (int) (d / 3) % 2 == 0 ? "smooth_red_sandstone" : "smooth_sandstone");
                double e = Math.max(Math.abs(x - cx) / 13.6, Math.abs(z - cz) / 15.6), away = Math.min(Math.abs(x - cx) / 13.6, Math.abs(z - cz) / 15.6);
                double top = n % 3 == 0 ? 4 : 9, y = 13 + top * Math.pow(1 - e, 1.7) - 1.6 * e * (1 - away), below = 13 + top * Math.pow(Math.max(0, 1 - e - 1 / 14.0), 1.7) - 1.6;
                double turn = Math.toDegrees(Math.atan2((z - cz) / 15.0, (x - cx) / 13.0)) + 720;
                String c = (int) (turn / 15) % 2 == 0 ? n % 3 == 0 ? cloth(n / 3) + "_wool" : (n == 1 ? "yellow" : "cyan") + "_wool" : "white_wool";
                for (int h = (int) Math.min(Math.round(y), Math.round(below) + 1); h <= Math.round(y); h++) m.set(x, h, z, c);
                if ((Math.abs(x - cx) == 13 || z == 50 || z == FRONT) && Math.floorMod(x + z, 3) != 0) m.set(x, (int) Math.round(y) - 1, z, c);
                if (attacked() && z == FRONT) for (int h = 1; h < Math.round(y); h++) m.set(x, h, z, h % 5 == 4 ? TRIM : c); // the curtain falls
            }
            for (int dx : new int[] {-13, 13}) for (int z : new int[] {50, 65, FRONT}) {
                for (int y = 1; y <= 15; y++) m.set(cx + dx, y, z, y % 6 < 3 ? "stripped_acacia_log" : "white_terracotta");
                m.set(cx + dx, 16, z, COPPER);
            }
            int up = n % 3 == 0 ? 18 : 23;
            for (int y = up; y <= up + 5; y++) m.set(cx, y, cz, y < up + 2 ? COPPER : y < up + 5 ? "stripped_acacia_log" : "lightning_rod");
            for (int d = 1; d <= 4; d++) for (int y = 0; y < 4 - d / 2; y++) m.set(cx + d, up + 4 - y - d / 3, cz, cloth(n) + "_wool");
            for (int[] l : new int[][] {{-6, 58}, {6, 58}, {-6, 72}, {6, 72}}) m.set(cx + l[0], 14, l[1], LIGHT);
            if (n == 3) {
                yard(cx);
                continue;
            }
            spot(Use.WAITING, cx, 1, 65, 0);
            for (int side : new int[] {-1, 1}) for (int z = 54; z < 76; z += 9) {
                m.set(cx + side * 11, 1, z, "barrel[facing=up]");
                m.set(cx + side * 11, 1, z + 1, PAINT[(z + n) % 7] + "_terracotta");
                m.set(cx + side * 11, 2, z + 1, LIGHT);
            }
        }
    }

    /** The Yard: a ship being painted. */
    private void yard(int cx) {
        for (int z = 55; z <= 71; z++) {
            double w = 3.8 * Math.sin(Math.PI * (z - 53) / 21.0);
            for (int k = 0; k <= 20; k++) {
                double a = Math.PI * 2 * k / 20;
                int x = cx + 1 + (int) Math.round(Math.cos(a) * w), y = 5 + (int) Math.round(Math.sin(a) * w * .8);
                m.set(x, y, z, z % 5 == 0 ? COPPER : z < 60 ? "white_concrete" : z < 65 ? (z + k / 3) % 2 == 0 ? "magenta_concrete" : "yellow_concrete" : k == 5 ? GLASS : "light_gray_concrete");
            }
            if (z % 6 == 0) for (int side : new int[] {-1, 1}) m.box(cx + 1 + side * 2, 1, z, cx + 1 + side * 2, 2, z, "acacia_fence");
        }
        for (int z = 55; z <= 73; z += 6) {
            m.set(cx + 10, 1, z, "smithing_table");
            m.set(cx + 10, 1, z + 1, "blast_furnace[facing=west,lit=true]");
            m.set(cx + 10, 1, z + 2, "barrel[facing=west]");
            m.set(cx + 10, 2, z + 2, PAINT[z % 7] + "_wool");
        }
        for (int z = 67; z <= 72; z++) m.set(cx - 8, 1, z, "acacia_planks");
        m.set(cx - 8, 2, 68, LIGHT);
        spot(Use.KEEPER, cx - 10, 1, 70, 270);
        spot(Use.PERSON, cx - 5, 1, 58, 270);
        spot(Use.PERSON, cx + 7, 1, 64, 90);
    }

    /** An arch of lamps over the way in, with a sun at the top of it. */
    private void gate() {
        for (int x = -15; x <= 15; x++) for (int y = 1; y <= 32; y++) for (int z = 78; z <= 79; z++) {
            double d = y < 5 ? Math.abs(x) : Math.hypot(x, y - 5), a = Math.toDegrees(Math.atan2(y - 5, x));
            if (d > 10.2 && d < 13.4) m.set(x, y, z, d > 12.4 || d < 11 ? COPPER : z == 79 && ((int) (y < 5 ? y : a / 5) & 1) == 0 ? LIGHT : (y < 5 ? y / 4 : (int) (a / 20)) % 2 == 0 ? "magenta_terracotta" : "yellow_terracotta");
            double s = 1.3 * Math.hypot(x, y - 18), t = Math.toDegrees(Math.atan2(y - 18, x)) + 720;
            if (s < 6.6 && s < 3.6 + 3 * (1 - Math.abs(t % 45 - 22.5) / 22.5) * 1.1) m.set(x, y, z, s < 2.4 ? LIGHT : s < 3.4 ? COPPER : "orange_concrete");
        }
        for (int side : new int[] {-1, 1}) {
            hanging(side * 15, 9, 80, 1, 7, side);
            spot(Use.GUARD, side * 8, 1, FRONT + 4, 0);
        }
        if (attacked()) for (int x = -10; x <= 10; x++) for (int y = 1; y <= 5 + Math.sqrt(104 - x * x); y++) m.set(x, y, 78, y % 6 == 5 ? TRIM : x / 2 % 2 == 0 ? cloth(0) + "_wool" : "white_wool");
    }

    private void field() {
        for (int x = -HALF; x <= HALF; x++) for (int z = FRONT + 1; z <= FIELD; z++) if (Math.abs(x) > 6) m.set(x, 0, z, Mason.chance(x, 0, z, 74) < .75 ? "smooth_sandstone" : "cut_sandstone");
        int n = 0;
        for (int cx : new int[] {-61, -24, 24, 61}) {
            String c = PAINT[n++ % 4] + "_terracotta";
            for (int x = cx - 17; x <= cx + 17; x++) for (int z = 84; z <= 143; z++) {
                int d = Math.min(17 - Math.abs(x - cx), Math.min(z - 84, 143 - z));
                double r = Math.hypot(x - cx, z - 114), a = Math.toDegrees(Math.atan2(z - 114, x - cx)) + 720;
                double star = 5 + 7 * Math.pow(Math.abs(a % 45 - 22.5) / 22.5, 1.5);
                String b = d == 0 ? (x + z) % 6 == 0 ? LIGHT : TRIM : r < star ? c : r > 13 && r < 14.4 ? c : Math.abs(x - cx) < 1 && r > 15 && d > 3 ? c : null;
                if (b != null && Math.abs(x) > 6) m.set(x, 0, z, b);
            }
            spot(Use.PAD, cx, 1, 114, 180);
            m.set(cx + 6, 1, 82, "barrel[facing=up]");
            m.set(cx + 7, 1, 82, "barrel[facing=south]");
            m.set(cx - 6, 1, 82, "water_cauldron[level=3]");
        }
        for (int side : new int[] {-1, 1}) for (int z = 88; z <= 140; z += 13) pennant(side * 8, 1, z, 11, cloth(z / 13));
        for (int z = 88; z <= 140; z += 26) line(new double[] {-8, 11, z}, new double[] {8, 11, z}, 2);
        m.box(9, 1, 83, 11, 1, 83, "acacia_planks");
        m.set(9, 2, 83, LIGHT);
        spot(Use.KEEPER, 10, 1, 85, 0);
    }

    // ---- guns ---------------------------------------------------------------------------------------------------------------------------------------

    /** Four horns of copper on striped towers; what they blow is not music. */
    private void guns() {
        for (int i = 0; i < 4; i++) {
            int side = i % 2 == 0 ? -1 : 1, x = side * (i < 2 ? 75 : 70), z = i < 2 ? 45 : -66, y = 26;
            for (int h = 1; h <= y; h++) for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) {
                double d = Math.hypot(dx, dz), r = h >= y - 1 ? 5.6 : h >= y - 3 ? 4.6 : 3.7;
                if (d > r) continue;
                double turn = Math.toDegrees(Math.atan2(dz, dx)) + 720 + h * 14;
                m.set(x + dx, h, z + dz, h == y ? d > 4.6 ? TRIM : "acacia_planks" : h >= y - 3 || h < 3 ? "cut_sandstone" : (int) (turn / 60) % 2 == 0 ? "white_terracotta" : i % 2 == 0 ? "magenta_terracotta" : "orange_terracotta");
            }
            horn(x, y, z, i < 2 ? 1 : -1, guns.contains(i));
            spot(Use.GUN, x, y + 1, z, i < 2 ? 0 : 180);
        }
    }

    private void horn(int x, int y, int z, int dir, boolean out) {
        for (int side : new int[] {-1, 1}) m.box(x + side * 3, y + 1, z - 1, x + side * 3, y + (out ? 4 : 7), z + 1, "stripped_acacia_wood");
        for (int d = -8; d <= (out ? 6 : 20); d++) {
            double r = d < -3 ? 1.6 : d < 8 ? 2.2 : 2.2 + Math.pow((d - 8) / 12.0, 2) * 3.4;
            int by = y + 6 + (out ? -Math.max(0, d) / 2 : (int) Math.round(d * .4)), w = (int) Math.ceil(r);
            for (int a = -w; a <= w; a++) for (int b = -w; b <= w; b++) {
                double e = Math.hypot(a, b);
                if (e > r + .2 || d > 14 && e < r - 1.2 && d != 16) continue;
                if (out && Mason.chance(x + a, by + b, z + d, 75) < .22) continue;
                m.set(x + a, by + b, z + dir * d, out ? Mason.chance(a, b, d, 76) < .5 ? "coal_block" : "black_concrete" : d == 16 && e < r - 1.2 ? LIGHT : d % 6 == 0 ? "waxed_exposed_copper" : d == 20 ? "gold_block" : COPPER);
            }
        }
        // One light on its back, by which the four can be counted at night.
        if (!out) m.box(x - 1, y + 9, z - dir * 2, x + 1, y + 10, z - dir, LIGHT);
        else {
            smoke(x, y + 9, z);
            smoke(x + 2, y + 2, z + 3);
            smoke(x - 2, y + 2, z - 3);
        }
    }
}
