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
    /** A street with no laid neighbour to follow doesn't start more than this far from the Hall's height. */
    public static final int MAX_STEP = 4;
    /** The most a street cuts into a hill or builds up over a dip at one spot; steeper ground waits. */
    public static final int MAX_CUT = 3;

    /** The surface for a size: 0 dirt path, 1 gravel, 2 stone. */
    public static int tier(CitySize size) {
        return Math.min(2, size.ordinal());
    }

    /** The town level from which its streets are paved, whatever its size. */
    public static final int PAVED_LEVEL = 2;

    /** The surface of your own town's streets: its size's, or stone from {@link #PAVED_LEVEL}. */
    public static int tier(CitySize size, int level) {
        return level >= PAVED_LEVEL ? 2 : tier(size);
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

    /** The slab that eases a one-block step on a tier's street. */
    public static String slab(int tier) {
        return switch (tier) {
            case 0 -> "minecraft:oak_slab";
            case 1 -> "minecraft:cobblestone_slab";
            default -> "minecraft:stone_brick_slab";
        };
    }

    /** A tier's bridge deck, laid on the water where a street crosses it. */
    public static String deck(int tier) {
        return switch (tier) {
            case 0 -> "minecraft:oak_planks";
            case 1 -> "minecraft:spruce_planks";
            default -> "minecraft:stone_bricks";
        };
    }

    /** What builds a street up over a dip. */
    public static String fill(int tier) {
        return tier == 0 ? "minecraft:dirt" : "minecraft:cobblestone";
    }

    /** Natural ground a street may cut through to level a hill: soil, sand and common stone, never a build. */
    public static boolean natural(String block) {
        if (replaces(block, 3)) return true;
        return switch (block) {
            case "minecraft:stone", "minecraft:granite", "minecraft:diorite", "minecraft:andesite", "minecraft:tuff",
                 "minecraft:gravel", "minecraft:clay", "minecraft:sandstone", "minecraft:red_sandstone", "minecraft:terracotta",
                 "minecraft:calcite", "minecraft:deepslate", "minecraft:packed_ice", "minecraft:ice", "minecraft:snow" -> true;
            default -> false;
        };
    }

    /** Where one street block goes: the street's surface height, and whether it is a bridge deck on water. */
    public record Step(int y, boolean bridge) {}

    /**
     * Where a street block goes. With a laid neighbour nearer the Hall at height {@code prev}, the street follows the
     * ground but never steps more than one block from it, cutting into a rise or building over a dip by at most
     * {@link #MAX_CUT}; over water it becomes a bridge at the water's surface, as near the neighbour's height as a
     * step allows. With no neighbour (the first block off the plaza), it lies on the ground if that is within
     * {@link #MAX_STEP} of the Hall's ground. Empty: too steep here for now.
     *
     * @param ground     the height of the top solid block (or of the water's surface)
     * @param water      the top is water
     * @param prev       the street height of the laid neighbour nearer the Hall, or null
     * @param hallGround the height of the ground under the Hall
     */
    public static java.util.Optional<Step> step(int ground, boolean water, Integer prev, int hallGround) {
        if (prev == null) {
            if (Math.abs(ground - hallGround) > MAX_STEP) return java.util.Optional.empty();
            return java.util.Optional.of(new Step(ground, water));
        }
        int y = Math.max(prev - 1, Math.min(prev + 1, ground));
        if (water) return java.util.Optional.of(new Step(Math.max(y, ground), true)); // a deck never sinks under the water
        if (Math.abs(y - ground) > MAX_CUT) return java.util.Optional.empty();
        return java.util.Optional.of(new Step(y, false));
    }

    /** Whether a street block's top is a step down onto a lower neighbour, so a slab eases it. */
    public static boolean needsSlab(int y, int neighbour) {
        return neighbour == y + 1;
    }

    private static final java.util.Map<Integer, List<int[]>> CELLS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Every avenue and street offset of a grid, nearest the Hall first. */
    public static List<int[]> cells(int rings) {
        return CELLS.computeIfAbsent(rings, TownStreets::computeCells);
    }

    private static List<int[]> computeCells(int rings) {
        int edge = CityPlan.edge(rings);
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
