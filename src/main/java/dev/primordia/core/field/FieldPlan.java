package dev.primordia.core.field;

import dev.primordia.core.terrain.StampField;

import java.util.ArrayList;
import java.util.List;

import static dev.primordia.core.terrain.StampShapes.smooth;
import static dev.primordia.core.terrain.StampShapes.step;

/**
 * The ground of one battlefield, worked out from its {@link FieldPlace} with no world running (docs/battlefields.md).
 * As a generated planet's, it is bent into one big shape people remember it by ({@link Form}), judged by
 * {@link FieldScore}, and tried again if it is not fit to fight on. Spots are in blocks from the field's middle.
 *
 * <p>Two armies may meet from any side, so all four sides have a glade kept dry, open and near level for deploying in,
 * whatever the field's size. The big features stand in the middle and in the four corners between the glades.
 */
public final class FieldPlan {
    /** The big shape of a field: what lies in its middle, to race for. */
    public enum Form {
        /** One round hill in the middle. */ CROWN,
        /** A winding river from corner to corner with two fords. */ FORDS,
        /** A long ridge from corner to corner with a gap in it. */ SPINE,
        /** What is left of a stronghold, on a low rise. */ RUIN,
        /** Standing stones in a clearing between woods. */ STONES,
        /** Low wet ground that slows whoever crosses it. */ MARSH,
        /** The sea along one side, and a hill over the shore. */ SHORE
    }

    /** What a feature does in a fight. */
    public enum Kind { HILL, WOOD, RIVER, FORD, RIDGE, STONES, RUIN, MARSH, SEA }

    /** Ground worth holding: its middle, and about how far it reaches. */
    public record Feature(Kind kind, int x, int z, int reach) {}

    /** A tree: its foot, and the game's own feature that grows it. */
    public record Tree(int x, int z, String kind) {}

    /** A block over the ground: {@code up} 1 is the first one on it. */
    public record Piece(int up, String block) {}

    /** A {@link Tree} that is none of the game's: bare and dead, built by {@code FieldChunks}. */
    public static final String DEAD = "dead";

    /** The level of standing water: the highest block of it. Ground at this height or above is dry. */
    public static final int WATER = 62;
    /** Where the land past the field starts to climb, and where the plan ends: all fields meet there at one height. */
    private static final double RISE_FROM = 172, END = 500;
    /** How far from its banks the land slopes down to a river. */
    private static final double VALE = 58;
    private static final double GLADE_AT = 92, GLADE_LONG = 54, GLADE_WIDE = 48;
    /** How far the island in the middle of a marsh reaches, and half the width of the old road over it. */
    private static final int ISLE = 10, ROAD = 2;
    private static final int TRIES = 24, TREE_STEP = 5, ROCK_STEP = 44;

    private final FieldPlace place;
    private final FieldLand land;
    private final long seed;
    private final Form form;
    private final List<Feature> features = new ArrayList<>();
    // The river: which way it runs, and its bends. The ridge uses the same line.
    private final double lineX, lineZ, bend, phase;
    private final int[] fords = {0, 0};
    private FieldSide sea;

    private FieldPlan(FieldPlace place, long seed) {
        this.place = place;
        this.land = place.land();
        this.seed = seed;
        this.form = form(place);
        double turn = Math.PI / 4 + (roll(1) < 0.5 ? 0 : Math.PI / 2) + (roll(2) - 0.5) * 0.24;
        lineX = Math.cos(turn);
        lineZ = Math.sin(turn);
        bend = 7 + 5 * roll(3);
        phase = roll(4) * Math.PI * 2;
        lay();
    }

    /** The battlefield of a place: the first try fit to fight on, or the best of them. */
    public static FieldPlan of(FieldPlace place) {
        FieldPlan best = null;
        int fewest = Integer.MAX_VALUE;
        for (int i = 0; i < TRIES; i++) {
            FieldPlan p = new FieldPlan(place, StampField.mix(place.seed() + i * 0x9E3779B97F4A7C15L));
            int faults = FieldScore.of(p).faults().size();
            if (faults == 0) return p;
            if (faults < fewest) {
                fewest = faults;
                best = p;
            }
        }
        return best;
    }

    /** Dealt by the place and not by the try, so a field that is tried again is still a field of its form. */
    private static Form form(FieldPlace p) {
        if (p.land() == FieldLand.COAST) return Form.SHORE;
        if (p.water()) return p.land() == FieldLand.SWAMP ? Form.MARSH : Form.FORDS;
        Form[] deck = switch (p.land()) {
            // Each land leans to the shapes that suit it: a pass between snowy ridges, a ruin lost in the jungle.
            case FOREST -> new Form[]{Form.STONES, Form.RUIN, Form.STONES, Form.SPINE, Form.CROWN};
            case JUNGLE -> new Form[]{Form.RUIN, Form.STONES, Form.RUIN, Form.SPINE, Form.RUIN};
            case SNOW -> new Form[]{Form.SPINE, Form.RUIN, Form.SPINE, Form.STONES, Form.CROWN};
            case SWAMP -> new Form[]{Form.MARSH, Form.MARSH, Form.RUIN};
            case DESERT, BADLANDS -> new Form[]{Form.SPINE, Form.RUIN, Form.CROWN};
            default -> new Form[]{Form.CROWN, Form.SPINE, Form.STONES, Form.RUIN};
        };
        return deck[(int) Math.floorMod(StampField.mix(p.seed() ^ 0x5EEDL), deck.length)];
    }

    private void lay() {
        // Corners in order round the field; a line takes two that face each other.
        int[][] corners = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
        List<int[]> free = new ArrayList<>(java.util.Arrays.asList(corners));
        switch (form) {
            case CROWN -> add(Kind.HILL, near(8, 10), near(8, 11), (int) (38 + 8 * roll(12)));
            case FORDS -> {
                add(Kind.RIVER, 0, 0, 10);
                fords[0] = (int) (-30 - 18 * roll(13));
                fords[1] = (int) (28 + 20 * roll(14));
                for (int f : fords) {
                    double off = bends(f);
                    add(Kind.FORD, (int) Math.round(lineX * f - lineZ * off), (int) Math.round(lineZ * f + lineX * off), 5);
                }
                free.removeIf(c -> c[0] * lineX * c[1] * lineZ > 0);
            }
            case SPINE -> {
                add(Kind.RIDGE, 0, 0, 24);
                free.removeIf(c -> c[0] * lineX * c[1] * lineZ > 0);
            }
            case RUIN -> add(Kind.RUIN, near(6, 10), near(6, 11), 17);
            case STONES -> add(Kind.STONES, near(8, 10), near(8, 11), 12);
            case MARSH -> {
                add(Kind.MARSH, near(4, 10), near(4, 11), (int) (38 + 5 * roll(12)));
                add(Kind.RUIN, features.getFirst().x, features.getFirst().z, ISLE);
            }
            case SHORE -> {
                sea = FieldSide.values()[(int) (roll(15) * 4)];
                add(Kind.SEA, sea.x * 128, sea.z * 128, 50);
                add(Kind.HILL, near(8, 10) - sea.x * 10, near(8, 11) - sea.z * 10, (int) (34 + 6 * roll(12)));
                free.removeIf(c -> c[0] * sea.x + c[1] * sea.z > 0);
            }
        }
        // The corners: woods as the land has them, then high ground or stones, never the same thing all round.
        int woods = land.trees.isEmpty() ? 0 : land == FieldLand.JUNGLE ? 3 : land == FieldLand.FOREST ? 2 + (roll(16) < 0.4 ? 1 : 0) : place.woods() > 0.6 ? 2 : place.woods() > 0.15 ? 1 : 0;
        int start = (int) (roll(17) * free.size());
        List<Kind> others = new ArrayList<>(List.of(Kind.HILL, Kind.RIDGE, form == Form.RUIN || form == Form.MARSH ? Kind.STONES : Kind.RUIN));
        if (form == Form.SPINE || form == Form.FORDS) others.remove(Kind.RIDGE); // it would lie along the line
        int most = Math.min(free.size(), 3);
        for (int i = 0; i < most; i++) {
            int[] c = free.get((start + i) % free.size());
            Kind kind = i < woods ? Kind.WOOD : others.remove((int) (roll(20 + i) * others.size()));
            int away = kind == Kind.WOOD ? 82 : 80, reach = switch (kind) {
                case WOOD -> 32 + (int) (7 * roll(30 + i));
                case HILL -> 32;
                case RIDGE -> 18;
                case RUIN -> 17;
                default -> 13;
            };
            add(kind, c[0] * away + near(5, 40 + i), c[1] * away + near(5, 50 + i), reach);
        }
    }

    private void add(Kind kind, int x, int z, int reach) {
        features.add(new Feature(kind, x, z, reach));
    }

    private int near(int by, int channel) {
        return (int) Math.round((roll(channel) * 2 - 1) * by);
    }

    // ---- what it is --------------------------------------------------------------------------------------------

    public FieldPlace place() {
        return place;
    }

    public Form form() {
        return form;
    }

    /** What there is to hold, the one in the middle first. */
    public List<Feature> features() {
        return List.copyOf(features);
    }

    /** Whether armies may deploy at this side and the one across from it. The sea leaves only the two along the shore. */
    public boolean open(FieldSide side) {
        return sea == null || side != sea && side != sea.across();
    }

    /** The side nearest the way a party came from that it can deploy at. */
    public FieldSide side(double dx, double dz) {
        FieldSide s = FieldSide.from(dx, dz);
        if (open(s)) return s;
        return s.x != 0 ? FieldSide.from(0, dz == 0 ? 1 : dz) : FieldSide.from(dx == 0 ? 1 : dx, 0);
    }

    // ---- its shape ---------------------------------------------------------------------------------------------

    /** How far a spot belongs to a glade where an army deploys: 1 in one, 0 outside. */
    double glade(double x, double z) {
        double most = 0;
        for (FieldSide s : FieldSide.values()) {
            if (!open(s)) continue;
            double out = x * s.x + z * s.z - GLADE_AT, side = x * s.z + z * s.x;
            most = Math.max(most, 1 - step(0.8, 1.2, Math.hypot(out / GLADE_LONG, side / GLADE_WIDE)));
        }
        return most;
    }

    /** How far a spot is from the river's or the ridge's line, and (in {@code along}) where on it. */
    private double off(double x, double z, double[] along) {
        along[0] = x * lineX + z * lineZ;
        return -x * lineZ + z * lineX - bends(along[0]);
    }

    private double bends(double along) {
        // Its bends are wide past the field, and small where it goes between the glades.
        double wide = 1 + 1.6 * step(120, 260, Math.abs(along));
        return wide * (bend * Math.sin(along / 31 + phase) + 9 * noise(19, along / 24, 1)) - bend * Math.sin(phase) * (1 - step(0, 60, Math.abs(along)));
    }

    /** The ground's height. The highest block of a column is this, rounded down. */
    public double height(double x, double z) {
        double r = Math.hypot(x, z), glade = glade(x, z);
        double wx = x + 14 * noise(1, x / 70, z / 70), wz = z + 14 * noise(2, x / 70, z / 70);
        double big = noise(3, wx / 95, wz / 95), small = noise(4, wx / 33, wz / 33);
        if (land == FieldLand.DESERT) big = 1 - 2.2 * Math.abs(noise(3, (wx + wz * 0.4) / 80, wz / 130)); // dunes: long crests
        double calm = 1 - 0.7 * glade;
        double h = land.base + land.roll * ((2.5 + 7 * place.hills()) * big + (0.9 + 1.6 * place.hills()) * small) * calm;
        if (form == Form.FORDS) h += 4; // higher, for the long slope down to the river
        if (land == FieldLand.SWAMP) h += 5 * step(0.12, 0.5, noise(24, x / 30, z / 30)) * (1 - glade); // dry humps between the pools
        for (Feature f : features) h += raise(f, x, z, wx, wz) * (1 - 0.8 * glade);

        // Past the field the land climbs, so there is always something to look at behind the enemy.
        double out = step(RISE_FROM, 320, r + 26 * noise(22, x / 90, z / 90));
        if (out > 0) {
            double tall = land == FieldLand.SWAMP ? 10 : land == FieldLand.SNOW || land == FieldLand.BADLANDS ? 58 : 36 + 16 * place.hills();
            double up = out * tall * Math.max(0, 0.42 + 0.75 * noise(5, wx / 105, wz / 105) + 0.2 * noise(6, wx / 38, wz / 38));
            if (land.dry() || land == FieldLand.SAVANNA) { // tablelands
                double tread = land == FieldLand.BADLANDS ? 11 : 9, n = Math.floor(up / tread);
                up = tread * (n + step(0.5, 0.95, up / tread - n));
            }
            h += up;
        }

        double wet = wet(x, z, wx, wz, h);
        if (!Double.isNaN(wet)) h = wet;
        else if (h < WATER + 1.2 || glade > 0) h = Math.max(h, WATER + 1.2 + 0.8 * glade);
        double end = step(END - 70, END, Math.max(Math.abs(x), Math.abs(z)));
        return h + (WATER + 6 - h) * end;
    }

    private double raise(Feature f, double x, double z, double wx, double wz) {
        switch (f.kind) {
            case HILL -> {
                double d = Math.hypot(wx - f.x, wz - f.z) / (f.reach * 1.25);
                if (d >= 1) return 0;
                // A top wide enough for a line to stand on.
                return (f.reach * 0.33 + 2.5 * place.hills()) * (1 - step(0.12, 1, d + 0.1 * noise(21, x / 21, z / 21)));
            }
            case RIDGE -> {
                double[] along = {0};
                if (f.x == 0 && f.z == 0) {
                    double d = Math.abs(off(x, z, along)) / f.reach;
                    if (d >= 1) return 0;
                    double gap = step(7, 25, Math.abs(along[0] - 12 * Math.sin(phase * 3))), ends = 1 - step(78, 118, Math.abs(along[0]));
                    return (9.5 + 3.5 * noise(21, along[0] / 26, 2)) * (1 - smooth(d)) * gap * ends;
                }
                // Along the corner's own diagonal, crossing the way round it.
                double a = Math.signum(f.x) * 0.7071, b = Math.signum(f.z) * 0.7071, u = (wx - f.x) * a + (wz - f.z) * b, v = -(wx - f.x) * b + (wz - f.z) * a;
                double d = Math.abs(v) / f.reach;
                return d >= 1 ? 0 : (8 + 3 * noise(21, u / 17, 2)) * (1 - smooth(d)) * (1 - step(10, 44, Math.abs(u)));
            }
            case STONES -> {
                return 4 * (1 - step(15, 40, Math.hypot(x - f.x, z - f.z))); // set where all can see them
            }
            case RUIN -> {
                if (f.reach == ISLE) return 0; // the marsh makes its own
                double d = Math.hypot(x - f.x, z - f.z);
                return 3.5 * (1 - step(17, 38, d));
            }
            default -> {
                return 0;
            }
        }
    }

    /** The height of ground that water has shaped, or NaN where it has not. */
    private double wet(double x, double z, double wx, double wz, double h) {
        double bank = WATER + 1.3;
        if (form == Form.FORDS) {
            double[] along = {0};
            double d = Math.abs(off(x, z, along)), half = riverHalf(along[0]);
            if (d < half + VALE) {
                // A hollow slope, so the water shows from where the armies stand.
                double t = Math.max(0, (d - half) / VALE), low = Math.min(h, bank + (h - bank) * Math.pow(t, 1.6));
                if (d > half + 1.5) return Math.max(bank, low);
                double bed = WATER + 1 - 4.2 * (1 - smooth(d / (half + 1.5)));
                for (int f : fords) {
                    double at = Math.abs(along[0] - f);
                    // A bar of gravel with ragged edges: dry at least eight blocks across, then shallows.
                    if (at < 17) bed = Math.max(bed, WATER + 0.6 - 2.6 * step(5.5, 17, at + 3.5 * noise(20, x / 5, z / 5)));
                }
                return bed;
            }
        }
        if (sea != null) {
            double to = x * sea.x + z * sea.z - (88 + 15 * noise(7, (x * sea.z + z * sea.x) / 58, 5) + 4 * noise(7, (x * sea.z + z * sea.x) / 17, 9));
            if (to > -44) {
                double beach = WATER + 1.4;
                if (to < 0) return Math.max(beach, h + (beach - h) * smooth((to + 44) / 36));
                return Math.max(WATER - 14, beach - to * 0.17);
            }
        }
        boolean swamp = land == FieldLand.SWAMP;
        Feature marsh = form == Form.MARSH ? features.getFirst() : null;
        double soak = marsh == null ? 0 : 1 - step(0.75, 1.35, Math.hypot(wx - marsh.x, wz - marsh.z) / marsh.reach);
        if (marsh != null) {
            double isle = Math.hypot(x - marsh.x, z - marsh.z);
            if (isle < ISLE + 6) return Math.max(bank + 3.4 * (1 - step(4, ISLE + 6, isle)), road(x, z) ? bank : 0);
            if (road(x, z)) return Math.max(bank, h + (bank - h) * soak);
        }
        if (soak > 0) h = h + (bank - h) * soak;
        if (swamp || soak > 0) {
            // Pools a block deep: many in a marsh, some all over a swamp, none where an army deploys.
            double pool = noise(8, x / 13, z / 13) * 0.75 + noise(9, x / 6, z / 6) * 0.25;
            double cut = 0.24 - 0.34 * soak + 0.9 * glade(x, z) + (swamp ? 0 : 3 * (1 - soak));
            cut += 0.12 * Math.max(0, h - WATER - 2); // high ground stays dry
            if (pool > cut) return WATER - 0.4;
            // The land comes down to a low shore, level with the water.
            return Math.max(WATER + 0.5, Math.max(h, bank) + (WATER + 0.5 - Math.max(h, bank)) * step(cut - 0.45, cut - 0.08, pool));
        }
        return Double.NaN;
    }

    /** Whether a spot is on the old road that crosses a marsh from every side and meets on its island. */
    private boolean road(double x, double z) {
        if (form != Form.MARSH) return false;
        Feature m = features.getFirst();
        double dx = Math.abs(x - m.x), dz = Math.abs(z - m.z), out = Math.max(dx, dz);
        return Math.min(dx, dz) < ROAD + 0.5 && out < m.reach * 1.45;
    }

    private double riverHalf(double along) {
        return 7.5 + 3 * noise(7, along / 26, 3);
    }

    /** Whether the water over a spot is frozen: in the snow, out from the banks, never right across. */
    public boolean frozen(int x, int z) {
        if (land != FieldLand.SNOW || form != Form.FORDS) return false;
        double[] along = {0};
        double d = Math.abs(off(x + 0.5, z + 0.5, along));
        return d > riverHalf(along[0]) - 2.5 - 2.5 * noise(25, x / 7.0, z / 7.0);
    }

    /** The highest block of the ground. Water stands on it up to {@link #WATER}. */
    public int ground(int x, int z) {
        return (int) Math.floor(height(x + 0.5, z + 0.5));
    }

    /** Whether a spot is thickly wooded: troops in it are hidden, and shots into it weak. */
    public boolean wooded(double x, double z) {
        return woods(x, z) > 0.5;
    }

    private double woods(double x, double z) {
        double most = 0, edge = 0.34 * noise(10, x / 24, z / 24) + 0.16 * noise(10, x / 9, z / 9);
        for (Feature f : features) if (f.kind == Kind.WOOD) most = Math.max(most, 1 - step(0.85, 1.1, Math.hypot(x - f.x, z - f.z) / f.reach + edge));
        // Out past the field, forest again.
        double wild = land == FieldLand.FOREST || land == FieldLand.JUNGLE ? 1 : 0.32 + 0.3 * place.woods();
        double from = 158 + 34 * noise(23, x / 48, z / 48) + 12 * noise(23, x / 15, z / 15); // no ring: the wood's edge wanders in and out
        double out = step(from, from + 14, Math.hypot(x, z)) * (noise(11, x / 60, z / 60) * 0.5 + 0.5 < wild ? 1 : 0);
        return Math.max(most, out) * (1 - glade(x, z));
    }

    // ---- its blocks --------------------------------------------------------------------------------------------

    /** The block {@code down} blocks beneath the top of the ground at a spot whose height is known; {@code slope} is its steepest drop to a neighbour. */
    public String block(int x, int z, int ground, int slope, int down) {
        int y = ground - down;
        if (land == FieldLand.BADLANDS && (slope >= 2 || down > 0)) return band(y);
        if (down > 3) return land.rock;
        if (down == 0 && ground >= WATER && road(x + 0.5, z + 0.5) && unit(x, z, 64) < 0.8) return unit(x, z, 65) < 0.55 ? land.wall : unit(x, z, 65) < 0.8 ? "cobblestone" : "gravel";
        boolean under = ground < WATER, shore = ground <= WATER + 1;
        if (ground == WATER && form == Form.FORDS) return unit(x, z, 61) < 0.25 ? "cobblestone" : "gravel";
        if (under || shore && shore(x, z)) {
            if (land.dry() && !under) return down == 0 ? "grass_block" : "dirt";
            return down == 0 || land.bed.endsWith("sand") || land.bed.equals("mud") ? land.bed : land.under;
        }
        if (slope >= 3) return land.rock;
        if (land == FieldLand.COAST && sea != null && ground <= WATER + 2 && x * sea.x + z * sea.z > 30) return down < 3 ? "sand" : "sandstone";
        if (land.dry() && form == Form.FORDS && ground <= WATER + 2) return down == 0 ? "grass_block" : "dirt";
        if (down > 0) return land.under;
        double patch = noise(12, x / 15.0, z / 15.0) * 0.7 + noise(13, x / 5.0, z / 5.0) * 0.3;
        if (land == FieldLand.SNOW) return land.top;
        double cut = wooded(x, z) && land.patch.equals("podzol") ? 0.02 : land == FieldLand.COAST ? 0.8 - 0.006 * (x * sea.x + z * sea.z) : 0.4;
        return patch > cut ? land.patch : land.top;
    }

    /** Whether the bed's ground shows here: by a river, the sea or a pool. */
    private boolean shore(int x, int z) {
        return switch (form) {
            case FORDS -> {
                double[] along = {0};
                double d = Math.abs(off(x + 0.5, z + 0.5, along)) - riverHalf(along[0]);
                yield d < 3 + 5 * noise(14, x / 11.0, z / 11.0) || d < 11 && Math.min(Math.abs(along[0] - fords[0]), Math.abs(along[0] - fords[1])) + 0.7 * d < 9 + 6 * noise(14, x / 7.0, z / 7.0);
            }
            case SHORE -> x * sea.x + z * sea.z > 50;
            default -> (form == Form.MARSH || land == FieldLand.SWAMP) && noise(14, x / 7.0, z / 7.0) > 0.1;
        };
    }

    private static final String[] BANDS = {"terracotta", "orange_terracotta", "orange_terracotta", "terracotta", "yellow_terracotta", "terracotta", "red_terracotta", "orange_terracotta",
            "white_terracotta", "light_gray_terracotta", "terracotta", "brown_terracotta", "orange_terracotta"};

    private static String band(int y) {
        return BANDS[Math.floorMod(y, BANDS.length)];
    }

    /** What stands on the ground at a spot, from the ground up: a wall, a stone, a boulder, or one small plant. Trees come apart ({@link #trees}). */
    public List<Piece> pieces(int x, int z) {
        List<Piece> out = new ArrayList<>();
        int ground = ground(x, z);
        for (Feature f : features) {
            if (Math.max(Math.abs(x - f.x), Math.abs(z - f.z)) > 20) continue;
            if (f.kind == Kind.RUIN && f.reach == ISLE) tower(f, x - f.x, z - f.z, x, z, out);
            else if (f.kind == Kind.RUIN) ruin(f, x - f.x, z - f.z, x, z, out);
            if (f.kind == Kind.STONES) stones(f, x, z, ground, out);
        }
        if (out.isEmpty() && road(x + 0.5, z + 0.5)) { // what is left of the posts along the road
            Feature m = features.getFirst();
            int dx = Math.abs(x - m.x), dz = Math.abs(z - m.z);
            if (Math.min(dx, dz) == ROAD && Math.max(dx, dz) % 9 == 5 && Math.max(dx, dz) > ISLE + 3) for (int up = 1; up <= (int) (unit(x, z, 66) * 3.4); up++) out.add(new Piece(up, land.wall));
            return out;
        }
        if (out.isEmpty() && ground >= WATER) boulder(x, z, ground, out);
        if (!out.isEmpty() || ground < WATER || ground == WATER && form == Form.FORDS) return out;
        if (land.cover.isEmpty()) return out;
        boolean bare = block(x, z, ground, 0, 0).endsWith("sand") && !land.dry() || block(x, z, ground, 0, 0).equals("mud");
        double thick = land.covered * (0.45 + 1.1 * Math.max(0, noise(15, x / 19.0, z / 19.0) + 0.45));
        if (land.dry() && block(x, z, ground, 0, 0).equals("grass_block")) {
            if (unit(x, z, 62) < 0.3) out.add(new Piece(1, "short_grass"));
        } else if (!bare && unit(x, z, 62) < thick) {
            // Flowers grow in drifts of one kind, not mixed grain by grain.
            double pick = unit(x, z, 63) * 0.6 + (noise(16, x / 12.0, z / 12.0) * 0.5 + 0.5) * 0.4;
            out.add(new Piece(1, land.cover.get(Math.min(land.cover.size() - 1, (int) (Math.max(0, pick) * land.cover.size())))));
        }
        return out;
    }

    /** Broken walls round a yard, with a stump of a tower at two corners and a gate on every side. */
    private void ruin(Feature f, int dx, int dz, int x, int z, List<Piece> out) {
        int w = 15, d = 11, ax = Math.abs(dx), az = Math.abs(dz);
        boolean across = (hash(f.x, f.z, 70) & 1) == 0;
        if (across) {
            int t = ax;
            ax = az;
            az = t;
        }
        boolean tower = Math.max(Math.abs(ax - w), Math.abs(az - d)) <= 2 && dx * dz > 0, wall = ax == w && az <= d || az == d && ax <= w;
        if (!tower && !wall) return;
        if (tower && Math.max(Math.abs(ax - w), Math.abs(az - d)) < 2) return;
        if (!tower && Math.min(ax == w ? az : 99, az == d ? ax : 99) <= 2) return; // the gates
        double left = noise(17, x / 5.0, z / 5.0) * 0.5 + 0.5;
        int high = (int) Math.round(tower ? 5 + 6 * left : 7.5 * left - 1);
        for (int i = 1; i <= high; i++) out.add(new Piece(i, unit(x + i * 31, z, 71) < 0.35 ? land.worn : land.wall));
    }

    /** The shell of a round watchtower with a side fallen in. */
    private void tower(Feature f, int dx, int dz, int x, int z, List<Piece> out) {
        double d = Math.hypot(dx, dz), w = Math.atan2(dz, dx);
        if (d < 3.5 || d >= 4.6 || Math.min(Math.abs(dx), Math.abs(dz)) <= 0) return; // a door on every side
        int high = (int) Math.round(8 + 4 * Math.sin(w + phase) + 2 * noise(17, x / 3.0, z / 3.0));
        for (int i = 1; i <= high; i++) out.add(new Piece(i, unit(x + i * 31, z, 71) < 0.35 ? land.worn : land.wall));
    }

    /** A ring of tall stones, some of them joined across the top, some fallen. */
    private void stones(Feature f, int x, int z, int ground, List<Piece> out) {
        int n = 9;
        for (int i = 0; i < n; i++) {
            double w = Math.PI * 2 * i / n + (hash(f.x, f.z, 72) & 63) / 10.0;
            int sx = f.x + (int) Math.round(Math.cos(w) * f.reach), sz = f.z + (int) Math.round(Math.sin(w) * f.reach);
            double fate = unit(f.x + i, f.z, 73);
            int dx = x - sx, dz = z - sz;
            if (fate < 0.2) { // fallen outward
                double along = dx * Math.cos(w) + dz * Math.sin(w), side = -dx * Math.sin(w) + dz * Math.cos(w);
                if (along >= 0 && along < 8.5 && Math.abs(side) < 1) out.add(new Piece(1, stone(x, 1, z)));
                continue;
            }
            if (dx < 0 || dz < 0 || dx > 1 || dz > 1) continue;
            int high = 8 + (int) (fate * 5) + ground(sx, sz) - ground;
            for (int up = 1; up <= high; up++) out.add(new Piece(up, stone(x, up, z)));
        }
    }

    private String stone(int x, int up, int z) {
        if (land.dry()) return up % 4 == 3 ? land.wall : land.worn;
        double u = unit(x + up * 17, z, 74);
        return u < 0.45 ? "stone" : u < 0.7 ? "andesite" : u < 0.85 ? "cobblestone" : land == FieldLand.SNOW ? "stone" : "mossy_cobblestone";
    }

    /** Rocks lying about, larger and more of them past the field. Never in a glade. */
    private void boulder(int x, int z, int ground, List<Piece> out) {
        int cx = Math.floorDiv(x, ROCK_STEP), cz = Math.floorDiv(z, ROCK_STEP);
        for (int i = cx - 1; i <= cx + 1; i++) for (int j = cz - 1; j <= cz + 1; j++) {
            if (unit(i, j, 75) > (land.dry() || land == FieldLand.SNOW ? 0.6 : 0.35)) continue;
            double bx = (i + unit(i, j, 76)) * ROCK_STEP, bz = (j + unit(i, j, 77)) * ROCK_STEP, dx = x - bx, dz = z - bz;
            double size = (Math.hypot(bx, bz) > 165 ? 3.4 : 1.8) + 1.8 * unit(i, j, 78);
            if (dx * dx + dz * dz > size * size * 1.7 || glade(bx, bz) > 0 || height(bx, bz) < WATER + 1) continue;
            double lump = 1 + 0.3 * noise(18, x / 3.0, z / 3.0), d = (dx * dx + dz * dz) / (size * size * lump);
            if (d >= 1) continue;
            int top = (int) Math.floor(height(bx, bz) + size * 0.8 * Math.sqrt(1 - d)) - ground;
            for (int up = 1; up <= top; up++) if (out.size() < up) out.add(new Piece(up, land == FieldLand.BADLANDS ? band(ground + up) : land.dry() ? land.rock : unit(x + up, z, 79) < 0.3 ? land == FieldLand.SNOW ? "andesite" : "mossy_cobblestone" : "stone"));
            return;
        }
    }

    /** The trees whose feet stand in a square of 16 blocks, by its least corner. */
    public List<Tree> trees(int fromX, int fromZ) {
        List<Tree> out = new ArrayList<>();
        if (land.trees.isEmpty()) return out;
        for (int i = Math.floorDiv(fromX, TREE_STEP); i * TREE_STEP < fromX + 16; i++) for (int j = Math.floorDiv(fromZ, TREE_STEP); j * TREE_STEP < fromZ + 16; j++) {
            int x = i * TREE_STEP + (int) (unit(i, j, 80) * 4), z = j * TREE_STEP + (int) (unit(i, j, 81) * 4);
            if (x < fromX || z < fromZ || x >= fromX + 16 || z >= fromZ + 16) continue;
            double woods = woods(x, z), clear = 1 - step(0.6, 1, glade(x, z));
            if (glade(x, z) > 0.4) continue;
            if (unit(i, j, 82) > Math.max(land.lone * clear, woods * (land == FieldLand.SAVANNA ? 0.3 : 0.62))) continue;
            int y = ground(x, z);
            if (y < WATER || y == WATER && form == Form.FORDS || Math.abs(ground(x + 1, z) - ground(x - 1, z)) + Math.abs(ground(x, z + 1) - ground(x, z - 1)) > 4) continue;
            if (sea != null && x * sea.x + z * sea.z > 60 || inside(x, z)) continue;
            String kind = land.trees.get((int) (unit(i, j, 83) * land.trees.size()));
            if (land == FieldLand.SWAMP && unit(i, j, 84) < 0.22) kind = DEAD;
            if (road(x + 0.5, z + 0.5)) continue;
            if (kind.equals("jungle_bush") && woods < 0.5) kind = "jungle_tree_no_vine";
            out.add(new Tree(x, z, kind));
        }
        return out;
    }

    /** Whether a spot is in or right by a ruin or a ring of stones. */
    private boolean inside(int x, int z) {
        for (Feature f : features) if ((f.kind == Kind.RUIN || f.kind == Kind.STONES) && (f.reach != ISLE || Math.hypot(x - f.x, z - f.z) < 8) && Math.hypot(x - f.x, z - f.z) < f.reach + 7) return true;
        return false;
    }

    // ---- its numbers -------------------------------------------------------------------------------------------

    private double roll(int channel) {
        return StampField.unit(StampField.mix(seed + channel * 0x9E3779B97F4A7C15L));
    }

    private double noise(int channel, double x, double z) {
        return dev.primordia.core.terrain.Land.noise(seed, 40 + channel, x, z);
    }

    private long hash(int x, int z, int channel) {
        return StampField.mix(StampField.mix(seed + channel * 0x9E3779B97F4A7C15L) ^ StampField.mix(x * 0xC2B2AE3D27D4EB4FL + 1) ^ StampField.mix(z * 0xD6E8FEB86659FD93L + 2));
    }

    private double unit(int x, int z, int channel) {
        return StampField.unit(hash(x, z, channel));
    }
}
