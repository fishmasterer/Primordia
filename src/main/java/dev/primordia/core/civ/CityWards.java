package dev.primordia.core.civ;

import dev.primordia.core.tribe.CampPlan;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The ward buildings (city-design/DESIGN.md section 10 and the interiors in 11a), ported from the spec's
 * {@code src/parts.py} and the per-trait layouts in {@code src/city.py}. Each fills one 14 x 14 ward, written once in
 * local coordinates with the front on local z = 13 and placed through a {@link Box} that turns it to face its street.
 */
public final class CityWards {
    private CityWards() {}

    // ---- what fills which ward ---------------------------------------------------------------------------------

    /** The ward kinds of the spec's LAYOUT table. */
    public enum Kind {
        MARKET_HALL, MARKET_YARD, WAREHOUSES, SHOPS, HOMES, HOMES_GARDEN, GARDENS, GROVE, CHAPEL, GRAVES, TEMPLE, CLOISTER,
        BARRACKS, DRILL, GRANARY, WORKSHOP, SITE,
        /** Only a player's town builds these two: no rival city's table has them. */
        PLAYHOUSE, WORKS,
        /** A rival city's Playhouse: the same house with a tavern in the back of it ({@link dev.primordia.core.civ.rival.TavernRules}). */
        TAVERN,
        /** A rival city's back street, with its gang ({@link dev.primordia.core.civ.rival.GangRules}). */
        BACK_STREET,
        /** A rival city's jail, with its jailer (docs/city-folk.md). */
        JAIL
    }

    private static final Map<String, Kind[]> LAYOUT = new HashMap<>();

    /** One look's table: twelve wards for a city, then twelve for a town, in NW/NE/SW/SE and A/B/C order. */
    private static void layout(CityKit.Look look, String city, String town) {
        LAYOUT.put(look + "/CITY", kinds(city));
        LAYOUT.put(look + "/TOWN", kinds(town));
    }

    private static Kind[] kinds(String s) {
        String[] parts = s.trim().split("\\s+");
        Kind[] out = new Kind[parts.length];
        for (int i = 0; i < parts.length; i++) out[i] = Kind.valueOf(parts[i]);
        return out;
    }

    static {
        //                                 NW_A NW_B NW_C / NE_A NE_B NE_C / SW_A SW_B SW_C / SE_A SE_B SE_C
        layout(CityKit.Look.MERCHANT,
                "MARKET_HALL WAREHOUSES SHOPS  CHAPEL SHOPS GRANARY  WORKSHOP SHOPS WAREHOUSES  SHOPS BARRACKS HOMES",
                "MARKET_YARD WAREHOUSES GARDENS  CHAPEL HOMES_GARDEN GARDENS  WORKSHOP HOMES_GARDEN GARDENS  SHOPS HOMES_GARDEN GARDENS");
        layout(CityKit.Look.DEVOUT,
                "CLOISTER HOMES GROVE  TEMPLE CLOISTER GRAVES  HOMES MARKET_YARD HOMES  HOMES GRANARY WORKSHOP",
                "HOMES_GARDEN GROVE GARDENS  CHAPEL CLOISTER GRAVES  HOMES_GARDEN MARKET_YARD GARDENS  HOMES_GARDEN GARDENS GROVE");
        layout(CityKit.Look.MARTIAL,
                "BARRACKS WORKSHOP HOMES  BARRACKS DRILL GRANARY  HOMES DRILL HOMES  MARKET_YARD CHAPEL HOMES",
                "BARRACKS WORKSHOP GARDENS  DRILL HOMES_GARDEN GRANARY  HOMES_GARDEN DRILL GARDENS  MARKET_YARD HOMES_GARDEN GARDENS");
        layout(CityKit.Look.HEARTH,
                "MARKET_HALL GRANARY HOMES  TEMPLE HOMES GARDENS  WORKSHOP BARRACKS HOMES  HOMES SHOPS HOMES",
                "MARKET_YARD GRANARY GARDENS  CHAPEL HOMES_GARDEN GARDENS  WORKSHOP HOMES_GARDEN GARDENS  HOMES_GARDEN HOMES_GARDEN GARDENS");
        layout(CityKit.Look.BUILDER,
                "WORKSHOP WAREHOUSES HOMES  MARKET_HALL HOMES GRANARY  TEMPLE SHOPS HOMES  HOMES BARRACKS SITE",
                "WORKSHOP HOMES_GARDEN SITE  MARKET_YARD HOMES_GARDEN GARDENS  CHAPEL HOMES_GARDEN GARDENS  HOMES GRANARY SITE");
        layout(CityKit.Look.HERMIT,
                "HOMES_GARDEN GARDENS GROVE  CHAPEL GROVE GROVE  HOMES_GARDEN GRANARY GROVE  GARDENS HOMES_GARDEN GROVE",
                "HOMES_GARDEN GROVE GROVE  GARDENS GROVE GROVE  GARDENS GROVE GROVE  HOMES_GARDEN GARDENS GROVE");
    }

    private static final CityGrid.Quarter[] ORDER = {CityGrid.Quarter.NORTH_WEST, CityGrid.Quarter.NORTH_EAST,
            CityGrid.Quarter.SOUTH_WEST, CityGrid.Quarter.SOUTH_EAST};

    /** What a look puts in a ward at a size (town or city; a village has no wards). */
    public static Kind kindOf(CityKit.Look look, CitySize size, CityGrid.Ward w) {
        Kind[] row = LAYOUT.get(look + "/" + (size.atLeast(CitySize.CITY) ? "CITY" : "TOWN"));
        int q = 0;
        while (ORDER[q] != w.quarter()) q++;
        return row[q * 3 + (w.kind() - 'A')];
    }

    /** The same, unless its holder has had something else put there: {@code placed}, by the ward's place in {@link CityGrid#WARDS}. */
    public static Kind kindOf(CityKit.Look look, CitySize size, CityGrid.Ward w, Map<Integer, Kind> placed) {
        Kind own = placed.get(CityGrid.WARDS.indexOf(w));
        return own != null ? own : kindOf(look, size, w);
    }

    /** The storeys a ward's buildings get (city.py: the corner ward one lower; a town's wards one lower; Hermit lower still). */
    public static int level(CityKit.Look look, CitySize size, CityGrid.Ward w) {
        int lvl = (size.atLeast(CitySize.CITY) ? 3 : 2) - (look == CityKit.Look.HERMIT ? 1 : 0);
        return Math.max(1, w.kind() == 'C' ? lvl - 1 : lvl - (size == CitySize.TOWN ? 1 : 0));
    }

    /** Builds one ward. */
    public static void build(CityBuilder.Plan p, CityKit k, CitySize size, CityGrid.Ward w, int seed, Map<Integer, Kind> placed) {
        build(p, k, kindOf(k.look(), size, w, placed), w.x0(), w.z0(), w.turn(), level(k.look(), size, w), seed + w.x0() + w.z0() * 3);
    }

    /** Builds one kind of ward building on the 14 x 14 at (x0, z0), turned {@code turn} quarter turns. */
    public static void build(CityBuilder.Plan p, CityKit k, Kind kind, int x0, int z0, int turn, int lvl, int s) {
        Box b = Box.of(p, k, x0, z0, CityGrid.WARD, turn);
        switch (kind) {
            case MARKET_HALL -> marketHall(b);
            case MARKET_YARD -> marketYard(b, s);
            case WAREHOUSES -> warehouses(b, lvl);
            case SHOPS -> terrace(b, lvl, s, true);
            case HOMES -> terrace(b, lvl, s, false);
            case HOMES_GARDEN -> gardens(b, s, true, lvl);
            case GARDENS -> gardens(b, s, false, lvl);
            case GROVE -> grove(b, s);
            case CHAPEL -> chapel(b, s, false);
            case GRAVES -> chapel(b, s, true);
            case TEMPLE -> temple(b, s);
            case CLOISTER -> cloister(b, s);
            case BARRACKS -> barracks(b, lvl);
            case DRILL -> drill(b);
            case GRANARY -> granary(b);
            case WORKSHOP -> workshop(b);
            case SITE -> site(b, s);
            case PLAYHOUSE -> playhouse(b);
            case TAVERN -> CityTavern.build(b);
            case BACK_STREET -> CityBackStreet.build(b);
            case JAIL -> CityJail.build(b);
            case WORKS -> works(b);
        }
    }

    // ---- who works where (living-won-cities-design.md, part 2) ------------------------------------------------------

    /** A working citizen's trade and where they stand: offsets from the city's centre, and the floor height. */
    public record Job(String name, int dx, int y, int dz) {}

    /** The job a ward building gives, at a clear spot inside it; empty for houses, gardens with houses and groves. */
    public static java.util.Optional<Job> job(CityKit.Look look, CitySize size, CityGrid.Ward w, Map<Integer, Kind> placed) {
        Kind kind = kindOf(look, size, w, placed);
        int[] at = switch (kind) {
            case WORKSHOP -> new int[] {11, 1, 2};
            case GARDENS -> new int[] {6, 1, 8};
            case HOMES_GARDEN -> new int[] {10, 1, 5};
            case GRANARY -> new int[] {9, 1, 11};
            case CLOISTER -> new int[] {11, 1, 6};
            case TEMPLE -> new int[] {5, 2, 9};
            case CHAPEL, GRAVES -> new int[] {3, 1, 3};
            case BARRACKS -> new int[] {7, 1, 8};
            case DRILL -> new int[] {7, 1, 4};
            case WAREHOUSES -> new int[] {3, 1, 12};
            case MARKET_YARD -> new int[] {6, 1, 7};
            case MARKET_HALL -> new int[] {3, 1, 3};
            case SITE -> new int[] {6, 1, 11};
            case TAVERN -> CityTavern.KEEPER;
            case BACK_STREET -> CityBackStreet.LEADER;
            case JAIL -> CityJail.JAILER;
            default -> null;
        };
        if (at == null) return java.util.Optional.empty();
        String name = switch (kind) {
            case WORKSHOP -> "Smith";
            case GARDENS, HOMES_GARDEN, GRANARY -> "Farmer";
            case CLOISTER, TEMPLE, CHAPEL, GRAVES -> "Shrine keeper";
            case BARRACKS, DRILL -> "Soldier";
            case WAREHOUSES -> "Porter";
            case MARKET_YARD, MARKET_HALL -> "Stall-holder";
            case TAVERN -> "Tavern keeper";
            case BACK_STREET -> "Gang leader";
            case JAIL -> "Jailer";
            default -> "Mason";
        };
        Box b = Box.of(null, null, w.x0(), w.z0(), CityGrid.WARD, w.turn());
        return java.util.Optional.of(new Job(name, b.wx(at[0], at[2]), at[1], b.wz(at[0], at[2])));
    }

    /** Where a prisoner stands in each cell of the jail, as {@link Job} has it; empty for any other ward. */
    public static List<int[]> cells(CityKit.Look look, CitySize size, CityGrid.Ward w, Map<Integer, Kind> placed) {
        if (kindOf(look, size, w, placed) != Kind.JAIL) return List.of();
        Box b = Box.of(null, null, w.x0(), w.z0(), CityGrid.WARD, w.turn());
        return CityJail.CELLS.stream().map(at -> new int[] {b.wx(at[0], at[2]), at[1], b.wz(at[0], at[2])}).toList();
    }

    // ---- a turned box of local coordinates -----------------------------------------------------------------------

    /**
     * A piece's local coordinates mapped onto the plan: an offset and a quarter-turn matrix, so pieces nest (a house in
     * a ward, a warehouse in a yard) the way parts.py's {@code Piece.put} does.
     */
    static final class Box {
        final CityBuilder.Plan p;
        final CityKit k;
        final int ax, az, a, b, c, d, turn;

        Box(CityBuilder.Plan p, CityKit k, int ax, int az, int a, int b, int c, int d, int turn) {
            this.p = p; this.k = k; this.ax = ax; this.az = az; this.a = a; this.b = b; this.c = c; this.d = d; this.turn = turn;
        }

        static Box of(CityBuilder.Plan p, CityKit k, int x0, int z0, int s, int turn) {
            return new Box(p, k, 0, 0, 1, 0, 0, 1, 0).child(x0, z0, s, s, turn);
        }

        /** A w x dd piece at local (ox, oz), turned t quarter turns within its own box (1 = front to the west). */
        Box child(int ox, int oz, int w, int dd, int t) {
            int cx = 0, cz = 0, ca = 1, cb = 0, cc = 0, cd = 1;
            for (int i = 0; i < (t & 3); i++) {
                int nx = dd - 1 - cz, na = -cc, nb = -cd;
                cz = cx; cc = ca; cd = cb;
                cx = nx; ca = na; cb = nb;
                int tmp = w; w = dd; dd = tmp;
            }
            cx += ox;
            cz += oz;
            return new Box(p, k, ax + a * cx + b * cz, az + c * cx + d * cz, a * ca + b * cc, a * cb + b * cd,
                    c * ca + d * cc, c * cb + d * cd, turn + t);
        }

        int wx(int x, int z) { return ax + a * x + b * z; }

        int wz(int x, int z) { return az + c * x + d * z; }

        void set(int x, int y, int z, String s) {
            p.set(wx(x, z), y, wz(x, z), CityBuilder.turn(s, turn));
        }

        void set(int x, int y, int z, CityKit.Mix m) {
            int X = wx(x, z), Z = wz(x, z);
            p.set(X, y, Z, m.at(X, y, Z));
        }

        String get(int x, int y, int z) {
            return p.get(wx(x, z), y, wz(x, z));
        }

        boolean empty(int x, int y, int z) {
            return get(x, y, z) == null;
        }

        void fill(int x0, int y0, int z0, int x1, int y1, int z1, String s) {
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z, s);
        }

        void fill(int x0, int y0, int z0, int x1, int y1, int z1, CityKit.Mix m) {
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z, m);
        }

        void tree(int x, int y, int z, int h, int seed) {
            boolean edge = Math.min(x, z) < 2 || Math.max(x, z) > 11; // a wide tree there keeps its crown in
            CityBuilder.tree(p, k, wx(x, z), y, wz(x, z), h, seed, edge ? 2 : 3);
        }

        void bed(int x, int y, int z, String facing) {
            int[] back = switch (facing) {
                case "north" -> new int[] {0, 1};
                case "south" -> new int[] {0, -1};
                case "east" -> new int[] {-1, 0};
                default -> new int[] {1, 0};
            };
            set(x, y, z, k.hi() + "_bed[facing=" + facing + ",part=head]");
            set(x + back[0], y, z + back[1], k.hi() + "_bed[facing=" + facing + ",part=foot]");
        }

        // roofs, after parts.py

        String rs(String facing) {
            return k.roofStair(facing, false);
        }

        /** Ridge along x; zf the front eave row, zb the back one (drawn only if back0). Fills the gable ends. Returns the top. */
        int gableX(int x0, int x1, int zb, int zf, int y, CityKit.Mix wall, boolean back0) {
            if (k.roofShape() == CityKit.RoofShape.FLAT) return flat(x0, x1, zb, zf, y);
            if (k.roofShape() == CityKit.RoofShape.STEEP) {
                LandShapes.steep(this::set, k, x0, x1, zb, zf, y, wall, true);
                return y + LandShapes.steepRise(zf - zb);
            }
            int i = 0;
            for (; zf - i >= zb + i; i++) {
                int lo = zb + i, hi = zf - i;
                for (int x = x0; x <= x1; x++) {
                    if (lo == hi) set(x, y + i, lo, k.roofSlab());
                    else {
                        set(x, y + i, hi, rs("north"));
                        if (i > 0 || back0) set(x, y + i, lo, rs("south"));
                    }
                }
                for (int z = lo + 1; z < hi; z++) for (int x : new int[] {x0, x1}) if (empty(x, y + i, z)) set(x, y + i, z, wall);
            }
            return y + i;
        }

        /** Ridge along z, gable to the front (z1); step gives a stepped parapet (Merchant). Returns the top. */
        int gableZ(int x0, int x1, int z0, int z1, int y, CityKit.Mix wall, boolean step) {
            if (k.roofShape() == CityKit.RoofShape.FLAT) return flat(x0, x1, z0, z1, y);
            if (k.roofShape() == CityKit.RoofShape.STEEP) {
                LandShapes.steep(this::set, k, z0, z1, x0, x1, y, wall, false);
                return y + LandShapes.steepRise(x1 - x0);
            }
            int i = 0;
            for (; x0 + i <= x1 - i; i++) {
                int lo = x0 + i, hi = x1 - i;
                for (int z = z0; z <= z1; z++) {
                    if (lo == hi) set(lo, y + i, z, k.roofSlab());
                    else {
                        set(lo, y + i, z, rs("east"));
                        set(hi, y + i, z, rs("west"));
                    }
                }
                for (int x = lo + 1; x < hi; x++) for (int z : new int[] {z0, z1}) set(x, y + i, z, wall);
                if (step) {
                    set(lo, y + i, z1, wall);
                    set(hi, y + i, z1, wall);
                    set(lo, y + i + 1, z1, k.trim() + "_slab[type=bottom]");
                    set(hi, y + i + 1, z1, k.trim() + "_slab[type=bottom]");
                }
            }
            return y + i;
        }

        /** A flat roof where the land has them; returns the height over its deck. */
        private int flat(int x0, int x1, int z0, int z1, int y) {
            LandShapes.flat(this::set, k, x0, x1, z0, z1, y, x1 - x0 >= 8 && z1 - z0 >= 8);
            return y + 1;
        }

        int hip(int x0, int x1, int z0, int z1, int y, String top) {
            if (k.roofShape() == CityKit.RoofShape.FLAT) return flat(x0, x1, z0, z1, y);
            boolean snowy = k.roofShape() == CityKit.RoofShape.STEEP;
            int i = 0, white = Math.min(x1 - x0, z1 - z0) / 4 + 1;
            for (; x0 + i <= x1 - i && z0 + i <= z1 - i; i++) {
                int lx = x0 + i, hx = x1 - i, lz = z0 + i, hz = z1 - i;
                boolean flat = lx == hx || lz == hz;
                for (int x = lx; x <= hx; x++)
                    for (int z = lz; z <= hz; z++) {
                        if (x != lx && x != hx && z != lz && z != hz) continue;
                        if (snowy && (flat || i >= white)) { set(x, y + i, z, "snow_block"); continue; }
                        set(x, y + i, z, flat ? k.roofSlab() : z == hz ? rs("north") : z == lz ? rs("south") : x == lx ? rs("east") : rs("west"));
                    }
            }
            if (top != null) set((x0 + x1) / 2, y + i, (z0 + z1) / 2, top);
            return y + i;
        }

        void crenel(int x0, int x1, int z0, int z1, int y, CityKit.Mix block, String floor) {
            for (int x = x0; x <= x1; x++)
                for (int z = z0; z <= z1; z++) {
                    if (floor != null) set(x, y, z, floor);
                    if (x == x0 || x == x1 || z == z0 || z == z1) {
                        set(x, y + 1, z, block);
                        if ((x + z) % 2 == 0) set(x, y + 2, z, block);
                    }
                }
        }

        void dome(double cx, double cz, double r, int y, String block) {
            int R = (int) r + 2;
            for (int dy = 0; dy < (int) r + 2; dy++)
                for (int x = (int) cx - R; x <= (int) cx + R; x++)
                    for (int z = (int) cz - R; z <= (int) cz + R; z++) {
                        double q = Math.sqrt((x - cx) * (x - cx) + (z - cz) * (z - cz) + (dy * 1.15) * (dy * 1.15));
                        if (r - 1.0 < q && q <= r + 0.15) set(x, y + dy, z, block);
                    }
        }

        /** A 3 x 2 market stall, front +z. */
        void stall(int x, int y, int z, String c2, String goods) {
            for (int dx : new int[] {0, 2}) for (int dy = 0; dy < 3; dy++) set(x + dx, y + dy, z, k.fence());
            for (int dx = 0; dx < 3; dx++) {
                set(x + dx, y + 3, z, (dx % 2 == 0 ? k.hi() : c2) + "_wool");
                set(x + dx, y + 3, z + 1, (dx % 2 == 0 ? c2 : k.hi()) + "_carpet");
            }
            set(x + 1, y, z, goods);
            set(x, y, z + 1, "spruce_trapdoor[half=top]");
            set(x + 1, y, z + 1, "spruce_trapdoor[half=top]");
            set(x + 2, y, z + 1, CampPlan.h(x, y, z, 0) < .5 ? "composter" : "hay_block");
        }

        void fenceRing(int x0, int x1, int z0, int z1, int gx, int gz) {
            for (int x = x0; x <= x1; x++)
                for (int z = z0; z <= z1; z++)
                    if ((x == x0 || x == x1 || z == z0 || z == z1) && !(x == gx && z == gz)) set(x, 1, z, k.fence());
        }
    }

    static String st(String base, String facing, boolean top) {
        return base + "_stairs[facing=" + facing + ",half=" + (top ? "top" : "bottom") + "]";
    }

    static CityKit.Mix one(String b) {
        return (x, y, z) -> b;
    }

    static CityKit.Mix of(CityKit.Pattern pt) {
        return pt::at;
    }

    static final String CANDLE = "candle[lit=true]";

    static String candle(CityKit k) {
        return k.hi() + "_candle[lit=true]";
    }

    static boolean is(CityKit k, CityKit.Look l) {
        return k.look() == l;
    }

    // ---- houses and gardens ------------------------------------------------------------------------------------

    /** Four party-wall houses in two back-to-back rows (city.py "homes" and "shops"). */
    static void terrace(Box b, int lvl, int seed, boolean shops) {
        for (int i = 0; i < 2; i++) {
            int s = Math.min(3, Math.max(1, lvl + (CampPlan.h(seed, i, 1, 0) > .55 ? 1 : 0) - (CampPlan.h(seed, i, 2, 0) > .8 ? 1 : 0)));
            boolean shop = CampPlan.h(seed, i, 3, 0) < (shops ? 2 / 3.0 : 1 / 3.0);
            house(b.child(i * 7, 7, 7, 7, 0), s, shop, seed + i);
            s = Math.min(3, Math.max(1, lvl + (CampPlan.h(seed, i, 5, 0) > .6 ? 1 : 0)));
            shop = CampPlan.h(seed, i, 6, 0) < (shops ? 2 / 3.0 : 1 / 3.0);
            house(b.child(i * 7, 0, 7, 7, 2), s, shop, seed + i + 9);
        }
    }

    static void house(Box b, int storeys, boolean shop, int seed) {
        CityBuilder.house(b.p, new CityBuilder.Frame(Math.min(b.wx(0, 0), b.wx(6, 6)), Math.min(b.wz(0, 0), b.wz(6, 6)), 7, b.turn & 3),
                b.k, storeys, shop, seed);
    }

    /** A green ward: kitchen plots, an orchard and a well; with two houses on the front when {@code houses}. */
    static void gardens(Box b, int seed, boolean houses, int lvl) {
        CityKit k = b.k;
        b.fill(0, 0, 0, 13, 0, 13, "grass_block");
        int zmax = 13;
        if (houses) {
            for (int i = 0; i < 2; i++) house(b.child(i * 7, 7, 7, 7, 0), Math.max(1, lvl - (i ^ (seed & 1))), false, seed + i);
            zmax = 6;
        }
        b.fenceRing(0, 13, 0, zmax, houses ? -1 : 6, houses ? -1 : zmax);
        if (!houses) b.set(6, 1, zmax, k.fence() + "_gate[facing=south]");
        String[] crops = {"wheat[age=7]", "carrots[age=7]", "beetroots[age=3]", "potatoes[age=7]"};
        for (int x = 1; x < 13; x++)
            for (int z = 1; z < zmax; z++) {
                boolean bed = (x >= 2 && x <= 4 || x >= 9 && x <= 11) && z < zmax - 1;
                if (bed && (z < 4 || !houses && z > 8)) {
                    b.set(x, 0, z, "farmland[moisture=7]");
                    b.set(x, 1, z, crops[Math.floorMod(x / 6 + seed + z / 5, 4)]);
                } else if (CampPlan.h(x, seed, z, 0) < .08) b.set(x, 1, z, k.flowers().get((int) (CampPlan.h(x, 9, z, 0) * k.flowers().size())));
            }
        if (k.land() != null && k.land().growth() == Land.Growth.FIRS && !houses) // woodpiles where the beds would be; the ponds are ice
            for (int[] at : new int[][] {{9, 1}, {2, 10}, {9, 10}}) for (int dx = 0; dx < 3; dx++) for (int dz = 0; dz < 2; dz++)
                for (int y = 1; y <= 2 - dz; y++) b.set(at[0] + dx, y, at[1] + dz, "spruce_log[axis=x]");
        b.set(3, 0, 2, "water");
        b.set(3, 1, 2, "air");
        b.set(10, 0, 2, "water");
        b.set(10, 1, 2, "air");
        if (!houses) {
            b.tree(3, 1, 6, 4, seed);
            b.tree(10, 1, 6, 4, seed);
            b.set(6, 1, 6, "cobblestone_wall");
            b.set(7, 1, 6, "water_cauldron[level=3]");
            b.set(6, 1, 11, "hay_block");
            b.set(7, 1, 11, "hay_block");
            b.set(7, 2, 11, "hay_block");
            b.set(6, 1, 12, "composter");
        } else {
            b.tree(6, 1, 3, 3, seed);
            b.set(12, 1, 5, "composter");
            b.set(1, 1, 5, "hay_block");
        }
    }

    /** Trees on grass with paths and a candle shrine (the Hermit's signature, and an orchard elsewhere). */
    static void grove(Box b, int seed) {
        CityKit k = b.k;
        b.fill(0, 0, 0, 13, 0, 13, "grass_block");
        for (int x : new int[] {2, 6, 11}) for (int z : new int[] {2, 6, 11}) b.tree(x, 1, z, 3 + (x + z) % 2, x + z);
        for (int x = 0; x < 14; x++)
            for (int z = 0; z < 14; z++)
                if (CampPlan.h(x, 5, z, 0) < .12 && b.empty(x, 1, z) && x != 8 && z != 8)
                    b.set(x, 1, z, k.flowers().get((int) (CampPlan.h(x, 6, z, 0) * k.flowers().size())));
        b.fill(0, 0, 8, 13, 0, 8, k.pave());
        b.fill(8, 0, 0, 8, 0, 13, k.pave());
        b.set(8, 1, 8, "chiseled_quartz_block");
        b.set(8, 2, 8, candle(k));
    }

    // ---- trade ----------------------------------------------------------------------------------------------------

    /** Seven stalls in a paved yard before an arcaded store at the back. */
    static void marketYard(Box b, int seed) {
        CityKit k = b.k;
        b.fill(0, 0, 0, 13, 0, 13, k.pave());
        String[] colours = {"white", "red", "cyan", "orange", "lime"}, goods = {"barrel[facing=up]", "hay_block", "melon", "pumpkin", "composter"};
        int[][] at = {{1, 8}, {5, 8}, {10, 8}, {1, 11}, {5, 11}, {10, 11}, {10, 5}};
        for (int i = 0; i < at.length; i++) b.stall(at[i][0], 1, at[i][1], colours[Math.floorMod(i + seed, 5)], goods[i % 5]);
        b.fill(0, 0, 0, 13, 0, 4, k.floor());
        for (int x = 0; x < 14; x++)
            for (int y = 1; y < 5; y++) {
                b.set(x, y, 0, k.ground());
                if (x == 0 || x == 13) for (int z = 1; z < 4; z++) b.set(x, y, z, k.ground());
                if (x == 0 || x == 4 || x == 9 || x == 13) b.set(x, y, 3, k.post());
            }
        for (int x = 0; x < 14; x++) b.set(x, 4, 3, k.post() + "[axis=x]");
        for (int x : new int[] {2, 6, 7, 11}) {
            b.set(x, 1, 1, "barrel[facing=up]");
            if (x % 2 == 1) b.set(x, 2, 1, "barrel[facing=up]");
        }
        b.gableX(0, 13, -1, 4, 5, k.wall(), false);
        b.set(7, 1, 5, "cobblestone_wall");
        b.set(7, 2, 5, "lantern");
    }

    /** The Market landmark: an open arcade under a great glazed hall with a counting room and a roof lantern. */
    static void marketHall(Box b) {
        CityKit k = b.k;
        String hi = k.hi();
        b.fill(0, 0, 0, 13, 0, 13, is(k, CityKit.Look.MARTIAL) ? k.pave() : of(k.square()));
        java.util.Set<Integer> pil = java.util.Set.of(0, 3, 6, 7, 10, 13);
        for (int x = 0; x < 14; x++)
            for (int z = 0; z < 14; z++) {
                boolean edge = x == 0 || x == 13 || z == 0 || z == 13;
                if (edge && (pil.contains(x) && (z == 0 || z == 13) || pil.contains(z) && (x == 0 || x == 13)))
                    for (int y = 1; y < 5; y++) b.set(x, y, z, k.ground());
                if (edge) b.set(x, 5, z, k.ground());
                else b.set(x, 5, z, k.floor());
            }
        for (int a : new int[] {1, 4, 8, 11}) {
            for (int z : new int[] {0, 13}) {
                b.set(a, 4, z, st(k.trim(), "west", true));
                b.set(a + 1, 4, z, st(k.trim(), "east", true));
            }
            for (int x : new int[] {0, 13}) {
                b.set(x, 4, a, st(k.trim(), "north", true));
                b.set(x, 4, a + 1, st(k.trim(), "south", true));
            }
        }
        // Four stalls under the arches.
        String[] goods = {"hay_block", "melon", "pumpkin", "composter"};
        int[][] at = {{2, 2}, {9, 2}, {2, 9}, {9, 9}};
        for (int i = 0; i < 4; i++) {
            int x = at[i][0], z = at[i][1];
            b.set(x, 1, z, "barrel[facing=up]");
            b.set(x + 1, 1, z, goods[i]);
            b.set(x, 1, z + 1, "spruce_trapdoor[half=top]");
            b.set(x + 1, 2, z, (i % 2 == 1 ? hi : "white") + "_carpet");
        }
        for (int[] l : new int[][] {{6, 6}, {7, 7}, {3, 6}, {10, 7}}) b.set(l[0], 4, l[1], "lantern[hanging=true]");
        // The glazed hall above.
        for (int y = 6; y < 10; y++)
            for (int x = 0; x < 14; x++)
                for (int z = 0; z < 14; z++) {
                    if (!(x == 0 || x == 13 || z == 0 || z == 13)) continue;
                    boolean post = pil.contains(x) && (z == 0 || z == 13) || pil.contains(z) && (x == 0 || x == 13);
                    if (post && k.timber()) b.set(x, y, z, k.post());
                    else b.set(x, y, z, k.wall());
                    if (!post && (y == 7 || y == 8)) b.set(x, y, z, "glass_pane");
                }
        for (int x = 0; x < 14; x++)
            for (int z = 0; z < 14; z++)
                if (x == 0 || x == 13 || z == 0 || z == 13) {
                    if (k.timber()) b.set(x, 10, z, k.post() + "[axis=" + (z == 0 || z == 13 ? "x" : "z") + "]");
                    else b.set(x, 10, z, k.ground());
                }
        // The counting room: a long table, ledgers and strongboxes.
        b.fill(4, 6, 6, 9, 6, 6, "spruce_slab[type=top]");
        b.set(2, 6, 11, "barrel[facing=up]");
        b.set(11, 6, 2, "lectern[facing=south]");
        for (int x : new int[] {4, 6, 8}) {
            b.set(x, 6, 5, st(k.wood(), "north", false));
            b.set(x + 1, 6, 7, st(k.wood(), "south", false));
        }
        b.set(5, 7, 6, CANDLE);
        b.set(8, 7, 6, "gold_block");
        for (int x = 2; x < 12; x += 2) {
            b.set(x, 6, 1, "bookshelf");
            b.set(x, 7, 1, "bookshelf");
        }
        for (int z : new int[] {3, 5, 8}) {
            b.set(12, 6, z, "barrel[facing=up]");
            b.set(1, 6, z, z == 5 ? "chest[facing=east]" : "barrel[facing=up]");
        }
        b.set(11, 6, 11, "lectern[facing=north]");
        b.set(12, 6, 11, "cartography_table");
        for (int y = 1; y <= 6; y++) b.set(1, y, 10, "ladder[facing=east]");
        int top = b.hip(-1, 14, -1, 14, 10, null);
        if (k.roofShape() != CityKit.RoofShape.FLAT) {
            b.fill(5, top - 3, 5, 8, top - 1, 8, "air");
            for (int x : new int[] {5, 8}) for (int z : new int[] {5, 8}) for (int y = top - 3; y <= top; y++) b.set(x, y, z, k.post());
            b.hip(4, 9, 4, 9, top + 1, "lightning_rod");
            b.set(6, top + 2, 6, "chain");
            b.set(6, top + 1, 6, "chain");
            b.set(6, top, 6, "lantern[hanging=true]");
        }
        for (int x : new int[] {3, 10}) b.set(x, 9, 14, hi + "_wall_banner[facing=south]");
        for (int z : new int[] {3, 10}) b.set(14, 9, z, hi + "_wall_banner[facing=east]");
    }

    /** Two deep, tall stores gable to the street, each with a hoist beam and a hanging barrel; a lane down the middle. */
    static void warehouses(Box b, int lvl) {
        CityKit k = b.k;
        b.fill(0, 0, 0, 13, 0, 13, k.pave());
        for (int i = 0; i < 2; i++) {
            Box w = b.child(i * 7, 0, 7, 12, 0);
            int h = 4 + 2 * lvl + i;
            w.fill(0, 0, 0, 6, 0, 11, k.floor());
            for (int x = 0; x < 7; x++)
                for (int z = 0; z < 12; z++)
                    if (x == 0 || x == 6 || z == 0 || z == 11)
                        for (int y = 1; y < h; y++) w.set(x, y, z, y < 4 ? k.ground() : k.wall());
                    else for (int y = 1; y < h; y++) w.set(x, y, z, "air");
            for (int y = 4; y < h; y++) for (int x : new int[] {0, 6}) w.set(x, y, 11, k.post());
            for (int x = 0; x < 7; x++) w.set(x, 4, 11, k.post() + "[axis=x]");
            for (int x = 2; x <= 4; x++) for (int y = 1; y <= 3; y++) w.set(x, y, 11, "air");
            w.set(2, 3, 11, st(k.wood(), "west", true));
            w.set(4, 3, 11, st(k.wood(), "east", true));
            for (int y = 6; y < h; y += 3) w.set(3, y, 11, k.wood() + "_trapdoor[open=true,facing=south]");
            int top = w.gableZ(0, 6, 0, 11, h, k.wall(), is(k, CityKit.Look.MERCHANT));
            w.set(3, top - 1, 12, k.post() + "[axis=z]");
            w.set(3, top - 2, 12, "chain");
            w.set(3, top - 3, 12, "chain");
            w.set(3, top - 4, 12, "barrel[facing=up]");
            // Barrel stacks along both walls, a clear lane down the middle for a cart.
            for (int z = 2; z <= 9; z++)
                for (int x : new int[] {1, 5}) {
                    w.set(x, 1, z, "barrel[facing=up]");
                    if ((x + z) % 3 != 0) w.set(x, 2, z, "barrel[facing=up]");
                }
        }
        for (int x : new int[] {0, 1, 6, 7, 12, 13}) {
            b.set(x, 1, 12, x % 2 == 1 ? "barrel[facing=up]" : "composter");
            if (x == 0 || x == 13) b.set(x, 1, 13, "hay_block");
        }
        b.set(1, 2, 12, "barrel[facing=up]");
    }

    /** Three square stores raised on corner stones, hipped roofs, full of hay. */
    static void granary(Box b) {
        CityKit k = b.k;
        b.fill(0, 0, 0, 13, 0, 13, k.pave());
        int[][] at = {{0, 0}, {8, 0}, {0, 8}};
        for (int i = 0; i < 3; i++) {
            Box g = b.child(at[i][0], at[i][1], 6, 6, 0);
            int h = 6 + (i == 0 ? 2 : 0);
            for (int[] c : new int[][] {{0, 0}, {5, 0}, {0, 5}, {5, 5}}) g.set(c[0], 1, c[1], k.ground());
            g.fill(0, 2, 0, 5, 2, 5, k.planks());
            for (int x = 0; x < 6; x++)
                for (int z = 0; z < 6; z++)
                    if (x == 0 || x == 5 || z == 0 || z == 5) {
                        for (int y = 3; y < h; y++) g.set(x, y, z, (x == 0 || x == 5) && (z == 0 || z == 5) ? one(k.post()) : k.wall());
                    } else {
                        g.set(x, 3, z, "hay_block");
                        if ((x + z) % 2 == 1) g.set(x, 4, z, "hay_block");
                    }
            for (int x = 2; x <= 3; x++) {
                g.set(x, 3, 5, "air");
                g.set(x, 4, 5, "air");
                g.set(x, 1, 6, st(k.wood(), "north", false));
            }
            g.hip(-1, 6, -1, 6, h, i == 0 ? "lightning_rod" : null);
        }
        for (int[] c : new int[][] {{8, 8}, {9, 8}, {8, 9}, {12, 12}, {11, 12}, {12, 11}, {10, 10}})
            b.set(c[0], 1, c[1], (c[0] + c[1]) % 2 == 1 ? "hay_block" : "barrel[facing=up]");
        b.set(8, 2, 8, "hay_block");
        b.set(12, 2, 12, "barrel[facing=up]");
        b.set(13, 1, 8, "composter");
        b.set(7, 1, 13, "water_cauldron[level=3]");
    }

    // ---- faith -------------------------------------------------------------------------------------------------

    /** A 7 x 12 nave beside a walled graveyard or a garden. */
    static void chapel(Box b, int seed, boolean graves) {
        CityKit k = b.k;
        String hi = k.hi();
        CityKit.Mix stone = is(k, CityKit.Look.HEARTH) ? k.ground() : k.stone();
        b.fill(0, 0, 0, 13, 0, 13, "grass_block");
        Box c = b.child(0, 0, 7, 13, 0);
        c.fill(0, 0, 0, 6, 0, 11, k.floor());
        c.fill(3, 0, 1, 3, 0, 12, hi + "_wool");
        for (int x = 0; x < 7; x++)
            for (int z = 0; z < 12; z++)
                for (int y = 1; y < 7; y++) c.set(x, y, z, x == 0 || x == 6 || z == 0 || z == 11 ? stone.at(c.wx(x, z), y, c.wz(x, z)) : "air");
        for (int z : new int[] {2, 5, 8})
            for (int x : new int[] {0, 6}) {
                c.set(x, 3, z, hi + "_stained_glass_pane");
                c.set(x, 4, z, hi + "_stained_glass_pane");
            }
        c.set(3, 1, 11, k.door() + "[facing=south,half=lower,hinge=left]");
        c.set(3, 2, 11, k.door() + "[facing=south,half=upper,hinge=left]");
        c.set(3, 3, 11, hi + "_stained_glass_pane");
        c.set(3, 4, 11, hi + "_stained_glass_pane");
        c.set(3, 1, 1, "chiseled_quartz_block");
        c.set(3, 2, 1, CANDLE);
        c.set(2, 1, 1, CANDLE);
        c.set(4, 1, 1, CANDLE);
        for (int z : new int[] {4, 6, 8}) for (int x : new int[] {1, 2, 4, 5}) c.set(x, 1, z, st(k.wood(), "south", false));
        if (k.roofShape() == CityKit.RoofShape.FLAT) {
            c.hip(0, 6, 0, 11, 7, null);
            LandShapes.dome(c::set, k, 3, 4, 2.8, 8);
        } else if (k.roofShape() == CityKit.RoofShape.HIP) {
            for (int x = 0; x < 7; x++)
                for (int z = 0; z < 12; z++) if (x == 0 || x == 6 || z == 0 || z == 11) c.set(x, 7, z, k.trim() + "_slab[type=bottom]");
            c.hip(0, 6, 0, 11, 7, null);
            c.dome(3, 3, 2.5, 9, "oxidized_cut_copper");
            c.set(3, 12, 3, "gold_block");
        } else {
            int top = c.gableZ(0, 6, 0, 11, 7, is(k, CityKit.Look.HEARTH) ? k.wall() : stone, false);
            for (int y = top; y < top + 3; y++) c.set(3, y, 10, k.post());
            c.set(3, top + 3, 10, k.roofSlab());
            c.set(3, top + 1, 11, "bell[attachment=single_wall,facing=north]");
        }
        c.set(2, 1, 12, CANDLE);
        c.set(4, 1, 12, CANDLE);
        String fence = graves ? "mossy_cobblestone_wall" : k.fence();
        for (int x = 7; x < 14; x++) for (int z : new int[] {0, 13}) b.set(x, 1, z, fence);
        for (int z = 0; z < 14; z++) b.set(13, 1, z, fence);
        b.set(13, 1, 7, "air");
        if (graves) {
            for (int gx : new int[] {8, 10, 12})
                for (int gz : new int[] {2, 5, 10}) {
                    if (gx == 10 && gz == 5) continue;
                    b.set(gx, 0, gz, "coarse_dirt");
                    b.set(gx, 0, gz + 1, "podzol");
                    b.set(gx, 1, gz, (gx + gz) % 3 != 0 ? "stone_brick_wall" : "mossy_stone_brick_wall");
                    if ((gx + gz) % 2 == 1) b.set(gx, 1, gz + 1, k.flowers().get(0));
                }
            b.tree(10, 1, 7, 5, seed);
        } else {
            b.tree(9, 1, 3, 4, seed);
            b.tree(11, 1, 9, 4, seed);
            b.set(10, 1, 6, "chiseled_quartz_block");
            b.set(10, 2, 6, candle(k));
        }
    }

    /** The Temple landmark: a square hall with a columned porch and a copper dome on a glazed drum. */
    static void temple(Box b, int seed) {
        CityKit k = b.k;
        String hi = k.hi();
        boolean devout = is(k, CityKit.Look.DEVOUT);
        CityKit.Mix S = k.stone();
        b.fill(0, 0, 0, 13, 0, 13, devout ? of(k.square()) : k.pave());
        int x0 = 2, x1 = 11;
        b.fill(x0, 0, x0, x1, 0, x1, devout ? "polished_diorite" : k.floor());
        b.fill(x0, 1, x0, x1, 1, x1, k.ground());
        b.fill(x0 + 1, 1, x0 + 1, x1 - 1, 1, x1 - 1, devout ? "smooth_quartz" : k.floor());
        for (int x = x0; x <= x1; x++)
            for (int z = x0; z <= x1; z++) {
                if (x != x0 && x != x1 && z != x0 && z != x1) {
                    for (int y = 2; y < 9; y++) b.set(x, y, z, "air");
                    continue;
                }
                for (int y = 2; y < 9; y++) b.set(x, y, z, S);
                if ((x == 4 || x == 9 || z == 4 || z == 9) && !((x == x0 || x == x1) && (z == x0 || z == x1)))
                    for (int y = 4; y <= 6; y++) b.set(x, y, z, hi + "_stained_glass_pane");
                b.set(x, 9, z, k.trim() + "_slab[type=bottom]");
            }
        // The porch: columns and steps on the front.
        for (int x : new int[] {5, 8}) for (int y = 1; y < 6; y++) b.set(x, y, 13, devout ? "quartz_pillar" : k.post());
        b.fill(5, 6, 12, 8, 6, 13, k.trim() + "_slab[type=bottom]");
        b.fill(6, 1, 12, 7, 1, 13, st(k.trim(), "north", false));
        b.set(5, 1, 12, k.ground());
        b.set(8, 1, 12, k.ground());
        for (int y = 2; y <= 4; y++) {
            b.set(6, y, x1, "air");
            b.set(7, y, x1, "air");
        }
        b.set(6, 5, x1, st(k.trim(), "west", true));
        b.set(7, 5, x1, st(k.trim(), "east", true));
        if (k.roofShape() == CityKit.RoofShape.FLAT) LandShapes.flat(b::set, k, x0, x1, x0, x1, 9, false); // it has its own dome
        else b.hip(x0, x1, x0, x1, 9, null);
        b.fill(4, 9, 4, 9, 12, 9, "air");
        for (int x = 4; x < 10; x++)
            for (int z = 4; z < 10; z++)
                if ((x == 4 || x == 9 || z == 4 || z == 9) && !((x == 4 || x == 9) && (z == 4 || z == 9)))
                    for (int y = 9; y < 13; y++) {
                        if (y == 11 && (x + z) % 2 == 0) b.set(x, y, z, hi + "_stained_glass_pane");
                        else b.set(x, y, z, S);
                    }
        b.dome(6.5, 6.5, 3.6, 13, k.dome("oxidized_cut_copper"));
        b.set(6, 17, 6, "gold_block");
        b.set(6, 18, 6, "lightning_rod");
        // Inside: the altar on a runner, benches, candles in the corners, a lamp under the dome.
        b.fill(6, 1, 3, 7, 1, 10, hi + "_wool");
        b.set(6, 2, 3, "chiseled_quartz_block");
        b.set(7, 2, 3, "chiseled_quartz_block");
        b.set(6, 3, 3, CANDLE);
        b.set(7, 3, 3, candle(k));
        for (int z : new int[] {6, 8}) for (int x : new int[] {3, 4, 9, 10}) b.set(x, 2, z, st(k.wood(), "south", false));
        for (int[] c : new int[][] {{3, 3}, {10, 3}, {3, 10}, {10, 10}}) b.set(c[0], 2, c[1], CANDLE);
        for (int y = 11; y <= 15; y++) b.set(6, y, 6, "chain");
        b.set(6, 10, 6, "lantern[hanging=true]");
        for (int[] c : new int[][] {{0, 0}, {13, 0}, {0, 13}, {13, 13}}) {
            if (devout) b.set(c[0], 1, c[1], "chiseled_quartz_block");
            else b.set(c[0], 1, c[1], k.ground());
            b.set(c[0], 2, c[1], CANDLE);
        }
        if (!is(k, CityKit.Look.MARTIAL)) {
            b.tree(1, 1, 6, 3, seed);
            b.tree(12, 1, 7, 3, seed);
        }
    }

    /** A square of rooms round a garden with a pool: cells to the west, a refectory north, a scriptorium east. */
    static void cloister(Box b, int seed) {
        CityKit k = b.k;
        String hi = k.hi();
        b.fill(0, 0, 0, 13, 0, 13, k.floor());
        b.fill(4, 0, 4, 9, 0, 9, "grass_block");
        for (int x = 0; x < 14; x++)
            for (int z = 0; z < 14; z++) {
                boolean outer = x == 0 || x == 13 || z == 0 || z == 13;
                boolean inner = (x == 3 || x == 10) && z >= 3 && z <= 10 || (z == 3 || z == 10) && x >= 3 && x <= 10;
                if (outer) {
                    for (int y = 1; y < 5; y++) b.set(x, y, z, y > 1 ? k.wall() : k.ground());
                    if ((x == 0 || x == 13 ? z : x) % 3 == 1 && !((x == 0 || x == 13) && (z == 0 || z == 13))) b.set(x, 2, z, "glass_pane");
                } else for (int y = 1; y < 5; y++) b.set(x, y, z, "air");
                if (inner && (x + z) % 2 == 0)
                    for (int y = 1; y < 4; y++) b.set(x, y, z, is(k, CityKit.Look.DEVOUT) ? "quartz_pillar" : k.post());
                if (inner) b.set(x, 4, z, k.trim() + "_slab[type=bottom]");
            }
        for (int x = 6; x <= 7; x++) for (int y = 1; y <= 2; y++) b.set(x, y, 13, "air");
        for (int x = -1; x < 15; x++)
            for (int z = -1; z < 15; z++) {
                int ring = Math.min(Math.min(x + 1, 14 - x), Math.min(z + 1, 14 - z));
                if (ring == 0 || ring == 4) b.set(x, 5, z, k.roofSlab());
                else if (ring <= 3) b.set(x, 5, z, k.roofSlab(true));
            }
        b.fill(6, 0, 6, 7, 0, 7, "water");
        b.tree(5, 1, 5, 3, seed);
        b.tree(8, 1, 8, 3, seed + 1);
        b.set(4, 1, 9, k.flowers().get(0));
        b.set(9, 1, 4, k.flowers().get(0));
        for (int z : new int[] {1, 4, 7, 10}) {
            b.bed(1, 1, z, "west");
            if (z == 1) continue;
            b.set(12, 1, z, "lectern[facing=west]"); // by the windows, for the light
            b.set(11, 1, z, hi + "_carpet");
        }
        for (int z : new int[] {2, 5, 8, 11}) {
            b.set(1, 1, z, z % 2 == 1 ? "chest[facing=east]" : "barrel[facing=up]");
            b.set(12, 1, z, "bookshelf");
            b.set(12, 2, z, "bookshelf");
        }
        for (int x : new int[] {4, 5, 7, 8}) {
            b.set(x, 1, 1, "spruce_slab[type=top]");
            b.set(x, 1, 2, st(k.wood(), "south", false));
        }
        b.set(4, 2, 1, CANDLE);
        b.set(8, 2, 1, k.potted(0));
        b.set(10, 1, 1, "smoker[facing=south]");
        b.set(11, 1, 1, "water_cauldron[level=3]");
        b.set(2, 1, 12, "barrel[facing=up]");
        b.set(11, 1, 12, "composter");
        b.set(4, 1, 12, "loom[facing=north]");
        for (int[] l : new int[][] {{1, 6}, {12, 6}, {6, 1}}) b.set(l[0], 4, l[1], "lantern[hanging=true]");
    }

    // ---- war -----------------------------------------------------------------------------------------------------

    /** A U-shaped barracks round a drill yard, with a corner watchtower: bunks, an armoury, a forge, a mess. */
    static void barracks(Box b, int lvl) {
        CityKit k = b.k;
        String hi = k.hi();
        boolean martial = is(k, CityKit.Look.MARTIAL);
        CityKit.Mix W = martial ? k.stone() : k.ground();
        b.fill(0, 0, 0, 13, 0, 13, "gravel");
        b.fill(4, 0, 4, 9, 0, 13, CityKit.mix("coarse_dirt", 3, "gravel", 2));
        int h = 4 * lvl;
        for (int x = 0; x < 14; x++)
            for (int z = 0; z < 14; z++) {
                if (!inBlock(x, z)) continue;
                boolean edge = edge(x, z);
                b.set(x, 0, z, k.floor());
                if (edge) {
                    for (int y = 1; y <= h; y++) b.set(x, y, z, W);
                    if ((x + z) % 3 == 0 && !((x == 0 || x == 13) && (z == 0 || z == 13)))
                        for (int s = 0; s < lvl; s++) b.set(x, 2 + 4 * s, z, "iron_bars");
                } else
                    for (int y = 1; y <= h; y++) b.set(x, y, z, y % 4 == 0 && y < h ? k.floor() : "air");
            }
        for (int[] d : new int[][] {{3, 8}, {10, 8}, {6, 3}}) {
            b.set(d[0], 1, d[1], "air");
            b.set(d[0], 2, d[1], "air");
        }
        if (martial) {
            for (int x = 0; x < 14; x++)
                for (int z = 0; z < 14; z++)
                    if (inBlock(x, z)) {
                        if (edge(x, z)) {
                            b.set(x, h + 1, z, W);
                            if ((x + z) % 2 == 0) b.set(x, h + 2, z, W);
                        } else b.set(x, h + 1, z, k.cap("deepslate_tile") + "_slab[type=bottom]");
                    }
        } else {
            b.gableX(0, 13, -1, 4, h + 1, k.wall(), false);
            for (int side : new int[] {0, 10}) b.child(side, 4, 4, 10, 0).gableZ(0, 3, 0, 9, h + 1, k.wall(), false);
        }
        for (int y = h + 1; y < h + 6; y++)
            for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) if (x == 0 || x == 3 || z == 0 || z == 3) b.set(x, y, z, W);
                else b.set(x, y, z, "air");
        b.crenel(0, 3, 0, 3, h + 5, W, k.floor());
        b.set(1, h + 6, 1, "campfire");
        b.set(4, h + 3, 2, hi + "_wall_banner[facing=east]");
        // The yard: dummies, a target, the smithy corner.
        for (int z : new int[] {5, 7, 9, 11}) {
            b.set(5, 1, z, k.fence());
            b.set(5, 2, z, "hay_block");
            b.set(5, 3, z, "carved_pumpkin[facing=east]");
        }
        b.set(8, 1, 5, "target");
        b.set(8, 1, 6, "hay_block");
        b.set(8, 1, 11, "grindstone[face=floor,facing=north]");
        b.set(9, 1, 11, "anvil[facing=north]");
        for (int x : new int[] {4, 9}) {
            b.set(x, 1, 13, k.fence());
            b.set(x, 2, 13, k.fence());
            b.set(x, 3, 13, k.banner());
        }
        // Bunks down both wings.
        for (int z : new int[] {5, 7, 10, 12}) {
            b.bed(1, 1, z, "west");
            b.bed(12, 1, z, "east");
            if (lvl > 1) {
                b.bed(1, 5, z, "west");
                b.bed(12, 5, z, "east");
            }
        }
        // The mess and kitchen at the back, a forge corner, the armoury chests.
        b.set(2, 1, 1, "barrel[facing=up]");
        b.set(11, 1, 1, "smithing_table");
        b.set(8, 1, 1, "furnace[facing=south]");
        b.set(9, 1, 1, "water_cauldron[level=3]");
        for (int x : new int[] {4, 5}) {
            b.set(x, 1, 2, "spruce_slab[type=top]");
            b.set(x, 1, 1, st(k.wood(), "north", false));
        }
        b.set(4, 2, 2, k.potted(0));
        b.set(1, 1, 2, "grindstone[face=floor,facing=east]");
        b.set(12, 1, 2, "anvil[facing=east]");
        b.set(1, 1, 9, "chest[facing=east]");
        b.set(12, 1, 8, "chest[facing=west]");
        b.set(2, 1, 12, "target");
        b.set(11, 1, 12, "barrel[facing=up]");
        for (int x = 6; x <= 8; x++) b.set(x, 1, 2, hi + "_carpet");
        // A ladder up each storey of the tower corner.
        for (int y = 1; y <= h + 5; y++) b.set(2, y, 2, "ladder[facing=west]");
        if (lvl > 1) for (int[] l : new int[][] {{1, 7}, {12, 7}, {7, 1}}) b.set(l[0], 3, l[1], "lantern[hanging=true]");
    }

    private static boolean inBlock(int x, int z) {
        return x <= 3 || x >= 10 || z <= 3;
    }

    private static boolean edge(int x, int z) {
        return x == 0 || x == 13 || z == 0 || z == 13 || (x == 3 || x == 10) && z >= 3 || z == 3 && x >= 3 && x <= 10;
    }

    /** A fenced ground with targets, dummies and two tents. */
    static void drill(Box b) {
        CityKit k = b.k;
        String hi = k.hi();
        b.fill(0, 0, 0, 13, 0, 13, CityKit.mix("coarse_dirt", 4, "gravel", 3, "grass_block", 1));
        b.fenceRing(0, 13, 0, 13, 6, 13);
        b.set(7, 1, 13, "air");
        for (int x : new int[] {2, 5, 8, 11}) {
            b.set(x, 1, 1, "hay_block");
            b.set(x, 2, 1, "target");
        }
        for (int x : new int[] {3, 6, 9}) {
            b.set(x, 1, 6, k.fence());
            b.set(x, 2, 6, "hay_block");
            b.set(x, 3, 6, "carved_pumpkin[facing=south]");
        }
        int[] tents = {1, 9};
        for (int i = 0; i < 2; i++) {
            int tx = tents[i];
            for (int z = 8; z < 12; z++) {
                for (int dx = 0; dx < 4; dx++) b.set(tx + dx, 1 + (dx == 1 || dx == 2 ? 1 : 0), z, ((z + i) % 2 == 1 ? hi : "white") + "_wool");
                b.set(tx + 1, 1, z, "air");
                b.set(tx + 2, 1, z, "air");
            }
            b.bed(tx + 1, 1, 9, "north");
        }
        b.set(6, 1, 10, "campfire");
        b.set(7, 1, 11, "water_cauldron[level=3]");
        b.set(12, 1, 6, "grindstone[face=floor,facing=north]");
        b.set(12, 1, 4, "barrel[facing=up]");
        for (int x : new int[] {1, 12}) {
            for (int y = 1; y <= 3; y++) b.set(x, y, 12, k.fence());
            b.set(x, 4, 12, k.banner());
        }
    }

    // ---- making --------------------------------------------------------------------------------------------------

    /** The Vehicle Workshop: a tall bay with a door 4 wide and 4 high, a forge end, a yard crane and stacked stock. */
    static void workshop(Box b) {
        CityKit k = b.k;
        String hi = k.hi();
        b.fill(0, 0, 0, 13, 0, 13, k.pave());
        b.fill(0, 0, 0, 13, 0, 8, "stone_bricks");
        int h = 7;
        for (int x = 0; x < 14; x++)
            for (int z = 0; z < 9; z++)
                for (int y = 1; y < h; y++)
                    if (x == 0 || x == 13 || z == 0 || z == 8) b.set(x, y, z, y < 4 ? k.ground() : k.wall());
                    else b.set(x, y, z, "air");
        for (int x : new int[] {0, 4, 9, 13}) for (int y = 1; y < h; y++) b.set(x, y, 8, k.post());
        for (int x = 0; x < 14; x++) b.set(x, h - 1, 8, k.post() + "[axis=x]");
        for (int x = 5; x <= 8; x++) {
            for (int y = 1; y <= 4; y++) b.set(x, y, 8, "air");
            b.set(x, 5, 8, k.post() + "[axis=x]");
        }
        for (int x : new int[] {2, 11}) {
            b.set(x, 2, 8, "glass_pane");
            b.set(x, 3, 8, "glass_pane");
        }
        for (int z : new int[] {2, 5}) {
            b.set(13, 3, z, "glass_pane");
            b.set(0, 3, z, "glass_pane");
        }
        for (int x : new int[] {3, 6, 9}) b.set(x, 3, 0, "glass_pane");
        b.gableX(-1, 14, -1, 9, h, k.wall(), true);
        // The forge end.
        String brick = k.land() != null ? k.chimney() : is(k, CityKit.Look.MARTIAL) ? "cobbled_deepslate" : "bricks";
        for (int y = 1; y < 14; y++) b.set(12, y, 1, brick);
        b.set(12, 14, 1, "campfire");
        b.set(11, 1, 1, "blast_furnace[facing=south]");
        b.set(10, 1, 1, "anvil[facing=east]");
        b.set(12, 1, 3, "water_cauldron[level=3]");
        b.set(12, 1, 4, "smithing_table");
        b.set(12, 1, 6, "grindstone[face=floor,facing=west]");
        // The part benches.
        b.set(1, 1, 1, "crafting_table");
        b.set(2, 1, 1, "stonecutter[facing=south]");
        b.set(3, 1, 1, "loom[facing=south]");
        b.set(1, 1, 3, "fletching_table");
        b.set(1, 1, 5, "cartography_table");
        b.set(1, 1, 7, "lectern[facing=east]");
        b.set(4, 1, 1, "barrel[facing=up]");
        b.set(4, 2, 1, "barrel[facing=up]");
        b.set(1, 2, 1, "lantern");
        // A wagon on the bay floor under the lifting chains.
        for (int x = 5; x <= 8; x++) for (int z = 3; z <= 6; z++) b.set(x, 1, z, "spruce_slab[type=top]");
        for (int x : new int[] {5, 8})
            for (int z : new int[] {3, 6}) {
                b.set(x, 1, z, "stripped_spruce_log[axis=x]");
                b.set(x, 2, z, k.fence());
            }
        b.set(6, 2, 3, k.fence());
        b.set(7, 2, 3, k.fence());
        b.set(6, 2, 4, hi + "_wool");
        b.set(7, 2, 4, "barrel[facing=up]");
        for (int x : new int[] {6, 7}) {
            for (int y = 5; y <= (k.roofShape() == CityKit.RoofShape.FLAT ? h - 1 : 11); y++) b.set(x, y, 4, "chain");
            b.set(x, 4, 4, "lantern[hanging=true]");
        }
        // The yard: stacked timber and stone, the crane.
        for (int x = 0; x <= 2; x++) {
            b.set(x, 1, 10, "spruce_log[axis=z]");
            b.set(x, 1, 11, "spruce_log[axis=z]");
            if (x < 2) b.set(x, 2, 10, "spruce_log[axis=z]");
        }
        b.set(0, 1, 13, "stone_bricks");
        b.set(1, 1, 13, "stone_bricks");
        b.set(0, 2, 13, "stone_brick_slab[type=bottom]");
        b.set(2, 1, 13, "cobblestone");
        for (int y = 1; y < 7; y++) b.set(11, y, 11, k.post());
        for (int x = 9; x <= 12; x++) b.set(x, 7, 11, k.post() + "[axis=x]");
        for (int y = 4; y <= 6; y++) b.set(9, y, 11, "chain");
        b.set(9, 3, 11, "barrel[facing=up]");
        b.set(12, 1, 13, "barrel[facing=up]");
        b.set(13, 1, 13, "barrel[facing=up]");
        b.set(13, 2, 13, "barrel[facing=up]");
        b.set(13, 1, 10, "composter");
        b.set(4, 4, 9, hi + "_wall_banner[facing=south]");
        b.set(9, 4, 9, hi + "_wall_banner[facing=south]");
        b.set(3, 1, 9, "lantern");
        b.set(10, 1, 9, "lantern");
    }

    /** A building going up: a finished ground floor, ragged walls above, scaffolding, a crane and stacked stone. */
    static void site(Box b, int seed) {
        CityKit k = b.k;
        b.fill(0, 0, 0, 13, 0, 13, k.pave());
        for (int x = 1; x < 13; x++)
            for (int z = 1; z < 10; z++)
                if (x == 1 || x == 12 || z == 1 || z == 9) {
                    for (int y = 1; y < 5; y++) b.set(x, y, z, k.ground());
                    for (int y = 5; y < 5 + (int) (CampPlan.h(x, seed, z, 0) * 4); y++) b.set(x, y, z, k.wall());
                } else {
                    for (int y = 1; y < 4; y++) b.set(x, y, z, "air");
                    b.set(x, 4, z, k.floor());
                }
        for (int y = 1; y <= 3; y++) {
            b.set(6, y, 9, "air");
            b.set(7, y, 9, "air");
        }
        for (int x = 0; x < 14; x += 2) for (int y = 1; y < 8; y++) b.set(x, y, 10, "scaffolding");
        for (int z = 0; z < 10; z += 2) for (int y = 1; y < 7; y++) b.set(13, y, z, "scaffolding");
        for (int y = 1; y < 12; y++) b.set(3, y, 4, k.post());
        for (int x = 1; x < 9; x++) b.set(x, 12, 4, k.post() + "[axis=x]");
        for (int y = 9; y <= 11; y++) b.set(8, y, 4, "chain");
        b.set(8, 8, 4, k.stone());
        for (int[] c : new int[][] {{1, 12}, {2, 12}, {1, 13}, {4, 12}, {10, 12}, {11, 12}, {11, 13}}) b.set(c[0], 1, c[1], k.stone());
        b.set(1, 2, 12, "polished_tuff");
        b.set(11, 2, 12, "smooth_stone");
        b.set(6, 1, 12, "stonecutter[facing=north]");
        b.set(8, 1, 12, "barrel[facing=up]");
    }

    // ---- a player town's own -----------------------------------------------------------------------------------

    /** The Playhouse: a gabled hall, a curtained stage at the back and benches before it, and an awning over the doors. */
    static void playhouse(Box b) {
        CityKit k = b.k;
        String hi = k.hi();
        int h = 8;
        b.fill(0, 0, 0, 13, 0, 13, k.pave());
        b.fill(0, 0, 0, 13, 0, 11, k.floor());
        for (int x = 0; x < 14; x++)
            for (int z = 0; z < 12; z++)
                for (int y = 1; y < h; y++)
                    if (x == 0 || x == 13 || z == 0 || z == 11) b.set(x, y, z, y < 3 ? k.ground() : k.wall());
                    else b.set(x, y, z, "air");
        for (int x : new int[] {0, 4, 9, 13}) for (int y = 1; y < h; y++) b.set(x, y, 11, k.post());
        for (int x = 0; x < 14; x++) b.set(x, 5, 11, k.post() + "[axis=x]");
        for (int z : new int[] {6, 9}) for (int x : new int[] {0, 13}) for (int y = 3; y <= 5; y++) b.set(x, y, z, hi + "_stained_glass_pane");
        for (int x : new int[] {2, 11}) for (int y = 2; y <= 3; y++) b.set(x, y, 11, "glass_pane");
        for (int x = 5; x <= 8; x++) for (int y = 1; y <= 4; y++) b.set(x, y, 11, y < 4 ? one("air") : k.wall());
        b.set(5, 3, 11, st(k.wood(), "west", true));
        b.set(8, 3, 11, st(k.wood(), "east", true));
        // The stage: raised boards, a painted sky, curtains drawn aside under a pelmet, and lamps along its edge.
        b.fill(1, 1, 1, 12, 1, 4, k.planks());
        b.fill(1, 2, 1, 12, 6, 1, "light_blue_wool");
        b.fill(3, 2, 1, 5, 2, 1, "green_wool");
        b.fill(8, 2, 1, 11, 2, 1, "green_wool");
        b.fill(9, 3, 1, 10, 3, 1, "green_wool");
        b.set(4, 5, 1, "yellow_wool");
        for (int y = 2; y <= 6; y++) for (int x : new int[] {1, 2, 11, 12}) b.set(x, y, 4, hi + "_wool");
        b.fill(1, 6, 4, 12, 7, 4, hi + "_wool");
        for (int x : new int[] {3, 10}) b.set(x, 6, 4, "white_wool");
        for (int x : new int[] {2, 5, 8, 11}) b.set(x, 1, 5, "lantern");
        for (int x : new int[] {6, 7}) b.set(x, 1, 5, st(k.wood(), "north", false));
        b.set(3, 2, 2, "note_block");
        b.set(9, 2, 2, "hay_block");
        // The benches, an aisle between them, and a light over all.
        for (int z : new int[] {7, 9}) for (int x : new int[] {2, 3, 4, 5, 8, 9, 10, 11}) b.set(x, 1, z, st(k.wood(), "south", false));
        for (int z = 6; z <= 10; z++) for (int x : new int[] {6, 7}) b.set(x, 1, z, hi + "_carpet");
        int top = b.gableZ(0, 13, 0, 11, h, k.wall(), is(k, CityKit.Look.MERCHANT));
        // A pair of masks on the gable: one glad, one sad.
        b.set(5, h + 2, 11, hi + "_wool");
        b.set(8, h + 2, 11, "black_wool");
        b.set(5, h + 1, 11, "white_wool");
        b.set(8, h + 1, 11, "white_wool");
        for (int y = 6; y < top - 1; y++) b.set(6, y, 8, "chain");
        b.set(6, 5, 8, "lantern[hanging=true]");
        // Outside: the awning, banners either side and flowers at the door.
        for (int x : new int[] {4, 9}) for (int y = 1; y <= 3; y++) b.set(x, y, 13, k.fence());
        for (int x = 4; x <= 9; x++) for (int z = 12; z <= 13; z++) b.set(x, 4, z, (x % 2 == 0 ? hi : "white") + "_wool");
        for (int x : new int[] {2, 11}) {
            b.set(x, 7, 12, hi + "_wall_banner[facing=south]");
            b.set(x, 1, 12, k.potted(x));
        }
    }

    /** The Works: a brick shop with a row of furnaces, presses over a long bench, a saw-tooth roof with glass to the light, and two chimneys. */
    static void works(Box b) {
        CityKit k = b.k;
        int h = 6;
        b.fill(0, 0, 0, 13, 0, 13, k.pave());
        b.fill(0, 0, 0, 13, 0, 9, "stone_bricks");
        for (int x = 0; x < 14; x++)
            for (int z = 0; z < 10; z++)
                for (int y = 1; y < h; y++)
                    if (x == 0 || x == 13 || z == 0 || z == 9) b.set(x, y, z, y < 3 ? k.ground() : k.stone());
                    else b.set(x, y, z, "air");
        for (int x : new int[] {0, 4, 9, 13}) for (int z : new int[] {0, 9}) for (int y = 1; y < h; y++) b.set(x, y, z, k.post());
        for (int x : new int[] {2, 11}) for (int y = 2; y <= 4; y++) b.set(x, y, 9, "glass_pane");
        for (int z : new int[] {2, 4, 6}) for (int x : new int[] {0, 13}) for (int y = 3; y <= 4; y++) b.set(x, y, z, "glass_pane");
        for (int x = 5; x <= 8; x++) {
            for (int y = 1; y <= 3; y++) b.set(x, y, 9, "air");
            b.set(x, 4, 9, k.post() + "[axis=x]");
        }
        // Two teeth, each a wall of glass and a roof falling away from it half a block at a time.
        for (int t = 0; t < 2; t++)
            for (int i = 0; i < 7; i++) {
                int x = t * 7 + i, full = i == 0 ? h + 3 : h + (6 - i) / 2; // the highest whole block of this row
                for (int z = 0; z < 10; z++) {
                    boolean end = z == 0 || z == 9;
                    if (i == 0) {
                        for (int y = h; y <= h + 2; y++) b.set(x, y, z, end ? one(k.post()) : one("glass_pane"));
                        b.set(x, full, z, k.roofFull());
                        continue;
                    }
                    if (end) for (int y = h; y < full; y++) b.set(x, y, z, k.stone());
                    b.set(x, full, z, k.roofFull());
                    if (i % 2 == 1) b.set(x, full + 1, z, k.roofSlab());
                }
            }
        // The furnaces along the back, under their chimneys.
        for (int x : new int[] {2, 3, 5, 8, 10, 11}) b.set(x, 1, 1, "blast_furnace[facing=south,lit=true]");
        for (int x : new int[] {2, 10}) {
            for (int y = 2; y < 14; y++) for (int dx = 0; dx < 2; dx++) for (int dz = 1; dz <= 2; dz++) if (y > 2 || dz == 1) b.set(x + dx, y, dz, k.chimney());
            b.set(x, 14, 1, "campfire");
            b.set(x + 1, 14, 2, "campfire");
        }
        // The bench down the middle, with a press over each end and goods on their way along it.
        for (int x = 2; x <= 11; x++) b.set(x, 1, 5, "smooth_stone");
        for (int x : new int[] {3, 10}) {
            b.set(x, 5, 5, k.post());
            b.set(x, 4, 5, "piston[facing=down]");
        }
        b.set(5, 2, 5, "barrel[facing=up]");
        b.set(8, 2, 5, "barrel[facing=up]");
        for (int x : new int[] {6, 7}) b.set(x, 2, 5, k.hi() + "_carpet");
        for (int x : new int[] {1, 12}) {
            b.set(x, 1, 7, "smithing_table");
            b.set(x, 1, 8, "barrel[facing=up]");
            b.set(x, 2, 8, "lantern");
        }
        // The yard: fuel by the wall, and crates waiting for a cart.
        for (int x = 0; x <= 2; x++) {
            b.set(x, 1, 11, "polished_basalt[axis=z]");
            b.set(x, 1, 12, "polished_basalt[axis=z]");
            if (x < 2) b.set(x, 2, 11, "polished_basalt[axis=z]");
        }
        for (int[] c : new int[][] {{11, 11}, {12, 11}, {12, 12}, {13, 12}}) b.set(c[0], 1, c[1], "barrel[facing=up]");
        b.set(12, 2, 11, "barrel[facing=up]");
        b.set(9, 5, 10, k.hi() + "_wall_banner[facing=south]");
        b.set(4, 5, 10, k.hi() + "_wall_banner[facing=south]");
    }
}
