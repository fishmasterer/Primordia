package dev.primordia.core.civ;

import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.tribe.CampPlan;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * A castle of a rival civilization, block by block (docs/castles.md), laid out as Bannerlord's are: as large, its wall uneven and longer than it is
 * deep, one deep gatehouse to the south with an outer and an inner gate, a plain stretch of wall on either side of it where ladders, a siege
 * tower and a breach have room, a yard for the garrison behind, and the keep at the far end. The keep and its court stand on the middle of
 * the {@link CityGrid}: the court is a city's square and the keep its Hall, so whatever is done in a city's square is done here too.
 */
public final class CastlePlan {
    private CastlePlan() {}

    /** How far south of the court the attacked wall's inner face stands, and half the width of all the ground, the gatehouse's steps and a Martial ditch with it. */
    public static final int RING = 72, HALF = RING + CityBuilder.WALLED_HALF - CityGrid.WALL;
    /** Half the length of the attacked wall, from the gate to its corner towers. */
    public static final int FRONT = 38;
    /** How far from the gate the towers beside it stand. From there to the corner the wall is plain: that is where it can be climbed and broken. */
    public static final int GATE_TOWERS = 15;
    /** How far the inner gate stands behind the outer one. */
    public static final int INNER_GATE = 9;
    /** Storeys its keep had when it was a city's Hall, one more than that has ({@link #build}). */
    private static final int KEEP = 4;
    /** Where the front of its {@link GreatHall} stands: across the north side of the court. */
    static final int HALL_FRONT = -11;
    /** The number of its one gate in {@link CityBuilder}'s order: south, across the yard from the keep. */
    static final int GATE = 0;
    /** Lots of the court with no building: the drill yards either side of the way in, and the two southern corners' gardens. */
    static final Set<Integer> OPEN = Set.of(4, 5, 6, 7, 8, 9);
    private static final Set<Integer> DRILL = Set.of(4, 5);
    /** The lots at the keep's front corners, where its towers stand. There were houses on them before. */
    private static final Set<Integer> TOWERS = Set.of(6, 9);

    /** Whether a column is part of the keep: the great hall, its four towers and what they overhang. */
    static boolean keepAt(int dx, int dz) {
        return Math.abs(dx) <= 18 && dz <= HALL_FRONT + 1 && dz >= HALL_FRONT - GreatHall.DEEP - 1;
    }

    // ---- its outline ----------------------------------------------------------------------------------------------

    /** The ground inside the wall's inner face: these together, as {x0, z0, x1, z1}. */
    private static final int[][] INSIDE = {{-FRONT, -44, FRONT, RING}, {-66, -10, FRONT, 60}, {-54, -44, FRONT, 60}, {-FRONT, -30, RING, 56}, {-6, -54, 48, 56}};
    /** The corners of the wall's inner face, going round with the inside to the left, from the west end of the attacked side. */
    static final int[][] CORNERS = {{-FRONT, RING}, {FRONT, RING}, {FRONT, 56}, {RING, 56}, {RING, -30}, {48, -30}, {48, -54}, {-6, -54}, {-6, -44},
            {-54, -44}, {-54, -10}, {-66, -10}, {-66, 60}, {-FRONT, 60}};
    /** About how far apart the towers stand along the sides nobody attacks. */
    private static final int TOWERS_APART = 28;

    /** All the ground a castle covers, its walls and what stands before them with it: every spot in any of these. */
    public static List<CityShape.Rect> covers() {
        int more = HALF - RING + 1;
        return java.util.Arrays.stream(INSIDE).map(r -> new CityShape.Rect(r[0] - more, r[1] - more, r[2] + more, r[3] + more)).toList();
    }

    /** How many blocks outside the wall's inner face a spot is; 0 on it, and less than 0 inside. */
    public static int out(int dx, int dz) {
        int out = Integer.MAX_VALUE;
        for (int[] r : INSIDE) out = Math.min(out, Math.max(Math.max(r[0] - dx, dx - r[2]), Math.max(r[1] - dz, dz - r[3])));
        return out;
    }

    /** The same between blocks, for somebody who walks. */
    public static double out(double dx, double dz) {
        double out = Double.MAX_VALUE;
        for (int[] r : INSIDE) out = Math.min(out, Math.max(Math.max(r[0] - dx, dx - r[2]), Math.max(r[1] - dz, dz - r[3])));
        return out;
    }

    /** How far in from a stretch of wall it is asked which way that stretch faces. */
    private static final int INWARD = 6;

    /** Which way the wall faces where it is nearest to a spot: the way out, across it. At a corner, the side the spot is further out on. */
    public static SiegeRules.Gate facing(double dx, double dz) {
        SiegeRules.Gate best = SiegeRules.gateToward((int) Math.round(dx), (int) Math.round(dz));
        double least = out(dx - INWARD * best.dx, dz - INWARD * best.dz);
        for (SiegeRules.Gate g : SiegeRules.Gate.values()) {
            double in = out(dx - INWARD * g.dx, dz - INWARD * g.dz);
            if (in < least) {
                least = in;
                best = g;
            }
        }
        return best;
    }

    /** The middles of its towers, the attacked side's first. */
    public static List<int[]> towers() {
        List<int[]> out = new ArrayList<>(List.of(CORNERS));
        for (int i = 0; i < CORNERS.length; i++) {
            int[] a = CORNERS[i], b = CORNERS[(i + 1) % CORNERS.length];
            int len = Math.abs(b[0] - a[0]) + Math.abs(b[1] - a[1]);
            for (int m : between(i, len)) out.add(new int[] {a[0] + Integer.signum(b[0] - a[0]) * m, a[1] + Integer.signum(b[1] - a[1]) * m});
        }
        return out;
    }

    /** Where along the side that starts at corner {@code i} towers stand between its two corners. */
    private static int[] between(int i, int len) {
        if (i == 0) return new int[] {FRONT - GATE_TOWERS, FRONT + GATE_TOWERS};
        int n = Math.round(len / (float) TOWERS_APART);
        int[] out = new int[Math.max(0, n - 1)];
        for (int k = 0; k < out.length; k++) out[k] = len * (k + 1) / n;
        return out;
    }

    /** Whether a column belongs to its wall: the roofs of the towers hang over the lane inside, and the inner gate goes with it. */
    static boolean wallAt(int dx, int dz) {
        return out(dx, dz) >= -3 || Math.abs(dx) <= GATE_WALLS + 1 && dz >= RING - INNER_GATE - 3;
    }

    /** What stands in the yard: a ward's building with its corner and its turn. */
    record Yard(CityWards.Kind kind, int x0, int z0, int turn) {}

    /** How far to either side the lanes to the garrison's buildings run, and half their width. */
    private static final int LANE = 44, LANE_HALF = 1;

    /**
     * The yard: barracks and drill yards nearest the attacked wall, stores and workshops beside the court, and gardens, trees and a chapel behind the
     * keep. Behind the attacked wall itself it is open, for the garrison to form up and for whoever comes over it to be met.
     */
    static List<Yard> yards(int as) {
        return List.of(
                new Yard(CityWards.Kind.BARRACKS, -61, 40, 3), new Yard(CityWards.Kind.BARRACKS, -61, 22, 3), new Yard(CityWards.Kind.GRANARY, -61, 4, 3),
                new Yard(CityWards.Kind.WAREHOUSES, -40, 4, 1), new Yard(CityWards.Kind.DRILL, -40, 24, 1), new Yard(CityWards.Kind.CHAPEL, -40, -16, 1),
                new Yard(CityWards.Kind.GARDENS, -48, -39, 0), new Yard(CityWards.Kind.GROVE, as < 4 ? -30 : -33, -39, 0),
                new Yard(CityWards.Kind.BARRACKS, 53, 36, 1), new Yard(CityWards.Kind.DRILL, 53, 18, 1), new Yard(CityWards.Kind.WORKSHOP, 53, 0, 1),
                new Yard(CityWards.Kind.WORKSHOP, 27, 6, 3), new Yard(CityWards.Kind.GARDENS, 27, -14, 3),
                new Yard(CityWards.Kind.GROVE, 2, as < 4 ? -49 : -52, 0), new Yard(CityWards.Kind.GARDENS, 28, -49, 0));
    }

    /** Whether the wall has a gate on this side (0 south, 1 east, 2 north, 3 west). */
    static boolean gate(CitySize size, int dir) {
        return size != CitySize.CASTLE || dir == GATE;
    }

    /** @param as the version of the plan it is drawn as ({@code RivalCityLayout.CASTLE_PLAN_VERSION}): before 4 its keep was a city's Hall, between two houses */
    static void build(CityBuilder.Plan p, CityKit k, int seed, int as) {
        ground(p, k, as);
        if (as < 4) CityBuilder.hall(p, k, KEEP, seed, true, false);
        else keep(p, k, seed);
        for (CityGrid.Lot l : CityGrid.LOTS) {
            CityBuilder.Frame f = new CityBuilder.Frame(l.x0(), l.z0(), CityGrid.LOT, l.turn());
            if (DRILL.contains(l.index())) drill(p, f, k);
            else if (as >= 4 && TOWERS.contains(l.index())) continue;
            else if (OPEN.contains(l.index()) && !TOWERS.contains(l.index())) CityBuilder.garden(p, f, k, seed + l.index(), false);
            else CityBuilder.house(p, f, k, l.front() ? 2 : 1, false, true, seed + l.index() * 7);
        }
        List<int[]> doors = CityGrid.LOTS.stream().filter(l -> !OPEN.contains(l.index()) || as < 4 && TOWERS.contains(l.index())).map(CityBuilder::doorOf).toList();
        for (int[] l : CityGrid.lamps()) if (Math.max(Math.abs(l[0]), Math.abs(l[1])) < CityGrid.INNER_STREET) CityBuilder.lamp(p, k, l[0], l[1], doors);
        for (Yard y : yards(as)) CityWards.build(p, k, y.kind(), y.x0(), y.z0(), y.turn(), 2, seed + y.x0() * 5 + y.z0() * 3);
        for (int s : new int[] {-1, 1}) {
            for (int d = -4; d <= 52; d += 14) CityBuilder.lamp(p, k, s * (LANE + LANE_HALF + 1), d);
            CityBuilder.lamp(p, k, s * (CityGrid.AVENUE + 1), 30);
            CityBuilder.lamp(p, k, s * (CityGrid.AVENUE + 1), 50);
            muster(p, k, s * 23, 54);
            well(p, k, s * 14, 32);
        }
        paddock(p, k, 54, -26, seed);
        for (int[] t : new int[][] {{40, -24}, {50, -8}, {-46, -4}, {-24, -22}, {24, -24}, {-57, 0}, {-27, 44}, {44, 52}}) CityBuilder.tree(p, k, t[0], 1, t[1], 4 + Math.floorMod(seed + t[0], 2), seed + t[1]);
        wall(p, k);
    }

    /** The great hall with a tower at each corner, the two at the back the taller. */
    private static void keep(CityBuilder.Plan p, CityKit k, int seed) {
        GreatHall.build(p, k, 0, 0, HALL_FRONT, seed);
        for (int x : new int[] {-14, 14}) {
            BigCityBuilder.tower(p, k, x, HALL_FRONT - GreatHall.DEEP + 4, 0, 30);
            BigCityBuilder.tower(p, k, x, HALL_FRONT - 3, 0, 25);
        }
    }

    /** Its ground, as far out as the wall's towers and a ditch reach. Beyond that the land is left as it lies. */
    private static void ground(CityBuilder.Plan p, CityKit k, int as) {
        CityKit.Mix street = k.street(CitySize.TOWN);
        for (int x = -HALF; x <= HALF; x++)
            for (int z = -HALF; z <= HALF; z++) {
                int far = out(x, z);
                if (far > HALF - RING) continue;
                int side = Math.abs(Math.abs(x) - LANE);
                boolean court = Math.abs(x) <= CityGrid.INNER_STREET + 2 && z >= CityGrid.HALL_Z0 - 2 && z <= CityGrid.INNER_STREET + 2 || as >= 4 && keepAt(x, z);
                boolean way = z > 0 && Math.abs(x) <= CityGrid.AVENUE, walls = far >= -3 && far < 0;
                boolean lane = side <= LANE_HALF && z >= -12 && z <= 56 || Math.abs(z - 21) <= LANE_HALF && Math.abs(x) <= LANE;
                boolean wall = far >= 0 && far <= 2;
                // Trodden bare beside the ways, and here and there all over: hundreds live here.
                double off = Math.min(side - LANE_HALF, z > 0 ? Math.abs(x) - CityGrid.AVENUE : 99);
                boolean bare = far < 0 && CampPlan.h(x >> 1, 0, z >> 1, 17) * 0.6 + CampPlan.h(x, 1, z, 18) * 0.4 < 0.52 - 0.05 * off;
                p.set(x, 0, z, way || lane || walls || court ? street.at(x, 0, z) : wall ? k.ground().at(x, 0, z) : bare ? "coarse_dirt" : "grass_block");
            }
    }

    /** The wall along every side of the outline, with a tower at each corner; the gatehouse in the attacked side, and the inner gate behind it. */
    private static void wall(CityBuilder.Plan p, CityKit k) {
        CityWards.Box root = new CityWards.Box(p, k, 0, 0, 1, 0, 0, 1, 0);
        for (int i = CORNERS.length - 1; i >= 0; i--) { // the attacked side last, so its corners are its own
            int[] a = CORNERS[i], b = CORNERS[(i + 1) % CORNERS.length];
            int len = Math.abs(b[0] - a[0]) + Math.abs(b[1] - a[1]);
            // The outside is to the right going round: south of a side that runs east.
            int turn = b[0] > a[0] ? 0 : b[1] < a[1] ? 3 : b[0] < a[0] ? 2 : 1;
            CityBuilder.side(root.child(Math.min(a[0], b[0]) - 2, Math.min(a[1], b[1]) - 2, len + 5, 5, turn), k, true, k.wallHeight(), len + 5, true, i == 0, between(i, len));
        }
        // Each corner tower was put up twice, once for each side: the ways out of it onto both walls are opened again.
        for (int i = 0; i < CORNERS.length; i++) for (int to : new int[] {i + 1, i + CORNERS.length - 1}) {
            int[] a = CORNERS[i], b = CORNERS[to % CORNERS.length];
            int dx = 2 * Integer.signum(b[0] - a[0]), dz = 2 * Integer.signum(b[1] - a[1]);
            for (int y = 1; y <= 2; y++) p.set(a[0] + dx, k.wallHeight() + y, a[1] + dz, "air");
        }
        // The inner gate: a second gatehouse, joined to the first by a wall on either side, so that whoever is through the outer one stands between them.
        int in = RING - INNER_GATE, w = 2 * GATE_WALLS + 1;
        for (int s : new int[] {-1, 1}) for (int z = in + 1; z <= RING - 1; z++) for (int x = GATE_WALLS - 1; x <= GATE_WALLS; x++) {
            for (int y = 1; y <= k.wallHeight(); y++) p.set(s * x, y, z, k.wallStone().at(s * x, y, z));
            if (x == GATE_WALLS && z % 2 == 0) p.set(s * x, k.wallHeight() + 1, z, k.wallStone().at(s * x, k.wallHeight() + 1, z));
        }
        CityBuilder.side(root.child(-GATE_WALLS, in - 2, w, 5, 0), k, true, k.wallHeight(), w, false, true, new int[0]);
        for (int x = -CityGrid.AVENUE; x <= CityGrid.AVENUE; x++) for (int z = in + 3; z < RING - 2; z++) p.set(x, 0, z, k.pave().at(x, 0, z));
        if (k.look() == CityKit.Look.MARTIAL) for (int x = -HALF; x <= HALF; x++) for (int z = -HALF; z <= HALF; z++) {
            int far = out(x, z);
            if (far >= 3 && far <= 4 && !(z > 0 && Math.abs(x) <= CityBuilder.BRIDGE)) p.set(x, 0, z, "air");
        }
        CityBuilder.hooks(p, k, GATE, RING, true);
        CityBuilder.hooks(p, k, GATE, in, true);
    }

    /** Half the width of the way between the two gates and the walls beside it. */
    private static final int GATE_WALLS = 6;

    /** A fenced field for the mounts, with a trough and hay, its gate toward the lane. 15 across. */
    private static void paddock(CityBuilder.Plan p, CityKit k, int x0, int z0, int seed) {
        int n = 14, in = z0 > 0 ? z0 : z0 + n;
        for (int x = x0; x <= x0 + n; x++)
            for (int z = z0; z <= z0 + n; z++) {
                if (x == x0 || x == x0 + n || z == z0 || z == z0 + n) p.set(x, 1, z, z == in && x == x0 + 7 ? k.fence() + "_gate[facing=" + (z0 > 0 ? "north" : "south") + "]" : k.fence());
                else if (CampPlan.h(x, 0, z, 23) < 0.3) p.set(x, 0, z, "coarse_dirt");
            }
        for (int i = 0; i < 3; i++) p.set(x0 + 3 + i, 1, z0 + 7, "water_cauldron[level=3]");
        p.set(x0 + 10, 1, z0 + 10, "hay_block");
        p.set(x0 + 11, 1, z0 + 10, "hay_block");
        p.set(x0 + 10, 2, z0 + 10, "hay_block");
        CityBuilder.tree(p, k, x0 + 11, 1, z0 + 4, 4, seed);
    }

    /** Bare ground where the garrison forms up before the court's gate, with a banner at each corner. */
    private static void muster(CityBuilder.Plan p, CityKit k, int cx, int cz) {
        CityKit.Mix dirt = CityKit.mix("coarse_dirt", 5, "gravel", 2);
        for (int x = cx - 9; x <= cx + 9; x++) for (int z = cz - 7; z <= cz + 7; z++) p.set(x, 0, z, dirt.at(x, 0, z));
        for (int sx : new int[] {-1, 1}) for (int sz : new int[] {-1, 1}) {
            p.set(cx + sx * 9, 1, cz + sz * 7, k.fence());
            p.set(cx + sx * 9, 2, cz + sz * 7, k.fence());
            p.set(cx + sx * 9, 3, cz + sz * 7, k.banner());
        }
    }

    /** A well under a little roof. */
    private static void well(CityBuilder.Plan p, CityKit k, int cx, int cz) {
        for (int x = -1; x <= 1; x++)
            for (int z = -1; z <= 1; z++) {
                boolean rim = x != 0 || z != 0;
                p.set(cx + x, 0, cz + z, rim ? k.ground().at(cx + x, 0, cz + z) : "water");
                if (rim) p.set(cx + x, 1, cz + z, x != 0 && z != 0 ? k.fence() : k.ground().at(cx + x, 1, cz + z));
                if (x != 0 && z != 0) for (int y = 2; y <= 3; y++) p.set(cx + x, y, cz + z, k.fence());
                p.set(cx + x, 4, cz + z, k.wood() + "_slab[type=bottom]");
            }
    }

    /** Targets on bales, posts to strike at, and a rack of arms, open to the court. */
    private static void drill(CityBuilder.Plan p, CityBuilder.Frame f, CityKit k) {
        CityKit.Mix dirt = CityKit.mix("coarse_dirt", 4, "gravel", 3);
        int n = CityGrid.LOT - 1;
        for (int x = 0; x <= n; x++) for (int z = 0; z <= n; z++) f.set(p, x, 0, z, dirt.at(f.wx(x, z), 0, f.wz(x, z)));
        for (int x : new int[] {1, 3, 5}) {
            f.set(p, x, 1, 0, "hay_block");
            f.set(p, x, 2, 0, "target");
        }
        for (int x : new int[] {1, 5}) {
            f.set(p, x, 1, 3, k.fence());
            f.set(p, x, 2, 3, "hay_block");
            f.set(p, x, 3, 3, "carved_pumpkin[facing=south]");
        }
        f.set(p, n, 1, 5, "grindstone[face=floor,facing=north]");
        f.set(p, 0, 1, 5, "barrel[facing=up]");
    }
}
