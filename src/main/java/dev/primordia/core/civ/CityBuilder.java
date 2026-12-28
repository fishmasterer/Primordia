package dev.primordia.core.civ;

import dev.primordia.core.tribe.CampPlan;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * A whole city, block by block, on the {@link CityGrid} plan (city-design/DESIGN.md sections 5 to 11, after
 * {@code src/city.py}): the paved square, the Hall on its north side, the avenues and streets with their lamps, the
 * frame-lot houses, the wards and the wall, all in one {@link CityKit}. A village lays only the square, the Hall and
 * the frame lots inside a fence; a town lays the whole grid inside a palisade; a city the same inside a stone wall.
 *
 * <p>Wards are kitchen gardens and orchards for now (a Hermit's are groves): the ward buildings come next. Blocks are
 * plain ids with optional states; y 0 is the ground layer at the square's level, so a column's ground is its y-0
 * block. Pure: the mod side stamps the map into the world.
 */
public final class CityBuilder {
    private CityBuilder() {}

    /** Storey height of houses and the Hall (floor to floor). */
    public static final int STOREY = 5;
    /** A village's half-width (43 across) and where its fence stands. */
    public static final int VILLAGE_HALF = 21;

    /** The blocks of one city: position to block id, y 0 the ground layer. */
    public static final class Plan {
        final Map<Long, String> blocks = new LinkedHashMap<>();
        public final int half;

        public Plan(int half) {
            this.half = half;
        }

        /** What is being kept note of: every block set goes into each of these ({@link BigCityBuilder}). */
        final List<Set<Long>> noted = new java.util.ArrayList<>();

        static long key(int x, int y, int z) {
            return ((long) (x + 512) << 40) | ((long) (y + 512) << 20) | (z + 512);
        }

        /** A spot's key, as {@link #get} files it. */
        public static long keyOf(int x, int y, int z) {
            return key(x, y, z);
        }

        public void set(int x, int y, int z, String b) {
            blocks.put(key(x, y, z), b);
            for (Set<Long> n : noted) n.add(key(x, y, z));
            rows = null;
        }

        public String get(int x, int y, int z) {
            return blocks.get(key(x, y, z));
        }

        public int size() {
            return blocks.size();
        }

        /** Every block: x, y, z and id. */
        public void forEach(Visitor v) {
            for (Map.Entry<Long, String> e : blocks.entrySet()) {
                long k = e.getKey();
                v.at((int) ((k >>> 40) & 0xfffff) - 512, (int) ((k >>> 20) & 0xfffff) - 512, (int) (k & 0xfffff) - 512, e.getValue());
            }
        }

        /** The blocks by their x, sorted out once: a place is built a row at a time, and a large one has forty thousand. */
        private Map<Integer, java.util.List<Map.Entry<Long, String>>> rows;

        /** As {@link #forEach(Visitor)}, only the blocks of the rows {@code from} to {@code to} east of the middle, in the same order within each row. */
        public void forEach(int from, int to, Visitor v) {
            if (rows == null) {
                rows = new java.util.HashMap<>();
                for (Map.Entry<Long, String> e : blocks.entrySet()) rows.computeIfAbsent((int) (e.getKey() >>> 40 & 0xfffff) - 512, k -> new java.util.ArrayList<>()).add(e);
            }
            for (int x = from; x < to; x++)
                for (Map.Entry<Long, String> e : rows.getOrDefault(x, java.util.List.of()))
                    v.at(x, (int) ((e.getKey() >>> 20) & 0xfffff) - 512, (int) (e.getKey() & 0xfffff) - 512, e.getValue());
        }

        public interface Visitor {
            void at(int x, int y, int z, String block);
        }
    }

    /** How tall things stand at a size: Hall storeys and house storeys by the square and further out. */
    public record Heights(int hall, int front, int back) {}

    public static Heights heights(CityKit.Look look, CitySize size) {
        int lvl = switch (size) {
            case VILLAGE -> 1;
            case TOWN -> 2;
            case CITY, GREAT_CITY, CAPITAL, CASTLE -> 3;
        };
        int hall = lvl + (look == CityKit.Look.BUILDER ? 1 : 0) - (look == CityKit.Look.HERMIT ? 1 : 0);
        int house = look == CityKit.Look.HERMIT ? lvl - 1 : lvl;
        int front = house + (look == CityKit.Look.BUILDER ? 1 : 0);
        return new Heights(Math.max(1, hall), Math.max(1, front), Math.max(1, house - (size.atLeast(CitySize.CITY) ? 1 : 0)));
    }

    /** Frame lots a look leaves as gardens at a size (spec: Hermit's square is half empty). */
    static Set<Integer> emptyLots(CityKit.Look look, CitySize size) {
        if (size == CitySize.CASTLE) return CastlePlan.OPEN;
        if (look == CityKit.Look.HERMIT) return size.atLeast(CitySize.CITY) ? Set.of(3, 6, 8, 9) : Set.of(1, 3, 6, 7, 8, 9);
        if (size == CitySize.TOWN) return Set.of(6, 8);
        if (size == CitySize.VILLAGE) return Set.of(1, 4, 6, 7, 8, 9);
        return Set.of();
    }

    /** The whole city. */
    public static Plan build(CityKit k, CitySize size, int seed) {
        return build(k, size, seed, Map.of());
    }

    /** The whole city, with what its holder has had put in some of its wards. */
    public static Plan build(CityKit k, CitySize size, int seed, Map<Integer, CityWards.Kind> placed) {
        Plan p = untidy(k, size, seed, placed);
        // The feet of the Builder's inner wall stood across the lane behind it, and shut the corner houses in.
        if (k.look() == CityKit.Look.BUILDER && size != CitySize.VILLAGE && size != CitySize.CASTLE)
            ring(INNER_RING + 2, (x, z) -> {
                for (int y = 1; y <= 3; y++) if (innerFoot(k.look(), x, y, z) && p.get(x, y, z) != null) p.set(x, y, z, "air");
            });
        PlanTidy.tidy(p, k, (x, z) -> true);
        return p;
    }

    /** Whether a spot is where a foot of the Builder's inner wall would stand. */
    static boolean innerFoot(CityKit.Look look, int x, int y, int z) {
        return look == CityKit.Look.BUILDER && Math.max(Math.abs(x), Math.abs(z)) == INNER_RING + 2 && Math.min(Math.abs(x), Math.abs(z)) > 6 && y >= 1 && y <= 3;
    }

    private static Plan castle(Plan p, CityKit k, int seed, int as) {
        CastlePlan.build(p, k, seed, as);
        LandShapes.settle(p, k);
        LandShapes.cover(p, k);
        if (k.land() != null && k.land().growth() == Land.Growth.FIRS) LandShapes.snowfall(p, CitySize.CASTLE);
        return p;
    }

    /** A castle as it was built when the version of its plan was {@code as}: only for mending those that stand. */
    static Plan castle(CityKit k, int seed, int as) {
        Plan p = castle(new Plan(CastlePlan.HALF), k, seed, as);
        if (as >= 3) PlanTidy.tidy(p, k, (x, z) -> true);
        return p;
    }

    /** As it was built before {@link PlanTidy}, faults and all: only for mending the cities that stand. */
    public static Plan untidy(CityKit k, CitySize size, int seed, Map<Integer, CityWards.Kind> placed) {
        int half = size == CitySize.VILLAGE ? VILLAGE_HALF + 1 : size == CitySize.CASTLE ? CastlePlan.HALF : WALLED_HALF;
        Plan p = new Plan(half);
        if (size == CitySize.CASTLE) {
            return castle(p, k, seed, dev.primordia.core.civ.rival.RivalCityLayout.CASTLE_PLAN_VERSION);
        }
        Heights h = heights(k.look(), size);
        ground(p, k, size, seed);
        hall(p, k, h.hall(), seed);
        Set<Integer> empty = emptyLots(k.look(), size);
        for (CityGrid.Lot l : CityGrid.LOTS) {
            Frame f = new Frame(l.x0(), l.z0(), CityGrid.LOT, l.turn());
            if (empty.contains(l.index())) {
                if (size == CitySize.VILLAGE) marked(p, f, k);
                else garden(p, f, k, seed + l.index(), false);
            } else {
                boolean shop = k.look() == CityKit.Look.MERCHANT || l.index() % 2 == 0;
                house(p, f, k, l.front() ? h.front() : h.back(), shop && size != CitySize.VILLAGE, seed + l.index() * 7);
            }
        }
        if (size != CitySize.VILLAGE)
            for (CityGrid.Ward w : CityGrid.WARDS) CityWards.build(p, k, size, w, seed, placed);
        stall(p, k);
        lamps(p, k, size, doors(k.look(), size));
        wall(p, k, size);
        if (size != CitySize.VILLAGE)
            for (LandShapes.Cloth c : LandShapes.cloths(k, half)) c.plan().forEach((x, y, z, b) -> { if (p.get(x, y, z) == null) p.set(x, y, z, b); });
        posterns(p, size);
        if (k.land() != null && k.land().growth() == Land.Growth.JUNGLE) LandShapes.giants(p, k, size, seed);
        LandShapes.settle(p, k);
        LandShapes.cover(p, k);
        if (k.land() != null && k.land().growth() == Land.Growth.JUNGLE) LandShapes.bamboo(p, k, size);
        if (k.land() != null && k.land().marsh()) {
            LandShapes.pools(p, k, size);
            LandShapes.canals(p, k, size);
            LandShapes.quay(p, k);
        }
        if (k.land() != null && k.land().growth() == Land.Growth.FIRS) LandShapes.snowfall(p, size);
        return p;
    }

    /**
     * A doorway through anything stood on a house's doorstep: a Builder keep's inner wall runs right past the corner
     * houses (0.24.6 audit: their doors opened onto solid stone). Cuts a two-high passage straight out until clear.
     */
    static void posterns(Plan p, CitySize size) {
        for (CityGrid.Lot l : CityGrid.LOTS) {
            Frame f = new Frame(l.x0(), l.z0(), CityGrid.LOT, l.turn());
            int dx = f.wx(3, CityGrid.LOT) - f.wx(3, CityGrid.LOT - 1), dz = f.wz(3, CityGrid.LOT) - f.wz(3, CityGrid.LOT - 1);
            int x = f.wx(3, CityGrid.LOT), z = f.wz(3, CityGrid.LOT);
            String door = p.get(f.wx(3, CityGrid.LOT - 1), 1, f.wz(3, CityGrid.LOT - 1));
            if (door == null || !door.contains("_door[")) continue; // no house here
            for (int step = 0; step < 8; step++, x += dx, z += dz) {
                String b = p.get(x, 1, z);
                if (b == null || b.equals("air")) {
                    if (step > 0) break;
                    continue;
                }
                p.set(x, 1, z, "air");
                p.set(x, 2, z, "air");
            }
        }
    }

    /** Only the edge of a size (a player's town puts it up a few columns at a time, TownWall). */
    public static Plan wallPlan(CityKit k, CitySize size) {
        return wallPlan(k, size, CityGrid.WALL);
    }

    /** The same with a town's or city's wall on another ring than a rival's ({@link CityGrid#WALL}). */
    public static Plan wallPlan(CityKit k, CitySize size, int ring) {
        Plan p = new Plan(size == CitySize.VILLAGE ? VILLAGE_HALF + 1 : ring + WALLED_HALF - CityGrid.WALL);
        wall(p, k, size, ring);
        // The Builder's inner wall runs past the corner plots' doorsteps: a way through it, as in a rival's city.
        if (k.look() == CityKit.Look.BUILDER && size != CitySize.VILLAGE)
            for (CityGrid.Lot l : CityGrid.LOTS) {
                if (l.front()) continue;
                Frame f = new Frame(l.x0(), l.z0(), CityGrid.LOT, l.turn());
                for (int out = CityGrid.LOT; out < CityGrid.LOT + 8; out++)
                    for (int y = 1; y <= 2; y++) if (p.get(f.wx(3, out), y, f.wz(3, out)) != null) p.set(f.wx(3, out), y, f.wz(3, out), "air");
            }
        return p;
    }

    // ---- ground, streets, square ---------------------------------------------------------------------------------

    static void ground(Plan p, CityKit k, CitySize size, int seed) {
        int half = p.half;
        CityKit.Mix street = k.street(size);
        for (int x = -half; x <= half; x++)
            for (int z = -half; z <= half; z++) {
                CityGrid.Part part = CityGrid.partAt(x, z);
                int m = Math.max(Math.abs(x), Math.abs(z));
                if (size == CitySize.VILLAGE && m > CityGrid.SQUARE && part != CityGrid.Part.HALL && part != CityGrid.Part.LOT) {
                    // A village's lanes: the avenues as paths, the rest grass.
                    p.set(x, 0, z, part == CityGrid.Part.AVENUE ? street.at(x, 0, z) : "grass_block");
                    continue;
                }
                String g = switch (part) {
                    case SQUARE -> k.square().at(x, 0, z);
                    case AVENUE, STREET, WALL_STREET -> street.at(x, 0, z);
                    case VERGE, WARD, LOT, OUTSIDE -> "grass_block";
                    case HALL, WALL -> k.ground().at(x, 0, z);
                };
                p.set(x, 0, z, g);
                // Kerbs on a city's avenues, where they meet the verge.
                if (size.atLeast(CitySize.CITY) && part == CityGrid.Part.AVENUE && Math.min(Math.abs(x), Math.abs(z)) == CityGrid.AVENUE)
                    p.set(x, 0, z, k.kerb());
            }
        // Between the lamps each look puts one thing on the verge (spec "Street rules").
        if (size == CitySize.VILLAGE) return;
        for (int[] v : verges()) verge(p, k, v[0], v[1], seed);
    }

    /** The spots between the lamps where each look puts one thing on the verge. */
    static List<int[]> verges() {
        return onAvenues(15, 26);
    }

    /** The spots this far out on both verges of each avenue. */
    static List<int[]> onAvenues(int... far) {
        List<int[]> out = new java.util.ArrayList<>();
        for (int d : far)
            for (int s : new int[] {-1, 1})
                for (int v : new int[] {-CityGrid.VERGE, CityGrid.VERGE}) {
                    out.add(new int[] {v, s * d});
                    out.add(new int[] {s * d, v});
                }
        return out;
    }

    static void verge(Plan p, CityKit k, int x, int z, int seed) {
        if (CityPlan.partAt(x, z, CityPlan.MAX_RINGS) != CityPlan.Part.VERGE) return;
        switch (k.look()) {
            case MERCHANT -> { p.set(x, 1, z, "barrel[facing=up]"); p.set(x, 2, z, k.potted(x + z)); }
            case MARTIAL -> { p.set(x, 1, z, k.fence()); p.set(x, 2, z, k.fence()); p.set(x, 3, z, k.banner()); }
            case BUILDER -> lamp(p, k, x, z);
            default -> {
                if (k.land() == null || k.land().growth() != Land.Growth.JUNGLE) tree(p, k, x, 1, z, 4, seed); // giants wait for the roofs beside them
            }
        }
    }

    /** The market stall on the square, where the keeper stands (in front of it, to the north). */
    /** The market stall on the square, west of the house whose door it once blocked (0.24.6 audit). */
    static final int STALL_X = 3;

    static void stall(Plan p, CityKit k) {
        for (int x = STALL_X; x <= STALL_X + 2; x++) {
            for (int z = 9; z <= 10; z++) p.set(x, 3, z, (x + z) % 2 == 0 ? k.wool() : "white_wool");
            p.set(x, 1, 9, x == STALL_X + 1 ? "barrel[facing=up]" : k.fence());
            p.set(x, 2, 9, x == STALL_X + 1 ? "air" : k.fence());
        }
        p.set(STALL_X, 1, 10, "composter");
        p.set(STALL_X + 2, 1, 10, "hay_block");
    }

    static void lamps(Plan p, CityKit k, CitySize size, List<int[]> doors) {
        for (int[] l : CityGrid.lamps()) {
            if (size == CitySize.VILLAGE && Math.max(Math.abs(l[0]), Math.abs(l[1])) > VILLAGE_HALF - 2) continue;
            lamp(p, k, l[0], l[1], doors);
        }
        if (size == CitySize.VILLAGE) return;
        for (int[] l : innerLamps()) lamp(p, k, l[0], l[1], doors);
    }

    /** The inner streets' lamps: one a ward side. */
    static List<int[]> innerLamps() {
        List<int[]> out = new java.util.ArrayList<>();
        for (int d : new int[] {10, -10, 27, -27})
            for (int s : new int[] {-1, 1}) {
                out.add(new int[] {d, s * (CityGrid.INNER_STREET + 1)});
                out.add(new int[] {s * (CityGrid.INNER_STREET + 1), d});
            }
        return out;
    }

    /** A lamp post, but never on a house's doorstep (0.24.6 audit: lamps stood in front of doors and walled them in). */
    static void lamp(Plan p, CityKit k, int x, int z, List<int[]> doors) {
        for (int[] d : doors) if (Math.abs(d[0] - x) <= 1 && Math.abs(d[1] - z) <= 1) return;
        lamp(p, k, x, z);
    }

    static void lamp(Plan p, CityKit k, int x, int z) {
        int y = 1;
        for (String b : k.lampColumn()) p.set(x, y++, z, b);
    }

    static void tree(Plan p, CityKit k, int x, int y, int z, int height, int seed) {
        tree(p, k, x, y, z, height, seed, 3);
    }

    /** @param reach how far out the widest trees may go */
    static void tree(Plan p, CityKit k, int x, int y, int z, int height, int seed, int reach) {
        String log = k.log() + "[axis=y]", leaf = k.leaf() + "[persistent=true]";
        Land.Growth growth = k.land() == null ? Land.Growth.LEAFY : k.land().growth();
        if (growth == Land.Growth.REEF || growth == Land.Growth.HOLLOW) { LowCity.tree(p, growth, x, y, z, height, seed, reach); return; }
        if (growth == Land.Growth.PALMS) { LandShapes.palm(p, x, y, z, height, log, leaf, reach); return; }
        if (growth == Land.Growth.MARSH) {
            p.set(x, y, z, "mangrove_roots");
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (p.get(x + d[0], y + 1, z + d[1]) == null) p.set(x + d[0], y + 1, z + d[1], "mangrove_roots");
            y++;
        }
        if (growth == Land.Growth.THATCH) { LandShapes.acacia(p, x, y, z, height, log, leaf, reach); return; }
        if (growth == Land.Growth.JUNGLE) { LandShapes.giant(p, x, y, z, height, log, leaf, reach); return; }
        if (growth == Land.Growth.FIRS || growth == Land.Growth.SOD) { LandShapes.fir(p, x, y, z, height, log, leaf); return; }
        for (int r = -2; r <= 2; r++)
            for (int s = -2; s <= 2; s++)
                for (int dy = height - 2; dy <= height + 1; dy++) {
                    int out = dy > height ? 1 : 2;
                    if (Math.abs(r) > out || Math.abs(s) > out) continue;
                    if (Math.abs(r) == out && Math.abs(s) == out && CampPlan.h(x + r, dy, z + s, seed) < 0.6) continue;
                    if (p.get(x + r, y + dy, z + s) == null) p.set(x + r, y + dy, z + s, leaf);
                }
        for (int dy = 0; dy < height; dy++) p.set(x, y + dy, z, log);
    }

    // ---- frames: a square piece turned to face its street ------------------------------------------------------

    /**
     * A square piece of side {@code s} at a north-west corner, turned {@code turn} quarter turns clockwise. Local
     * coordinates have the front at local z = s - 1 (south before turning); {@link #set} turns block states with it.
     */
    record Frame(int x0, int z0, int s, int turn) {
        int wx(int lx, int lz) {
            return x0 + switch (turn & 3) {
                case 0 -> lx;
                case 1 -> s - 1 - lz;
                case 2 -> s - 1 - lx;
                default -> lz;
            };
        }

        int wz(int lx, int lz) {
            return z0 + switch (turn & 3) {
                case 0 -> lz;
                case 1 -> lx;
                case 2 -> s - 1 - lz;
                default -> s - 1 - lx;
            };
        }

        void set(Plan p, int lx, int y, int lz, String b) {
            p.set(wx(lx, lz), y, wz(lx, lz), CityBuilder.turn(b, turn));
        }
    }

    static final String[] FACINGS = {"south", "west", "north", "east"};

    /** Turns a block's facing (and axis) by quarter turns clockwise. */
    static String turn(String b, int turn) {
        int t = turn & 3;
        if (t == 0 || !b.contains("[")) return b;
        String out = b;
        for (int i = 0; i < 4; i++) {
            String f = "facing=" + FACINGS[i];
            if (out.contains(f)) { out = out.replace(f, "facing=@" + FACINGS[(i + t) % 4]); break; }
        }
        out = out.replace("facing=@", "facing=");
        if (t % 2 == 1) {
            if (out.contains("axis=x")) out = out.replace("axis=x", "axis=z");
            else if (out.contains("axis=z")) out = out.replace("axis=z", "axis=x");
        }
        return out;
    }

    // ---- houses ----------------------------------------------------------------------------------------------

    /**
     * A 7 x 7 house of {@code storeys}, front on the street: stone ground floor, the look's wall above, timber posts if
     * the look has them, a door and windows, a ladder up the back corner, a hearth and table below, beds above, and
     * a roof in the look's shape. A shop has an open front behind a counter.
     */
    static void house(Plan p, Frame f, CityKit k, int storeys, boolean shop, int seed) {
        house(p, f, k, storeys, shop, false, seed);
    }

    /** As above; {@code gable} turns the ridge so a gable faces the street, over upper floors in the ground floor's stone. */
    static void house(Plan p, Frame f, CityKit k, int storeys, boolean shop, boolean gable, int seed) {
        int n = CityGrid.LOT - 1, top = storeys * STOREY;
        for (int lx = 0; lx <= n; lx++)
            for (int lz = 0; lz <= n; lz++) {
                boolean edge = lx == 0 || lz == 0 || lx == n || lz == n;
                f.set(p, lx, 0, lz, edge ? k.ground().at(f.wx(lx, lz), 0, f.wz(lx, lz)) : k.floor());
                for (int y = 1; y < top; y++) {
                    boolean floor = y % STOREY == 0;
                    int wx = f.wx(lx, lz), wz = f.wz(lx, lz);
                    String b;
                    if (edge) {
                        boolean corner = (lx == 0 || lx == n) && (lz == 0 || lz == n);
                        b = corner && k.timber() ? k.post() + "[axis=y]" : y < STOREY || gable && y < 2 * STOREY ? k.ground().at(wx, y, wz) : k.wall().at(wx, y, wz);
                        if (k.timber() && floor && !corner) b = k.post() + "[axis=" + (lz == 0 || lz == n ? "x" : "z") + "]";
                    } else b = floor ? k.floor() : "air";
                    f.set(p, lx, y, lz, b);
                }
            }
        for (int s = 0; s < storeys; s++) {
            int y0 = s * STOREY;
            // Windows on the sides and back, and over the door.
            for (int[] w : new int[][] {{0, 3}, {n, 3}, {3, 0}, {2, n}, {4, n}}) {
                if (s == 0 && w[1] == n) continue;
                f.set(p, w[0], y0 + 2, w[1], "glass_pane");
                f.set(p, w[0], y0 + 3, w[1], "glass_pane");
            }
            // The ladder up the back corner, through a hole in each floor.
            if (s < storeys - 1) for (int y = y0 + 1; y <= y0 + STOREY; y++) f.set(p, 1, y, 1, "ladder[facing=south]");
            f.set(p, 3, y0 + STOREY - 1, 3, "lantern[hanging=true]");
            if (s == 0) {
                f.set(p, 5, 1, 1, "furnace[facing=south]");
                f.set(p, 5, 1, 2, "barrel[facing=up]");
                f.set(p, 4, 1, 1, "crafting_table");
                f.set(p, 3, 1, 3, k.planks().replace("_planks", "_fence"));
                f.set(p, 3, 2, 3, k.carpet());
                if (shop) {
                    // A serving hatch either side of the door, over a counter of barrels, under an awning: not the
                    // whole front knocked out (0.24.6 playtest: "a house that has a huge hole").
                    for (int lx = 1; lx <= 5; lx++) f.set(p, lx, 1, 4, lx == 3 ? "air" : "barrel[facing=up]");
                    for (int lx : new int[] {1, 2, 4, 5}) {
                        f.set(p, lx, 2, n, "air");
                        f.set(p, lx, 3, n + 1, k.planks().replace("_planks", "_trapdoor") + "[facing=south,half=top,open=false]"); // the awning
                    }
                } else {
                    f.set(p, 1, 1, 5, k.potted(seed));
                }
                f.set(p, 3, 1, n, k.door() + "[facing=south,half=lower,hinge=left]");
                f.set(p, 3, 2, n, k.door() + "[facing=south,half=upper,hinge=left]");
            } else {
                f.set(p, 4, y0 + 1, 2, k.hi() + "_bed[facing=north,part=head]");
                f.set(p, 4, y0 + 1, 3, k.hi() + "_bed[facing=north,part=foot]");
                f.set(p, 2, y0 + 1, 5, "chest[facing=north]");
                f.set(p, 5, y0 + 1, 5, "barrel[facing=up]");
                f.set(p, 3, y0 + 1, 4, k.carpet());
            }
        }
        roof(p, gable ? new Frame(f.x0(), f.z0(), f.s(), f.turn() + 1) : f, k, 0, n, top);
        // The chimney.
        for (int y = top - 1; y <= top + 3; y++) f.set(p, 5, y, 1, k.chimney());
        f.set(p, 5, top + 4, 1, "campfire[lit=false]");
    }

    /**
     * Where each house of a city is entered from: the street spot just outside its front door, relative to the bell
     * stone, in lot order. Citizens leave from there in the morning and go in there at night (CityRoutine).
     */
    public static List<int[]> doors(CityKit.Look look, CitySize size) {
        Set<Integer> empty = emptyLots(look, size);
        List<int[]> out = new java.util.ArrayList<>();
        for (CityGrid.Lot l : CityGrid.LOTS) {
            if (!empty.contains(l.index())) out.add(doorOf(l));
        }
        return out;
    }

    /** The street spot just outside a lot's front door. */
    static int[] doorOf(CityGrid.Lot l) {
        Frame f = new Frame(l.x0(), l.z0(), CityGrid.LOT, l.turn());
        return new int[] {f.wx(3, CityGrid.LOT), f.wz(3, CityGrid.LOT)};
    }

    /** One house alone on its lot, front to +z: for checking its shape. */
    public static Plan houseAlone(CityKit k, int storeys, boolean shop) {
        Plan p = new Plan(CityGrid.LOT);
        house(p, new Frame(0, 0, CityGrid.LOT, 0), k, storeys, shop, 7);
        return p;
    }

    /** A roof over local x 0..n, z 0..n at height {@code y}: a gable with its ridge along local x, or a hip. */
    static void roof(Plan p, Frame f, CityKit k, int a, int n, int y) {
        LandShapes.Put at = (x, yy, z, b) -> f.set(p, x, yy, z, b);
        if (k.roofShape() == CityKit.RoofShape.FLAT) { LandShapes.flat(at, k, a, n, a, n, y, true); return; }
        if (k.roofShape() == CityKit.RoofShape.STEEP) { LandShapes.steep(at, k, a, n, a, n, y, k.wall(), true); return; }
        if (k.land() != null && k.land().growth() == Land.Growth.THATCH) LandShapes.eaves(p, f, a, n, y - 1);
        if (k.roofShape() == CityKit.RoofShape.HIP) {
            for (int i = 0; a + i <= n - i; i++) {
                int lo = a + i, hi = n - i;
                for (int lx = lo; lx <= hi; lx++)
                    for (int lz = lo; lz <= hi; lz++) {
                        if (lx != lo && lx != hi && lz != lo && lz != hi) continue;
                        String b = lo == hi ? k.roofSlab() : lz == hi ? k.roofStair("north", false) : lz == lo ? k.roofStair("south", false)
                                : lx == lo ? k.roofStair("east", false) : k.roofStair("west", false);
                        f.set(p, lx, y + i, lz, b);
                    }
            }
            return;
        }
        for (int i = 0; a + i <= n - i; i++) {
            int back = a + i, front = n - i;
            for (int lx = a; lx <= n; lx++) {
                if (back == front) f.set(p, lx, y + i, back, k.roofSlab());
                else {
                    f.set(p, lx, y + i, front, k.roofStair("north", false));
                    f.set(p, lx, y + i, back, k.roofStair("south", false));
                }
            }
            for (int lz = back + 1; lz < front; lz++)
                for (int lx : new int[] {a, n}) f.set(p, lx, y + i, lz, k.wall().at(f.wx(lx, lz), y + i, f.wz(lx, lz)));
        }
    }

    /** An empty village lot, marked out with four corner posts. */
    static void marked(Plan p, Frame f, CityKit k) {
        int n = f.s() - 1;
        for (int[] c : new int[][] {{0, 0}, {0, n}, {n, 0}, {n, n}}) {
            f.set(p, c[0], 1, c[1], k.fence());
            f.set(p, c[0], 2, c[1], k.fence());
        }
    }

    // ---- wards -----------------------------------------------------------------------------------------------

    /** A fenced kitchen garden: rows of crops either side of a water channel, a gate on the front, a tree in a corner. */
    static void garden(Plan p, Frame f, CityKit k, int seed, boolean ward) {
        int n = f.s() - 1;
        String[] crops = {"wheat[age=7]", "carrots[age=7]", "potatoes[age=7]", "beetroots[age=3]"};
        for (int lx = 0; lx <= n; lx++)
            for (int lz = 0; lz <= n; lz++) {
                boolean edge = lx == 0 || lz == 0 || lx == n || lz == n;
                if (edge) {
                    boolean gate = lz == n && Math.abs(lx - n / 2) <= 0;
                    f.set(p, lx, 0, lz, "grass_block");
                    f.set(p, lx, 1, lz, gate ? k.fence() + "_gate[facing=south]" : k.fence());
                    continue;
                }
                if (lz == n / 2) { f.set(p, lx, 0, lz, "water"); continue; }
                if (lx == n / 2 && ward) { f.set(p, lx, 0, lz, "dirt_path"); continue; }
                if (!ward && LandShapes.ownGarden(k)) continue;
                f.set(p, lx, 0, lz, "farmland[moisture=7]");
                f.set(p, lx, 1, lz, crops[Math.floorMod(seed + (lz < n / 2 ? 0 : 1) + (lx < n / 2 ? 0 : 2), crops.length)]);
            }
        if (!ward && LandShapes.ownGarden(k)) LandShapes.garden(p, f, k, n, seed);
        if (ward) {
            f.set(p, 1, 0, 1, "grass_block");
            tree(p, k, f.wx(1, 1), 1, f.wz(1, 1), 4, seed);
            f.set(p, n - 1, 0, 1, "grass_block");
            f.set(p, n - 1, 1, 1, "composter");
        }
    }

    // ---- the Hall ----------------------------------------------------------------------------------------------

    /**
     * The Hall (spec section 8): 21 x 9 on the square's north side, a storey of 5 per size, a 5-wide gate passage
     * through the middle for the north avenue, an arcade onto the square (a Keep has a wall and slits instead), the
     * archive to the west and the treasury to the east, the council hall above, and a belfry on top.
     */
    static void hall(Plan p, CityKit k, int storeys, int seed) {
        hall(p, k, storeys, seed, k.look() == CityKit.Look.MARTIAL, k.timber());
    }

    /** As above; a {@code keep} has a wall with slits and two doors where a Hall has its arcade. Without {@code timber} it is stone to the top. */
    static void hall(Plan p, CityKit k, int storeys, int seed, boolean keep, boolean timber) {
        int x0 = CityGrid.HALL_X0, x1 = CityGrid.HALL_X1, z0 = CityGrid.HALL_Z0, z1 = CityGrid.HALL_Z1;
        int top = storeys * STOREY;
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++) {
                boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
                boolean gate = Math.abs(x) <= CityGrid.AVENUE;
                p.set(x, 0, z, gate ? k.square().at(x, 0, z) : edge ? k.stone().at(x, 0, z) : k.floor());
                for (int y = 1; y < top; y++) {
                    boolean floor = y % STOREY == 0;
                    String b;
                    if (gate && y < STOREY) b = "air";
                    else if (gate && y == STOREY) b = k.stone().at(x, y, z);
                    else if (edge) b = y < STOREY ? k.stone().at(x, y, z) : (timber ? k.wall() : k.stone()).at(x, y, z);
                    else b = floor ? k.floor() : "air";
                    p.set(x, y, z, b);
                }
                // The gate passage's side walls.
                if (Math.abs(x) == CityGrid.AVENUE + 1 && !edge) for (int y = 1; y < STOREY; y++) p.set(x, y, z, k.stone().at(x, y, z));
            }
        // Timber posts at the corners and between the bays.
        if (timber)
            for (int x = x0; x <= x1; x += 5)
                for (int z : new int[] {z0, z1})
                    for (int y = STOREY; y < top; y++) p.set(x, y, z, k.post() + "[axis=y]");
        // The arcade onto the square, or a Keep's slits and doors.
        for (int x = x0 + 1; x < x1; x++) {
            if (Math.abs(x) <= CityGrid.AVENUE + 1) continue;
            boolean pier = Math.floorMod(x - x0, 3) == 0;
            for (int y = 1; y < STOREY - 1; y++)
                p.set(x, y, z1, keep ? (y == 2 && pier ? "iron_bars" : k.stone().at(x, y, z1)) : pier ? k.stone().at(x, y, z1) : "air");
        }
        if (keep) for (int sx : new int[] {-1, 1}) {
            p.set(sx * 6, 1, z1, k.door() + "[facing=south,half=lower,hinge=left]");
            p.set(sx * 6, 2, z1, k.door() + "[facing=south,half=upper,hinge=left]");
        }
        // Windows on the upper storeys, front and back.
        for (int s = 1; s < storeys; s++)
            for (int x = x0 + 2; x < x1 - 1; x += 3)
                for (int z : new int[] {z0, z1}) {
                    p.set(x, s * STOREY + 2, z, keep ? "iron_bars" : "glass_pane");
                    p.set(x, s * STOREY + 3, z, keep ? "iron_bars" : "glass_pane");
                }
        // Ground floor: the archive (west) and the treasury (east), a stair up beside the passage.
        p.set(x0 + 2, 1, z0 + 2, "cartography_table");
        p.set(x0 + 3, 1, z0 + 2, "lectern[facing=south]");
        p.set(x0 + 2, 1, z0 + 4, "bookshelf");
        p.set(x0 + 2, 2, z0 + 4, "bookshelf");
        for (int z = z0 + 2; z <= z0 + 5; z++) p.set(x1 - 4, 1, z, z == z0 + 4 ? "iron_door[facing=west,half=lower,hinge=left]" : "iron_bars");
        p.set(x1 - 4, 2, z0 + 4, "iron_door[facing=west,half=upper,hinge=left]");
        for (int z = z0 + 2; z <= z0 + 5; z++) if (z != z0 + 4) p.set(x1 - 4, 2, z, "iron_bars");
        p.set(x1 - 2, 1, z0 + 2, "barrel[facing=up]");
        p.set(x1 - 2, 1, z0 + 3, "barrel[facing=up]");
        p.set(x1 - 3, 1, z0 + 2, "chest[facing=south]");
        for (int s = 0; s < storeys - 1; s++)
            for (int i = 0; i < STOREY; i++) {
                int x = -CityGrid.AVENUE - 2 - i;
                p.set(x, s * STOREY + 1 + i, z0 + 1, "stone_brick_stairs[facing=west,half=bottom]");
                for (int y = s * STOREY + 2 + i; y <= s * STOREY + STOREY + i && y < top; y++) if (y % STOREY == 0) p.set(x, y, z0 + 1, "air");
            }
        // The council hall above: a long table with the chief's seat, banners in the city colour.
        if (storeys > 1) {
            int y = STOREY + 1;
            for (int x = -5; x <= 5; x++) {
                p.set(x, y, z0 + 4, k.fence());
                p.set(x, y + 1, z0 + 4, k.hi() + "_carpet");
            }
            p.set(-6, y, z0 + 4, k.wood() + "_stairs[facing=east,half=bottom]");
            for (int x = -4; x <= 4; x += 2) {
                p.set(x, y, z0 + 3, k.wood() + "_stairs[facing=south,half=bottom]");
                p.set(x, y, z0 + 5, k.wood() + "_stairs[facing=north,half=bottom]");
            }
            for (int x = x0 + 3; x < x1 - 2; x += 4) p.set(x, y + 2, z0 + 1, k.hi() + "_wall_banner[facing=south]");
        }
        for (int s = 0; s < storeys; s++)
            for (int x : new int[] {x0 + 4, x1 - 4}) p.set(x, s * STOREY + STOREY - 1, (z0 + z1) / 2, k.look() == CityKit.Look.DEVOUT ? "sea_lantern" : "lantern[hanging=true]");
        // The roof, and a belfry over the gate.
        boolean flat = k.roofShape() == CityKit.RoofShape.FLAT;
        if (flat) {
            LandShapes.flat(p::set, k, x0, x1, z0, z1, top, false);
            for (int x : new int[] {x0 + 4, x1 - 4}) LandShapes.dome(p::set, k, x, z0 + 4, 2.8, top + 1);
        } else for (int x = x0; x <= x1; x += 9) {
            Frame part = new Frame(Math.min(x, x1 - 8), z0, 9, 0);
            roof(p, part, k, 0, 8, top);
        }
        if (storeys < 2) return; // a village's Moot Hall has no belfry
        int bt = top + (k.roofShape() == CityKit.RoofShape.STEEP ? LandShapes.steepRise(8) : 4);
        for (int x = -2; x <= 2; x++)
            for (int z = z0 + 2; z <= z0 + 6; z++)
                for (int y = top; y < bt + 4; y++) {
                    boolean edge = Math.abs(x) == 2 || z == z0 + 2 || z == z0 + 6;
                    boolean open = y >= bt && y < bt + 3 && Math.abs(x) < 2 && z != z0 + 2 && z != z0 + 6
                            || y >= bt && y < bt + 3 && (z == z0 + 4 || x == 0);
                    p.set(x, y, z, edge && !open ? k.stone().at(x, y, z) : "air");
                }
        p.set(0, bt + 2, z0 + 4, "bell[attachment=ceiling,facing=south]");
        Frame belfry = new Frame(-2, z0 + 2, 5, 0);
        if (flat) LandShapes.dome(p::set, k, 0, z0 + 4, 2, bt + 5);
        else roof(p, belfry, k, 0, 4, bt + 4);
        if (flat) LandShapes.flat(p::set, k, -2, 2, z0 + 2, z0 + 6, bt + 4, false);
    }

    // ---- the wall ----------------------------------------------------------------------------------------------

    /** Half-width of a town's or city's plan: the wall's towers reach 40, gate turrets and banners 41, a Martial ditch 42. */
    public static final int WALLED_HALF = CityGrid.HALF + 2;
    /** The rings a Martial city's ditch takes, outside the wall, and how far either side of an avenue its bridge reaches. */
    public static final int DITCH_IN = CityGrid.HALF + 1, DITCH_OUT = CityGrid.HALF + 2, BRIDGE = 6;
    /** The Builder's old inner wall (spec section 5): its ring, on the inner street, and its height. */
    public static final int INNER_RING = CityGrid.INNER_STREET, INNER_HEIGHT = 5;

    /** Whether a look and size get a stone wall: every city, and a Hermit town too. */
    public static boolean stoneWall(CityKit.Look look, CitySize size) {
        return size.atLeast(CitySize.CITY) || (size == CitySize.TOWN && look == CityKit.Look.HERMIT);
    }

    /** The same for a kit: a land without timber has a stone wall round its towns too. */
    public static boolean stoneWall(CityKit k, CitySize size) {
        return stoneWall(k.look(), size) || size == CitySize.TOWN && (k.townStone() || k.land() != null && k.land().stoneTown());
    }

    /** Where a watcher stands on a post of this kit's wall ({@link #perch(CityKit.Look, int, CitySize, boolean)}). */
    public static int perch(CityKit k, CitySize size, boolean gate) {
        return perch(stoneWall(k, size), k.wallHeight(), gate);
    }

    private static int perch(boolean stone, int wallHeight, boolean gate) {
        return !stone ? gate ? 7 : 6 : gate ? wallHeight + 7 : wallHeight + 6;
    }

    /**
     * Where a watcher stands on a wall post, in blocks above the ground: the floor on top of a tower, or the roof of a
     * gatehouse (spec section 9). A palisade's corner platform and gate walkway are lower.
     */
    public static int perch(CityKit.Look look, int wallHeight, CitySize size, boolean gate) {
        return perch(stoneWall(look, size), wallHeight, gate);
    }

    /**
     * The edge by size (spec section 9, after {@code city.py}'s {@code wall_side}): a village's hedge and fence; a
     * town's palisade of sharpened logs with a walkway, roofed corner platforms and four roofed gates; a city's stone
     * wall two thick with battlements, a walk, 5 x 5 corner and mid towers and four gatehouses. A Hermit has a low
     * mossy stone wall at town size too. A Martial city adds a ditch outside, bridged at the gates; a Builder town or
     * city its old inner wall round the square, with gatehouses of its own (the Hall's passage is the fourth gate).
     *
     * <p>Every gate has the siege's two hooks in the same place: the winch inside the passage on the left as you face
     * out ({@link #winch}), and the lever in the room over it ({@link #lever}).
     */
    static void wall(Plan p, CityKit k, CitySize size) {
        wall(p, k, size, CityGrid.WALL);
    }

    /** How far from its gate a side's towers stand on a wall ring, between the gatehouse and the corner: one every {@link #TOWERS_APART} blocks. */
    public static int[] midTowers(int ring) {
        return java.util.stream.IntStream.iterate(TOWERS_APART, m -> m <= ring - TOWERS_APART / 2, m -> m + TOWERS_APART).toArray();
    }

    public static final int TOWERS_APART = 20;

    static void wall(Plan p, CityKit k, CitySize size, int ring) {
        if (size == CitySize.VILLAGE) {
            int r = VILLAGE_HALF;
            ring(r, (x, z) -> {
                if (Math.min(Math.abs(x), Math.abs(z)) <= CityGrid.AVENUE) return;
                p.set(x, 1, z, k.land() != null && k.land().stoneTown() ? k.trim() + "_wall" : CampPlan.h(x, 1, z, 5) < 0.3 ? k.leaf() + "[persistent=true]" : k.fence());
            });
            return;
        }
        boolean stone = stoneWall(k, size);
        int half = ring + CityGrid.HALF - CityGrid.WALL, len = 2 * half + 1, at = ring - 2;
        CityWards.Box root = new CityWards.Box(p, k, 0, 0, 1, 0, 0, 1, 0);
        int[][] outer = {{-half, at}, {-half, -half}, {-half, -half}, {at, -half}};
        for (int t = 0; t < 4; t++) side(root.child(outer[t][0], outer[t][1], len, 5, t), k, stone, k.wallHeight(), len, true);
        if (k.look() == CityKit.Look.BUILDER) {
            int il = 2 * (INNER_RING + 2) + 1, ia = INNER_RING - 2, o = INNER_RING + 2;
            int[][] inner = {{-o, ia}, {-o, -o}, null, {ia, -o}};
            for (int t = 0; t < 4; t++) if (inner[t] != null) side(root.child(inner[t][0], inner[t][1], il, 5, t), k, true, INNER_HEIGHT, il, false);
        }
        if (k.look() == CityKit.Look.MARTIAL && size.atLeast(CitySize.CITY))
            for (int r = half + 1; r <= half + 2; r++) ring(r, (x, z) -> {
                if (Math.min(Math.abs(x), Math.abs(z)) > BRIDGE) p.set(x, 0, z, "air");
            });
        for (int dir = 0; dir < 4; dir++) {
            hooks(p, k, dir, ring, stone);
            if (k.look() == CityKit.Look.BUILDER && dir != 2) hooks(p, k, dir, INNER_RING, true);
        }
    }

    /**
     * The winch of a gate on the wall ring {@code ring}, as an offset from the centre: inside the passage, a block in
     * from the portcullis, against its left side as you face out. Gates are numbered 0 south, 1 east, 2 north, 3 west.
     */
    public static int[] winch(int dir, int ring) {
        int[] o = out(dir);
        int[] left = {o[1], -o[0]};
        return new int[] {o[0] * (ring - 1) + left[0] * CityGrid.AVENUE, o[1] * (ring - 1) + left[1] * CityGrid.AVENUE};
    }

    /** The portcullis lever of a gate, in the room over the passage: an offset from the centre, and its height. */
    public static int[] lever(int dir, int ring) {
        int[] o = out(dir);
        return new int[] {o[0] * (ring + 1), o[1] * (ring + 1), STOREY + 2};
    }

    /** The way out through gate {@code dir} (0 south, 1 east, 2 north, 3 west). */
    static int[] out(int dir) {
        return switch (dir) {
            case 0 -> new int[] {0, 1};
            case 1 -> new int[] {1, 0};
            case 2 -> new int[] {0, -1};
            default -> new int[] {-1, 0};
        };
    }

    /** A gate's winch, a ladder up to the room over the passage, and the portcullis lever there. */
    static void hooks(Plan p, CityKit k, int dir, int ring, boolean stone) {
        int[] o = out(dir), w = winch(dir, ring), l = lever(dir, ring);
        int[] left = {o[1], -o[0]};
        String[] facing = {"south", "east", "north", "west"};
        String in = facing[(dir + 2) % 4];
        p.set(w[0], 1, w[1], "grindstone[face=floor,facing=" + facing[dir] + "]");
        for (int y = 2; y <= STOREY; y++) p.set(w[0], y, w[1], "chain[axis=y]");
        // The ladder across the passage from the winch, its back to the passage's right side, up through the floor.
        int cx = o[0] * (ring - 1), cz = o[1] * (ring - 1), a = CityGrid.AVENUE;
        int lx = cx - left[0] * a, lz = cz - left[1] * a, sx = cx - left[0] * (a + 1), sz = cz - left[1] * (a + 1);
        String ladder = "ladder[facing=" + direction(left[0], left[1]) + "]";
        for (int y = 1; y <= STOREY + 2; y++) {
            if (y > STOREY && stone) p.set(sx, y, sz, k.wallStone().at(sx, y, sz));
            p.set(lx, y, lz, ladder);
        }
        p.set(l[0], l[2], l[1], stone ? "lever[face=wall,facing=" + in + "]" : "lever[face=floor,facing=" + facing[dir] + "]");
    }

    /** The compass word for a one-block step. */
    static String direction(int dx, int dz) {
        if (dx > 0) return "east";
        if (dx < 0) return "west";
        return dz > 0 ? "south" : "north";
    }

    /**
     * One side of a wall, written with its outside on local +z: local z 2 and 3 are the wall, 0 and 1 the wall street
     * inside, 4 the ground outside. {@code len} long, the gate in the middle, a corner tower at each end if
     * {@code towers} (and two more along a long stone side).
     */
    static void side(CityWards.Box b, CityKit k, boolean stone, int h, int len, boolean towers) {
        int mid = len / 2;
        side(b, k, stone, h, len, towers, true, java.util.stream.IntStream.of(midTowers(mid - 2)).flatMap(m -> java.util.stream.IntStream.of(mid - 2 - m, mid - 2 + m)).toArray());
    }

    /** As above, of stone if it has no {@code gate}, with its towers {@code between} the corners so far from the first one's middle. */
    static void side(CityWards.Box b, CityKit k, boolean stone, int h, int len, boolean towers, boolean gate, int[] between) {
        int mid = len / 2, g0 = mid - 4, g1 = mid + 4;
        CityKit.Mix s = k.wallStone();
        String hi = k.hi();
        boolean martial = k.look() == CityKit.Look.MARTIAL, devout = k.look() == CityKit.Look.DEVOUT;
        if (!stone) {
            for (int x = 0; x < len; x++) {
                if (g0 <= x && x <= g1) continue;
                int ht = (martial ? 5 : 4) + (x % 2);
                for (int y = 1; y <= ht; y++) b.set(x, y, 3, y < ht || x % 2 == 0 ? k.post() + "[axis=y]" : k.fence());
                b.set(x, 3, 2, k.wood() + "_slab[type=top]");
                if (x % 4 == 0) { b.set(x, 1, 2, k.fence()); b.set(x, 2, 2, k.fence()); }
                if (x % 8 == 4 && !martial) b.set(x, 4, 2, "torch");
            }
            if (towers)
                for (int[] e : new int[][] {{0, 4}, {len - 5, len - 1}}) {
                    int a = e[0], c = e[1];
                    for (int[] xz : new int[][] {{a, 0}, {c, 0}, {a, 4}, {c, 4}}) for (int y = 1; y <= 8; y++) b.set(xz[0], y, xz[1], k.post() + "[axis=y]");
                    for (int x = a; x <= c; x++) for (int z = 0; z <= 4; z++) {
                        boolean corner = (x == a || x == c) && (z == 0 || z == 4);
                        if (!corner && !"ladder".equals(PlanTidy.id(b.get(x, 5, z)))) b.set(x, 5, z, k.wood() + "_slab[type=top]");
                    }
                    for (int x = a; x <= c; x++)
                        for (int z = 0; z <= 4; z++)
                            if ((x == a || x == c || z == 0 || z == 4) && b.empty(x, 6, z)) b.set(x, 6, z, k.fence());
                    b.hip(a - 1, c + 1, -1, 5, 9, null);
                    b.set(a == 0 ? a + 1 : c - 1, 6, 3, martial ? "campfire" : "lantern");
                    // Up the post nearest the town, onto the walk behind the logs and on to the platform. The other side has its own beside it.
                    int in = a == 0 ? c : a, next = a == 0 ? c + 1 : a - 1;
                    for (int y = 1; y <= 5; y++) b.set(in, y, 1, "ladder[facing=south]");
                    b.set(in, 6, 1, "air");
                    b.set(next, 3, 1, k.wood() + "_slab[type=top]");
                }
            for (int x : new int[] {g0, g0 + 1, g1 - 1, g1})
                for (int z = 1; z <= 4; z++)
                    for (int y = 1; y <= 8; y++) {
                        if (martial) b.set(x, y, z, s);
                        else b.set(x, y, z, k.post() + "[axis=y]");
                    }
            for (int x = g0 + 2; x <= g1 - 2; x++) for (int z = 0; z <= 4; z++) for (int y = 1; y <= 5; y++) b.set(x, y, z, "air");
            b.fill(g0, 6, 1, g1, 6, 4, k.planks());
            for (int x = g0; x <= g1; x++) for (int z : new int[] {1, 4}) b.set(x, 7, z, k.fence());
            b.gableX(g0 - 1, g1 + 1, 0, 5, 9, k.look() == CityKit.Look.HEARTH ? CityWards.one(k.planks()) : k.wall(), true);
            for (int x : new int[] {g0 + 1, g1 - 1}) {
                b.set(x, 5, 5, hi + "_wall_banner[facing=south]");
                b.set(x, 2, 5, "wall_torch[facing=south]");
            }
            return;
        }
        for (int x = 0; x < len; x++) {
            for (int z = 2; z <= 3; z++) for (int y = 1; y <= h; y++) b.set(x, y, z, s);
            b.set(x, h + 1, 3, s);
            if (x % 2 == 0) b.set(x, h + 2, 3, s);
            if (martial) {
                b.set(x, h, 4, CityWards.st(k.cap("deepslate_brick"), "north", true));
                b.set(x, h + 1, 4, s);
                b.set(x, h + 1, 3, "air");
                b.set(x, h + 2, 3, "air");
                if (x % 2 == 0) b.set(x, h + 2, 4, s);
                b.set(x, 1, 4, CityWards.st(k.cap("cobbled_deepslate"), "north", false));
            } else if (devout) {
                if (x % 6 == 3) for (int y = 1; y <= h; y++) b.set(x, y, 3, "quartz_pillar[axis=y]");
                if (x % 6 == 0) {
                    b.set(x, 1, 4, "chiseled_quartz_block");
                    b.set(x, 2, 4, (x % 12 == 0 ? hi + "_candle" : "candle") + "[lit=true]");
                }
            } else if (x % 6 == 3) {
                boolean own = k.cap("").isEmpty();
                for (int y = 1; y <= 2; y++) if (own) b.set(x, y, 4, "stone_bricks"); else b.set(x, y, 4, s);
                b.set(x, 3, 4, CityWards.st(k.cap("stone_brick"), "north", false));
            }
            if (x % 9 == 4) b.set(x, h + 1, 2, devout ? "candle[lit=true]" : "torch");
        }
        java.util.List<int[]> tw = new java.util.ArrayList<>();
        if (towers) {
            tw.add(new int[] {0, 4});
            tw.add(new int[] {len - 5, len - 1});
            for (int m : between) tw.add(new int[] {m, m + 4});
        }
        for (int[] e : tw) {
            int a = e[0], c = e[1], th = h + 5;
            for (int y = 1; y <= th; y++) {
                for (int x = a; x <= c; x++)
                    for (int z = 0; z <= 4; z++)
                        if (x == a || x == c || z == 0 || z == 4) b.set(x, y, z, s);
                        else if (y < th) b.set(x, y, z, y == h ? k.floor() : "air");
                if (y == 3 || y == h + 3) {
                    b.set(a + 2, y, 4, "iron_bars");
                    b.set(c, y, 2, "iron_bars");
                    b.set(a, y, 2, "iron_bars");
                }
            }
            // A door from the wall street, a ladder to the top, and doorways onto the wall walk.
            b.set(a + 2, 1, 0, "air");
            b.set(a + 2, 2, 0, "air");
            for (int x : new int[] {a, c}) for (int y = h + 1; y <= h + 2; y++) b.set(x, y, 2, "air");
            if (towerTop(k)) {
                b.fill(a, th, 0, c, th, 4, k.floor());
                for (int[] xz : new int[][] {{a, 0}, {c, 0}, {a, 4}, {c, 4}}) {
                    b.set(xz[0], th + 1, xz[1], s);
                    b.set(xz[0], th + 2, xz[1], s);
                }
                for (int x = a; x <= c; x++)
                    for (int z = 0; z <= 4; z++)
                        if ((x == a || x == c || z == 0 || z == 4) && b.empty(x, th + 1, z)) b.set(x, th + 1, z, k.cap() + "_slab[type=bottom]");
                b.hip(a - 1, c + 1, -1, 5, th + 3, devout ? "gold_block" : "lightning_rod");
                b.set(c - 1, th + 1, 3, "lantern");
            } else {
                b.crenel(a - 1, c + 1, -1, 5, th, s, k.cap("deepslate_tile") + "_slab[type=double]");
                for (int x = a - 1; x <= c + 1; x++)
                    for (int z = -1; z <= 5; z++)
                        if (x == a - 1 || x == c + 1 || z == -1 || z == 5)
                            b.set(x, th, z, CityWards.st(k.cap("deepslate_brick"), z == 5 ? "north" : z == -1 ? "south" : x == c + 1 ? "west" : "east", true));
                b.set(c - 1, th + 1, 3, "campfire");
                b.set(a + 1, th + 1, 3, k.fence());
                b.set(a + 1, th + 2, 3, k.fence());
                b.set(a + 1, th + 3, 3, hi + "_banner");
            }
            for (int y = 1; y <= th; y++) b.set(a + 1, y, 1, "ladder[facing=south]");
        }
        if (!gate) return;
        // The gatehouse: a 5-wide passage 5 high, the room over it, two turrets, banners outside.
        int gh = h + 6;
        for (int y = 1; y <= gh; y++)
            for (int x = g0; x <= g1; x++)
                for (int z = 0; z <= 4; z++) {
                    boolean sideCol = x == g0 || x == g0 + 1 || x == g1 - 1 || x == g1;
                    if ((sideCol && y <= 5) || (y > 5 && (x == g0 || x == g1 || z == 0 || z == 4 || y == gh || y == 6))) b.set(x, y, z, s);
                    else b.set(x, y, z, "air");
                }
        for (int z : new int[] {0, 4}) {
            b.set(g0 + 2, 5, z, CityWards.st(k.trim(), "west", true));
            b.set(g1 - 2, 5, z, CityWards.st(k.trim(), "east", true));
        }
        for (int x = g0 + 2; x <= g1 - 2; x++) {
            for (int z = 0; z <= 4; z++) b.set(x, 0, z, k.pave());
            if (x % 2 == 0 || martial) b.set(x, 5, 4, "iron_bars");
        }
        b.set(g0 + 4, gh - 3, 4, martial ? "iron_bars" : "glass_pane");
        b.set(g0 + 4, gh - 3, 0, "glass_pane");
        b.crenel(g0, g1, 0, 4, gh, s, null);
        b.fill(g0 + 1, 6, 1, g1 - 1, 6, 3, k.floor());
        // The room over the passage: a bunk, a store and a target for practice (the winch, ladder and lever are hooks()).
        b.bed(g1 - 1, 7, 1, "north");
        b.set(g1 - 1, 7, 3, "barrel");
        b.set(mid, 7, 1, "chest");
        b.set(mid + 1, 7, 1, "barrel");
        b.set(mid - 1, 7, 3, "grindstone");
        b.set(mid + 2, 7, 2, "lantern");
        b.set(mid - 2, 7, 1, "target");
        for (int[] e : new int[][] {{g0 - 1, g0 + 1}, {g1 - 1, g1 + 1}}) {
            int a = e[0], c = e[1];
            for (int y = 1; y <= gh + 3; y++)
                for (int x = a; x <= c; x++)
                    for (int z = 3; z <= 5; z++)
                        if (x == a || x == c || z == 3 || z == 5 || y == gh + 3) b.set(x, y, z, s);
            if (towerTop(k)) b.hip(a - 1, c + 1, 2, 6, gh + 4, devout ? "gold_block" : "lightning_rod");
            else {
                b.crenel(a, c, 3, 5, gh + 3, s, null);
                b.set(a + 1, gh + 4, 4, "campfire");
            }
            b.set(a + 1, 3, 5, "iron_bars");
        }
        for (int x : new int[] {g0 + 2, g1 - 2}) for (int y : new int[] {gh - 1, gh - 3}) b.set(x, y, 5, hi + "_wall_banner[facing=south]");
        if (devout) {
            b.dome(mid, 2, 2.6, gh + 2, k.dome("oxidized_cut_copper"));
            b.set(mid, gh + 5, 2, "gold_block");
        }
        if (k.look() == CityKit.Look.MERCHANT && towers)
            for (int x : new int[] {g0 - 3, g1 + 3}) b.stall(x - 1, 1, -1, "white", "barrel");
    }

    /** Whether a look roofs its towers (Martial ones are open fighting platforms). */
    static boolean towerTop(CityKit k) {
        return k.towerRoof() != null;
    }

    static void ring(int r, BiConsumer<Integer, Integer> at) {
        for (int i = -r; i <= r; i++) {
            at.accept(i, -r);
            at.accept(i, r);
            if (i != -r && i != r) {
                at.accept(-r, i);
                at.accept(r, i);
            }
        }
    }
}
