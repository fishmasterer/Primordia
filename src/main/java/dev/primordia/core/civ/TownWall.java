package dev.primordia.core.civ;

import dev.primordia.core.work.Blueprint;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Your town's edge (city-design spec step 5, part 3): the same wall a rival of your size stands behind, in the timber
 * look and your biome's wood. A village has its hedge and fence at ring 21, a town the palisade with roofed corner
 * platforms and four gates at ring 38, a city the stone wall with towers and gatehouses. The citizens put it up a few
 * columns at a time ({@code TownWallLayer}), the gates first and out to the corners, and take down what a smaller
 * size's edge left in the way.
 *
 * <p>Offsets are from the Hall, and heights from the ground layer the Hall stands on (y 0), as in {@link CityBuilder}.
 */
public final class TownWall {
    private TownWall() {}

    /** Columns put up per pass (every 5 seconds): a palisade of about 300 columns goes up in some five minutes. */
    public static final int COLUMNS_PER_PASS = 6;
    /** A column whose ground stands higher than this above the Hall's is a hill the wall goes round, not through. */
    public static final int MAX_RISE = 3;
    /** How deep a dip under the wall is filled before the column is left open. */
    public static final int MAX_DIP = 8;

    /** One block of the wall: its offset from the Hall's ground and what goes there ("air" clears). */
    public record Spot(int x, int y, int z, String block) {}

    /** One column of the wall, bottom up. */
    public record Column(int x, int z, List<Spot> spots) {
        /** The lowest height the wall uses here: 0 under a gate's paving, else 1. */
        public int bottom() {
            return spots.get(0).y();
        }
    }

    /** Your town's kit: its palette's look and wood (just a wood: the timber look). */
    public static CityKit kit(String palette) {
        return TownForms.kit(palette);
    }

    /** The wall of a size, as a plan. */
    public static CityBuilder.Plan plan(CityKit k, CitySize size) {
        return CityBuilder.wallPlan(k, size);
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
     * What smaller sizes' walls stood where this size's doesn't: the village fence inside a town, the palisade's roofs
     * and platforms inside a city's stone. Air in those plans is left out (there is nothing to take down).
     */
    public static List<Spot> outgrown(CityKit k, CitySize size) {
        return outgrown(k, size, List.of());
    }

    /** As {@link #outgrown(CityKit, CitySize)}, and the walls of looks the town had before ({@code others}), at its size too. */
    public static List<Spot> outgrown(CityKit k, CitySize size, List<CityKit> others) {
        CityBuilder.Plan now = plan(k, size);
        Map<Long, Spot> out = new LinkedHashMap<>();
        for (CityBuilder.Plan before : before(k, size, others))
            before.forEach((x, y, z, b) -> {
                if (now.get(x, y, z) == null && !isAir(b)) out.putIfAbsent(CityBuilder.Plan.key(x, y, z), new Spot(x, y, z, b));
            });
        return List.copyOf(out.values());
    }

    /** The walls that may have stood before: this look's smaller ones, and every size up to this one in the other looks. */
    static List<CityBuilder.Plan> before(CityKit k, CitySize size, List<CityKit> others) {
        List<CityBuilder.Plan> out = new ArrayList<>();
        for (CitySize s : CitySize.values()) {
            if (s.ordinal() < size.ordinal()) out.add(plan(k, s));
            if (s.ordinal() <= size.ordinal()) for (CityKit o : others) if (o.look() != k.look() || !o.wood().equals(k.wood())) out.add(plan(o, s));
        }
        return out;
    }

    /** The blocks smaller sizes' walls put at each spot, so a bigger wall may build over them. */
    public static Map<Long, List<String>> earlier(CityKit k, CitySize size) {
        return earlier(k, size, List.of());
    }

    /** As {@link #earlier(CityKit, CitySize)}, with the walls of the town's other looks. */
    public static Map<Long, List<String>> earlier(CityKit k, CitySize size, List<CityKit> others) {
        Map<Long, List<String>> out = new HashMap<>();
        for (CityBuilder.Plan before : before(k, size, others))
            before.forEach((x, y, z, b) -> {
                if (!isAir(b)) out.computeIfAbsent(CityBuilder.Plan.key(x, y, z), kk -> new ArrayList<>()).add(Blueprint.blockId(b));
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
        return earlier != null && earlier.contains(have);
    }

    /** Whether a column on ground at {@code groundY} (relative to the Hall's ground) is built: not up a hill nor over a pit. */
    public static boolean buildsOn(int groundY) {
        return groundY <= MAX_RISE && groundY >= -MAX_DIP;
    }

    public static boolean isAir(String block) {
        return Blueprint.blockId(block).equals(Blueprint.AIR);
    }

    public static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }
}
