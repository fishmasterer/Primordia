package dev.primordia.core.voyage.headquarters.station;

import dev.primordia.core.voyage.headquarters.HqModels;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.core.voyage.headquarters.HqState;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The Round, an Envoy empire's headquarters: a ring with a garden in it, eight arms and eight gates, all as long as each other,
 * and a hall in the middle with a round table. It has no front, so that nobody can be sent round the back, and nothing on it
 * looks like a gun: those are under white caps.
 */
public final class RoundStation extends Kit {
    private static final String WHITE = MC + "smooth_quartz", PILLAR = MC + "quartz_pillar[axis=y]", SILVER = MC + "iron_block", GREEN = MC + "moss_block", LEAVES = MC + "azalea_leaves[persistent=true]", FLOWERS = MC + "flowering_azalea_leaves[persistent=true]";
    private static final Skin SKIN = new Skin(WHITE, SILVER, PILLAR, WHITE);

    /** How far out the ring runs, and how far to the pavilions on its corners along x and z. */
    private static final int RING = 60, CORNER = 42;

    /** A round house on the ring, or the hall in the middle: a drum, a dome over it and a bowl under it. */
    private record House(int x, int z, double r, int high, double dome, double bowl) {
        double from(double px, double pz) { return Math.hypot(px - x, pz - z); }

        /** 1 at its outside, or that much further in. */
        double out(double px, int y, double pz, double in) {
            double q = from(px, pz) / (r - in);
            return y < 0 ? Math.hypot(q, (y + 1) / (bowl - in)) : y <= high ? q : Math.hypot(q, (y - high) / (dome - in));
        }
    }

    private static final House HUB = new House(0, 0, 24, 8, 13, 13), DOCK = new House(RING, 0, 18, 6, 8, 8), SEAT = new House(-RING, 0, 18, 7, 8, 8), ROW = new House(0, -RING, 18, 6, 8, 8), MARKET = new House(0, RING, 18, 6, 8, 8);
    private static final List<House> CORNERS = List.of(new House(CORNER, CORNER, 11, 4, 6, 8), new House(-CORNER, CORNER, 11, 4, 6, 8), new House(-CORNER, -CORNER, 11, 4, 6, 8), new House(CORNER, -CORNER, 11, 4, 6, 8));
    private static final List<House> HOUSES = List.of(DOCK, CORNERS.get(0), MARKET, CORNERS.get(1), SEAT, CORNERS.get(2), ROW, CORNERS.get(3));

    /** The gates, two on each side, by where their sleeve begins and which way it runs. */
    private static final int[][] GATES = {{1, -30, 1, 0}, {1, 30, 1, 0}, {30, -1, 0, -1}, {30, 1, 0, 1}, {-1, -30, -1, 0}, {-1, 30, -1, 0}, {-30, -1, 0, -1}, {-30, 1, 0, 1}};

    private RoundStation(Look look) {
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
        RoundStation p = new RoundStation(look);
        p.ring();
        p.arms();
        p.house(HUB, 16);
        for (House h : HOUSES) p.house(h, h.r > 12 ? 16 : 12);
        p.doors();
        p.gates();
        p.outside();
        p.council();
        p.dock();
        p.row(ROW);
        p.market();
        p.corners();
        p.seat();
        p.guns();
        p.weed();
        for (int x : new int[]{RING - 18, 23, -23, 18 - RING}) p.shut(x, 0, -2, x, 4, 2);
        for (int s = -1; s <= 1; s += 2) p.shut(-60, 0, 17 * s, -54, 4, 17 * s); // the garden's own doors to the Seat
        p.joinRails();
        HqPlan.Box seat = new HqPlan.Box(-77, 0, -17, -43, 17, 17), dock = new HqPlan.Box(43, 0, -17, 77, 14, 17), row = new HqPlan.Box(-17, 0, -77, 17, 14, -43), exchange = new HqPlan.Box(-17, 0, 43, 17, 14, 77),
                yard = new HqPlan.Box(-52, 0, 32, -32, 11, 52), own = new HqPlan.Box(-22, 0, -22, 22, 20, 22);
        List<HqPlan.Box> air = new ArrayList<>(List.of(seat, dock, row, exchange, yard, own));
        for (House h : CORNERS) if (h.x > 0 || h.z < 0) air.add(new HqPlan.Box(h.x - 10, 0, h.z - 10, h.x + 10, 11, h.z + 10));
        // The garden, in short lengths.
        for (int i = 0; i < 48; i++) {
            double a = Math.toRadians(i * 7.5);
            int x = (int) Math.round(Math.cos(a) * RING), z = (int) Math.round(Math.sin(a) * RING);
            if (HOUSES.stream().noneMatch(h -> h.from(x, z) < h.r - 3)) air.add(new HqPlan.Box(x - 6, 0, z - 6, x + 6, 7, z + 6));
        }
        for (int s = -1; s <= 1; s += 2) {
            air.add(new HqPlan.Box(s > 0 ? 22 : -43, 0, -3, s > 0 ? 43 : -22, 3, 3));
            air.add(new HqPlan.Box(-3, 0, s > 0 ? 22 : -43, 3, 3, s > 0 ? 43 : -22));
            for (int t = -1; t <= 1; t += 2) for (int u = 15; u <= 36; u += 5) air.add(new HqPlan.Box(s * u - 4, 0, t * u - 4, s * u + 4, 3, t * u + 4));
        }
        for (int[] g : GATES) {
            boolean x = g[2] != 0;
            int d = g[2] + g[3], from = Math.min(56 * d, 96 * d), to = Math.max(56 * d, 96 * d);
            air.add(x ? new HqPlan.Box(from, 0, g[1] - 3, to, 5, g[1] + 3) : new HqPlan.Box(g[0] - 3, 0, from, g[0] + 3, 5, to));
        }
        return p.plan(List.of(new HqPlan.Room(HqPlace.SEAT, seat), new HqPlan.Room(HqPlace.DOCK, dock), new HqPlan.Room(HqPlace.EXCHANGE, exchange), new HqPlan.Room(HqPlace.ROW, row),
                new HqPlan.Room(HqPlace.YARD, yard), new HqPlan.Room(HqPlace.OWN, own)), air);
    }

    private static boolean housed(int x, int z) {
        return HUB.from(x, z) <= HUB.r || HOUSES.stream().anyMatch(h -> h.from(x, z) <= h.r);
    }

    // ---- the shape of it ---------------------------------------------------------------------------------------

    /** White under, a garden under glass on top, and a path through the middle of it. */
    private void ring() {
        for (int x = -70; x <= 70; x++) for (int z = -70; z <= 70; z++) {
            double d = Math.hypot(x, z) - RING, ad = Math.abs(d), a = Canvas.angle(x, z);
            if (ad > 9.4 || housed(x, z)) continue;
            boolean rib = rib(a, 48, 1.5);
            for (int y = -9; y <= 10; y++) {
                double q = Math.hypot(d, y * (y < 0 ? 1.05 : 0.95));
                if (q > 9.4) continue;
                if (q >= 8.1) {
                    c.set(x, y, z, y == -1 ? SILVER : y == 1 || y == -4 ? STRIP : rib ? PILLAR : y > 0 ? GLASS : WHITE);
                    continue;
                }
                int wild = Math.floorMod(x * 7 + z * 13 + x * z, 11);
                if (y == -2) c.set(x, y, z, WHITE);
                else if (y == -1) c.set(x, y, z, ad < 2 ? DECK : ad < 3 ? Math.floorMod(x + z, 9) == 0 ? LAMP : MC + "polished_diorite" : GREEN);
                else if (y == 0 && ad >= 3.4 && wild < 5) c.set(x, y, z, MC + (wild == 0 ? "oxeye_daisy" : wild == 1 ? "fern" : wild == 2 ? "azure_bluet" : wild == 3 ? "pink_tulip" : "short_grass"));
                else if (y == 0 && ad >= 6) c.set(x, y, z, wild % 3 == 0 ? FLOWERS : LEAVES);
            }
        }
        // A tree every fifteen degrees, one side and then the other.
        for (int i = 0; i < 24; i++) {
            double a = Math.toRadians(i * 15 + 3.75), r = RING + (i % 2 == 0 ? 5 : -5);
            int x = (int) Math.round(Math.cos(a) * r), z = (int) Math.round(Math.sin(a) * r);
            if (HOUSES.stream().anyMatch(h -> h.from(x, z) < h.r + 3)) continue;
            for (int y = 0; y <= 3; y++) c.set(x, y, z, MC + "stripped_birch_log[axis=y]");
            for (int dx = -2; dx <= 2; dx++) for (int y = 3; y <= 6; y++) for (int dz = -2; dz <= 2; dz++)
                if (dx * dx + dz * dz + (y - 4.2) * (y - 4.2) * 1.6 <= 5.4) c.add(x + dx, y, z + dz, (dx * 7 + y * 3 + dz * 5 & 3) == 0 ? FLOWERS : LEAVES);
        }
    }

    /** Eight arms from the middle out, no two of different length to walk. */
    private void arms() {
        for (int i = 0; i < 8; i++) {
            double a = Math.toRadians(i * 45), ca = Math.cos(a), sa = Math.sin(a), end = RING - HOUSES.get(i).r + 1;
            for (int x = -46; x <= 46; x++) for (int z = -46; z <= 46; z++) {
                double u = x * ca + z * sa, v = Math.abs(-x * sa + z * ca);
                if (u < 22 || u > end + 2 || v > 4.4 || housed(x, z)) continue;
                sleeve(x, z, u, v, Math.abs(ca) > 0.9 ? GLOWX : Math.abs(sa) > 0.9 ? GLOWZ : LAMP, MC + CLOTH[i] + "_concrete");
            }
        }
    }

    /** One column of a round passage, {@code v} from its middle line. */
    private void sleeve(int x, int z, double u, double v, String lit, String colour) {
        boolean rib = Math.floorMod((int) Math.round(u), 6) == 0;
        for (int y = -4; y <= 6; y++) {
            double q = y < 0 ? Math.hypot(v, y * 1.1) : Math.hypot(v, Math.max(0, y - 1) * 0.92);
            if (q > 4.5) continue;
            boolean in = q < 3.3 && y >= 0;
            c.set(x, y, z, in ? Canvas.AIR : y == -1 && v < 3.3 ? v < 1 ? DARK : v < 2 ? DECK : v < 2.8 ? lit : DECK : y == 6 || y == 0 || rib && y > 0 ? colour : rib ? PILLAR : y == -1 ? STRIP : y > 0 && y < 5 ? GLASS : WHITE);
        }
    }

    private void house(House h, int ribs) {
        int r = (int) Math.ceil(h.r);
        boolean hub = h == HUB;
        for (int x = h.x - r; x <= h.x + r; x++) for (int z = h.z - r; z <= h.z + r; z++) for (int y = -(int) h.bowl - 1; y <= h.high + h.dome; y++) {
            if (h.out(x, y, z, 0) > 1) continue;
            double d = h.from(x, z), a = Canvas.angle(x - h.x, z - h.z);
            boolean rib = rib(a, ribs, 80 / h.r);
            if (h.out(x, y, z, 1.5) <= 1) {
                if (y == -1) c.set(x, y, z, Math.abs(d - h.r + 4) < 0.6 ? SILVER : rib && d > 5 && d < h.r - 4 ? MC + "polished_diorite" : DECK);
                else c.set(x, y, z, y < 0 ? c.get(x, y, z) : Canvas.AIR);
                continue;
            }
            double up = (y - h.high) / h.dome;
            c.set(x, y, z, y == h.high || y == -1 && rib ? SILVER : y == -1 ? WHITE : y == 0 || y == -3 || y == h.high + 1 ? STRIP : rib ? PILLAR : y > 0 && y < h.high ? GLASS : up > 0.15 && up < (hub ? 0.55 : h.r > 12 ? 0.8 : 0.97) ? GLASS : WHITE);
        }
    }

    /** Doors where the path and the arms meet a house, each with a frame of silver. */
    private void doors() {
        for (int x = -80; x <= 80; x++) for (int z = -80; z <= 80; z++) {
            double d = Math.abs(Math.hypot(x, z) - RING);
            for (int i = 0; i < 8; i++) {
                House h = HOUSES.get(i);
                double a = Math.toRadians(i * 45), u = x * Math.cos(a) + z * Math.sin(a), v = Math.abs(-x * Math.sin(a) + z * Math.cos(a)), f = h.from(x, z);
                if (Math.abs(f - h.r + 0.5) < 2) {
                    if (d < 3.7 && u > 0) door(x, z, d, Math.abs(f - h.r + 0.5) < 1.3);
                    else if (u < RING && v < 3.7) door(x, z, v, Math.abs(f - h.r + 0.5) < 1.3);
                }
                double m = Math.abs(HUB.from(x, z) - HUB.r + 0.5);
                if (m < 2 && u > 0 && v < 3.7) door(x, z, v, m < 1.3);
            }
        }
    }

    private void door(int x, int z, double v, boolean frame) {
        for (int y = -1; y <= 5; y++) {
            boolean in = v < 2.6 && y >= 0 && y < 5;
            if (in) c.set(x, y, z, Canvas.AIR);
            else if (y == -1) c.set(x, y, z, v < 2.6 ? DARK : SILVER);
            else if (frame) c.set(x, y, z, y == 5 ? v < 0.8 ? LAMP : SILVER : y == 0 || v < 3.1 && y == 4 ? SILVER : PILLAR);
        }
    }

    private void gates() {
        int[] n = {0, 0};
        for (int i = 0; i < GATES.length; i++) {
            int dx = GATES[i][2], dz = GATES[i][3], side = dx != 0 ? GATES[i][1] : GATES[i][0], d = dx + dz;
            // In turn round the ring, each in the colour of its chair at the table.
            String colour = MC + CLOTH[(int) (Canvas.angle(dx != 0 ? 2 * d : Integer.signum(side), dx != 0 ? Integer.signum(side) : 2 * d) + 360) % 360 / 45] + "_concrete";
            for (int u = 50; u <= 87; u++) for (int v = -5; v <= 5; v++) {
                int x = dx != 0 ? u * d : side + v, z = dx != 0 ? side + v : u * d;
                double off = Math.hypot(x, z) - RING;
                if (off < 2 || off < 7.4 && Math.abs(v) > 3) continue;
                if (off < 9.6) { // through the wall of the garden
                    for (int y = -1; y <= 5; y++) if (off > 7 || y <= 0) {
                        boolean in = Math.abs(v) <= 2 && y >= 0 && y < 5;
                        c.set(x, y, z, in ? Canvas.AIR : y == -1 ? Math.abs(v) < 2 ? DARK : DECK : off > 7 ? y == 5 ? SILVER : PILLAR : y == 0 ? Canvas.AIR : c.get(x, y, z));
                    } else if (Math.abs(v) <= 2 && y >= 0) c.set(x, y, z, Canvas.AIR);
                } else sleeve(x, z, u, Math.abs(v), dx != 0 ? GLOWX : GLOWZ, colour);
            }
            // Two white fins to each, and the gate itself.
            for (int u = 74; u <= 84; u++) for (int v = 5; v <= 13 - (u - 74) / 2; v++) for (int s = -1; s <= 1; s += 2)
                c.add(dx != 0 ? u * d : side + v * s, 0, dx != 0 ? side + v * s : u * d, v >= 12 - (u - 74) / 2 ? STRIP : colour);
            boolean near = i < 4;
            berth((near ? "berth/" : "waiting/") + ++n[near ? 0 : 1], dx != 0 ? 87 * d : side, 0, dx != 0 ? side : 87 * d, dx, dz, new Skin(WHITE, colour, PILLAR, WHITE));
        }
    }

    private void outside() {
        // Two thin hoops cross over the hall, so that it has no front from anywhere.
        for (int i = 0; i < 1440; i++) {
            double b = Math.toRadians(i / 4.0);
            for (int w = -1; w <= 1; w++) for (int k = 0; k < 2; k++) {
                int h = (int) Math.round(Math.cos(b) * (45 + k)), y = (int) Math.round(Math.sin(b) * (45 + k));
                if (Math.abs(y) < 9) continue;
                String m = w == 0 && k == 1 ? STRIP : i % 60 < 6 ? SILVER : WHITE;
                c.add(h, y, w, m);
                c.add(w, y, h, m);
            }
        }
        // A light over the hall and one under it, and the flag on top of all.
        for (int s = -1; s <= 1; s += 2) for (int y = 20; y <= 33; y++) c.disc(0, 0, 2.5, 2.5, y * s - (s < 0 ? -6 : 0), y % 5 == 0 ? SILVER : LAMP);
        for (int y = 47; y <= 60; y++) c.set(0, y, 0, y == 47 ? SILVER : PILLAR);
        spot("flag", 0, 61, 0, 270);
        // Eight pennants of eight colours, one under each house, none longer than the next.
        for (int i = 0; i < 8; i++) {
            House h = HOUSES.get(i);
            double a = Math.toRadians(i * 45);
            int foot = -(int) h.bowl - 1;
            for (int y = foot - 16; y <= foot; y++) for (int w = -2; w <= 2; w++) if (y > foot - 14 || Math.abs(w) <= y - foot + 16)
                c.add(h.x + (int) Math.round(-Math.sin(a) * w), y, h.z + (int) Math.round(Math.cos(a) * w), y > foot - 2 ? SILVER : MC + CLOTH[i] + "_wool");
        }
    }

    // ---- what is in the rooms ----------------------------------------------------------------------------------

    /** The table they all sit at. It has a gap on each side, for the way goes straight through: nobody walks round anybody. */
    private void council() {
        for (int x = -21; x <= 21; x++) for (int z = -21; z <= 21; z++) {
            double r = Math.hypot(x, z), a = Canvas.angle(x, z);
            boolean way = Math.abs(x) < 3 || Math.abs(z) < 3;
            int part = Math.floorMod((int) Math.floor((a + 360) / 45), 8);
            if (r < 5.6) c.set(x, -1, z, r < 1.5 ? LAMP : r > 4.6 ? SILVER : r > 3 ? WHITE : DARK);
            else if (Math.abs(x) < 2 || Math.abs(z) < 2) c.set(x, -1, z, DARK);
            if (r > 13.6 && r < 15) c.set(x, -1, z, LAMP);
            if (way) continue;
            if (r >= 7.5 && r < 9.3) {
                put(x, 0, z, "stripped_birch_log[axis=y]");
                put(x, 1, z, r < 8.4 ? "birch_slab[type=bottom]" : dye + "_carpet");
            }
            if (r >= 10.4 && r < 12.8) put(x, 0, z, CLOTH[part] + "_carpet");
        }
        for (int i = 0; i < 8; i++) {
            double a = Math.toRadians(i * 45 + 22.5), t = Math.toRadians(i * 45 + 45 * (i % 2 == 0 ? 0.8 : 0.2));
            int x = (int) Math.round(Math.cos(a) * 11.2), z = (int) Math.round(Math.sin(a) * 11.2);
            boolean alongX = Math.abs(x) > Math.abs(z);
            // Its chair: a seat, a back in its colour, and its cloth over it from the dome.
            put(x, 0, z, "quartz_stairs[facing=" + (alongX ? x > 0 ? "east" : "west" : z > 0 ? "south" : "north") + ",half=bottom,shape=straight]");
            int bx = x + (alongX ? Integer.signum(x) : 0), bz = z + (alongX ? 0 : Integer.signum(z));
            c.box(bx, 0, bz, bx, 1, bz, MC + CLOTH[i] + "_wool");
            c.set(bx, 2, bz, SILVER);
            int fx = (int) Math.round(Math.cos(a) * 19), fz = (int) Math.round(Math.sin(a) * 19);
            for (int y = 5; y <= 11; y++) for (int w = -1; w <= 1; w++) {
                int px = fx + (alongX ? 0 : w), pz = fz + (alongX ? w : 0);
                if (y > 5 || w == 0) c.set(px, y, pz, y == 11 ? SILVER : MC + CLOTH[i] + "_wool");
            }
            int lx = (int) Math.round(Math.cos(t) * 8.6), lz = (int) Math.round(Math.sin(t) * 8.6);
            if (c.solid(lx, 0, lz)) put(lx, 1, lz, i % 2 == 0 ? "candle[candles=3,lit=true]" : "potted_oxeye_daisy");
        }
        // The light over the table hangs in a ring; what turns in it is drawn by the client.
        c.ring(0, 0, 9, 9, 1.2, 13, SILVER);
        c.ring(0, 0, 9, 9, 1.2, 12, LAMP);
        for (int s = -1; s <= 1; s += 2) {
            c.box(9 * s, 14, 0, 9 * s, 18, 0, CHAIN);
            c.box(0, 14, 9 * s, 0, 18, 9 * s, CHAIN);
            person(12 * s, 0, 10, s > 0 ? 90 : 270);
        }
        spot("keeper/own", 4, 0, -4, 45);
        person(-5, 0, -11, 330);
    }

    /** Takes out the flowers whose bed was cut by a door or a gate: they would only fall off. */
    private void weed() {
        List<int[]> loose = new ArrayList<>();
        c.each((x, y, z, b) -> { if (y == 0 && b.matches(".*(tulip|daisy|bluet|:fern|short_grass)") && !b.contains("potted") && !c.get(x, -1, z).equals(GREEN)) loose.add(new int[]{x, z}); });
        for (int[] at : loose) c.set(at[0], 0, at[1], Canvas.AIR);
    }

    private void dock() {
        desk("dockmaster", RING + 4, 0, 0, 90, SKIN);
        for (int s = -1; s <= 1; s += 2) {
            tree(RING + 10, 0, 8 * s);
            bench(RING + 6, 0, 8 * s, 0, 1, 1, "east");
            bench(RING + 13, 0, s > 0 ? 1 : -4, 0, 1, 4, "west");
            flagpole(RING - 10, 0, 8 * s);
            crates(RING - 3, 0, s > 0 ? 9 : -10, 3, 2, 2, 5 + s);
            spot("guard/dock" + (s < 0 ? 1 : 2), RING - 14, 0, 5 * s, 270);
        }
        // Over the desk, the ring in small: eight lamps, one for each gate.
        c.ring(RING + 4, 0, 4, 4, 1, 10, SILVER);
        for (int i = 0; i < 8; i++) c.set(RING + 4 + (int) Math.round(Math.cos(Math.toRadians(i * 45)) * 4), 9, (int) Math.round(Math.sin(Math.toRadians(i * 45)) * 4), LAMP);
        for (int y = 11; y <= 14; y++) c.set(RING + 4, y, 0, CHAIN);
        for (int i = -3; i <= 3; i++) c.set(RING + 4 + i, 10, 0, SILVER);
        person(RING - 6, 0, -4, 290);
        person(RING + 9, 0, 3, 120);
        person(68 + 6, 0, 30, 90);
    }

    /** Eight places for eight empires, round one floor. None is nearer to the hall than another. */
    private void row(House h) {
        for (int x = -17; x <= 17; x++) for (int z = -17; z <= 17; z++) {
            double r = Math.hypot(x, z), a = (Canvas.angle(x, z) + 360) % 360, t = a % 90;
            if (r < 9.6 || r > 16.4 || t < 15 || t > 75) continue;
            double wall = Math.min(Math.min(Math.abs(t - 15.6), Math.abs(t - 45)), Math.abs(t - 74.4)) * Math.PI / 180 * r;
            int which = (int) (a / 45) % 8;
            for (int y = 0; y <= 5; y++) {
                if (wall < 0.75) c.set(x, y, h.z + z, r < 10.7 ? y == 5 ? LAMP : PILLAR : y == 5 ? SILVER : y == 0 ? SKIRT : WHITE);
                else if (y == 5 && r < 10.7) c.set(x, y, h.z + z, MC + CLOTH[which] + "_wool");
                else if (y == 0 && r > 11.4) c.set(x, y, h.z + z, MC + CLOTH[which] + "_carpet");
            }
        }
        for (int i = 0; i < 8; i++) {
            double a = Math.toRadians(i * 45 + (i % 2 == 0 ? 30 : 15));
            double ca = Math.cos(a), sa = Math.sin(a);
            for (int w = -1; w <= 1; w++) {
                int x = (int) Math.round(ca * 12.4 - sa * w), z = (int) Math.round(sa * 12.4 + ca * w);
                put(x, 0, h.z + z, "birch_slab[type=top]");
                if (w != 0) put(x, 1, h.z + z, w > 0 ? "lantern" : i % 2 == 0 ? "potted_blue_orchid" : "potted_fern");
            }
            spot("envoy/" + (i + 1), Math.round(ca * 14.4), 0, h.z + Math.round(sa * 14.4), Math.abs(ca) > Math.abs(sa) ? ca > 0 ? 90 : 270 : sa > 0 ? 180 : 0);
        }
        // The Embassy plot, across from the way in: a clear square edged in silver, for a town's own.
        int z0 = h.z - 15;
        for (int x = -4; x <= 4; x++) for (int z = z0; z <= z0 + 5; z++) {
            c.set(x, -1, z, Math.abs(x) == 4 || z == z0 || z == z0 + 5 ? SILVER : DARK);
            for (int y = 0; y <= 5; y++) c.set(x, y, z, Canvas.AIR);
        }
        spot("embassy", 0, 0, z0 + 2, 0);
        // In the middle a tree with a bench round it.
        tree(0, 0, h.z);
        for (int s = -1; s <= 1; s += 2) {
            bench(-1, 0, h.z + 3 * s, 1, 0, 3, s > 0 ? "north" : "south");
            bench(3 * s, 0, h.z - 1, 0, 1, 3, s > 0 ? "west" : "east");
        }
        spot("keeper/row", 5, 0, h.z + 7, 0);
    }

    /** A market all the way round: one counter in the middle that you can reach from anywhere. */
    private void market() {
        int cz = MARKET.z;
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
            double r = Math.hypot(x, z);
            if (r < 4.4 || r > 5.5 || z < 0 && Math.abs(x) < 2) continue;
            c.set(x, 0, cz + z, (x + z) % 2 == 0 ? SKIRT : MC + "birch_planks");
        }
        for (int i = 0; i < 7; i++) {
            double a = Math.toRadians(-90 + 360.0 / 8 * (i + 1));
            int x = (int) Math.round(Math.cos(a) * 5), z = cz + (int) Math.round(Math.sin(a) * 5);
            put(x, 0, z, "birch_log[axis=y]");
            put(x, 1, z, SPICE[i] + "_concrete_powder");
            put(x, 2, z, "white_candle[candles=1,lit=true]");
        }
        // The prices, on a drum that hangs over it.
        for (int y = 6; y <= 9; y++) c.ring(0, cz, 4, 4, 1, y, y == 6 || y == 9 ? SILVER : PRICES);
        for (int s = -1; s <= 1; s += 2) {
            c.box(4 * s, 10, cz, 4 * s, 12, cz, CHAIN);
            for (int t = -1; t <= 1; t += 2) stall(12 * s, 0, cz + 8 * t, -s, 0, 2 + s + (t + 1) / 2 * 3);
            stall(6 * s, 0, cz + 14, 0, -1, 5 + s);
        }
        c.set(0, 7, cz, LAMP);
        for (int y = 8; y <= 14; y++) c.set(0, y, cz, CHAIN);
        spot("keeper/exchange", 0, 0, cz + 1, 180);
        person(-7, 0, cz - 5, 300);
        person(7, 0, cz + 6, 120);
        person(1, 0, cz - 8, 0);
    }

    private void corners() {
        c.from(CORNER - 37, CORNER - 18, this::guests);
        c.set(CORNER, 12, CORNER, Canvas.AIR); // its lamp hangs lower here
        c.from(-CORNER - 37, CORNER + 18, this::yard);
        for (int s = -1; s <= 1; s += 2) {
            // Two gardens to walk and talk in, where nobody can stand behind you.
            int cx = CORNER * s, cz = -CORNER;
            tree(cx, 0, cz);
            for (int i = -9; i <= 9; i++) for (int k = -9; k <= 9; k++) {
                double r = Math.hypot(i, k);
                if (r > 6 && r < 9.3) {
                    c.set(cx + i, -1, cz + k, GREEN);
                    if (r > 8 || (i * 5 + k * 3 & 7) == 0) c.set(cx + i, 0, cz + k, (i + k & 3) == 0 ? FLOWERS : LEAVES);
                }
            }
            bench(cx - 1, 0, cz + 4, 1, 0, 3, "north");
            bench(cx - 1, 0, cz - 4, 1, 0, 3, "south");
        }
        // The way through each stays clear: along the garden, and in from the hall.
        for (House h : CORNERS) for (int x = h.x - 9; x <= h.x + 9; x++) for (int z = h.z - 9; z <= h.z + 9; z++) {
            double d = Math.abs(Math.hypot(x, z) - RING), v = Math.abs(Math.abs(x) - Math.abs(z)) / Math.sqrt(2);
            if (h.from(x, z) > 9.4 || h.from(x, z) < 5.6 || d > 2.2 && (v > 2.2 || Math.hypot(x, z) > RING)) continue;
            for (int y = 0; y <= 4; y++) c.set(x, y, z, Canvas.AIR);
            c.set(x, -1, z, DECK);
        }
        person(-CORNER + 5, 0, -CORNER + 5, 140);
        person(CORNER + 5, 0, -CORNER + 5, 60);
    }

    private void seat() {
        // To the west all of it is window, with three thin posts of silver.
        for (int x = -78; x <= -66; x++) for (int z = -16; z <= 16; z++) for (int y = 1; y <= 15; y++) {
            if (SEAT.out(x, y, z, 0) > 1 || SEAT.out(x, y, z, 1.5) <= 1) continue;
            c.set(x, y, z, Math.abs(z) == 10 ? SILVER : GLASS);
            if (Math.abs(z) == 10) white(x, y, z);
        }
        for (int x = -69; x <= -43; x++) for (int z = -2; z <= 2; z++) put(x, 0, z, Math.abs(z) == 2 ? "white_carpet" : dye + "_carpet");
        // One step, no more: they won't sit higher than a guest stands. A chair for the guest faces theirs.
        for (int x = -77; x <= -69; x++) for (int z = -9; z <= 9; z++) {
            double r = Math.hypot(x + 77, z);
            if (r <= 7.6 && SEAT.from(x, z) < 16.3) c.set(x, 0, z, r > 6.5 ? SILVER : WHITE);
        }
        for (int z = -2; z <= 2; z++) put(-69, 0, z, "quartz_stairs[facing=west,half=bottom,shape=straight]");
        for (int x = -71; x <= -70; x++) for (int z = -2; z <= 2; z++) c.set(x, 0, z, WHITE);
        put(-75, 1, 0, "quartz_stairs[facing=west,half=bottom,shape=straight]");
        put(-73, 1, -3, "quartz_stairs[facing=north,half=bottom,shape=straight]");
        put(-73, 1, 3, "quartz_stairs[facing=south,half=bottom,shape=straight]");
        spot("leader", -73, 1, 0, 270);
        for (int s = -1; s <= 1; s += 2) {
            put(-74, 1, 4 * s, "birch_log[axis=y]");
            put(-74, 2, 4 * s, s > 0 ? "potted_oxeye_daisy" : "candle[candles=4,lit=true]");
            for (int i = 0; i < 2; i++) bench(-56 + 6 * i, 0, s > 0 ? 6 : -9, 0, 1, 4, "east");
            tree(-47, 0, 7 * s);
            flag(-68, 12, 11 * s, 9, true);
            spot("banner/seat" + (s < 0 ? 1 : 2), -70, 10, 11 * s, 270);
            spot("guard/seat" + (s < 0 ? 1 : 2), -67, 0, 4 * s, 270);
            spot("courtier/" + (s < 0 ? 1 : 2), -61, 0, 5 * s, 270);
        }
        for (int x = -69; x <= -63; x++) for (int y = 0; y <= 5; y++) {
            boolean edge = x == -69 || x == -63 || y == 0 || y == 5;
            c.set(x, y, -13, edge ? WHITE : PRICES);
        }
        spot("board", -66, 0, -11.5, 180);
        c.ring(-60, 0, 7, 7, 1, 13, SILVER);
        c.ring(-60, 0, 7, 7, 1, 12, LAMP);
        for (int s = -1; s <= 1; s += 2) c.box(-60, 14, 7 * s, -60, 16, 7 * s, CHAIN);
    }

    /** Four, on the corner houses, under caps: a guest sees a white dome with a silver rim, and is too polite to ask. */
    private void guns() {
        for (int i = 0; i < 4; i++) {
            House h = CORNERS.get(i);
            int y = (int) (h.high + h.dome) + 1;
            c.disc(h.x, h.z, 5, 5, y - 1, WHITE);
            c.disc(h.x, h.z, 4, 4, y, SILVER);
            if (out("gun/" + (i + 1))) wreck(h.x, y, h.z);
            spot("gun/" + (i + 1), h.x, y, h.z, h.x > 0 ? 270 : 90);
        }
    }
}
