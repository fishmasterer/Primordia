package dev.primordia.core.civ;

import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.CityShape.Edge;
import dev.primordia.core.civ.CityShape.Place;
import dev.primordia.core.civ.CityShape.Rect;
import dev.primordia.core.tribe.CampPlan;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

/**
 * A big rival city, block by block, on a {@link CityShape} (docs/big-cities.md). Today's city inside its wall street is
 * the old town in the middle, with its square, Hall and wards; round it the ground is cut into uneven blocks of
 * houses, trades and yards by the city's seed, with a few great open places, a wall along the outline and a keep.
 *
 * <p>Blocks are as in {@link CityBuilder}: y 0 is the ground layer at the square's level. Pure: nothing here knows the
 * world. The same shape, kit and seed always give the same blocks.
 */
public final class BigCityBuilder {
    /** The outer wall's walk, above the ground. */
    public static final int WALL_HEIGHT = 9;
    /** The second gate stands this far behind the first. */
    public static final int SECOND_GATE = 12;
    /** The weak stretch on each side of the gate: from and to, along the wall. */
    public static final int WEAK_FROM = 24, WEAK_TO = 34;

    private static final int LANE = 3, STREET = 2, WALL_STREET = 6, MIN_BLOCK = 14, TOWER_GAP = 32;

    private final CityShape shape;
    private final CityKit k;
    private final int seed;
    /** How the plan is turned in the world; the old town isn't, so its lots and wards are where every city has them. */
    private final int turn;
    /** Whether the plan's quay or drop is there; without it the wall goes all the way round. */
    private final boolean open;
    /** The plan's version it is drawn as ({@link RivalCityLayout#BIG_PLAN_VERSION}): before 3 plans weren't gone over, before 4 a keep had a city's Hall in it, and before 5 its rise was hollow. */
    private final int as;
    private final Random random;
    private CityBuilder.Plan p;
    /** Whether a player's town lays it, paved as its square is. */
    private boolean ofTown;
    private final Rect all;
    /** How far in from the outline each spot is, 1 at the very edge, 0 outside; and what already has something on it. */
    private final int[][] depth;
    private final boolean[][] taken;
    /** Ground the blocks of houses are cut round. */
    private final List<Rect> kept = new ArrayList<>();
    /** Each thing that is built whole or not at all, for {@link #stage}. */
    private final List<Thing> things = new ArrayList<>();

    /**
     * One such thing: how far it may reach, the ground that is all its own, and every block it is made of, with an awning
     * over the street or a tree's leaves over somebody's roof.
     */
    private record Thing(Rect reach, Rect ground, Set<Long> blocks) {}

    /** Builds a thing and keeps note of what it is made of. */
    private void thing(Rect reach, Rect ground, Runnable build) {
        Set<Long> blocks = new HashSet<>();
        p.noted.add(blocks);
        build.run();
        p.noted.removeLast();
        things.add(new Thing(reach, ground, blocks));
    }

    private BigCityBuilder(CityShape shape, CityKit k, int seed, boolean open, int turn, int as) {
        this.as = as;
        this.shape = shape;
        this.turn = turn;
        this.k = k;
        this.seed = seed;
        this.open = open;
        this.random = new Random(seed);
        this.all = shape.bounds();
        this.p = new CityBuilder.Plan(Math.max(Math.max(-all.x0(), all.x1()), Math.max(-all.z0(), all.z1())));
        this.depth = new int[all.x1() - all.x0() + 1][all.z1() - all.z0() + 1];
        this.taken = new boolean[depth.length][depth[0].length];
        measure();
    }

    /** The whole city. */
    public static CityBuilder.Plan build(CityShape shape, CityKit k, int seed) {
        CityBuilder.Plan p = new BigCityBuilder(shape, k, seed, true, 0, RivalCityLayout.BIG_PLAN_VERSION).build();
        tidy(p, k);
        return LowCity.dress(p, k);
    }

    /** The old town comes tidied, as a square city is, and stays the same as one. */
    private static void tidy(CityBuilder.Plan p, CityKit k) {
        PlanTidy.tidy(p, k, (x, z) -> Math.max(Math.abs(x), Math.abs(z)) > CityShape.OLD_TOWN);
        // The old town was put right as it was drawn, before its neighbours stood round it.
        PlanTidy.windows(p, (x, z) -> Math.max(Math.abs(x), Math.abs(z)) <= CityShape.OLD_TOWN);
    }

    /**
     * A city on its own ground at a size, turned to the world: all of its plan as a city, and before that the middle of the
     * same plan. Its streets and houses are the ones it keeps, so growing adds round them and moves none.
     */
    public static CityBuilder.Plan build(CityGround on, CityKit k, int seed, CitySize size) {
        return build(on, k, seed, size, RivalCityLayout.BIG_PLAN_VERSION);
    }

    /**
     * As a city was built when {@link RivalCityLayout#BIG_PLAN_VERSION} was {@code as}. Before 3 a tree left out of a village or a town took
     * the walls of the houses near it along, and a shop left out left its awning in the air; before 4 the keep had a city's Hall in it and no
     * {@link GreatHall}; before 5 there was nothing under the keep's yard, and what was gravel of it fell in. Only for mending those that stand.
     */
    public static CityBuilder.Plan build(CityGround on, CityKit k, int seed, CitySize size, int as) {
        boolean before3 = as < 3;
        BigCityBuilder b = new BigCityBuilder(on.shape().orElseThrow(), k, seed, on.open() != CityGround.Open.WALLED, on.turn(), as);
        CityBuilder.Plan p = b.build();
        if (!size.atLeast(CitySize.CITY)) p = b.stage(p, size, before3);
        if (!before3) tidy(p, k);
        LowCity.dress(p, k);
        if (on.turn() == 0) return p;
        CityBuilder.Plan out = new CityBuilder.Plan(p.half);
        p.forEach((x, y, z, s) -> {
            int[] at = CityGround.turned(x, z, on.turn());
            out.set(at[0], y, at[1], CityBuilder.turn(s, on.turn()));
        });
        return out;
    }

    /** Where a village's fence stands, and the inner face of a town's palisade. */
    public static final int FENCE = CityGround.VILLAGE - 2, PALISADE = CityGround.TOWN - 5;

    /** The middle of the whole plan inside a fence or a palisade, with a gate on each side. What its edge would cut in two is left out. */
    private CityBuilder.Plan stage(CityBuilder.Plan whole, CitySize size, boolean before3) {
        boolean village = size == CitySize.VILLAGE;
        int half = village ? CityGround.VILLAGE : CityGround.TOWN, ring = village ? FENCE : PALISADE, clear = village ? FENCE : PALISADE - 4, old = CityShape.OLD_TOWN;
        boolean[][] without = new boolean[2 * half + 1][2 * half + 1];
        List<Thing> out = new ArrayList<>(), in = new ArrayList<>();
        for (Thing t : things) {
            Rect r = t.reach();
            boolean inside = Math.min(r.x0(), r.z0()) > -clear && Math.max(r.x1(), r.z1()) < clear;
            boolean inWay = r.x0() <= CityGrid.VERGE && r.x1() >= -CityGrid.VERGE || r.z0() <= CityGrid.VERGE && r.z1() >= -CityGrid.VERGE;
            (inside && !inWay ? in : out).add(t);
        }
        // What stands on a market or a parade ground goes with it.
        List<Thing> places = List.copyOf(out);
        if (!before3) in.removeIf(t -> places.stream().anyMatch(o -> o.ground().has(t.ground().x0(), t.ground().z0()) && o.ground().has(t.ground().x1(), t.ground().z1())) && out.add(t));
        Set<Long> stays = new HashSet<>(), goes = new HashSet<>();
        if (!before3) {
            for (Thing t : in) stays.addAll(t.blocks());
            for (Thing t : out) goes.addAll(t.blocks());
        }
        for (Thing t : out) {
            Rect r = before3 ? t.reach() : t.ground();
            for (int x = Math.max(r.x0(), -half); x <= Math.min(r.x1(), half); x++)
                for (int z = Math.max(r.z0(), -half); z <= Math.min(r.z1(), half); z++) without[x + half][z + half] = true;
        }
        CityBuilder.Plan p = new CityBuilder.Plan(half);
        CityKit.Mix street = k.street(size);
        whole.forEach((x, y, z, b) -> {
            int far = Math.max(Math.abs(x), Math.abs(z));
            if (far > half) return;
            long key = CityBuilder.Plan.keyOf(x, y, z);
            boolean gone = !stays.contains(key) && (without[x + half][z + half] || goes.contains(key));
            boolean avenue = far > old && Math.min(Math.abs(x), Math.abs(z)) <= CityGrid.AVENUE;
            if (y == 0) p.set(x, 0, z, avenue ? street.at(x, 0, z) : far >= clear ? k.ground().at(x, 0, z) : gone ? CampPlan.h(x, 4, z, 2) < .2 ? "coarse_dirt" : "grass_block" : b);
            else if (y > 0 && far < clear && !avenue && !gone) p.set(x, y, z, b);
        });
        if (village) {
            for (int i = -ring; i <= ring; i++)
                if (Math.abs(i) > CityGrid.AVENUE)
                    for (int[] at : new int[][] {{i, ring}, {i, -ring}, {ring, i}, {-ring, i}}) p.set(at[0], 1, at[1], CampPlan.h(at[0], 1, at[1], 5) < .3 ? k.leaf() + "[persistent=true]" : k.fence());
        } else CityBuilder.wallPlan(k, CitySize.TOWN, ring).forEach((x, y, z, b) -> { if (Math.max(Math.abs(x), Math.abs(z)) >= clear) p.set(x, y, z, b); });
        return p;
    }

    private CityBuilder.Plan build() {
        ground();
        keepClear();
        oldTown();
        for (CityShape.Spot s : shape.places()) place(s);
        wall(); // before the houses, so that no door opens onto a tower
        cut(all.x0() + WALL_STREET, all.z0() + WALL_STREET, all.x1() - WALL_STREET, all.z1() - WALL_STREET);
        for (Rect s : shape.streets()) street(s);
        keep();
        LandShapes.settle(p, k);
        LandShapes.cover(p, k);
        // That went over the old town a second time, and nothing may differ there from a square city's: it is rebuilt by the piece.
        CityBuilder.Plan whole = p;
        p = new CityBuilder.Plan(whole.half);
        whole.forEach((x, y, z, b) -> { if (Math.max(Math.abs(x), Math.abs(z)) > CityShape.OLD_TOWN) p.set(x, y, z, b); });
        oldTown();
        if (k.land() != null && k.land().marsh()) marsh();
        return p;
    }

    /** On its deck: boards along the edge, and pools in the yards; the old town has its own. */
    private void marsh() {
        for (int x = all.x0(); x <= all.x1(); x++)
            for (int z = all.z0(); z <= all.z1(); z++) if (depth(x, z) > 0 && depth(x, z) <= 2) LandShapes.boards(p, k, x, z);
        LandShapes.yardPools(p, all, (x, z) -> free(x, z) && depth(x, z) > WALL_STREET && !byDoor(x, z));
        // The old town's canals run past some doors of its trades: a board lies over the water there.
        List<int[]> doors = new ArrayList<>();
        p.forEach((x, y, z, b) -> { if (y == 1 && b.contains("_door[")) doors.add(new int[] {x, z}); });
        for (int[] d : doors) for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int x = d[0] + o[0], z = d[1] + o[1];
            if (!"water".equals(p.get(x, 0, z))) continue;
            p.set(x, 0, z, k.planks());
            if ("lily_pad".equals(p.get(x, 1, z))) p.set(x, 1, z, "air");
        }
    }

    private boolean byDoor(int x, int z) {
        for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) {
            String b = p.get(x + i, 1, z + j);
            if (b != null && b.contains("_door[")) return true;
        }
        return false;
    }

    // ---- the ground -------------------------------------------------------------------------------------------------

    /** Fills {@link #depth}, one ring in at a time. */
    private void measure() {
        List<int[]> ring = new ArrayList<>();
        for (int x = all.x0(); x <= all.x1(); x++)
            for (int z = all.z0(); z <= all.z1(); z++) {
                if (!shape.has(x, z)) continue;
                boolean edge = false;
                for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) edge |= !shape.has(x + i, z + j);
                if (edge) ring.add(new int[] {x, z});
            }
        for (int d = 1; !ring.isEmpty(); d++) {
            for (int[] c : ring) depth[c[0] - all.x0()][c[1] - all.z0()] = d;
            List<int[]> next = new ArrayList<>();
            for (int[] c : ring)
                for (int i = -1; i <= 1; i++)
                    for (int j = -1; j <= 1; j++) {
                        int x = c[0] + i, z = c[1] + j;
                        if (!shape.has(x, z) || depth(x, z) != 0) continue;
                        depth[x - all.x0()][z - all.z0()] = -1; // found, and numbered with the next ring
                        next.add(new int[] {x, z});
                    }
            ring = next;
        }
    }

    private int depth(int x, int z) {
        return all.has(x, z) ? depth[x - all.x0()][z - all.z0()] : 0;
    }

    private boolean free(Rect r) {
        for (int x = r.x0(); x <= r.x1(); x++) for (int z = r.z0(); z <= r.z1(); z++) if (!free(x, z)) return false;
        return true;
    }

    private boolean free(int x, int z) {
        return all.has(x, z) && !taken[x - all.x0()][z - all.z0()];
    }

    private void take(Rect r) {
        for (int x = Math.max(r.x0(), all.x0()); x <= Math.min(r.x1(), all.x1()); x++)
            for (int z = Math.max(r.z0(), all.z0()); z <= Math.min(r.z1(), all.z1()); z++) taken[x - all.x0()][z - all.z0()] = true;
    }

    private static Rect square(int x0, int z0, int side) {
        return new Rect(x0, z0, x0 + side - 1, z0 + side - 1);
    }

    private void ground() {
        CityKit.Mix street = k.street(CitySize.CITY);
        for (int x = all.x0(); x <= all.x1(); x++)
            for (int z = all.z0(); z <= all.z1(); z++) {
                int d = depth(x, z);
                if (d <= WALL_STREET) taken[x - all.x0()][z - all.z0()] = true;
                if (d > 0) p.set(x, 0, z, (d <= 2 ? k.ground() : street).at(x, 0, z));
            }
    }

    /** Marks everything the blocks of houses must go round. */
    private void keepClear() {
        int old = CityShape.OLD_TOWN;
        kept.add(new Rect(-old, -old, old, old));
        kept.add(shape.keepGround());
        kept.add(new Rect(shape.gateX - 17, shape.gateZ - SECOND_GATE - 4, shape.gateX + 17, shape.gateZ)); // the gatehouses and their towers
        for (Rect s : shape.streets()) kept.add(s.grown(STREET));
        for (Rect r : kept) take(r);
        // The corners the outline leaves out of its rectangle, with the wall street round them.
        TreeSet<Integer> xs = new TreeSet<>(), zs = new TreeSet<>();
        for (Rect r : shape.outline()) {
            xs.add(r.x0());
            xs.add(r.x1() + 1);
            zs.add(r.z0());
            zs.add(r.z1() + 1);
        }
        for (Integer x = xs.first(), x1; (x1 = xs.higher(x)) != null; x = x1)
            for (Integer z = zs.first(), z1; (z1 = zs.higher(z)) != null; z = z1)
                if (!shape.has(x, z)) kept.add(new Rect(x, z, x1 - 1, z1 - 1).grown(WALL_STREET - LANE));
    }

    private void oldTown() {
        oldTown(as < 3 ? CityBuilder.untidy(k, CitySize.CITY, seed, java.util.Map.of()) : CityBuilder.build(k, CitySize.CITY, seed), (x, z) -> k.look()).forEach((x, y, z, b) -> {
            int[] at = CityGround.turned(x, z, 4 - turn);
            p.set(at[0], y, at[1], CityBuilder.turn(b, 4 - turn));
        });
    }

    /**
     * What a big city has of a square one in the middle, in the world's directions.
     *
     * @param looks whose look each column of it is built in
     */
    public static CityBuilder.Plan oldTown(CityBuilder.Plan square, java.util.function.BiFunction<Integer, Integer, CityKit.Look> looks) {
        CityBuilder.Plan out = new CityBuilder.Plan(CityShape.OLD_TOWN);
        square.forEach((x, y, z, b) -> {
            if (Math.max(Math.abs(x), Math.abs(z)) <= CityShape.OLD_TOWN && !CityBuilder.innerFoot(looks.apply(x, z), x, y, z)) out.set(x, y, z, b);
        });
        return out;
    }

    /** Kerbs along a street, and by turns a lamp, a tree and a barrel beside it. */
    private void street(Rect s) {
        boolean north = s.x0() == s.x1();
        int from = north ? s.z0() : s.x0(), to = north ? s.z1() : s.x1();
        for (int i = from; i <= to; i++)
            for (int side : new int[] {-STREET, STREET}) {
                int x = north ? s.x0() + side : i, z = north ? i : s.z0() + side;
                if (depth(x, z) > WALL_STREET) p.set(x, 0, z, k.kerb());
            }
        for (int i = from + 5; i < to - 4; i += 7)
            for (int side : new int[] {-STREET - 1, STREET + 1}) {
                int x = north ? s.x0() + side : i, z = north ? i : s.z0() + side;
                if (depth(x, z) < SECOND_GATE + 5 || p.get(x, 1, z) != null || doorstep(x, z)) continue;
                if (shape.streets().stream().anyMatch(o -> o.grown(STREET).has(x, z))) continue;
                switch (Math.floorMod(i / 7, 4)) {
                    case 0, 2 -> CityBuilder.lamp(p, k, x, z);
                    case 1 -> tree(x, z, 6, seed + i);
                    default -> {
                        p.set(x, 1, z, "barrel[facing=up]");
                        p.set(x, 2, z, k.potted(x + z));
                    }
                }
            }
    }

    /** Whether something stood here would be in front of a door. */
    private boolean doorstep(int x, int z) {
        for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            String b = p.get(x + d[0], 1, z + d[1]);
            if (b != null && b.contains("_door[")) return true;
        }
        return false;
    }

    private void tree(int x, int z, int height, int s) {
        thing(new Rect(x - 3, z - 3, x + 3, z + 3), new Rect(x, z, x, z), () -> {
            p.set(x, 0, z, "grass_block");
            CityBuilder.tree(p, k, x, 1, z, height, s, 2);
        });
    }

    // ---- blocks of houses ---------------------------------------------------------------------------------------------

    /** Cuts ground round everything in {@link #kept}, a lane off it, and hands what is left to {@link #split}. */
    private void cut(int x0, int z0, int x1, int z1) {
        if (x1 - x0 < 4 || z1 - z0 < 4) return;
        Rect here = new Rect(x0, z0, x1, z1);
        for (Rect r : kept) {
            if (!here.near(r, LANE)) continue;
            boolean wide = x1 - x0 > z1 - z0;
            for (int turn = 0; turn < 2; turn++, wide = !wide) {
                if (wide) {
                    if (r.x0() - LANE > x0) { cut(x0, z0, r.x0() - LANE - 1, z1); cut(r.x0(), z0, x1, z1); return; }
                    if (r.x1() + LANE < x1) { cut(r.x1() + LANE + 1, z0, x1, z1); cut(x0, z0, r.x1(), z1); return; }
                } else {
                    if (r.z0() - LANE > z0) { cut(x0, z0, x1, r.z0() - LANE - 1); cut(x0, r.z0(), x1, z1); return; }
                    if (r.z1() + LANE < z1) { cut(x0, r.z1() + LANE + 1, x1, z1); cut(x0, z0, x1, r.z1()); return; }
                }
            }
            return;
        }
        split(x0, z0, x1, z1, 0);
    }

    /** Cuts ground into blocks with streets between; not quite even, so no two streets line up for long. */
    private void split(int x0, int z0, int x1, int z1, int times) {
        int w = x1 - x0 + 1, h = z1 - z0 + 1, street = times == 0 ? LANE + 1 : LANE, len = Math.max(w, h);
        int most = len - street - MIN_BLOCK;
        if (len <= 26 || len <= 32 && Math.min(w, h) <= 16 || most < MIN_BLOCK) {
            block(new Rect(x0, z0, x1, z1));
            return;
        }
        int at = MIN_BLOCK + (int) ((0.3 + 0.4 * random.nextDouble()) * (most - MIN_BLOCK));
        at = Math.clamp(Math.round(at / 7f) * 7 + random.nextInt(2), MIN_BLOCK, most); // whole houses, and now and then an alley
        if (w > h) {
            split(x0, z0, x0 + at - 1, z1, times + 1);
            split(x0 + at + street, z0, x1, z1, times + 1);
        } else {
            split(x0, z0, x1, z0 + at - 1, times + 1);
            split(x0, z0 + at + street, x1, z1, times + 1);
        }
    }

    private void block(Rect b) {
        int w = b.x1() - b.x0() + 1, h = b.z1() - b.z0() + 1, mx = (b.x0() + b.x1()) / 2, mz = (b.z0() + b.z1()) / 2, s = random.nextInt(1000);
        int far = Math.max(Math.abs(mx), Math.abs(mz));
        Place quarter = nearest(mx, mz);
        for (int x = b.x0(); x <= b.x1(); x++) for (int z = b.z0(); z <= b.z1(); z++) if (free(x, z)) p.set(x, 0, z, "grass_block");
        boolean edge = false;
        for (int x : new int[] {b.x0(), b.x1()}) for (int z : new int[] {b.z0(), b.z1()}) edge |= depth(x, z) < 14;
        double roll = random.nextDouble();
        if (w >= CityGrid.WARD && h >= CityGrid.WARD && roll < (edge ? .55 : .3)) {
            CityWards.Kind kind = edge && random.nextDouble() < .45 ? CityWards.Kind.GARDENS : trades(quarter)[random.nextInt(3)];
            int x = random.nextBoolean() ? b.x1() - CityGrid.WARD + 1 : b.x0();
            if (free(square(x, b.z0(), CityGrid.WARD))) ward(kind, x, b.z0(), 2, 2, s);
        }
        // Houses along every street the block touches, the longer sides first; what is left over makes alleys and yards.
        for (int turn : w >= h ? new int[] {2, 0, 1, 3} : new int[] {1, 3, 2, 0}) {
            boolean alongX = turn % 2 == 0;
            int len = alongX ? w : h, n = len / CityGrid.LOT, spare = len - n * CityGrid.LOT, at = 0;
            for (int i = 0; i < n; i++) {
                int x = alongX ? b.x0() + at : turn == 1 ? b.x0() : b.x1() - CityGrid.LOT + 1;
                int z = alongX ? (turn == 2 ? b.z0() : b.z1() - CityGrid.LOT + 1) : b.z0() + at;
                if (free(square(x, z, CityGrid.LOT))) {
                    if (edge && random.nextDouble() < .16 || !opensOut(x, z, turn)) kitchenPlot(x, z, turn, s + i);
                    else house(x, z, turn, storeys(far), random.nextDouble() < (quarter == Place.MARKET ? .5 : .2), random.nextInt(10000));
                }
                int gap = spare > 0 && random.nextInt(n - i) == 0 ? 1 + random.nextInt(spare) : 0;
                at += CityGrid.LOT + gap;
                spare -= gap;
            }
        }
        yard(b, s);
    }

    /** Whether a house's door here would have a way out before it. */
    private boolean opensOut(int x0, int z0, int turn) {
        CityBuilder.Frame f = new CityBuilder.Frame(x0, z0, CityGrid.LOT, turn);
        for (int out = 0; out < 2; out++)
            for (int y = 1; y <= 2; y++) {
                String b = p.get(f.wx(3, CityGrid.LOT + out), y, f.wz(3, CityGrid.LOT + out));
                if (b != null && !b.equals("air")) return false;
            }
        return true;
    }

    /** Lower towards the wall. */
    private int storeys(int far) {
        double h = random.nextDouble();
        if (far < 55) return h < .45 ? 3 : 2;
        if (far < 100) return h < .15 ? 3 : h < .4 ? 1 : 2;
        return h < .45 ? 2 : 1;
    }

    private Place nearest(int x, int z) {
        Place best = Place.GREEN;
        double least = Double.MAX_VALUE;
        for (CityShape.Spot s : shape.places()) {
            double d = s.ground().outside(x, z);
            if (d < least) {
                least = d;
                best = s.kind();
            }
        }
        return best;
    }

    /** What works round each open place. */
    private static CityWards.Kind[] trades(Place p) {
        return switch (p) {
            case MARKET -> new CityWards.Kind[] {CityWards.Kind.WAREHOUSES, CityWards.Kind.WORKSHOP, CityWards.Kind.GRANARY};
            case TEMPLE -> new CityWards.Kind[] {CityWards.Kind.CLOISTER, CityWards.Kind.GRAVES, CityWards.Kind.GARDENS};
            case PARADE -> new CityWards.Kind[] {CityWards.Kind.BARRACKS, CityWards.Kind.WORKSHOP, CityWards.Kind.GRANARY};
            case ARENA -> new CityWards.Kind[] {CityWards.Kind.WORKSHOP, CityWards.Kind.WAREHOUSES, CityWards.Kind.BARRACKS};
            case GREEN -> new CityWards.Kind[] {CityWards.Kind.GARDENS, CityWards.Kind.GROVE, CityWards.Kind.CHAPEL};
        };
    }

    private void house(int x0, int z0, int turn, int storeys, boolean shop, int s) {
        Rect lot = square(x0, z0, CityGrid.LOT);
        thing(lot, lot, () -> CityBuilder.house(p, new CityBuilder.Frame(x0, z0, CityGrid.LOT, turn), painted(s), storeys, shop, s % 3 == 0, s));
        take(lot);
    }

    /** A Merchant's houses on no land in particular aren't all of one plaster and tile. */
    private CityKit painted(int s) {
        if (k.land() != null || k.look() != CityKit.Look.MERCHANT) return k;
        int i = Math.floorMod(s * 31, 77);
        CityKit.Mix wall = switch (i % 7) {
            case 0, 1, 2 -> k.wall();
            case 3 -> CityKit.mix("white_terracotta", 1);
            case 4 -> CityKit.mix("bricks", 6, "granite", 1);
            case 5 -> CityKit.mix("smooth_sandstone", 6, "sandstone", 1);
            default -> CityKit.mix("stripped_oak_wood", 1);
        };
        boolean wood = i % 5 == 1, slate = !wood && i % 11 == 2;
        return new CityKit(k.look(), k.hi(), k.wood(), k.ground(), wall, wood ? "dark_oak" : slate ? "deepslate_tile" : k.roof(),
                wood ? "dark_oak_planks" : slate ? "deepslate_tiles" : k.roofFull(), k.chimney(), k.jetty(), k.timber(), k.roofShape(), k.pave(), k.kerb(),
                k.square(), k.stone(), k.cap(), k.towerRoof(), k.wallStone(), k.wallHeight(), k.leaf(), k.log(), k.lamp(), k.flowers(), k.trim(), k.land());
    }

    private void kitchenPlot(int x0, int z0, int turn, int s) {
        Rect lot = square(x0, z0, CityGrid.LOT);
        thing(lot, lot, () -> CityBuilder.garden(p, new CityBuilder.Frame(x0, z0, CityGrid.LOT, turn), k, s, false));
        take(lot);
    }

    private void ward(CityWards.Kind kind, int x0, int z0, int turn, int level, int s) {
        Rect ground = square(x0, z0, CityGrid.WARD);
        thing(ground, ground, () -> CityWards.build(p, k, kind, x0, z0, turn, level, s));
        take(ground);
    }

    /** The ground no house took: a tree, stores, flowers. */
    private void yard(Rect b, int s) {
        for (int x = b.x0(); x <= b.x1(); x++)
            for (int z = b.z0(); z <= b.z1(); z++) {
                if (!free(x, z)) continue;
                double h = CampPlan.h(x, s, z, 3);
                boolean rim = x == b.x0() || x == b.x1() || z == b.z0() || z == b.z1();
                if (h < .25) p.set(x, 0, z, "coarse_dirt");
                if (p.get(x, 1, z) != null) continue;
                if (!rim && h > .93 && free(new Rect(x - 1, z - 1, x + 1, z + 1))) {
                    tree(x, z, 4, s);
                    take(new Rect(x, z, x, z));
                } else if (h > .4 && h < .46) flower(x, z);
                else if (!rim && h > .5 && h < .53) p.set(x, 1, z, "barrel[facing=up]");
                else if (!rim && h > .53 && h < .56) p.set(x, 1, z, "hay_block");
            }
    }

    private void flower(int x, int z) {
        p.set(x, 1, z, k.flowers().get((int) (CampPlan.h(x, 6, z, 0) * k.flowers().size())));
    }

    // ---- the open places ------------------------------------------------------------------------------------------------

    private void place(CityShape.Spot s) {
        Rect g = s.ground();
        kept.add(g);
        thing(g, g, () -> {
            switch (s.kind()) {
                case MARKET -> market(g);
                case TEMPLE -> temple(g);
                case PARADE -> parade(g);
                case GREEN -> green(g);
                case ARENA -> arena(g, s.front());
            }
        });
        for (int x : new int[] {g.x0(), g.x1()}) for (int z : new int[] {g.z0(), g.z1()}) if (free(x, z)) CityBuilder.lamp(p, k, x, z);
        take(g);
    }

    /** One of a Capital's places in a kit, its north-west corner at 0, 0 and open to the north. */
    static CityBuilder.Plan place(CapitalPlaces what, CityKit k) {
        BigCityBuilder b = new BigCityBuilder(CityShape.GREAT, k, 5, true, 0, RivalCityLayout.BIG_PLAN_VERSION);
        b.p = new CityBuilder.Plan(CapitalPlaces.SIDE + CityBuilder.WALLED_HALF);
        b.ofTown = true;
        Rect g = square(0, 0, CapitalPlaces.SIDE);
        switch (what) {
            case MARKET -> b.market(g);
            case PARK -> b.green(g);
            case TEMPLE -> b.temple(g);
        }
        PlanTidy.tidy(b.p, k, (x, z) -> true);
        LandShapes.cover(b.p, k);
        return b.p;
    }

    private void pave(Rect g) {
        for (int x = g.x0(); x <= g.x1(); x++) for (int z = g.z0(); z <= g.z1(); z++) p.set(x, 0, z, ofTown ? k.townSquare(x, z) : k.square().at(x, 0, z));
    }

    private void market(Rect g) {
        String[] cloth = {"white", "red", "cyan", "orange", "lime"}, wares = {"barrel[facing=up]", "hay_block", "melon", "pumpkin", "composter"};
        int middle = (g.x0() + g.x1()) / 2, fountainZ = g.z0() + 7, i = 0;
        pave(g);
        ward(CityWards.Kind.MARKET_HALL, g.x0() + 10, g.z1() - 13, 2, 3, 1);
        house(g.x0(), g.z1() - 6, 2, 3, true, 5);
        house(g.x1() - 6, g.z1() - 6, 2, 3, true, 8);
        CityWards.Box box = CityWards.Box.of(p, k, 0, 0, 1, 0);
        for (int z = g.z0() + 2; z <= g.z0() + 14; z += 5)
            for (int x = g.x0() + 2; x <= g.x1() - 4; x += 5) {
                i++;
                if (Math.abs(x + 1 - middle) < 4 && Math.abs(z - fountainZ) < 4 || random.nextDouble() < .12) continue;
                box.stall(x, 1, z, cloth[i % 5], wares[i * 3 % 5]);
            }
        fountain(middle, fountainZ, 2);
    }

    private void temple(Rect g) {
        pave(g);
        ward(CityWards.Kind.TEMPLE, g.x0() + 10, g.z1() - 13, 2, 3, 2);
        ward(CityWards.Kind.CLOISTER, g.x0(), g.z0(), 1, 2, 3);
        fountain(g.x0() + 24, g.z0() + 9, 3);
        for (int x : new int[] {g.x0() + 17, g.x1() - 2}) for (int z : new int[] {g.z0() + 2, g.z0() + 15}) tree(x, z, 4, x);
        for (int x : new int[] {g.x0() + 3, g.x1() - 3}) for (int z : new int[] {g.z1() - 3, g.z1() - 10}) tree(x, z, 4, x);
    }

    private void parade(Rect g) {
        pave(g);
        for (int x = g.x0() + 2; x <= g.x1() - 2; x++)
            for (int z = g.z0() + 2; z <= g.z0() + 17; z++)
                p.set(x, 0, z, CampPlan.h(x, 1, z, 2) < .5 ? "coarse_dirt" : CampPlan.h(x, 2, z, 2) < .5 ? "gravel" : "packed_mud");
        ward(CityWards.Kind.BARRACKS, g.x0(), g.z1() - 13, 2, 3, 4);
        ward(CityWards.Kind.DRILL, g.x1() - 13, g.z1() - 13, 2, 3, 4);
        for (int x = g.x0() + 4; x <= g.x1() - 4; x += 5) {
            p.set(x, 1, g.z0() + 4, k.fence());
            p.set(x, 2, g.z0() + 4, "target");
        }
        for (int x : new int[] {g.x0() + 1, g.x1() - 1})
            for (int z = g.z0() + 1; z <= g.z0() + 18; z += 4) {
                for (int y = 1; y < 5; y++) p.set(x, y, z, k.fence());
                p.set(x, 5, z, k.banner());
            }
    }

    /** A pond with a path round it, and trees. */
    private void green(Rect g) {
        int mx = (g.x0() + g.x1()) / 2, mz = (g.z0() + g.z1()) / 2;
        for (int x = g.x0(); x <= g.x1(); x++)
            for (int z = g.z0(); z <= g.z1(); z++) {
                double d = Math.hypot((x - mx) / 1.3, z - mz) + CampPlan.h(x, 3, z, 1) * .8;
                boolean path = Math.abs(Math.hypot(x - mx, z - mz) - 12.5) < 1.2 || d > 9 && Math.min(Math.abs(x - mx), Math.abs(z - mz)) < 2;
                p.set(x, 0, z, d < 6 ? "water" : d < 7 ? "sand" : path ? "dirt_path" : "grass_block");
                if (d >= 7.5 && !path && CampPlan.h(x, 8, z, 4) < .13) flower(x, z);
            }
        for (int[] t : new int[][] {{3, 3}, {9, 2}, {25, 3}, {30, 7}, {2, 11}, {3, 24}, {8, 30}, {24, 30}, {30, 25}, {31, 13}, {2, 30}, {30, 31}})
            tree(Math.min(g.x0() + t[0], g.x1() - 2), Math.min(g.z0() + t[1], g.z1() - 2), 5, t[0]);
        for (int[] l : new int[][] {{6, 16}, {27, 17}, {16, 27}}) CityBuilder.lamp(p, k, g.x0() + l[0], g.z0() + l[1]);
    }

    /** The colosseum's ground: an oval of sand until that is built. */
    /** The colosseum: its own ground is this one's exactly, and what it leaves open is paved. */
    private void arena(Rect g, int front) {
        pave(g);
        new Colosseum(g.x1() - g.x0() + 1, g.z1() - g.z0() + 1, front).build(k, (x, y, z, b) -> p.set(g.x0() + x, y, g.z0() + z, b));
    }

    private void fountain(int cx, int cz, int r) {
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) == r) p.set(cx + x, 1, cz + z, k.trim() + "_slab[type=bottom]");
                else p.set(cx + x, 0, cz + z, "water");
            }
        for (int y = 1; y <= 3; y++) p.set(cx, y, cz, k.stone().at(cx, y, cz));
        p.set(cx, 4, cz, "sea_lantern");
    }

    // ---- the edge -------------------------------------------------------------------------------------------------------

    /** Whether the outer wall here is one of the two stretches a siege can break. */
    public static boolean weak(CityShape shape, int x, int z) {
        int along = Math.abs(x - shape.gateX);
        return z >= shape.gateZ - 2 && along >= WEAK_FROM && along <= WEAK_TO;
    }

    /** How far in from a plan's edge each spot of its rectangle is, 1 at the very edge, 0 outside. */
    public static int[][] depths(CityShape shape) {
        return new BigCityBuilder(shape, null, 0, true, 0, RivalCityLayout.BIG_PLAN_VERSION).depth;
    }

    /** The middles of the towers along a plan's wall, those beside the great gate first. */
    public static List<int[]> towers(CityShape shape, boolean open) {
        return new BigCityBuilder(shape, null, 0, open, 0, RivalCityLayout.BIG_PLAN_VERSION).towers();
    }

    private void wall() {
        for (int x = all.x0(); x <= all.x1(); x++)
            for (int z = all.z0(); z <= all.z1(); z++) {
                int d = depth(x, z);
                if (d < 1 || d > 4) continue;
                switch (edgeBy(x, z)) {
                    case QUAY -> quay(x, z, d);
                    case DROP -> parapet(x, z, d);
                    case WALL -> rampart(x, z, d);
                }
            }
        for (int[] t : towers()) tower(t[0], t[1], 0, WALL_HEIGHT + 6);
        // The great gate, a walled passage, and the second gate.
        for (int i = 0; i <= SECOND_GATE; i++)
            for (int side : new int[] {-6, -5, 5, 6})
                for (int y = 0; y <= WALL_HEIGHT; y++) p.set(shape.gateX + side, y, shape.gateZ - 2 - i, k.wallStone().at(side, y, i));
        for (int back : new int[] {0, SECOND_GATE}) {
            gate(0, shape.gateX, shape.gateZ - 2 - back);
            // What works its bars, where every gate has it.
            CityBuilder.Plan hooks = new CityBuilder.Plan(HOOKS + 4);
            CityBuilder.hooks(hooks, k, 0, HOOKS, true);
            hooks.forEach((x, y, z, b) -> p.set(shape.gateX + x, y, shape.gateZ - 2 - back + z - HOOKS, b));
        }
        for (CityShape.SideGate g : shape.sideGates()) gate(g.east() ? 3 : 1, g.x(), g.z());
    }

    /** A wall ring to set a gate's winch and lever on before they are moved to where the gate is. */
    private static final int HOOKS = 8;

    private List<int[]> towers() {
        List<int[]> corners = new ArrayList<>(), inward = new ArrayList<>(), walk = new ArrayList<>();
        for (int x = all.x0(); x <= all.x1(); x++)
            for (int z = all.z0(); z <= all.z1(); z++) {
                int d = depth(x, z);
                if (d == 1) corner(x, z, corners, inward);
                else if (d == 3 && edgeBy(x, z) == Edge.WALL) walk.add(new int[] {x, z});
            }
        List<int[]> towers = new ArrayList<>();
        for (int side : new int[] {-14, 14}) towers.add(new int[] {shape.gateX + side, shape.gateZ - 2});
        corners.addAll(inward);
        for (int[] c : corners) if (clear(towers, c, 11) && !bySideGate(c, 10)) towers.add(c);
        for (int[] c : walk) {
            boolean front = c[1] > shape.gateZ - 8 && Math.abs(c[0] - shape.gateX) < WEAK_TO + 4;
            if (!front && !bySideGate(c, 16) && clear(towers, c, TOWER_GAP)) towers.add(c);
        }
        return towers;
    }

    /** Adds the middle of a corner's tower, in from an outward corner and on an inward one. */
    private void corner(int x, int z, List<int[]> to, List<int[]> inward) {
        boolean e = !shape.has(x + 1, z), w = !shape.has(x - 1, z), n = !shape.has(x, z - 1), s = !shape.has(x, z + 1);
        if ((e || w) && (n || s)) to.add(new int[] {x + (e ? -2 : 2), z + (s ? -2 : 2)});
        else if (!e && !w && !n && !s) inward.add(new int[] {x, z});
    }

    private static boolean clear(List<int[]> of, int[] c, int gap) {
        return of.stream().noneMatch(o -> Math.hypot(o[0] - c[0], o[1] - c[1]) < gap);
    }

    private boolean bySideGate(int[] c, int gap) {
        return shape.sideGates().stream().anyMatch(g -> Math.hypot(g.x() - c[0], g.z() - c[1]) < gap);
    }

    private Edge edgeBy(int x, int z) {
        for (int d = 1; d <= 4; d++)
            for (int[] o : new int[][] {{d, 0}, {-d, 0}, {0, d}, {0, -d}})
                if (!shape.has(x + o[0], z + o[1])) return open ? shape.edgeTowards(x + o[0], z + o[1]) : Edge.WALL;
        return Edge.WALL;
    }

    private void rampart(int x, int z, int d) {
        if (d == 4) return;
        if (d == 3) {
            p.set(x, WALL_HEIGHT, z, k.wood() + "_slab[type=top]");
            return;
        }
        CityKit.Mix s = weak(shape, x, z) ? CityKit.mix("mossy_cobblestone", 5, "cobblestone", 3, "coarse_dirt", 2) : k.wallStone();
        for (int y = 1; y <= WALL_HEIGHT; y++) p.set(x, y, z, s.at(x, y, z));
        if (d == 1) {
            p.set(x, WALL_HEIGHT + 1, z, k.wallStone().at(x, 0, z));
            if ((x + z) % 2 == 0) p.set(x, WALL_HEIGHT + 2, z, k.wallStone().at(x, 1, z));
        } else if ((x + z) % 9 == 0) p.set(x, WALL_HEIGHT + 1, z, "torch");
    }

    /** A planked quay with lanterns, stores and a jetty every so often. */
    private void quay(int x, int z, int d) {
        p.set(x, 0, z, d <= 2 ? k.stone().at(x, 0, z) : k.planks());
        if (d == 4 && Math.floorMod(x * 7 + z, 11) == 0) p.set(x, 1, z, "barrel[facing=up]");
        if (d != 1) return;
        if (Math.floorMod(z, 34) < 4) for (int i = 1; i <= JETTY; i++) p.set(x - i, 0, z, k.planks());
        else if (Math.floorMod(x + z, 8) == 0) {
            p.set(x, 1, z, k.fence());
            p.set(x, 2, z, "lantern");
        }
    }

    /** How far a quay's jetties reach over the water, always to the west. */
    public static final int JETTY = 14;

    private void parapet(int x, int z, int d) {
        if (d != 1) return;
        p.set(x, 1, z, k.wallStone().at(x, 1, z));
        if ((x + z) % 2 == 0) p.set(x, 2, z, k.wallStone().at(x, 2, z));
    }

    /** A gatehouse from {@link CityBuilder}'s wall, its passage's middle here, turned as a {@link CityBuilder.Frame} is. */
    private void gate(int turn, int gx, int gz) {
        CityBuilder.Plan side = new CityBuilder.Plan(16);
        CityBuilder.side(CityWards.Box.of(side, k, 0, 0, 1, 0).child(-10, -2, 21, 5, 0), k, true, WALL_HEIGHT, 21, false);
        side.forEach((x, y, z, b) -> {
            if (Math.abs(x) > 6) return;
            int wx = turn == 0 ? x : turn == 1 ? -z : z, wz = turn == 0 ? z : turn == 1 ? x : -x;
            p.set(gx + wx, y, gz + wz, CityBuilder.turn(b, turn));
        });
    }

    private void tower(int cx, int cz, int base, int top) {
        tower(p, k, cx, cz, base, top);
    }

    static void tower(CityBuilder.Plan p, CityKit k, int cx, int cz, int base, int top) {
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++) {
                boolean ex = Math.abs(x) == 3, ez = Math.abs(z) == 3;
                if (ex && ez) continue;
                for (int y = 1; y <= top; y++)
                    p.set(cx + x, base + y, cz + z, ex || ez ? y % 5 == 3 && (x == 0 || z == 0) ? "iron_bars" : k.wallStone().at(cx + x, y, cz + z)
                            : y == top ? k.floor() : "air");
            }
        CityWards.Box box = CityWards.Box.of(p, k, 0, 0, 1, 0);
        box.crenel(cx - 3, cx + 3, cz - 3, cz + 3, base + top, k.wallStone(), k.floor());
        if (CityBuilder.towerTop(k)) {
            for (int x : new int[] {-3, 3}) for (int z : new int[] {-3, 3}) for (int y = 1; y <= 3; y++) p.set(cx + x, base + top + y, cz + z, k.wallStone().at(x, y, z));
            box.hip(cx - 4, cx + 4, cz - 4, cz + 4, base + top + 4, "lightning_rod");
        } else {
            for (int y = 1; y <= 2; y++) p.set(cx - 2, base + top + y, cz - 2, k.fence()); // out of the way of whoever stands up here
            p.set(cx - 2, base + top + 3, cz - 2, k.banner());
        }
    }

    // ---- the keep -------------------------------------------------------------------------------------------------------

    /** The keep on its rise: a bank, a stair up from the town, a wall of its own, the lord's hall and four towers. */
    private void keep() {
        thing(shape.keepGround(), shape.keepGround(), this::buildKeep);
    }

    /** How far before the middle of the keep the front of its great hall stands. */
    static final int HALL_FRONT = 9;
    /** Half the width of the way across its yard, as wide as its gate. */
    private static final int WAY = 2;

    private void buildKeep() {
        int cx = shape.keepX, cz = shape.keepZ, rise = shape.keepRise, r = CityShape.KEEP;
        CityKit.Mix s = k.wallStone();
        for (int x = -r - 3; x <= r + 3; x++)
            for (int z = -r; z <= r + 3; z++) {
                int out = Math.max(Math.max(Math.abs(x) - r, 0), Math.max(z - r, 0));
                int top = out == 0 ? rise : rise - 3 * out - (int) (CampPlan.h(cx + x, 3, cz + z, 1) * 2);
                boolean rim = Math.abs(x) >= r - 1 || Math.abs(z) >= r - 1;
                for (int y = 0; y <= top; y++) {
                    boolean inside = out == 0 && y < top && !rim;
                    if (inside && as < 5) continue; // it was hollow, and gravel in the yard fell in
                    String b = out > 0 ? y == top ? "grass_block" : "stone" : inside ? "stone" : (y == top ? k.square().at(cx + x, 0, cz + z) : s.at(cx + x, y, cz + z));
                    p.set(cx + x, y, cz + z, b);
                }
            }
        // A way with a kerb, in the stone its houses stand on (a street may have gravel or grass in it), from the gate to the great hall's door.
        if (as >= 5) for (int z = HALL_FRONT + 1; z <= r; z++) for (int x = -WAY - 1; x <= WAY + 1; x++)
            p.set(cx + x, rise, cz + z, Math.abs(x) > WAY ? k.townKerb() : k.ground().at(cx + x, 0, cz + z));
        CityBuilder.Plan wall = new CityBuilder.Plan(r + 1), hall = new CityBuilder.Plan(r + 1);
        int len = 2 * r + 1, in = r - 4;
        CityWards.Box root = CityWards.Box.of(wall, k, 0, 0, 1, 0);
        int[][] corner = {{-r, in}, {-r, -r}, {-r, -r}, {in, -r}};
        for (int i = 0; i < 4; i++) CityBuilder.side(root.child(corner[i][0], corner[i][1], len, 5, i), k, true, STOREY, len, false);
        wall.forEach((x, y, z, b) -> { if (y > 0) p.set(cx + x, rise + y, cz + z, b); });
        // Only the side to the town keeps its gateway.
        for (int y = 1; y <= STOREY; y++)
            for (int i = -2; i <= 2; i++)
                for (int w = r - 2; w <= r - 1; w++) {
                    p.set(cx + i, rise + y, cz - w, s.at(i, y, w));
                    p.set(cx + w, rise + y, cz + i, s.at(i, y, w));
                    p.set(cx - w, rise + y, cz + i, s.at(i, y, w));
                }
        if (as < 4) {
            CityBuilder.hall(hall, k, 4, seed);
            hall.forEach((x, y, z, b) -> p.set(cx + x, rise + y, cz + z + 9, b));
        } else GreatHall.build(p, k, cx, rise, cz + HALL_FRONT, seed);
        for (int x : as < 4 ? new int[] {-12, 12} : new int[] {-14, 14}) {
            tower(cx + x, cz + (as < 4 ? -10 : HALL_FRONT - GreatHall.DEEP + 4), rise, 30);
            tower(cx + x, cz + (as < 4 ? 1 : HALL_FRONT - 3), rise, 25);
        }
        for (int x : new int[] {-14, 14})
            for (int z : as < 4 ? new int[] {9, 15} : new int[] {15}) {
                int y = rise + 1;
                for (String b : k.lampColumn()) p.set(cx + x, y++, cz + z, b);
            }
        if (as < 4) p.set(cx, rise + 1, cz + 8, "bell[attachment=floor]"); // the great hall has its own
        stair(cx, cz + r + 1, rise);
        for (int x = -2; x <= 2; x++) for (int y = rise + 1; y <= rise + STOREY; y++) for (int z = r - 4; z <= r + 1; z++) p.set(cx + x, y, cz + z, "air");
    }

    private static final int STOREY = CityBuilder.STOREY;

    /** A stair seven wide between low walls, from the ground up north to the keep's gate. */
    private void stair(int cx, int topZ, int rise) {
        CityKit.Mix s = k.wallStone();
        for (int i = 0; i < rise; i++) {
            int z = topZ + rise - i - 1;
            for (int x = -4; x <= 4; x++) {
                boolean side = Math.abs(x) == 4;
                for (int y = 0; y <= i; y++) p.set(cx + x, y, z, s.at(cx + x, y, z));
                for (int y = i + 1; y <= rise + 4; y++) if (p.get(cx + x, y, z) != null) p.set(cx + x, y, z, "air");
                p.set(cx + x, i + 1, z, side ? s.at(cx + x, i, z) : CityWards.st(k.trim(), "north", false));
                if (side && i % 3 == 0) p.set(cx + x, i + 2, z, "lantern");
            }
        }
    }
}
