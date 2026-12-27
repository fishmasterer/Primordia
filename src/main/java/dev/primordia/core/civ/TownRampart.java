package dev.primordia.core.civ;

import dev.primordia.core.tribe.CampPlan;

import java.util.Arrays;

/**
 * The shape of your own town's edge. {@link #flat} draws it for level ground: a village's low stone and hedge edge with
 * a lych gate over each lane, a town's palisade on a stone footing with timber-topped towers, a city's stone wall.
 * {@link #fitted} sets it on the land: the towers and gates each stand level, and between them the wall goes up and
 * down with the ground a block at a time on a footing of its own stone. Nothing is cut away but the gateways, and no
 * bank of dirt is thrown up. A rival's city stands on ground graded flat for it and keeps {@link CityBuilder}'s wall,
 * which its siege is measured by.
 *
 * <p>Offsets are from the Hall and heights from its ground layer (y 0). How far out a size's wall stands is
 * {@link TownWall#ring}, and nothing here but that says so: a bigger size gets a bigger wall.
 */
public final class TownRampart {
    private TownRampart() {}

    /** The lie of the land: the height of the ground's top block at an offset, from the Hall's. */
    public interface Land {
        int at(int x, int z);
    }

    /** The deepest footing: where the ground falls away faster than this the wall drops with it, against the cliff. */
    public static final int MAX_FOOTING = 12;
    /** How far a gate's steps reach out of it at most. */
    static final int APRON = 8;
    /** Blocks from the middle of a gate, or a tower, that stand level with it. */
    static final int GATE_HALF = 5, STALL_GATE_HALF = 8, LANE_HALF = 4, TOWER_HALF = 3;
    private static final int BAY = 6;

    // ---- the drawing, on level ground ---------------------------------------------------------------------------

    public static CityBuilder.Plan flat(CityKit k, CitySize size) {
        CityBuilder.Plan p = size == CitySize.VILLAGE ? village(k)
                : CityBuilder.stoneWall(k, size) ? CityBuilder.wallPlan(k, size, TownWall.ring(size)) : palisade(k, size);
        LandShapes.cover(p, k);
        return p;
    }

    /** A low wall of field stone with a hedge and rails on it, lantern posts, and a gate of posts and a beam on each lane. */
    private static CityBuilder.Plan village(CityKit k) {
        int r = CityBuilder.VILLAGE_HALF, gate = CityGrid.AVENUE + 1;
        CityBuilder.Plan p = new CityBuilder.Plan(r + 1);
        CityBuilder.ring(r, (x, z) -> {
            int along = Math.min(Math.abs(x), Math.abs(z));
            if (along < gate) return;
            boolean corner = along == r;
            if (along == gate) {
                p.set(x, 1, z, k.stone().at(x, 1, z));
                for (int y = 2; y <= 4; y++) p.set(x, y, z, k.post() + "[axis=y]");
                return;
            }
            p.set(x, 1, z, k.stone().at(x, 1, z));
            if (corner || (along - gate) % BAY == 0) {
                p.set(x, 2, z, k.post() + "[axis=y]");
                p.set(x, 3, z, k.look() == CityKit.Look.HERMIT ? "soul_lantern" : "lantern");
            } else p.set(x, 2, z, CampPlan.h(x, 2, z, 5) < 0.55 ? k.leaf() + "[persistent=true]" : k.fence());
        });
        for (int t = 0; t < 4; t++) {
            int[] o = CityBuilder.out(t);
            String axis = o[0] == 0 ? "x" : "z";
            for (int a = -gate - 1; a <= gate + 1; a++) {
                int x = o[0] * r + (o[0] == 0 ? a : 0), z = o[1] * r + (o[1] == 0 ? a : 0);
                p.set(x, 5, z, k.post() + "[axis=" + axis + "]");
                for (int side : new int[] {-1, 1})
                    p.set(x + o[0] * side, 5, z + o[1] * side, k.roofStair(CityBuilder.direction(-o[0] * side, -o[1] * side), false));
                p.set(x, 6, z, k.roofSlab());
                if (Math.abs(a) == gate - 1) p.set(x, 4, z, "lantern[hanging=true]");
            }
        }
        return p;
    }

    /** A town's palisade: a stone footing, close-set logs with a broken top, a strong post every few blocks, a walk behind. */
    private static CityBuilder.Plan palisade(CityKit k, CitySize size) {
        int ring = TownWall.ring(size), half = ring + 2, len = 2 * half + 1, at = ring - 2;
        CityBuilder.Plan p = new CityBuilder.Plan(TownWall.half(ring));
        CityWards.Box root = new CityWards.Box(p, k, 0, 0, 1, 0, 0, 1, 0);
        int[][] outer = {{-half, at}, {-half, -half}, {-half, -half}, {at, -half}};
        // The walls first, so a corner's tower is whole whichever side it is drawn from; the gates come with each side.
        for (int t = 0; t < 4; t++) curtain(root.child(outer[t][0], outer[t][1], len, 5, t), k, len);
        for (int t = 0; t < 4; t++) {
            CityWards.Box b = root.child(outer[t][0], outer[t][1], len, 5, t);
            tower(b, k, 0);
            gate(b, k, size, len / 2);
        }
        if (k.look() == CityKit.Look.BUILDER) {
            CityBuilder.Plan whole = CityBuilder.wallPlan(k, size, ring);
            whole.forEach((x, y, z, b) -> { if (Math.max(Math.abs(x), Math.abs(z)) < CityGrid.WARDS_OUT + 1) p.set(x, y, z, b); });
        }
        for (int dir = 0; dir < 4; dir++) CityBuilder.hooks(p, k, dir, ring, false);
        return p;
    }

    private static void curtain(CityWards.Box b, CityKit k, int len) {
        int mid = len / 2;
        String log = k.post() + "[axis=y]";
        for (int x = 5; x < len - 5; x++) {
            int along = Math.abs(x - mid);
            if (along <= 4) continue;
            boolean strong = (along - 4) % BAY == 0;
            int wx = b.wx(x, 3), wz = b.wz(x, 3);
            boolean high = CampPlan.h(wx, 2, wz, 9) < 0.4;
            b.set(x, 1, 3, k.stone());
            for (int y = 2; y <= 4; y++) if (y == 2 && high) b.set(x, y, 3, k.stone()); else b.set(x, y, 3, log);
            b.set(x, 3, 2, k.wood() + "_slab[type=top]");
            if (strong) {
                b.set(x, 5, 3, log);
                b.set(x, 6, 3, k.roof() + "_slab[type=bottom]");
                b.set(x, 1, 4, k.stone());
                b.set(x, 2, 4, CityWards.st(k.cap(), "north", false));
                b.set(x, 1, 2, k.fence());
                b.set(x, 2, 2, k.fence());
                if ((along - 4) % (2 * BAY) == 0) b.set(x, 5, 4, k.hi() + "_wall_banner[facing=south]");
                else b.set(x, 4, 2, "lantern");
            } else if (along % 2 == 0) b.set(x, 5, 3, log);
            else b.set(x, 5, 3, k.wood() + "_slab[type=bottom]");
        }
    }

    /** A corner tower on the 5 x 5 at local {@code a}: a stone foot with a door, a timber room, an open gallery under a roof. */
    private static void tower(CityWards.Box b, CityKit k, int a) {
        int c = a + 4;
        String log = k.post() + "[axis=y]";
        for (int x = a; x <= c; x++)
            for (int z = 0; z <= 4; z++) {
                boolean edge = x == a || x == c || z == 0 || z == 4, corner = (x == a || x == c) && (z == 0 || z == 4);
                for (int y = 1; y <= 6; y++)
                    if (!edge) b.set(x, y, z, "air");
                    else if (y <= 3) b.set(x, y, z, k.stone());
                    else if (corner) b.set(x, y, z, log);
                    else b.set(x, y, z, k.planks());
                b.set(x, 7, z, k.planks());
                if (corner) for (int y = 8; y <= 10; y++) b.set(x, y, z, log);
                else if (edge) b.set(x, 8, z, k.fence());
            }
        for (int x = a - 1; x <= c + 1; x++)
            for (int z = -1; z <= 5; z++)
                if (x == a - 1 || x == c + 1 || z == -1 || z == 5)
                    b.set(x, 7, z, k.wood() + "_slab[type=top]");
        for (int[] xz : new int[][] {{a + 2, 0}, {a + 2, 4}, {a, 2}, {c, 2}}) b.set(xz[0], 5, xz[1], k.fence());
        b.hip(a - 1, c + 1, -1, 5, 11, null);
        b.set(a + 3, 8, 1, k.look() == CityKit.Look.MARTIAL ? "campfire" : "lantern");
        // In from the street, up the ladder to the gallery, and out on the walk on both sides.
        for (int y = 1; y <= 2; y++) b.set(a + 2, y, 0, "air");
        for (int y = 1; y <= 7; y++) b.set(a + 1, y, 1, "ladder[facing=south]");
        for (int y = 4; y <= 5; y++) {
            b.set(c, y, 2, "air");
            b.set(a + 2, y, 0, "air");
        }
        b.set(a + 2, 3, 1, k.wood() + "_slab[type=top]");
        b.set(a + 2, 3, 2, k.wood() + "_slab[type=top]");
        b.set(a + 3, 3, 2, k.wood() + "_slab[type=top]");
    }

    /** A gate: two square turrets with stone feet, a room over the passage, a roof along the wall. */
    private static void gate(CityWards.Box b, CityKit k, CitySize size, int mid) {
        int g0 = mid - 4, g1 = mid + 4;
        String log = k.post() + "[axis=y]", hi = k.hi();
        for (int x : new int[] {g0, g0 + 1, g1 - 1, g1})
            for (int z = 0; z <= 4; z++)
                for (int y = 1; y <= 5; y++)
                    if (y <= 3) b.set(x, y, z, k.stone()); else b.set(x, y, z, log);
        CityKit.Mix street = k.street(size);
        for (int x = g0 + 2; x <= g1 - 2; x++)
            for (int z = 0; z <= 4; z++) {
                if (z >= 2) b.set(x, 0, z, street); // the avenue itself comes up to it
                for (int y = 1; y <= 5; y++) b.set(x, y, z, "air");
            }
        for (int z : new int[] {0, 4}) {
            b.set(g0 + 2, 5, z, CityWards.st(k.wood(), "west", true));
            b.set(g1 - 2, 5, z, CityWards.st(k.wood(), "east", true));
        }
        b.fill(g0, 6, 0, g1, 6, 4, k.planks());
        for (int x = g0; x <= g1; x++)
            for (int z = 0; z <= 4; z++) {
                boolean post = (x - g0) % 4 == 0;
                if (x != g0 && x != g1 && z != 0 && z != 4) continue;
                for (int y = 7; y <= 9; y++)
                    if (post || (x == g0 || x == g1) && z % 4 == 0) b.set(x, y, z, log);
                    else if (y == 8 && z % 4 == 0 && (x - g0) % 4 == 2) b.set(x, y, z, k.fence());
                    else b.set(x, y, z, k.timber() ? CityWards.one(k.planks()) : k.wall());
            }
        b.gableX(g0 - 1, g1 + 1, -1, 5, 10, CityWards.one(k.planks()), true);
        for (int x : new int[] {g0 + 1, g1 - 1}) {
            b.set(x, 5, 5, hi + "_wall_banner[facing=south]");
            b.set(x, 2, 5, "wall_torch[facing=south]");
        }
    }

    // ---- the line it takes over the land ------------------------------------------------------------------------

    /** How high the wall stands above the Hall's ground at each step round a ring of half-width {@code r}. */
    public static final class Line {
        final int r;
        final int[] lift;

        Line(int r, int[] lift) {
            this.r = r;
            this.lift = lift;
        }

        /** The step a column belongs to: clockwise from the north-west corner. */
        int step(int x, int z) {
            int m = Math.max(Math.abs(x), Math.abs(z)), cx = Math.max(-r, Math.min(r, x)), cz = Math.max(-r, Math.min(r, z));
            int s = z == -m ? cx + r : x == m ? 2 * r + cz + r : z == m ? 4 * r + (r - cx) : 6 * r + (r - cz);
            return Math.floorMod(s, 8 * r);
        }

        public int at(int x, int z) {
            return lift[step(x, z)];
        }

        /** The offset of a step at ring {@code ring}. */
        int[] cell(int s, int ring) {
            int side = s / (2 * r), a = s % (2 * r) - r;
            return switch (side) {
                case 0 -> new int[] {a, -ring};
                case 1 -> new int[] {ring, a};
                case 2 -> new int[] {-a, ring};
                default -> new int[] {-ring, -a};
            };
        }
    }

    /** What stands at a step: 0 plain wall, 1 a gate, 2 a tower. */
    private static int part(int s, int r, int gateHalf, boolean corners, boolean mids) {
        int a = Math.abs(s % (2 * r) - r);
        if (a <= gateHalf) return 1;
        if (corners && a >= r - TOWER_HALF - 1) return 2;
        if (mids) for (int m : CityBuilder.midTowers(r - 1)) if (Math.abs(a - m) <= TOWER_HALF) return 2;
        return 0;
    }

    /**
     * The line of a ring over the land. The wall never stands lower than the ground under it. A step up is made a block
     * at a time, before the rise is reached, so its walk can be walked. A gate lies on its road.
     */
    static Line line(Land land, int r, int in, int out, int gateHalf, boolean corners, boolean mids) {
        int n = 8 * r;
        Line l = new Line(r, new int[n]);
        int[] raw = new int[n], ground = new int[n], part = new int[n];
        for (int s = 0; s < n; s++) {
            part[s] = part(s, r, gateHalf, corners, mids);
            int g = Integer.MIN_VALUE;
            for (int ring = in; ring <= out; ring++) {
                int[] c = l.cell(s, ring);
                g = Math.max(g, land.at(c[0], c[1]));
            }
            raw[s] = g;
        }
        // Each level is held for a few blocks: a hump or a hollow a block wide is not a step.
        for (int s = 0; s < n; s++) ground[s] = Math.max(raw[s], Math.max(raw[Math.floorMod(s - 1, n)], raw[(s + 1) % n]));
        for (int side = 0; side < 4; side++) {
            int[] road = new int[(2 * CityGrid.AVENUE + 1) * (out - in + 1)];
            int i = 0, mid = side * 2 * r + r;
            for (int a = -CityGrid.AVENUE; a <= CityGrid.AVENUE; a++)
                for (int ring = in; ring <= out; ring++) {
                    int[] c = l.cell(mid + a, ring);
                    road[i++] = land.at(c[0], c[1]);
                }
            Arrays.sort(road);
            for (int a = -gateHalf; a <= gateHalf; a++) ground[mid + a] = road[road.length / 2];
        }
        System.arraycopy(ground, 0, l.lift, 0, n);
        for (boolean changed = true; changed; ) {
            changed = false;
            for (int dir : new int[] {1, -1})
                for (int i = 0; i < 2 * n; i++) {
                    int s = Math.floorMod(dir * i, n), up = l.lift[Math.floorMod(s - dir, n)] - 1;
                    if (part[s] == 1 || up <= l.lift[s] || up - raw[s] > MAX_FOOTING) continue;
                    l.lift[s] = up;
                    changed = true;
                }
            // A tower stands level on the highest ground it touches.
            for (int s = 0; s < n; s++) {
                if (part[s] != 2 || part[Math.floorMod(s - 1, n)] == 2) continue;
                int top = Integer.MIN_VALUE, e = s;
                for (; part[e % n] == 2; e++) top = Math.max(top, l.lift[e % n]);
                for (int j = s; j < e; j++) if (l.lift[j % n] != top) { l.lift[j % n] = top; changed = true; }
            }
        }
        return l;
    }

    private static int gateHalf(CityKit k, CitySize size) {
        return size == CitySize.VILLAGE ? LANE_HALF : k.look() == CityKit.Look.MERCHANT ? STALL_GATE_HALF : GATE_HALF;
    }

    /** How far to either side of its road a gate reaches, its roofs' eaves and stalls included. */
    static int gateReach(CityKit k, CitySize size) {
        boolean stone = size != CitySize.VILLAGE && (CityBuilder.stoneWall(k, size) || k.look() == CityKit.Look.BUILDER); // a Builder's inner gates are stone
        return Math.max(gateHalf(k, size), stone ? GATE_HALF + 1 : 0);
    }

    /** The line a size's outer wall takes. */
    public static Line outer(CityKit k, CitySize size, Land land) {
        int r = TownWall.ring(size);
        if (size == CitySize.VILLAGE) return line(land, r, r, r, gateHalf(k, size), false, false);
        return line(land, r + 1, r, r + 1, gateHalf(k, size), true, CityBuilder.stoneWall(k, size));
    }

    // ---- the wall on the land -----------------------------------------------------------------------------------

    /** The wall as it stands on this land: every block, its footing and the steps out of its gates included. */
    public static CityBuilder.Plan fitted(CityKit k, CitySize size, Land land) {
        CityBuilder.Plan flat = flat(k, size), p = new CityBuilder.Plan(flat.half + APRON);
        boolean village = size == CitySize.VILLAGE, stone = CityBuilder.stoneWall(k, size);
        Line outer = outer(k, size, land);
        Line inner = !village && k.look() == CityKit.Look.BUILDER
                ? line((x, z) -> z < -CityGrid.SQUARE ? 0 : land.at(x, z), CityBuilder.INNER_RING, CityBuilder.INNER_RING, CityBuilder.INNER_RING + 1, GATE_HALF, false, false) : null;
        flat.forEach((x, y, z, b) -> {
            int far = Math.max(Math.abs(x), Math.abs(z));
            Line l = inner != null && far < CityGrid.WARDS_OUT + 1 ? inner : outer;
            boolean ditch = y == 0 && TownWall.isAir(b);
            p.set(x, ditch ? land.at(x, z) : y + l.at(x, z), z, b);
        });
        flat.forEach((x, y, z, b) -> {
            boolean paved = y == 0 && !TownWall.isAir(b), foot = y == 1 && flat.get(x, 0, z) == null; // a tower's floor too
            if (!paved && !foot) return;
            int far = Math.max(Math.abs(x), Math.abs(z));
            int lift = (inner != null && far < CityGrid.WARDS_OUT + 1 ? inner : outer).at(x, z);
            for (int h = paved ? lift - 1 : lift; h > land.at(x, z); h--) if (p.get(x, h, z) == null) p.set(x, h, z, k.stone().at(x, h, z));
        });
        if (!village) {
            walkSteps(p, outer, k, size, stone);
            towerSteps(p, outer, land, stone);
        }
        aprons(p, outer, k, size, land);
        return p;
    }

    /** A stair on the wall walk wherever it goes up a block. */
    private static void walkSteps(CityBuilder.Plan p, Line l, CityKit k, CitySize size, boolean stone) {
        int n = l.lift.length, over = stone ? k.wallHeight() + 1 : 4;
        String stair = stone ? k.trim() : k.wood();
        for (int s = 0; s < n; s++) {
            if (part(s, l.r, gateHalf(k, size), true, stone) != 0) continue;
            for (int d : new int[] {-1, 1}) {
                int next = Math.floorMod(s + d, n);
                if (part(next, l.r, gateHalf(k, size), true, stone) != 0 || l.lift[next] != l.lift[s] + 1) continue;
                int[] c = l.cell(s, l.r - 1), t = l.cell(next, l.r - 1);
                p.set(c[0], l.lift[s] + over, c[1], CityWards.st(stair, CityBuilder.direction(t[0] - c[0], t[1] - c[1]), false));
            }
        }
    }

    /** A ladder up to a tower's door where the street lies below it. */
    private static void towerSteps(CityBuilder.Plan p, Line l, Land land, boolean stone) {
        int wall = l.r - 1, ring = wall - 3;
        int[] mids = stone ? CityBuilder.midTowers(wall) : new int[0], doors = Arrays.copyOf(new int[] {-wall, wall}, 2 + 2 * mids.length);
        for (int i = 0; i < mids.length; i++) {
            doors[2 + 2 * i] = -mids[i];
            doors[3 + 2 * i] = mids[i];
        }
        for (int side = 0; side < 4; side++) {
            int[] o = CityBuilder.out(side);
            for (int a : doors) {
                int x = o[0] * ring + o[1] * a, z = o[1] * ring + o[0] * a, lift = l.at(x + o[0] * 3, z + o[1] * 3);
                for (int y = land.at(x, z) + 1; y <= lift; y++) p.set(x, y, z, "ladder[facing=" + CityBuilder.direction(-o[0], -o[1]) + "]");
            }
        }
    }

    /** Steps down from a gate that stands above the ground outside it. */
    private static void aprons(CityBuilder.Plan p, Line l, CityKit k, CitySize size, Land land) {
        int edge = size == CitySize.VILLAGE ? l.r + 1 : l.r + 2;
        for (int side = 0; side < 4; side++) {
            int[] o = CityBuilder.out(side);
            int lift = l.at(o[0] * l.r, o[1] * l.r);
            // Only where the land drops too fast to walk, and the steps come down on it.
            int before = lift, drop = 0;
            boolean lands = false;
            for (int d = 0; d < APRON; d++) {
                int g = land.at(o[0] * (edge + d), o[1] * (edge + d));
                if (!lands) drop = Math.max(drop, before - g);
                lands |= g >= lift - d - 1;
                before = g;
            }
            if (drop <= 1 || !lands) continue;
            for (int a = -CityGrid.AVENUE; a <= CityGrid.AVENUE; a++)
                for (int d = 0; d < APRON; d++) {
                    int x = o[0] * (edge + d) + o[1] * a, z = o[1] * (edge + d) + o[0] * a, y = lift - d, g = land.at(x, z);
                    if (g >= y) break;
                    if (g < y - MAX_FOOTING) continue;
                    p.set(x, y, z, CityWards.st(k.trim(), CityBuilder.direction(-o[0], -o[1]), false));
                    for (int h = y - 1; h > g; h--) p.set(x, h, z, k.stone().at(x, h, z));
                }
        }
    }
}
