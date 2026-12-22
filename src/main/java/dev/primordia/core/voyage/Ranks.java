package dev.primordia.core.voyage;

import java.util.Map;

/**
 * Voyage's ten ranks, from badge points ({@link Badges#points}). A rank opens tool tiers and a bigger fleet, and
 * takes nothing away. Pure. The names are lang keys under {@code primordia.ui.rank.}.
 */
public final class Ranks {
    private Ranks() {}

    public static final int MAX = 10;
    /** Points each rank needs, from rank 1. Every badge at its top tier is 144. */
    private static final int[] NEEDS = {0, 3, 7, 13, 21, 31, 44, 60, 80, 105};
    /** The rank that opens each tool tier: the first tier is everyone's. */
    private static final int[] TIER_RANK = {1, 3, 6};
    /** Tools above the first tier, by ship part id. One that isn't here is open to everyone. */
    private static final Map<String, Integer> TOOL_TIER = Map.of("beam", 2, "seeker", 2, "ground_bomb", 3,
            "cloud_seeder", 2, "vaporiser", 2, "ember_strike", 2, "frost_comet", 2, "shaper", 2, "river_line", 2, "tinter", 2);

    /** The rank these points reach, 1 to 10. */
    public static int rank(int points) {
        int r = 1;
        while (r < MAX && points >= NEEDS[r]) r++;
        return r;
    }

    /** Points a rank needs. */
    public static int needs(int rank) {
        return NEEDS[Math.max(1, Math.min(MAX, rank)) - 1];
    }

    /** The rank a tool needs. */
    public static int toolRank(String tool) {
        return TIER_RANK[TOOL_TIER.getOrDefault(tool, 1) - 1];
    }

    public static boolean allowsTool(int rank, String tool) {
        return rank >= toolRank(tool);
    }

    /** Allied ships that may follow a pilot of this rank: one to four. */
    public static int fleet(int rank) {
        return rank >= 9 ? 4 : rank >= 7 ? 3 : rank >= 4 ? 2 : 1;
    }
}
