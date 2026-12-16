package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Streets the citizens lay out from the plaza as the town grows (civilization-stage-research.md section 12): the
 * avenues and side streets of the {@link CityPlan}, dirt path in a village, gravel in a town, stone in a city. A few
 * blocks go down each pass, nearest the Hall first.
 */
public final class TownStreets {
    private TownStreets() {}

    /** Street blocks laid per pass (every 5 seconds). */
    public static final int BLOCKS_PER_PASS = 6;
    /** Streets don't climb or dig more than this far from the Hall's height. */
    public static final int MAX_STEP = 4;

    /** The surface for a size: 0 dirt path, 1 gravel, 2 stone. */
    public static int tier(CitySize size) {
        return size.ordinal();
    }

    /** The block a tier lays. */
    public static String block(int tier) {
        return switch (tier) {
            case 0 -> "minecraft:dirt_path";
            case 1 -> "minecraft:gravel";
            default -> "minecraft:stone_bricks";
        };
    }

    /** The tier a street block is, or -1 if it isn't one. */
    public static int tierOf(String block) {
        for (int t = 0; t <= 2; t++) if (block(t).equals(block)) return t;
        return -1;
    }

    /** Whether a street of {@code tier} replaces {@code block}: natural ground, or a lower street. */
    public static boolean replaces(String block, int tier) {
        int had = tierOf(block);
        if (had >= 0) return had < tier;
        return switch (block) {
            case "minecraft:grass_block", "minecraft:dirt", "minecraft:coarse_dirt", "minecraft:podzol", "minecraft:mycelium",
                 "minecraft:rooted_dirt", "minecraft:sand", "minecraft:red_sand", "minecraft:mud", "minecraft:moss_block",
                 "minecraft:snow_block" -> true;
            default -> false;
        };
    }

    private static final java.util.Map<Integer, List<int[]>> CELLS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Every avenue and street offset of a grid, nearest the Hall first. */
    public static List<int[]> cells(int rings) {
        return CELLS.computeIfAbsent(rings, TownStreets::computeCells);
    }

    private static List<int[]> computeCells(int rings) {
        int edge = CityPlan.FIRST_STREET + rings * CityPlan.STEP;
        List<int[]> out = new ArrayList<>();
        for (int dx = -edge; dx <= edge; dx++)
            for (int dz = -edge; dz <= edge; dz++) {
                CityPlan.Part part = CityPlan.partAt(dx, dz, rings);
                if (part == CityPlan.Part.AVENUE || part == CityPlan.Part.STREET) out.add(new int[]{dx, dz});
            }
        out.sort(Comparator.<int[]>comparingInt(c -> Math.max(Math.abs(c[0]), Math.abs(c[1])))
                .thenComparingInt(c -> Math.abs(c[0]) + Math.abs(c[1])));
        return List.copyOf(out);
    }
}
