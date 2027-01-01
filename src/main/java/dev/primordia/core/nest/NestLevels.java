package dev.primordia.core.nest;

import dev.primordia.core.dwell.Dwelling;

import java.util.List;
import java.util.Map;

/**
 * Nest levels (Nest levels design, step 2). Each evolution level unlocks one Nest level, bought at the Nest with
 * vanilla materials and a little DNA. A level raises how many residents live there and how far they roam. An outpost
 * Nest (any Nest but the home) is capped one level below the home.
 */
public final class NestLevels {
    private NestLevels() {}

    public static final int MAX = 5;

    /** One item cost: a registry id and a count. */
    public record Cost(String item, int count) {}

    /** Cost items that stand for a whole kind of thing. */
    public static final String LOGS = "minecraft:oak_log", SEA_PLANTS = "minecraft:kelp", FISH = "minecraft:cod", CAVE_PLANTS = "minecraft:moss_block";
    /** The item tag that pays for each of those. */
    public static final Map<String, String> ANY_OF = Map.of(LOGS, "minecraft:logs", SEA_PLANTS, "primordia:sea_plants",
            FISH, "minecraft:fishes", CAVE_PLANTS, "primordia:cave_plants");

    private static final int[] RESIDENTS = {2, 3, 4, 5, 6};
    private static final int[] RADIUS = {16, 24, 32, 40, 48};
    private static final int[] DNA = {0, 50, 100, 150, 200};
    private static final List<List<Cost>> ITEMS = List.of(
            List.of(),
            List.of(new Cost("minecraft:oak_log", 16), new Cost("minecraft:wheat", 8)),
            List.of(new Cost("minecraft:bone_block", 8), new Cost("minecraft:hay_block", 16)),
            List.of(new Cost("minecraft:leather", 16), new Cost("minecraft:bone", 8)),
            List.of(new Cost("minecraft:gold_block", 4)));
    /** On the seabed and in the rock the same steps cost what is found there, so nobody has to leave their layer for one. */
    private static final List<List<Cost>> REEF_ITEMS = List.of(
            List.of(),
            List.of(new Cost(SEA_PLANTS, 24), new Cost(FISH, 8)),
            List.of(new Cost("minecraft:bone_block", 8), new Cost(SEA_PLANTS, 48)),
            List.of(new Cost("minecraft:ink_sac", 12), new Cost("minecraft:bone", 8)),
            List.of(new Cost("minecraft:copper_block", 8)));
    private static final List<List<Cost>> DEN_ITEMS = List.of(
            List.of(),
            List.of(new Cost(CAVE_PLANTS, 16), new Cost("minecraft:cobblestone", 32)),
            List.of(new Cost("minecraft:bone_block", 8), new Cost(CAVE_PLANTS, 32)),
            List.of(new Cost("minecraft:string", 16), new Cost("minecraft:bone", 8)),
            List.of(new Cost("minecraft:gold_block", 4)));

    public static int clamp(int level) {
        return Math.max(1, Math.min(MAX, level));
    }

    /** Residents a Nest of this level holds (before any migration room). */
    public static int residents(int level) {
        return RESIDENTS[clamp(level) - 1];
    }

    /** How far residents of a Nest of this level roam. */
    public static int radius(int level) {
        return RADIUS[clamp(level) - 1];
    }

    /** Slots in the Nest's item store at this level: one row, two from level 3, three at the highest. */
    public static int storeSlots(int level) {
        int l = clamp(level);
        return l >= MAX ? 27 : l >= 3 ? 18 : 9;
    }

    /** The evolution level needed to buy this Nest level. */
    public static int evolutionNeeded(int level) {
        return clamp(level);
    }

    /** DNA to buy this level (level 1 is free). */
    public static int dna(int level) {
        return DNA[clamp(level) - 1];
    }

    /** Materials to buy this level on land. Logs of any kind count for the oak logs (see {@link #ANY_OF}). */
    public static List<Cost> items(int level) {
        return items(level, Dwelling.LAND);
    }

    /** Materials to buy this level where the Nest stands ({@link NestPlace}). */
    public static List<Cost> items(int level, Dwelling place) {
        List<List<Cost>> costs = switch (place) {
            case WATER -> REEF_ITEMS;
            case UNDERGROUND -> DEN_ITEMS;
            case LAND, AIR -> ITEMS;
        };
        return costs.get(clamp(level) - 1);
    }

    /** Why a Nest can't go up a level, as a lang key under {@code primordia.ui.}, or "" if it can. */
    public static String refusal(int level, int evolutionLevel, boolean home, int homeLevel, boolean goals, int dna, boolean hasItems) {
        if (level >= MAX) return "nest.level.max";
        int next = level + 1;
        if (evolutionLevel < evolutionNeeded(next)) return "nest.level.evolve";
        if (!home && next > homeLevel - 1) return "nest.level.outpost";
        if (!goals) return "nest.level.goals";
        if (dna < dna(next)) return "nest.level.dna";
        if (!hasItems) return "nest.level.items";
        return "";
    }

    /**
     * The level an existing Nest starts at when levels arrive: its owner's evolution level, for free, and never so low
     * that its residents don't fit ({@code extraRoom} is room a past migration added).
     */
    public static int startingLevel(int evolutionLevel, int residents, int extraRoom) {
        int level = clamp(evolutionLevel);
        while (level < MAX && residents(level) + extraRoom < residents) level++;
        return level;
    }

    /**
     * The level a Nest that earned {@code earned} stands at: never past its owner's evolution level, and an outpost stays
     * below the home. What it earned is kept, so it rises again once it may.
     */
    public static int standing(int earned, int evolutionLevel, boolean home, int homeLevel) {
        int most = Math.min(clamp(evolutionLevel), home ? MAX : clamp(homeLevel - 1));
        return Math.min(clamp(earned), most);
    }

    /** True if a moved Nest that was the home takes that place back: only from a lower one, so moving several keeps the best. */
    public static boolean homeAgain(boolean wasHome, int earned, int homeLevel) {
        return wasHome && earned > homeLevel;
    }

    /** How close two of one player's Nests may stand, in blocks across the ground. */
    public static final int MIN_SPACING = 32;

    /** How many Nests a player may own: one, plus one per evolution level. */
    public static int maxNests(int evolutionLevel) {
        return 1 + Math.max(0, evolutionLevel);
    }

    /**
     * Why a player can't own one more Nest here, as a lang key under {@code primordia.msg.}, or "" if they can.
     * {@code owned} is how many they own now; {@code nearestOwn} is the ground distance to their nearest Nest in this
     * dimension, or a negative number if they have none there.
     */
    public static String placeRefusal(int owned, int evolutionLevel, double nearestOwn) {
        return placeRefusal(owned, evolutionLevel, nearestOwn, false);
    }

    /**
     * As above; {@code onRivalLand} is true inside a rival tribe's camp land ({@code RivalRules.onCampLand}), which is
     * never a place for a Nest (playtest, 22 Dec 2026: "can place nest within rival tribes").
     */
    public static String placeRefusal(int owned, int evolutionLevel, double nearestOwn, boolean onRivalLand) {
        if (onRivalLand) return "entity.nest_block.rival_land";
        if (owned >= maxNests(evolutionLevel)) return "entity.nest_block.too_many";
        if (nearestOwn >= 0 && nearestOwn < MIN_SPACING) return "entity.nest_block.too_close";
        return "";
    }
}
