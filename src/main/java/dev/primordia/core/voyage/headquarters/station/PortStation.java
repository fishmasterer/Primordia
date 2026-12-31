package dev.primordia.core.voyage.headquarters.station;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqModels;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqPlan;

import java.util.ArrayList;
import java.util.List;

/**
 * The Port, a Trader empire's headquarters: a merchant's balance hung in open space. Two oval docks are its pans, slung from
 * one long beam; the trading floor is the round hub under the pivot; and the leader sits where the two sides are weighed. The beam
 * tips toward the pan where the empire's own ships load, as theirs is the heavier.
 *
 * <p>East is where players dock. From there one straight way leads west, over the trading floor, to the Seat, with the great round
 * window behind it. Heights are counted from the main way's floor: one stands at 0 on it.
 */
public final class PortStation {
    static final String S = "primordia:station_";
    static final String HULL = S + "hull", RIB = S + "rib[axis=y]", RIBX = S + "rib[axis=x]", RIBZ = S + "rib[axis=z]", TRIM = S + "trim", BAND = S + "band",
            STRIP = S + "strip[upright=false]", POST = S + "strip[upright=true]", COOL = S + "strip_cool[upright=true]", LAMP = S + "lamp", GLASS = S + "glass", DECK = S + "deck",
            DARK = S + "deck_dark", GLOWX = S + "deck_lit[axis=x]", GLOWZ = S + "deck_lit[axis=z]", PANEL = S + "panel", SKIRT = S + "skirting",
            TRUSS = S + "truss", GRATE = S + "grate", PRICES = S + "prices", RAIL = S + "railing";
    static final String LANTERN = "minecraft:lantern[hanging=true]", CHAIN = "minecraft:chain[axis=y]";

    /** The hub's outer wall, the two docks' middles, and their size from the middle. */
    static final int HUB = 24, DOCK = 66, ACROSS = 20, ALONG = 42;
    /** How far below the main way the empire's own dock hangs. */
    static final int LOW = -10;

    public final Canvas c = new Canvas(-108, -76, -96, 108, 92, 96);
    public final List<Spot> spots = new ArrayList<>();

    /** The dye of the empire's cloth. */
    final String dye;

    private PortStation(String dye) {
        this.dye = dye;
    }

    /** The Port as the rules want it. */
    public static HqPlan plan(HqModels.Dress dress) {
        PortStation p = make(dress.colour());
        CityBuilder.Plan blocks = new CityBuilder.Plan(108);
        p.c.each(blocks::set);
        List<HqPlan.Spot> spots = new ArrayList<>();
        // The two by the leader come first: the rules look for them there.
        for (Spot s : p.spots.stream().sorted(java.util.Comparator.comparing(s -> !s.id().startsWith("guard/seat"))).toList()) {
            HqPlan.Use use = switch (s.kind()) {
                case "berth" -> HqPlan.Use.BERTH;
                case "waiting" -> HqPlan.Use.WAITING;
                case "leader" -> HqPlan.Use.LEADER;
                case "keeper", "dockmaster" -> HqPlan.Use.KEEPER;
                case "guard" -> HqPlan.Use.GUARD;
                case "courtier", "person" -> HqPlan.Use.PERSON;
                case "envoy" -> HqPlan.Use.ENVOY;
                case "board" -> HqPlan.Use.BOARD;
                case "gun" -> HqPlan.Use.GUN;
                case "embassy" -> HqPlan.Use.EMBASSY;
                case "banner" -> HqPlan.Use.BANNER;
                case "flag" -> HqPlan.Use.FLAG;
                default -> throw new IllegalStateException("no use for " + s.id());
            };
            spots.add(new HqPlan.Spot(use, s.x(), s.y(), s.z(), s.yaw()));
        }
        HqPlan.Box seat = new HqPlan.Box(-48, 4, -13, -25, 24, 13), dock = new HqPlan.Box(52, 0, -48, 91, 12, 48), exchange = new HqPlan.Box(-10, 0, 25, 10, 12, 56),
                row = new HqPlan.Box(-10, 0, -56, 10, 12, -25), yard = new HqPlan.Box(27, 0, -28, 47, 8, -8), own = new HqPlan.Box(-24, -7, -22, 24, 20, 22);
        return new HqPlan(HqKind.Form.STATION, blocks, spots, List.of(new HqPlan.Room(HqPlace.SEAT, seat), new HqPlan.Room(HqPlace.DOCK, dock), new HqPlan.Room(HqPlace.EXCHANGE, exchange),
                new HqPlan.Room(HqPlace.YARD, yard), new HqPlan.Room(HqPlace.ROW, row), new HqPlan.Room(HqPlace.OWN, own)),
                List.of(seat, dock, exchange, row, yard, own, new HqPlan.Box(-24, 0, -24, 24, 34, 24), // the hub, with its dome
                        new HqPlan.Box(25, 0, -8, 51, 8, 8), new HqPlan.Box(27, 0, 8, 47, 14, 28), new HqPlan.Box(27, 9, -28, 47, 14, -8), // the main way, the guests' pod and the Yard's roof
                        new HqPlan.Box(-91, LOW, -48, -49, LOW + 14, 48), new HqPlan.Box(-48, LOW, -3, -17, -2, 3), new HqPlan.Box(45, 0, -48, 51, 12, 48))); // their own dock and the way to it
    }

    public static PortStation make(String dye) {
        PortStation p = new PortStation(dye);
        p.keel();
        p.hub();
        p.pillar();
        p.dock(DOCK, 0, 1);
        p.dock(-DOCK, LOW, -1);
        p.beam();
        p.mainWay();
        p.wing(-1);
        p.wing(1);
        p.pod(-1);
        p.pod(1);
        p.seat();
        p.floor();
        p.lowerWay();
        p.guns();
        new PortRooms(p).furnish();
        p.joinRails();
        return p;
    }

    /** Joins each rail to what stands beside it. In a world, blocks laid one after another only do that by half. */
    private void joinRails() {
        List<int[]> rails = new ArrayList<>();
        c.each((x, y, z, b) -> { if (b.equals(RAIL)) rails.add(new int[]{x, y, z}); });
        for (int[] r : rails)
            c.set(r[0], r[1], r[2], RAIL + "[east=" + joins(r[0] + 1, r[1], r[2]) + ",north=" + joins(r[0], r[1], r[2] - 1) + ",south=" + joins(r[0], r[1], r[2] + 1) + ",west=" + joins(r[0] - 1, r[1], r[2]) + "]");
    }

    private boolean joins(int x, int y, int z) {
        return c.get(x, y, z).startsWith(S); // other rails, and the whole blocks all the rest are
    }

    /** Marks the middle of a block. */
    void spot(String id, double x, double y, double z, float yaw) {
        spots.add(new Spot(id, Math.floor(x) + 0.5, y, Math.floor(z) + 0.5, yaw));
    }

    /** Whether an angle is on one of {@code n} ribs, each {@code wide} degrees. */
    static boolean rib(double angle, int n, double wide) {
        double step = 360.0 / n, off = (angle + step / 2) % step - step / 2;
        return Math.abs(off) <= wide / 2;
    }

    // ---- the hub and what hangs under it ----------------------------------------------------------------------

    private void hub() {
        // The bowl under it: ledges, a lit belt and ribs that run down into the keel.
        c.turned(0, 0, -26, -2, y -> y >= -5 ? HUB : 8 + 16 * Math.sqrt(Math.max(0, 1 - Math.pow((-5 - y) / 21.5, 2))), 1, 1.4,
                (a, y) -> y == -2 || y == -5 ? TRIM : rib(a, 16, 5) ? RIB : y == -4 || y == -3 ? TRUSS : y == -10 ? STRIP : (y == -14 || y == -15) && rib(a + 11.25, 16, 11) ? GLASS : HULL, null);
        // The drum: tall windows between ribs.
        c.turned(0, 0, -1, 20, y -> HUB + (y >= 18 ? 1 : 0), 1, 1.4, (a, y) -> {
            if (y == 19) return STRIP;
            if (y == 18 || y == 20) return TRIM;
            if (rib(a, 16, 5)) return RIB;
            if (y <= 1 || y == 17) return HULL;
            return y == 9 ? TRIM : GLASS;
        }, Canvas.AIR);
        // The dome.
        c.turned(0, 0, 21, 35, y -> 5 + 18.5 * Math.sqrt(Math.max(0, 1 - Math.pow((y - 21) / 14.6, 2))), 1, 1.4, (a, y) -> {
            if (y == 21) return TRIM;
            if (rib(a, 16, 4.5)) return RIB;
            if (y == 27) return STRIP;
            return y >= 23 && y <= 26 && rib(a + 11.25, 16, 14) || y >= 30 && y <= 31 ? GLASS : HULL;
        }, Canvas.AIR);
    }

    private void keel() {
        c.turned(0, 0, -70, -24, y -> y > -34 ? 7 : y > -42 ? 4.5 : y > -62 ? 3 : 1.5 , 1, 9, (a, y) -> {
            if (y == -34 || y == -42 || y == -26) return TRIM;
            if (y < -34 && y > -42) return y % 2 == 0 ? LAMP : RIB; // the heart of its power
            return rib(a, 8, 16) ? RIB : y % 6 == 0 ? STRIP : HULL;
        }, null);
        // Radiators: four great fins, dark, each edged in brass.
        for (int s = -1; s <= 1; s += 2) for (int d = 4; d <= 20; d++) for (int y = -60; y <= -44; y++) {
            int lean = (d - 4) / 4;
            if (y < -60 + lean || y > -44 - lean * 2) continue;
            boolean edge = d == 20 || y == -60 + lean || y == -44 - lean * 2;
            String b = edge ? TRIM : (y + 60) % 4 == 2 ? S + "strip_cool[upright=false]" : RIBX;
            c.set(d * s, y, 0, b);
            c.set(0, y, d * s, b.equals(RIBX) ? RIBZ : b);
        }
    }

    // ---- the pillar and the beam ------------------------------------------------------------------------------

    /** How high the middle of the beam is at a place along it: it tips to the west, where the heavier pan hangs. */
    static int beam(int x) {
        return 60 + (int) Math.round(x * 12.0 / DOCK);
    }

    private void pillar() {
        c.turned(0, 0, 34, 55, y -> y < 37 ? 6.5 : 5, 1, 1.2, (a, y) -> {
            if (y == 36 || y == 54) return TRIM;
            if (rib(a, 8, 20)) return RIB;
            return y > 38 && y < 52 && rib(a + 22.5, 8, 14) ? GLASS : HULL;
        }, Canvas.AIR);
        // The pivot: a great round housing with the beam run through it.
        for (int x = -10; x <= 10; x++) for (int y = 50; y <= 70; y++) for (int z = -6; z <= 6; z++) {
            double r = Math.hypot(x, y - 60);
            if (r > 10.35 || Math.abs(z) == 6 && r > 7.5) continue;
            boolean face = Math.abs(z) >= 5;
            c.set(x, y, z, r > 9 ? TRIM : face ? r < 2.5 ? LAMP : r < 3.6 ? TRIM : r > 6.6 && r < 7.6 ? STRIP : Math.abs(x) <= 0 || Math.abs(y - 60) <= 0 ? RIBZ : PANEL : HULL);
        }
        // The lantern on top, which every ship steers by.
        c.turned(0, 0, 70, 91, y -> y < 73 ? 4 : y < 82 ? 3 : y < 85 ? 4 - (y - 82) : 0.4, 1, 1, (a, y) -> {
            if (y < 73 || y == 82) return TRIM;
            if (y > 84) return "minecraft:lightning_rod[facing=up]";
            if (y > 82) return HULL;
            return rib(a, 4, 24) ? RIB : LAMP;
        }, LAMP);
    }

    private void beam() {
        for (int x = -DOCK; x <= DOCK; x++) {
            int ax = Math.abs(x), y = beam(x), t = ax < 24 ? 5 : ax < 46 ? 4 : 3; // half as high as it is, thinner to the ends
            if (ax < 8) continue;
            boolean frame = ax % 9 == 4;
            for (int j = -t; j <= t; j++) for (int z = -3; z <= 3; z++) {
                boolean top = Math.abs(j) == t, side = Math.abs(z) == 3;
                if (!top && !side) continue;
                // Pale flanges with a line of light along each edge, and a dark web between them, so that it reads as one bar from far off.
                c.set(x, y + j, z, frame ? TRIM : top && side ? STRIP : top ? HULL : Math.abs(j) == t - 1 ? HULL : TRUSS);
            }
            if (frame) for (int s = -1; s <= 1; s += 2) c.set(x, y, 3 * s, LAMP);
        }
        // The empire's cloth, hung long from the beam, two on each side of the pivot.
        for (int s = -1; s <= 1; s += 2) for (int x : new int[]{28, 44}) for (int w = 0; w < 5; w++) {
            int top = beam((x + 2) * s) - 5;
            for (int j = 0; j < 17; j++) if (j < 14 || Math.abs(w - 2) <= 16 - j) c.add((x + w) * s, top - j, 0, j == 0 ? TRIM : j == 3 || j == 4 ? "minecraft:white_wool" : BAND);
        }
        for (int s = -1; s <= 1; s += 2) {
            // The beam's ends, and the chains the pans hang by.
            int ex = DOCK * s, ey = beam(ex), deck = s > 0 ? 0 : LOW;
            for (int x = -5; x <= 5; x++) for (int y = -5; y <= 5; y++) for (int z = -5; z <= 5; z++) {
                double r = Math.sqrt(x * x + y * y + z * z);
                if (r <= 5.2) c.set(ex + x, ey + y, z, r < 4 ? HULL : y == 0 ? STRIP : Math.abs(y) == 1 ? TRIM : rib(Canvas.angle(x, z), 8, 16) ? RIB : HULL);
            }
            double[][] feet = {{0, -40}, {0, 40}, {16, -23}, {16, 23}, {-16, -23}, {-16, 23}};
            for (double[] f : feet) {
                double len = Math.hypot(ey - deck, f[1]);
                c.line(ex, ey - 4, 0, ex + f[0], deck - 1, f[1], 0.5, t -> (int) (t * len) % 14 == 7 ? LAMP : (int) (t * len) % 14 == 6 || (int) (t * len) % 14 == 8 ? RIB : TRIM);
                c.box((int) (ex + f[0]) - 1, deck, (int) f[1] - 1, (int) (ex + f[0]) + 1, deck + 1, (int) f[1] + 1, TRIM);
            }
        }
    }

    // ---- the docks --------------------------------------------------------------------------------------------

    /** One pan: a deck open to the stars, a bowl under it, four berths and the arms that hold their ships. */
    private void dock(int cx, int f, int out) {
        double sq = ALONG / (double) ACROSS;
        c.turned(cx, 0, f - 13, f - 2, y -> 6 + (ACROSS - 6) * Math.sqrt(Math.max(0, 1 - Math.pow((f - 2 - y) / 12.0, 2))), sq, 1.2, (a, y) -> {
            int d = f - 2 - y;
            if (d == 0) return TRIM;
            if (d == 2) return TRIM;
            if (rib(a, 16, 3.5)) return RIB;
            if (d == 6) return STRIP;
            return d >= 3 && d <= 4 && rib(a + 11.25, 16, 14) ? GLASS : HULL;
        }, null);
        c.disc(cx, 0, 7, 7 * sq, f - 14, TRIM);
        c.disc(cx, 0, 3, 3 * sq, f - 15, LAMP);
        // The deck: a pale field with a dark walk round it, and lit lines from every berth to the way in.
        c.disc(cx, 0, ACROSS, ALONG, f - 1, DARK);
        c.disc(cx, 0, ACROSS - 5, ALONG - 6, f - 1, DECK);
        c.ring(cx, 0, ACROSS - 5, ALONG - 6, 1, f - 1, TRIM);
        c.ring(cx, 0, ACROSS + 0.6, ALONG + 0.6, 1, f - 1, TRIM);
        for (int z = -36; z <= 36; z++) for (int x = -1; x <= 1; x += 2) c.set(cx + x * 2, f - 1, z, GLOWZ);
        for (int s = -1; s <= 1; s += 2) for (int x = 3; x <= 17; x++) for (int e = -1; e <= 1; e += 2) c.set(cx + x * out, f - 1, 20 * s + e * 2, GLOWX);
        // The rail round it.
        for (int x = -ACROSS - 1; x <= ACROSS + 1; x++) for (int z = -ALONG - 1; z <= ALONG + 1; z++) {
            double o = Canvas.oval(x, z, ACROSS + 0.35, ALONG + 0.35), i = Canvas.oval(x, z, ACROSS - 0.65, ALONG - 0.65);
            if (o <= 1 && i > 1) {
                c.set(cx + x, f, z, STRIP);
                c.set(cx + x, f + 1, z, rib(Canvas.angle(x, z / sq), 24, 4) ? LAMP : RAIL);
            }
        }
        // The hoop: a ring of light slung between the chains, where the dock's air ends.
        double in = 0.96 * (1 - 15.0 / (beam(cx) - 4 - f + 1));
        c.ring(cx, 0, ACROSS * in + 0.8, ALONG * in + 0.8, 1.6, f + 14, TRIM);
        c.ring(cx, 0, ACROSS * in + 0.8, ALONG * in + 0.8, 1.6, f + 15, STRIP);
        String own = out > 0 ? "berth" : "waiting";
        berth(own + "/1", cx + 17 * out, f, -20, out, 0);
        berth(own + "/2", cx + 17 * out, f, 20, out, 0);
        berth(own + "/3", cx, f, -40, 0, -1);
        berth(own + "/4", cx, f, 40, 0, 1);
        // The arms: they reach out between the ships, with a lit fingertip each.
        for (int s = -1; s <= 1; s += 2) {
            arm(cx + 14 * out, f - 4, 40 * s, out, 0, 22);
            for (int e = -1; e <= 1; e += 2) {
                c.line(cx + 11 * e, f - 5, 27 * s, cx + 19 * e, f - 4, 36 * s, 1.6, t -> t < 0.15 || t > 0.85 ? TRIM : HULL);
                arm(cx + 19 * e, f - 4, 36 * s, 0, s, 42);
            }
        }
        arm(cx + 19 * out, f - 4, 0, out, 0, 19);
    }

    /** A gate a ship docks at, and the sleeve that meets its collar. {@code dx} and {@code dz}: which way is out. */
    private void berth(String id, int x, int f, int z, int dx, int dz) {
        for (int d = 0; d <= 7; d++) for (int w = -4; w <= 4; w++) for (int y = -2; y <= 6; y++) {
            int px = x + dx * d + dz * w, pz = z + dz * d + dx * w, aw = Math.abs(w);
            boolean corner = aw == 4 && (y == 6 || y == -2);
            if (corner || d >= 5 && (aw > 3 || y > 5)) continue;
            boolean room = y >= 0 && y <= 4 && aw <= 2, wall = d >= 5;
            if (d >= 6 && !(aw <= 2 && y >= -1 && y <= 4)) { if (d == 7) continue; }
            String b = room ? Canvas.AIR : y == -1 && aw <= 2 ? aw == 2 ? (dx != 0 ? GLOWX : GLOWZ) : DARK
                    : d == 0 || d == 4 ? TRIM : aw == 4 && y >= 1 && y <= 3 ? d == 2 ? LAMP : HULL : y == 6 ? aw <= 1 ? TRIM : HULL : d >= 5 ? RIB : aw == 3 ? PANEL : HULL;
            if (wall && y >= 0 && y <= 4 && d == 7) b = (w == 0 || w == 1) && y <= 2 ? Canvas.AIR : TRIM; // the doorway itself, two wide as a ship's is
            c.set(px, y + f, pz, b);
        }
        float yaw = dx > 0 ? 270 : dx < 0 ? 90 : dz > 0 ? 0 : 180;
        // The middle of its sill, on the outer face.
        spots.add(new Spot(id, x + 0.5 + dx * 7.5 + dz * 0.5, f, z + 0.5 + dz * 7.5 + dx * 0.5, yaw));
        // Two clamps that close on the ship.
        for (int s = -1; s <= 1; s += 2) c.line(x + dx * 5 + dz * 5 * s, f + 2, z + dz * 5 + dx * 5 * s, x + dx * 10 + dz * 4 * s, f + 2, z + dz * 10 + dx * 4 * s, 0.75, t -> t > 0.8 ? LAMP : t > 0.65 ? TRIM : RIB);
    }

    private void arm(int x, int y, int z, int dx, int dz, int len) {
        for (int d = 0; d <= len; d++) {
            int r = d < 8 ? 2 : 1;
            for (int w = -r; w <= r; w++) for (int j = -r; j <= r; j++) {
                boolean cw = Math.abs(w) == r, cj = Math.abs(j) == r;
                if (!cw && !cj) continue;
                boolean frame = d % 8 == 0;
                c.set(x + dx * d + dz * w, y + j, z + dz * d + dx * w, frame ? TRIM : cw && cj ? dx != 0 ? RIBX : RIBZ : r == 2 ? HULL : TRUSS);
            }
            if (d % 8 == 4) c.set(x + dx * d, y + r, z + dz * d, LAMP);
        }
        for (int w = -2; w <= 2; w++) for (int j = -2; j <= 2; j++) for (int d = 1; d <= 3; d++)
            if (Math.abs(w) + Math.abs(j) <= 3) c.set(x + dx * (len + d) + dz * w, y + j, z + dz * (len + d) + dx * w, d == 2 ? STRIP : d == 3 && Math.abs(w) + Math.abs(j) < 2 ? LAMP : TRIM);
    }

    // ---- the ways ---------------------------------------------------------------------------------------------

    /** The glazed way from the players' dock to the hub, over open space. */
    private void mainWay() {
        for (int x = 21; x <= 50; x++) vault(x, 0, 0, 5, 8, (x - 21) % 5 == 2, true);
        c.clear(20, 0, -3, 25, 5, 3);
        c.box(20, -1, -3, 25, -1, 3, DARK);
        // The gate from the dock into it.
        for (int z = -7; z <= 7; z++) for (int y = -3; y <= 10; y++) {
            double r = Math.hypot(z, (y - 2) * 0.92);
            if (r > 7.6) continue;
            boolean open = Math.abs(z) <= 3 && y >= 0 && y <= 5;
            for (int x = 49; x <= 51; x++) c.set(x, y, z, open ? Canvas.AIR : y == -1 && Math.abs(z) <= 3 ? DARK : r > 6.6 ? TRIM : x == 51 && r > 5.4 && r < 6.6 ? STRIP : x == 51 && y == 6 && Math.abs(z) <= 3 ? PRICES : HULL);
        }
        for (int x = 20; x <= 52; x++) for (int s = -1; s <= 1; s += 2) c.set(x, -1, 2 * s, GLOWX);
    }

    /** A slice of a rounded way that runs along x: a floor, a keel under it, and a vault of glass between ribs. */
    private void vault(int x, int cz, int f, int half, int high, boolean rib, boolean glazed) {
        for (int z = -half - 1; z <= half + 1; z++) for (int y = -4; y <= high + 1; y++) {
            double w = half + 0.4, r = y < 0 ? Math.hypot(z / (w + 0.6), (y + 1) / 3.6) : y < 3 ? Math.abs(z) / w : Math.hypot(z / w, (y - 3) / (high - 3 + 0.4));
            double shell = y < 0 ? Math.hypot(z / (w - 0.6), (y + 1) / 2.4) : y < 3 ? Math.abs(z) / (w - 1) : Math.hypot(z / (w - 1), (y - 3) / (high - 4 + 0.4));
            if (r > 1) continue;
            String b = y == -1 ? Math.abs(z) < half - 1 ? DARK : TRIM : shell <= 1 ? y < 0 ? HULL : Canvas.AIR
                    : rib ? y < 0 ? RIBZ : RIB : y < 0 ? y == -3 ? STRIP : HULL : y == 0 ? SKIRT : glazed ? GLASS : y == 1 || y == high ? HULL : HULL;
            c.set(x, f + y, cz + z, b);
        }
    }

    /** From the trading floor down to the empire's own dock. */
    private void lowerWay() {
        for (int x = -52; x <= -20; x++) {
            int f = -10 + Math.max(0, Math.min(3, x + 28));
            boolean rib = Math.floorMod(x, 5) == 0;
            for (int z = -4; z <= 4; z++) for (int y = -2; y <= 6; y++) {
                boolean in = Math.abs(z) <= 2 && y >= 0 && y <= 4;
                if (Math.abs(z) == 4 && (y == 6 || y == -2 || y == 5)) continue;
                if (x < -46 && !in && y > -1) { if (x < -48) continue; }
                String b = in ? Canvas.AIR : y == -1 && Math.abs(z) <= 2 ? DARK : rib ? RIB : Math.abs(z) >= 3 && y >= 1 && y <= 3 && x > -46 ? GLASS : Math.abs(z) == 3 ? PANEL : HULL;
                c.set(x, f + y, z, b);
            }
            if (x > -28 && x <= -25) for (int z = -2; z <= 2; z++) c.set(x, f - 1, z, "minecraft:polished_deepslate_stairs[facing=east,half=bottom,shape=straight]");
        }
    }

    // ---- wings, pods and the Seat -----------------------------------------------------------------------------

    /** North: Envoys' Row. South: the Exchange. Each is a long hall with a round end. */
    private void wing(int s) {
        int half = s < 0 ? 11 : 10, end = 58;
        for (int z = 21; z <= end; z++) for (int x = -half - 1; x <= half + 1; x++) for (int y = -6; y <= 13; y++) {
            double w = half + 0.4;
            double r = y < 0 ? Math.hypot(x / w, (y + 1) / 5.0) : y < 5 ? Math.abs(x) / w : Math.hypot(x / w, (y - 5) / 7.4);
            double in = y < 0 ? 2 : y < 5 ? Math.abs(x) / (w - 1) : Math.hypot(x / (w - 1), (y - 5) / 6.4);
            if (r > 1) continue;
            boolean rib = z % 6 == 3, cap = z >= end - 1;
            String b;
            if (y == -1) b = Math.abs(x) == half ? TRIM : DECK;
            else if (y >= 0 && in <= 1 && !cap) b = Canvas.AIR;
            else if (cap && y >= 1 && r < 0.72) b = (x == 0 || y == 5) ? RIB : GLASS;
            else if (rib) b = RIB;
            else if (y == -4) b = STRIP;
            else if (y == 5) b = TRIM;
            else if (y >= 9 && y <= 11 && Math.abs(x) > 1) b = GLASS;
            else if (y >= 1 && y <= 3 && z % 6 != 2 && z % 6 != 4 && s > 0) b = GLASS;
            else b = y == 12 ? TRIM : HULL;
            c.set(x, y, z * s, b);
        }
        // The way in from the hub.
        for (int z = 20; z <= 25; z++) for (int x = -4; x <= 4; x++) for (int y = -1; y <= 7; y++) {
            boolean open = Math.abs(x) <= 3 && y >= 0 && y <= 5 || Math.abs(x) <= 2 && y == 6;
            if (open) c.set(x, y, z * s, Canvas.AIR);
            else if (y == -1) c.set(x, y, z * s, Math.abs(x) == 2 ? GLOWZ : DARK);
            else if (z >= 22 && z <= 24) c.set(x, y, z * s, z == 22 ? TRIM : HULL);
        }
        c.box(-4, 7, 22 * s, 4, 8, 22 * s, BAND);
    }

    /** North of the main way: the Yard. South: the guests' rooms. Two round pods, glazed to the dock. */
    private void pod(int s) {
        int cx = 37, cz = 18 * s, r = 10;
        c.turned(cx, cz, -9, -2, y -> 3 + (r - 3) * Math.sqrt(Math.max(0, 1 - Math.pow((-2 - y) / 7.6, 2))), 1, 1.4, (a, y) -> y == -2 ? TRIM : rib(a, 8, 9) ? RIB : y == -5 ? STRIP : HULL, null);
        c.disc(cx, cz, r, r, -1, DECK);
        c.turned(cx, cz, 0, 8, y -> r, 1, 1, (a, y) -> y == 8 ? TRIM : rib(a, 8, 9) ? RIB : y == 0 ? HULL : y == 7 ? HULL : GLASS, Canvas.AIR);
        c.turned(cx, cz, 9, 15, y -> 1 + (r - 1) * Math.sqrt(Math.max(0, 1 - Math.pow((y - 9) / 6.4, 2))), 1, 1.3, (a, y) -> rib(a, 8, 9) ? RIB : y == 11 ? STRIP : y == 15 ? LAMP : HULL, Canvas.AIR);
        for (int z = 4; z <= 10; z++) for (int x = cx - 3; x <= cx + 3; x++) for (int y = -2; y <= 5; y++) {
            boolean open = Math.abs(x - cx) <= 2 && y >= 0 && y <= 4;
            if (z >= 9 && !open) continue;
            c.set(x, y, z * s, open ? Canvas.AIR : y == -1 ? DARK : z == 6 ? TRIM : y == 5 || y == -2 || z < 6 ? HULL : GLASS);
        }
        c.box(cx - 2, -1, 4 * s, cx + 2, -1, 10 * s, DARK);
    }

    /** The Seat: a tall vaulted hall at the end of the way, four steps up, with a round window like a coin. */
    private void seat() {
        int f = 4;
        for (int x = -50; x <= -20; x++) for (int z = -15; z <= 15; z++) for (int y = -3; y <= 26; y++) {
            double w = 14.4, r = y < f - 1 ? Math.hypot(z / w, (y - f + 1) / 6.0) : y < 14 ? Math.abs(z) / w : Math.hypot(z / w, (y - 14) / 10.6);
            double in = y < f ? 2 : y < 14 ? Math.abs(z) / (w - 1.3) : Math.hypot(z / (w - 1.3), (y - 14) / 9.4);
            if (r > 1 || Math.hypot(x, z) < HUB - 0.8) continue;
            boolean rib = Math.floorMod(x, 6) == 0, end = x <= -49;
            double coin = Math.hypot(z, y - 14);
            String b;
            if (y == f - 1 && !end) b = Math.abs(z) > 11 ? DARK : DECK;
            else if (y >= f && in <= 1 && !end) b = Canvas.AIR;
            else if (end && coin <= 9.4) b = coin > 8.3 ? TRIM : Math.abs(z) <= 0 && y < 9 || coin < 1.5 ? TRIM : GLASS;
            else if (end && coin <= 10.5) b = STRIP;
            else if (rib) b = RIB;
            else if (y == 14) b = TRIM;
            else if (y == 1) b = TRUSS;
            else if (y == -1) b = STRIP;
            else if (y >= 6 && y <= 12 && Math.floorMod(x, 6) != 1 && Math.floorMod(x, 6) != 5) b = GLASS;
            else b = HULL;
            c.set(x, y, z, b);
        }
        // Wide open to the hub, under a great arch.
        for (int x = -26; x <= -20; x++) for (int z = -13; z <= 13; z++) for (int y = 0; y <= 20; y++) {
            double a = y < 8 ? Math.abs(z) / 11.0 : Math.hypot(z / 11.0, (y - 8) / 9.5);
            if (a <= 1 && y >= f) c.set(x, y, z, Canvas.AIR);
            else if (a <= 1.14 && Math.hypot(x, z) > HUB - 2.2 && Math.hypot(x, z) < HUB + 1.5) c.set(x, y, z, y < f ? HULL : a > 1.05 ? TRIM : RIB);
        }
    }

    /** The trading floor: rings of steps down to a pit, with the main way carried across it on glass. */
    private void floor() {
        c.disc(0, 0, HUB - 1.4, HUB - 1.4, -1, DARK);
        c.ring(0, 0, HUB - 1.4, HUB - 1.4, 2, -1, DECK);
        double[] step = {15, 14, 13, 12, 11, 10, 9};
        for (int i = 0; i < 7; i++) c.disc(0, 0, 15, 15, -1 - i, Canvas.AIR);
        for (int d = 0; d < 7; d++) for (int x = -16; x <= 16; x++) for (int z = -16; z <= 16; z++) {
            double r = Math.hypot(x, z);
            // broad steps to sit and stand on, two deep and one high
            double top = 15.4 - d * 1.0;
            if (r <= top + 1 && r > top) for (int y = -9; y <= -2 - d; y++) c.set(x, y, z, y == -2 - d ? DECK : HULL);
        }
        c.disc(0, 0, 9.4, 9.4, -8, DECK);
        c.disc(0, 0, 9.4, 9.4, -9, HULL);
        c.ring(0, 0, 9, 9, 1, -8, S + "strip[upright=false]");
        c.disc(0, 0, 4, 4, -8, TRIM);
        c.disc(0, 0, 3, 3, -8, DARK);
        for (int x = -24; x <= 24; x++) for (int z = -4; z <= 4; z++) {
            double r = Math.hypot(x, z);
            if (r > 15.8 && Math.abs(z) < 4) { if (r < HUB) c.set(x, -1, z, Math.abs(z) == 2 ? GLOWX : DARK); continue; }
            if (r > 15.8) continue;
            c.set(x, -1, z, Math.abs(z) == 4 ? RIBX : Math.abs(z) == 2 ? GLOWX : Math.floorMod(x, 5) == 0 ? RIBZ : GLASS);
            if (Math.abs(z) == 4) c.set(x, 0, z, RAIL);
        }
        // Under the bridge in the west, a gate through the steps to the way that leads down to the empire's own dock.
        for (int x = -21; x <= -9; x++) for (int z = -3; z <= 3; z++) for (int y = -8; y <= -3; y++) {
            boolean in = Math.abs(z) <= 2 && y >= -7 && y <= -4;
            c.set(x, y, z, in ? Canvas.AIR : y == -8 ? Math.abs(z) == 2 ? GLOWX : DARK : x == -9 || x == -21 ? TRIM : x % 5 == 0 ? RIB : y == -3 && z == 0 ? STRIP : PANEL);
        }
        // The rail round the pit, open at the four stairs.
        for (int x = -17; x <= 17; x++) for (int z = -17; z <= 17; z++) {
            double r = Math.hypot(x, z);
            if (r > 15.6 && r <= 16.6 && Math.abs(z) > 4 && Math.abs(Math.abs(x) - Math.abs(z)) > 3) c.set(x, 0, z, RAIL);
        }
        // Up to the Seat: a broad stair in the last of the hub.
        for (int i = 0; i < 4; i++) for (int z = -8; z <= 8; z++) for (int x = -26; x <= -17 - i; x++) if (Math.hypot(x, z) < HUB + 2) {
            c.set(x, i, z, x == -17 - i ? "minecraft:quartz_stairs[facing=west,half=bottom,shape=straight]" : Math.abs(z) == 8 ? TRIM : DECK);
            if (i == 3) for (int y = 4; y < 14; y++) if (Math.abs(z) < 8) c.set(x, y, z, Canvas.AIR);
        }
    }

    // ---- guns -------------------------------------------------------------------------------------------------

    /** Four great guns, each on a mount of its own that shows against the sky from every side. The barrels are drawn by the client, as they turn. */
    private void guns() {
        gun("gun/1", DOCK, beam(DOCK) + 6, 0);
        gun("gun/2", -DOCK, beam(-DOCK) + 6, 0);
        gun("gun/3", 0, 14, -52);
        gun("gun/4", 0, 14, 52);
        spot("flag", 0, 92, 0, 270);
    }

    /** A dark turret on a brass foot; every one is the same, so that who has seen one knows the rest. */
    private void gun(String id, int x, int y, int z) {
        c.disc(x, z, 4, 4, y - 1, TRIM);
        c.disc(x, z, 3, 3, y, RIB);
        c.disc(x, z, 3, 3, y + 1, RIB);
        c.disc(x, z, 4, 4, y + 2, TRIM);
        spot(id, x, y + 2, z, x > 0 ? 270 : x < 0 ? 90 : z > 0 ? 0 : 180);
    }
}
