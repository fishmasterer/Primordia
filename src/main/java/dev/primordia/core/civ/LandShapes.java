package dev.primordia.core.civ;

import dev.primordia.core.civ.vehicle.SiegeHooks;
import dev.primordia.core.tribe.CampPlan;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The shapes a {@link Land} brings, which every building takes through its kit: flat roofs with domes and shades, steep
 * roofs under snow, palms and firs, cloth over the market streets, and the ground a city's gardens and verges are.
 */
final class LandShapes {
    private LandShapes() {}

    /** Where a shape puts its blocks: a turned lot, a ward, or the plan itself. */
    interface Put {
        void set(int x, int y, int z, String b);
    }

    // ---- desert -----------------------------------------------------------------------------------------------

    /**
     * A flat roof over x0..x1, z0..z1 with its deck at {@code y}, behind a parapet of merlons. A house's has a shade on
     * four posts over one corner; a roof at least 9 by 9 a dome.
     */
    static void flat(Put at, CityKit k, int x0, int x1, int z0, int z1, int y, boolean dome) {
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++) {
                boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
                at.set(x, y, z, edge ? k.wall().at(x, y, z) : k.roofFull());
                if (edge) at.set(x, y + 1, z, (x + z) % 2 == 0 ? k.wall().at(x, y + 1, z) : k.trim() + "_slab[type=bottom]");
            }
        int wide = Math.min(x1 - x0, z1 - z0);
        if (dome && wide >= 8) dome(at, k, (x0 + x1) / 2, (z0 + z1) / 2, Math.min(5, wide / 2.0 - 1.5), y + 1);
        else if (dome && wide >= 5) shade(at, k, x0 + 1, z0 + 1, y);
    }

    /** Cloth in the city's colour on four posts, 3 by 3 from a corner, over a deck at {@code y}. */
    private static void shade(Put at, CityKit k, int x, int z, int y) {
        for (int dx = 0; dx < 3; dx++) for (int dz = 0; dz < 3; dz++) at.set(x + dx, y + 3, z + dz, k.wool());
        for (int dx : new int[] {0, 2}) for (int dz : new int[] {0, 2}) for (int dy = 1; dy <= 2; dy++) at.set(x + dx, y + dy, z + dz, k.fence());
    }

    /** A dome in the city's colour round (cx, cz), standing on height {@code y}, on a ring of stone. */
    static void dome(Put at, CityKit k, int cx, int cz, double r, int y) {
        int n = (int) Math.ceil(r);
        for (int dx = -n; dx <= n; dx++)
            for (int dz = -n; dz <= n; dz++)
                for (int dy = 0; dy <= n; dy++) {
                    double d = Math.sqrt(dx * dx + dz * dz + dy * dy);
                    if (d <= r + 0.35 && d > r - 1 && Math.max(Math.abs(dx), Math.abs(dz)) <= r - 0.1) at.set(cx + dx, y + dy, cz + dz, dy == 0 ? k.land().band() : k.dome(null));
                }
        at.set(cx, y + (int) (r + 0.35) + 1, cz, "lightning_rod");
    }

    /** The avenue rows by the square with cloth stretched over them, from each other: two bays, clear of the lamps and the verges' trees. */
    private static final int[][] BAYS = {{13, 14}, {16, 17}};

    /** One bay of cloth across an avenue: where its first post stands, and its blocks. */
    record Cloth(int x, int z, CityBuilder.Plan plan) {}

    /** Cloth over the avenues beside the square, high enough for a cart: on three sides, as the Hall stands on the fourth. */
    static List<Cloth> cloths(CityKit k, int half) {
        List<Cloth> out = new ArrayList<>();
        if (k.land() == null || k.land().growth() != Land.Growth.PALMS) return out;
        for (int dir : new int[] {0, 1, 3}) {
            int[] o = CityBuilder.out(dir);
            for (int[] bay : BAYS) {
                CityBuilder.Plan p = new CityBuilder.Plan(half);
                int post = bay == BAYS[0] ? bay[1] : bay[0];
                for (int side : new int[] {-CityGrid.VERGE, CityGrid.VERGE})
                    for (int y = 1; y <= 5; y++) p.set(o[0] * post + o[1] * side, y, o[1] * post + o[0] * side, k.fence());
                for (int d : bay)
                    for (int a = -CityGrid.VERGE; a <= CityGrid.VERGE; a++) p.set(o[0] * d + o[1] * a, 6, o[1] * d + o[0] * a, d % 2 == 0 ? k.wool() : "white_wool");
                out.add(new Cloth(o[0] * post - o[1] * CityGrid.VERGE, o[1] * post - o[0] * CityGrid.VERGE, p));
            }
        }
        return out;
    }

    // ---- snow -------------------------------------------------------------------------------------------------

    /** The widest span that goes up two for one: a wider roof would stand taller than its walls. */
    private static final int STEEPEST = 8;

    /** How many blocks high a roof across {@code span} + 1 blocks is. */
    static int steepRise(int span) {
        return (span / 2 + 1) * (span <= STEEPEST ? 2 : 1);
    }

    /**
     * A roof with its ridge along x over x0..x1, from z0 to z1 across, eaves at {@code y}: white over its upper half.
     * {@code wall} fills the gable ends.
     */
    static void steep(Put at, CityKit k, int x0, int x1, int z0, int z1, int y, CityKit.Mix wall, boolean alongX) {
        int span = z1 - z0, up = span <= STEEPEST ? 2 : 1, white = span / 4 + 1;
        Put to = alongX ? at : (x, yy, z, b) -> at.set(z, yy, x, b);
        String front = alongX ? "north" : "west", back = alongX ? "south" : "east";
        for (int i = 0; z0 + i <= z1 - i; i++) {
            int lo = z0 + i, hi = z1 - i, yy = y + i * up;
            for (int x = x0; x <= x1; x++) {
                if (i >= white || lo == hi) {
                    for (int dy = 0; dy < (lo == hi ? 1 : up); dy++) for (int z : new int[] {lo, hi}) to.set(x, yy + dy, z, "snow_block");
                    continue;
                }
                if (up == 2) for (int z : new int[] {lo, hi}) to.set(x, yy, z, k.roofFull());
                to.set(x, yy + up - 1, hi, k.roofStair(front, false));
                to.set(x, yy + up - 1, lo, k.roofStair(back, false));
            }
            for (int z = lo + 1; z < hi; z++) for (int x : new int[] {x0, x1}) for (int dy = 0; dy < up; dy++) to.set(x, yy + dy, z, wall.at(x, yy + dy, z));
        }
    }

    /** What snow lies on: the full blocks a city's tops are made of. */
    private static boolean bears(String b) {
        String id = id(b);
        return FULL.contains(id) || id.endsWith("_planks") || id.endsWith("_log") || id.endsWith("_wood") || id.endsWith("_bricks") || id.endsWith("_tiles")
                || id.endsWith("_wool") || id.endsWith("_leaves") || id.endsWith("_deepslate") || id.endsWith("cobblestone") || id.endsWith("andesite")
                || b.contains("_slab[type=top]") || b.contains("_slab[type=double]");
    }

    private static final Set<String> FULL = Set.of("stone", "gravel", "deepslate", "calcite", "diorite", "polished_diorite", "tuff", "polished_tuff", "bricks",
            "barrel", "hay_block", "dark_prismarine", "cut_copper", "smooth_stone", "oxidized_cut_copper");

    /** Snow on whatever stands under the sky: deeper higher up. The streets are swept, and so is the wall where its watchers stand. */
    static void snowfall(CityBuilder.Plan p, CitySize size) {
        java.util.Map<Long, int[]> top = new java.util.HashMap<>();
        p.forEach((x, y, z, b) -> {
            if (TownWall.isAir(b)) return;
            int[] t = top.computeIfAbsent(TownWall.key(x, z), q -> new int[] {x, y, z});
            if (y > t[1]) t[1] = y;
        });
        for (int[] post : SiegeHooks.wallPosts(size)) top.remove(TownWall.key(post[0], post[1]));
        for (int[] t : top.values()) {
            if (t[1] < 1 || !bears(p.get(t[0], t[1], t[2]))) continue;
            int layers = t[1] < 4 ? 1 : 1 + (int) (CampPlan.h(t[0], t[1], t[2], 9) * 2.5);
            p.set(t[0], t[1] + 1, t[2], "snow[layers=" + layers + "]");
        }
    }

    // ---- what grows ---------------------------------------------------------------------------------------------

    /** A palm: a tall bare trunk and arched fronds reaching 2 or 3 out. */
    static void palm(CityBuilder.Plan p, int x, int y, int z, int height, String log, String leaf, int reach) {
        int h = height + 2;
        for (int dy = 0; dy < h; dy++) p.set(x, y + dy, z, log);
        leaf(p, x, y + h, z, leaf);
        for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            leaf(p, x + d[0], y + h, z + d[1], leaf);
            leaf(p, x + 2 * d[0], y + h, z + 2 * d[1], leaf);
            if (reach > 2) leaf(p, x + 3 * d[0], y + h - 1, z + 3 * d[1], leaf);
        }
        for (int[] d : new int[][] {{1, 1}, {-1, 1}, {1, -1}, {-1, -1}}) {
            leaf(p, x + d[0], y + h - 1, z + d[1], leaf);
            leaf(p, x + 2 * d[0], y + h - 2, z + 2 * d[1], leaf);
        }
    }

    /** A fir: tiers of needles narrowing to a point. */
    static void fir(CityBuilder.Plan p, int x, int y, int z, int height, String log, String leaf) {
        int h = height + 3;
        for (int dy = 2; dy <= h; dy++) {
            int reach = dy == h ? 0 : dy == h - 1 ? 1 : (h - dy) % 2 == 0 ? 2 : 1;
            for (int dx = -reach; dx <= reach; dx++)
                for (int dz = -reach; dz <= reach; dz++)
                    if (Math.abs(dx) + Math.abs(dz) <= reach + (reach == 2 ? 1 : 0)) leaf(p, x + dx, y + dy, z + dz, leaf);
        }
        for (int dy = 0; dy < h; dy++) p.set(x, y + dy, z, log);
    }

    private static void leaf(CityBuilder.Plan p, int x, int y, int z, String leaf) {
        if (p.get(x, y, z) == null) p.set(x, y, z, leaf);
    }

    /** What fills a garden of side {@code n} + 1 inside its fence, where the land has no kitchen gardens. */
    static void garden(CityBuilder.Plan p, CityBuilder.Frame f, CityKit k, int n, int seed) {
        boolean palms = k.land().growth() == Land.Growth.PALMS;
        int c = n / 2;
        for (int lx = 1; lx < n; lx++) for (int lz = 1; lz < n; lz++) f.set(p, lx, 0, lz, "grass_block");
        for (int lx = c - 1; lx <= c + 1; lx++)
            for (int lz = c - 1; lz <= c + 1; lz++) {
                boolean corner = lx != c && lz != c;
                if (palms) f.set(p, lx, 0, lz, lx == c && lz == c ? "water" : k.kerb());
                else if (!corner) f.set(p, lx, 0, lz, "packed_ice");
            }
        CityBuilder.tree(p, k, f.wx(1, 1), 1, f.wz(1, 1), palms ? 4 : 3, seed);
        if (palms) f.set(p, n - 1, 1, 1, k.flowers().get(0));
        else woodpile(p, f, n - 2, 1);
    }

    /** Five logs in two rows. */
    static void woodpile(CityBuilder.Plan p, CityBuilder.Frame f, int lx, int lz) {
        for (int d = 0; d < 2; d++) for (int e = 0; e < 2; e++) f.set(p, lx + d, 1, lz + e, "spruce_log[axis=x]");
        for (int d = 0; d < 2; d++) f.set(p, lx + d, 2, lz, "spruce_log[axis=x]");
    }

    private static final Set<String> CROPS = Set.of("wheat", "carrots", "potatoes", "beetroots"), PLANTS = Set.of("cactus", "dead_bush", "fern", "short_grass", "poppy");

    /**
     * Lays a finished plan on its land: open grass turns to the land's ground, and what couldn't live there goes. In the
     * snow that is water, crops and flowers; on sand a cactus, which breaks beside a wall. A chimney in the desert is a wind tower.
     */
    static void settle(CityBuilder.Plan p, CityKit k) {
        Land land = k.land();
        if (land == null) return;
        boolean snow = land.growth() == Land.Growth.FIRS, sand = land.growth() == Land.Growth.PALMS;
        List<Object[]> to = new ArrayList<>();
        p.forEach((x, y, z, b) -> {
            String id = id(b), now = null;
            if (id.equals("grass_block")) now = land.earth().at(x, y, z);
            else if (snow && id.equals("water")) now = "packed_ice";
            else if (snow && id.equals("farmland")) now = "snow_block";
            else if (snow && (CROPS.contains(id) || PLANTS.contains(id))) now = "air";
            else if (sand && id.equals("cactus")) now = "dead_bush";
            else if (sand && id.equals("campfire") && k.chimney().equals(p.get(x, y - 1, z))) now = k.trim() + "_slab[type=bottom]";
            if (now != null) to.add(new Object[] {x, y, z, now});
        });
        for (Object[] c : to) p.set((Integer) c[0], (Integer) c[1], (Integer) c[2], (String) c[3]);
    }

    private static String id(String b) {
        return b == null ? "" : b.indexOf('[') < 0 ? b : b.substring(0, b.indexOf('['));
    }
}
