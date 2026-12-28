package dev.primordia.core.civ;

import dev.primordia.core.work.Blueprint;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Your town's edge, by its size and look, fitted to the land ({@link TownRampart}): a village's low wall at ring 21, a
 * town's palisade and a city's stone wall at ring 38, a Great City's stone wall at ring 55, a Capital's at ring 89. The citizens put it up a few
 * columns at a time ({@code TownWallLayer}), the gates first, each of them whole, and out to the corners, and take down what a smaller size's edge left in the way.
 * The land is measured once, before the wall goes up, and kept, so the wall doesn't shift when the ground round it does.
 *
 * <p>Offsets are from the Hall, and heights from the ground layer the Hall stands on (y 0), as in {@link CityBuilder}.
 */
public final class TownWall {
    private TownWall() {}

    /** Columns put up per pass (every 5 seconds), or one whole gate: a palisade of about 1000 columns goes up in some ten minutes. */
    public static final int COLUMNS_PER_PASS = 6;
    /** Ground further than this above or below the Hall's gets no wall. */
    public static final int REACH = 48;

    /** One block of the wall: its offset from the Hall's ground and what goes there ("air" clears). */
    public record Spot(int x, int y, int z, String block) {}

    /** One column of the wall, bottom up. */
    public record Column(int x, int z, List<Spot> spots) {
        /** The lowest block the column puts up, or empty for one that only clears. */
        public java.util.OptionalInt bottom() {
            return spots.stream().filter(s -> !isAir(s.block())).mapToInt(Spot::y).min();
        }
    }

    // ---- the land it stands on ----------------------------------------------------------------------------------

    /** How far out from the Hall a size's wall stands: its inner face. The one place that says so for your own town. */
    public static int ring(CitySize size) {
        return switch (size) {
            case VILLAGE -> CityBuilder.VILLAGE_HALF;
            case TOWN, CITY -> CityGrid.WALL;
            case GREAT_CITY, CAPITAL -> CityGrid.WALL + CityPlan.out(size.rings);
            case CASTLE -> CastlePlan.RING;
        };
    }

    /** How much further out a size's wall is than a town's or city's: what is reckoned from a city's edge moves out by this. */
    public static int beyond(CitySize size) {
        return Math.max(0, ring(size) - CityGrid.WALL);
    }

    /** How far out the blocks of a wall on this ring stand, its gates' steps aside. */
    public static int half(int ring) {
        return ring == CityBuilder.VILLAGE_HALF ? ring + 1 : ring + CityBuilder.WALLED_HALF - CityGrid.WALL;
    }

    /** How far out from the Hall any block of a size's wall can stand. */
    public static int farthest(CitySize size) {
        return half(ring(size)) + TownRampart.APRON;
    }

    /** The land under the wall on a ring as it was measured: one height for each of {@link #cells}. */
    public static final class Ground implements TownRampart.Land {
        private final Map<Long, Integer> heights = new HashMap<>();

        public Ground(int ring, int[] measured) {
            List<int[]> cells = cells(ring);
            for (int i = 0; i < cells.size() && i < measured.length; i++) heights.put(key(cells.get(i)[0], cells.get(i)[1]), measured[i]);
        }

        @Override
        public int at(int x, int z) {
            return heights.getOrDefault(key(x, z), 0);
        }
    }

    /**
     * Every offset whose ground the wall on a ring is fitted to: the ring itself, the Builder's inner one, and the road
     * out of each gate. Always in the same order, which a saved survey goes by.
     */
    public static List<int[]> cells(int ring) {
        List<int[]> out = new ArrayList<>();
        int edge = half(ring);
        if (ring != CityBuilder.VILLAGE_HALF)
            for (int r = CityBuilder.INNER_RING - 2; r <= CityBuilder.INNER_RING + 4; r++) CityBuilder.ring(r, (x, z) -> out.add(new int[] {x, z}));
        for (int r = ring == CityBuilder.VILLAGE_HALF ? ring : ring - 3; r <= edge; r++) CityBuilder.ring(r, (x, z) -> out.add(new int[] {x, z}));
        for (int dir = 0; dir < 4; dir++) {
            int[] o = CityBuilder.out(dir);
            for (int d = edge + 1; d <= edge + TownRampart.APRON; d++)
                for (int a = -CityGrid.AVENUE; a <= CityGrid.AVENUE; a++) out.add(new int[] {o[0] * d + o[1] * a, o[1] * d + o[0] * a});
        }
        return out;
    }

    // ---- walls from before they followed the land -----------------------------------------------------------------

    /** The wall as it was once laid, level with the Hall whatever the land: what a town may still have standing. */
    public static CityBuilder.Plan level(CityKit k, CitySize size) {
        return CityBuilder.wallPlan(k, size);
    }

    /**
     * The land where such a wall stands, which banked dirt under itself and cut into rises: what lies just outside and
     * just inside of it, by how near each is.
     */
    public static int between(int x, int z, CitySize size, TownRampart.Land land) {
        boolean village = size == CitySize.VILLAGE;
        int in = village ? CityBuilder.VILLAGE_HALF - 1 : CityGrid.WALL_STREET - 1, out = village ? CityBuilder.VILLAGE_HALF + 1 : CityBuilder.WALLED_HALF + 1;
        int wall = village ? CityBuilder.VILLAGE_HALF : CityGrid.WALL_STREET, far = Math.max(Math.abs(x), Math.abs(z));
        double t = (far - in) / (double) (out - in);
        return (int) Math.round(land.at(to(x, in, wall), to(z, in, wall)) * (1 - t) + land.at(to(x, out, wall), to(z, out, wall)) * t);
    }

    /** One axis of an offset, moved to ring {@code ring} if it is as far out as the wall. */
    private static int to(int a, int ring, int wall) {
        return Math.abs(a) < wall ? a : a < 0 ? -ring : ring;
    }

    // ---- the plan -------------------------------------------------------------------------------------------------

    /** Your town's kit: its palette's look and wood (just a wood: the timber look). */
    public static CityKit kit(String palette) {
        return TownForms.kit(palette);
    }

    /** The town level from which the wall round a town is stone, whatever its look, and those at which it is raised. */
    private static final int STONE_LEVEL = 3, HIGH_LEVEL = 4, HIGHEST_LEVEL = 5;
    private static final int HIGH = 7, HIGHEST = 9;

    /** The same kit for a town of a level: a stone wall from the iron age on, as high as a rival's at the top. */
    public static CityKit kit(String palette, int level) {
        return kit(palette).withWall(level >= HIGHEST_LEVEL ? HIGHEST : level >= HIGH_LEVEL ? HIGH : 0, level >= STONE_LEVEL);
    }

    /**
     * The kits the walls standing in a town of this palette and level may be in: its own look as it built at every level so
     * far, and each look in {@code looks} as it first built and as it builds now (a new look changes the whole wall at once).
     */
    public static List<CityKit> kits(String palette, List<String> looks, int level) {
        List<CityKit> out = new ArrayList<>();
        for (String look : looks)
            for (int l : TownForms.look(look) == TownForms.look(palette) ? new int[] {0, STONE_LEVEL, HIGH_LEVEL, HIGHEST_LEVEL} : new int[] {0, level}) {
                CityKit k = kit(look, l);
                if (l <= level && out.stream().noneMatch(o -> sameWall(o, k))) out.add(k);
            }
        return out;
    }

    /** What tells one kit's wall of a size from another's. */
    private static String wallOf(CityKit k, CitySize s) {
        String height = s == CitySize.VILLAGE ? "low" : CityBuilder.stoneWall(k, s) ? "stone " + k.wallHeight() : "palisade";
        return k.look() + " " + k.wood() + " " + (k.land() == null ? "" : k.land().name()) + " " + height;
    }

    private static boolean sameWall(CityKit a, CityKit b) {
        return a.look() == b.look() && a.wood().equals(b.wood()) && a.land() == b.land() && a.wallHeight() == b.wallHeight() && a.townStone() == b.townStone();
    }

    /** The wall of a size on its land, as a plan. */
    public static CityBuilder.Plan plan(CityKit k, CitySize size, TownRampart.Land land) {
        return TownRampart.fitted(k, size, land);
    }

    /** The wall's columns, gates first: by how far each stands from the nearest avenue, then by position. */
    public static List<Column> columns(CityBuilder.Plan plan) {
        Map<Long, List<Spot>> byColumn = new LinkedHashMap<>();
        plan.forEach((x, y, z, b) -> byColumn.computeIfAbsent(key(x, z), k -> new ArrayList<>()).add(new Spot(x, y, z, b)));
        List<Column> out = new ArrayList<>();
        for (List<Spot> spots : byColumn.values()) {
            spots.sort(Comparator.comparingInt(Spot::y));
            out.add(new Column(spots.get(0).x(), spots.get(0).z(), List.copyOf(spots)));
        }
        out.sort(Comparator.<Column>comparingInt(c -> Math.min(Math.abs(c.x()), Math.abs(c.z())))
                .thenComparingInt(c -> Math.max(Math.abs(c.x()), Math.abs(c.z())))
                .thenComparingInt(Column::x).thenComparingInt(Column::z));
        return out;
    }

    /**
     * The columns of each gate, so that it can go up whole: a gatehouse half built looks like one cut in two. In the order
     * of {@link #columns}, with a Builder's inner gates apart from the outer ones on the same road.
     */
    public static List<List<Column>> gates(List<Column> columns, CityKit k, CitySize size) {
        int reach = TownRampart.gateReach(k, size);
        Map<Integer, List<Column>> out = new LinkedHashMap<>();
        for (Column c : columns) {
            int ax = Math.abs(c.x()), az = Math.abs(c.z());
            if (Math.min(ax, az) > reach) continue;
            int side = az >= ax ? c.z() > 0 ? 0 : 2 : c.x() > 0 ? 1 : 3;
            boolean inner = size != CitySize.VILLAGE && Math.max(ax, az) < CityGrid.WALL_STREET - 1;
            out.computeIfAbsent(inner ? side + 4 : side, s -> new ArrayList<>()).add(c);
        }
        return List.copyOf(out.values());
    }

    /**
     * The walls that may have stood before this one: this look's smaller ones, and in the looks the town had before
     * ({@code others}) every size up to this one. A size whose land was never measured never had a wall.
     */
    public static List<CityBuilder.Plan> before(CityKit k, CitySize size, List<CityKit> others, Map<CitySize, ? extends TownRampart.Land> lands) {
        List<CityBuilder.Plan> out = new ArrayList<>();
        for (CitySize s : CitySize.TOWNS) {
            TownRampart.Land land = lands.get(s);
            if (land == null || s.ordinal() > size.ordinal()) continue;
            java.util.Set<String> drawn = new java.util.HashSet<>(); // two kits may differ only in a wall this size hasn't
            drawn.add(wallOf(k, s));
            if (s != size) out.add(plan(k, s, land));
            for (CityKit o : others) if (drawn.add(wallOf(o, s))) out.add(plan(o, s, land));
        }
        return out;
    }

    /** What the walls before this one put where it has nothing: to come down. Air in those plans is left out. */
    public static List<Spot> outgrown(CityBuilder.Plan now, List<CityBuilder.Plan> before) {
        Map<Long, Spot> out = new LinkedHashMap<>();
        for (CityBuilder.Plan was : before)
            was.forEach((x, y, z, b) -> {
                if (now.get(x, y, z) == null && !isAir(b)) out.putIfAbsent(CityBuilder.Plan.key(x, y, z), new Spot(x, y, z, b));
            });
        return List.copyOf(out.values());
    }

    /** What becomes of a spot of a Great City's old wall when it comes down. */
    public enum Mend { LEAVE, AIR, GRASS, FILL }

    /**
     * What to do with one spot of the old wall's plan, on ring {@code ring} and land {@code land} high: what stands above the ground goes; the
     * gates' paving stays on the avenue and turns to grass beside it; and a Martial city's ditch is filled.
     */
    public static Mend mend(int x, int y, int z, String block, int land, int ring) {
        if (isAir(block)) return y == land && Math.max(Math.abs(x), Math.abs(z)) > ring + CityGrid.HALF - CityGrid.WALL ? Mend.FILL : Mend.LEAVE;
        if (y > land) return Mend.AIR;
        return Math.min(Math.abs(x), Math.abs(z)) <= CityGrid.AVENUE ? Mend.LEAVE : Mend.GRASS;
    }

    /** The blocks the walls before put at each spot, so this one may build over them. */
    public static Map<Long, List<String>> earlier(List<CityBuilder.Plan> before) {
        Map<Long, List<String>> out = new HashMap<>();
        for (CityBuilder.Plan was : before)
            was.forEach((x, y, z, b) -> {
                if (isAir(b)) return;
                List<String> ids = out.computeIfAbsent(CityBuilder.Plan.key(x, y, z), kk -> new ArrayList<>(2));
                if (!ids.contains(id(b))) ids.add(id(b));
            });
        return out;
    }

    /**
     * Whether the wall may set a block where {@code have} stands: open air, plants and natural ground (a hill it cuts
     * into), or what a smaller size's wall put there. A player's own blocks are never taken.
     */
    public static boolean mayReplace(String have, boolean replaceable, List<String> earlier) {
        if (replaceable || isAir(have)) return true;
        if (TownStreets.natural(have) || have.endsWith("_leaves")) return true;
        return earlier != null && earlier.stream().anyMatch(b -> sameButColour(b, have));
    }

    /** Whether two block ids are the same block, whatever dye either is in: a town's old banners make way for its new ones. */
    public static boolean sameButColour(String a, String b) {
        return a.equals(b) || undyed(a).equals(undyed(b));
    }

    private static String undyed(String id) {
        String path = id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
        for (String c : TownForms.COLOURS)
            if (path.startsWith(c + "_") && DYED.contains(path.substring(c.length() + 1))) return "minecraft:*_" + path.substring(c.length() + 1);
        return id;
    }

    /** What a palette's colour is worn by. */
    private static final java.util.Set<String> DYED = java.util.Set.of("banner", "wall_banner", "wool", "carpet", "bed", "candle", "concrete");

    /** A plan's block as a full id, without its states: the plans leave out "minecraft:", the world never does. */
    public static String id(String block) {
        String id = Blueprint.blockId(block);
        return id.indexOf(':') < 0 ? "minecraft:" + id : id;
    }

    public static boolean isAir(String block) {
        return id(block).equals(Blueprint.AIR);
    }

    public static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }
}
