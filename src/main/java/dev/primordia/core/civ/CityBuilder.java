package dev.primordia.core.civ;

import dev.primordia.core.tribe.CampPlan;

import java.util.LinkedHashMap;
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

        Plan(int half) {
            this.half = half;
        }

        static long key(int x, int y, int z) {
            return ((long) (x + 512) << 40) | ((long) (y + 512) << 20) | (z + 512);
        }

        public void set(int x, int y, int z, String b) {
            blocks.put(key(x, y, z), b);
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
            case CITY -> 3;
        };
        int hall = lvl + (look == CityKit.Look.BUILDER ? 1 : 0) - (look == CityKit.Look.HERMIT ? 1 : 0);
        int house = look == CityKit.Look.HERMIT ? lvl - 1 : lvl;
        int front = house + (look == CityKit.Look.BUILDER ? 1 : 0);
        return new Heights(Math.max(1, hall), Math.max(1, front), Math.max(1, house - (size == CitySize.CITY ? 1 : 0)));
    }

    /** Frame lots a look leaves as gardens at a size (spec: Hermit's square is half empty). */
    static Set<Integer> emptyLots(CityKit.Look look, CitySize size) {
        if (look == CityKit.Look.HERMIT) return size == CitySize.CITY ? Set.of(3, 6, 8, 9) : Set.of(1, 3, 6, 7, 8, 9);
        if (size == CitySize.TOWN) return Set.of(6, 8);
        if (size == CitySize.VILLAGE) return Set.of(1, 4, 6, 7, 8, 9);
        return Set.of();
    }

    /** The whole city. */
    public static Plan build(CityKit k, CitySize size, int seed) {
        int half = size == CitySize.VILLAGE ? VILLAGE_HALF + 1 : CityGrid.HALF;
        Plan p = new Plan(half);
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
            for (CityGrid.Ward w : CityGrid.WARDS) {
                Frame f = new Frame(w.x0(), w.z0(), CityGrid.WARD, w.turn());
                int s = seed + w.x0() * 31 + w.z0();
                if (k.look() == CityKit.Look.HERMIT || CampPlan.h(w.x0(), 3, w.z0(), seed) < 0.25) grove(p, f, k, s);
                else garden(p, f, k, s, true);
            }
        stall(p, k);
        lamps(p, k, size);
        wall(p, k, size);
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
                if (size == CitySize.CITY && part == CityGrid.Part.AVENUE && Math.min(Math.abs(x), Math.abs(z)) == CityGrid.AVENUE)
                    p.set(x, 0, z, k.kerb());
            }
        // Between the lamps each look puts one thing on the verge (spec "Street rules").
        if (size == CitySize.VILLAGE) return;
        for (int d = 15; d < CityGrid.WALL_STREET; d += 11)
            for (int s : new int[] {-1, 1})
                for (int v : new int[] {-CityGrid.VERGE, CityGrid.VERGE}) {
                    verge(p, k, v, s * d, seed);
                    verge(p, k, s * d, v, seed);
                }
    }

    static void verge(Plan p, CityKit k, int x, int z, int seed) {
        if (CityGrid.partAt(x, z) != CityGrid.Part.VERGE) return;
        switch (k.look()) {
            case MERCHANT -> { p.set(x, 1, z, "barrel[facing=up]"); p.set(x, 2, z, "potted_" + k.flowers().get(Math.floorMod(x + z, k.flowers().size()))); }
            case MARTIAL -> { p.set(x, 1, z, k.fence()); p.set(x, 2, z, k.fence()); p.set(x, 3, z, k.banner()); }
            case BUILDER -> lamp(p, k, x, z);
            default -> tree(p, k, x, 1, z, 4, seed);
        }
    }

    /** The market stall on the square, where the keeper stands (in front of it, to the north). */
    static void stall(Plan p, CityKit k) {
        for (int x = 5; x <= 7; x++) {
            for (int z = 9; z <= 10; z++) p.set(x, 3, z, (x + z) % 2 == 0 ? k.wool() : "white_wool");
            p.set(x, 1, 9, x == 6 ? "barrel[facing=up]" : k.fence());
            p.set(x, 2, 9, x == 6 ? "air" : k.fence());
        }
        p.set(5, 1, 10, "composter");
        p.set(7, 1, 10, "hay_block");
    }

    static void lamps(Plan p, CityKit k, CitySize size) {
        for (int[] l : CityGrid.lamps()) {
            if (size == CitySize.VILLAGE && Math.max(Math.abs(l[0]), Math.abs(l[1])) > VILLAGE_HALF - 2) continue;
            lamp(p, k, l[0], l[1]);
        }
        if (size == CitySize.VILLAGE) return;
        // The inner streets: one lamp a ward side.
        for (int d : new int[] {10, -10, 27, -27})
            for (int s : new int[] {-1, 1}) {
                lamp(p, k, d, s * (CityGrid.INNER_STREET + 1));
                lamp(p, k, s * (CityGrid.INNER_STREET + 1), d);
            }
    }

    static void lamp(Plan p, CityKit k, int x, int z) {
        int y = 1;
        for (String b : k.lampColumn()) p.set(x, y++, z, b);
    }

    static void tree(Plan p, CityKit k, int x, int y, int z, int height, int seed) {
        String log = k.log() + "[axis=y]", leaf = k.leaf() + "[persistent=true]";
        for (int r = -2; r <= 2; r++)
            for (int s = -2; s <= 2; s++)
                for (int dy = height - 2; dy <= height + 1; dy++) {
                    int reach = dy > height ? 1 : 2;
                    if (Math.abs(r) > reach || Math.abs(s) > reach) continue;
                    if (Math.abs(r) == reach && Math.abs(s) == reach && CampPlan.h(x + r, dy, z + s, seed) < 0.6) continue;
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
                        b = corner && k.timber() ? k.post() + "[axis=y]" : y < STOREY ? k.ground().at(wx, y, wz) : k.wall().at(wx, y, wz);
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
                    for (int lx = 1; lx <= 5; lx++) f.set(p, lx, 1, 4, lx == 5 ? "air" : "barrel[facing=up]");
                    for (int lx = 1; lx <= 5; lx++) f.set(p, lx, 3, n, "air");
                    for (int lx = 1; lx <= 5; lx++) f.set(p, lx, 2, n, "air");
                } else {
                    f.set(p, 1, 1, 5, "potted_" + k.flowers().get(Math.floorMod(seed, k.flowers().size())));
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
        roof(p, f, k, 0, n, top);
        // The chimney.
        for (int y = top - 1; y <= top + 3; y++) f.set(p, 5, y, 1, k.chimney());
        f.set(p, 5, top + 4, 1, "campfire[lit=false]");
    }

    /** A roof over local x 0..n, z 0..n at height {@code y}: a gable with its ridge along local x, or a hip. */
    static void roof(Plan p, Frame f, CityKit k, int a, int n, int y) {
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
                f.set(p, lx, 0, lz, "farmland[moisture=7]");
                f.set(p, lx, 1, lz, crops[Math.floorMod(seed + (lz < n / 2 ? 0 : 1) + (lx < n / 2 ? 0 : 2), crops.length)]);
            }
        if (ward) {
            f.set(p, 1, 0, 1, "grass_block");
            tree(p, k, f.wx(1, 1), 1, f.wz(1, 1), 4, seed);
            f.set(p, n - 1, 0, 1, "grass_block");
            f.set(p, n - 1, 1, 1, "composter");
        }
    }

    /** An orchard or a grove: trees on grass, flowers between. */
    static void grove(Plan p, Frame f, CityKit k, int seed) {
        int n = f.s() - 1;
        for (int lx = 0; lx <= n; lx++) for (int lz = 0; lz <= n; lz++) f.set(p, lx, 0, lz, "grass_block");
        for (int lx = 3; lx <= n - 3; lx += 6)
            for (int lz = 3; lz <= n - 3; lz += 6) tree(p, k, f.wx(lx, lz), 1, f.wz(lx, lz), 4 + (int) (CampPlan.h(lx, 0, lz, seed) * 2), seed);
        for (int lx = 1; lx < n; lx++)
            for (int lz = 1; lz < n; lz++) {
                double r = CampPlan.h(f.wx(lx, lz), 1, f.wz(lx, lz), seed);
                if (r < 0.08 && p.get(f.wx(lx, lz), 1, f.wz(lx, lz)) == null)
                    f.set(p, lx, 1, lz, k.flowers().get((int) (r * 1000) % k.flowers().size()));
            }
    }

    // ---- the Hall ----------------------------------------------------------------------------------------------

    /**
     * The Hall (spec section 8): 21 x 9 on the square's north side, a storey of 5 per size, a 5-wide gate passage
     * through the middle for the north avenue, an arcade onto the square (a Keep has a wall and slits instead), the
     * archive to the west and the treasury to the east, the council hall above, and a belfry on top.
     */
    static void hall(Plan p, CityKit k, int storeys, int seed) {
        int x0 = CityGrid.HALL_X0, x1 = CityGrid.HALL_X1, z0 = CityGrid.HALL_Z0, z1 = CityGrid.HALL_Z1;
        int top = storeys * STOREY;
        boolean keep = k.look() == CityKit.Look.MARTIAL;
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
                    else if (edge) b = y < STOREY ? k.stone().at(x, y, z) : (k.timber() ? k.wall() : k.stone()).at(x, y, z);
                    else b = floor ? k.floor() : "air";
                    p.set(x, y, z, b);
                }
                // The gate passage's side walls.
                if (Math.abs(x) == CityGrid.AVENUE + 1 && !edge) for (int y = 1; y < STOREY; y++) p.set(x, y, z, k.stone().at(x, y, z));
            }
        // Timber posts at the corners and between the bays.
        if (k.timber())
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
        for (int x = x0; x <= x1; x += 9) {
            Frame part = new Frame(Math.min(x, x1 - 8), z0, 9, 0);
            roof(p, part, k, 0, 8, top);
        }
        if (storeys < 2) return; // a village's Moot Hall has no belfry
        int bt = top + 4;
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
        roof(p, belfry, k, 0, 4, bt + 4);
    }

    // ---- the wall ----------------------------------------------------------------------------------------------

    /**
     * The edge by size: a village's hedge and fence at its half-width, a town's palisade of sharpened logs, a city's
     * stone wall two thick with battlements and corner towers. Gates 5 wide where the avenues meet it, with banners in
     * the city colour. A Hermit has a low mossy wall at town size too.
     */
    static void wall(Plan p, CityKit k, CitySize size) {
        if (size == CitySize.VILLAGE) {
            int r = VILLAGE_HALF;
            ring(r, (x, z) -> {
                if (Math.min(Math.abs(x), Math.abs(z)) <= CityGrid.AVENUE) return;
                p.set(x, 1, z, CampPlan.h(x, 1, z, 5) < 0.3 ? k.leaf() + "[persistent=true]" : k.fence());
            });
            return;
        }
        boolean stone = size == CitySize.CITY || k.look() == CityKit.Look.HERMIT;
        if (!stone) {
            int extra = k.look() == CityKit.Look.MARTIAL ? 1 : 0;
            ring(CityGrid.WALL, (x, z) -> {
                if (Math.min(Math.abs(x), Math.abs(z)) <= CityGrid.AVENUE) return;
                int hgt = 4 + extra + (CampPlan.h(x, 2, z, 9) < 0.5 ? 1 : 0);
                for (int y = 1; y <= hgt; y++) p.set(x, y, z, k.post() + "[axis=y]");
            });
            ring(CityGrid.WALL - 1, (x, z) -> {
                if (Math.min(Math.abs(x), Math.abs(z)) <= CityGrid.AVENUE) return;
                p.set(x, 3, z, k.wood() + "_slab[type=top]");
            });
            gates(p, k, 4 + extra, false);
            return;
        }
        int hgt = k.wallHeight();
        for (int r = CityGrid.WALL; r <= CityGrid.WALL + 1; r++) {
            final int ring = r;
            ring(r, (x, z) -> {
                if (Math.min(Math.abs(x), Math.abs(z)) <= CityGrid.AVENUE) return;
                for (int y = 1; y <= hgt; y++) p.set(x, y, z, k.wallStone().at(x, y, z));
                if (ring == CityGrid.WALL + 1 && Math.floorMod(x + z, 2) == 0) p.set(x, hgt + 1, z, k.wallStone().at(x, hgt + 1, z));
            });
        }
        // Corner towers, 5 x 5, three higher.
        for (int sx : new int[] {-1, 1})
            for (int sz : new int[] {-1, 1})
                for (int dx = -2; dx <= 2; dx++)
                    for (int dz = -2; dz <= 2; dz++) {
                        int x = sx * (CityGrid.WALL + 1) - sx * 1 + dx, z = sz * (CityGrid.WALL + 1) - sz * 1 + dz;
                        boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                        for (int y = 1; y <= hgt + 3; y++) p.set(x, y, z, edge || y == hgt + 3 ? k.wallStone().at(x, y, z) : y == hgt ? k.floor() : "air");
                        if (edge && Math.floorMod(dx + dz, 2) == 0) p.set(x, hgt + 4, z, k.wallStone().at(x, hgt + 4, z));
                    }
        gates(p, k, hgt, true);
    }

    /** Each avenue's gate: a lintel over a 5-wide, 5-high passage, flanking posts, banners outside. */
    static void gates(Plan p, CityKit k, int hgt, boolean stone) {
        int r = CityGrid.WALL;
        int passage = Math.min(hgt, 5);
        for (int dir = 0; dir < 4; dir++) {
            for (int w = -CityGrid.AVENUE - 1; w <= CityGrid.AVENUE + 1; w++)
                for (int d = r; d <= r + 1; d++) {
                    int[] xz = along(dir, w, d);
                    boolean side = Math.abs(w) == CityGrid.AVENUE + 1;
                    for (int y = 1; y <= hgt + 1; y++) {
                        String b = side || y > passage ? (stone ? k.wallStone().at(xz[0], y, xz[1]) : k.post() + "[axis=y]") : "air";
                        p.set(xz[0], y, xz[1], b);
                    }
                }
            String facing = new String[] {"south", "east", "north", "west"}[dir];
            for (int w : new int[] {-CityGrid.AVENUE - 1, CityGrid.AVENUE + 1}) {
                int[] xz = along(dir, w, r + 2);
                p.set(xz[0], passage, xz[1], k.hi() + "_wall_banner[facing=" + facing + "]");
            }
        }
    }

    /** A point {@code w} across and {@code d} out along avenue {@code dir} (0 south, 1 east, 2 north, 3 west). */
    static int[] along(int dir, int w, int d) {
        return switch (dir) {
            case 0 -> new int[] {w, d};
            case 1 -> new int[] {d, w};
            case 2 -> new int[] {w, -d};
            default -> new int[] {-d, w};
        };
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
