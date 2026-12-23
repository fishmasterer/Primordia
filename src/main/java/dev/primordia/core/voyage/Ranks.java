package dev.primordia.core.voyage;

import java.util.Map;

/**
 * Voyage's ten ranks, from badge points ({@link Badges#points}). A rank opens tool tiers and takes
 * nothing away. Pure. The names are lang keys under {@code primordia.ui.rank.}.
 */
public final class Ranks {
    private Ranks() {}

    public static final int MAX = 10;
    /** Points each rank needs, from rank 1. Every badge at its top tier is 144. */
    private static final int[] NEEDS = {0, 3, 7, 13, 21, 31, 44, 60, 80, 105};
    /** The rank that opens each tool tier: the first tier is everyone's. */
    private static final int[] TIER_RANK = {1, 3, 6};
    /** Tools above the first tier, by ship part id. One that isn't here is open to everyone. */
    private static final Map<String, Integer> TOOL_TIER = Map.ofEntries(Map.entry("beam", 2), Map.entry("seeker", 2), Map.entry("ground_bomb", 3),
            Map.entry("cloud_seeder", 2), Map.entry("vaporiser", 2), Map.entry("ember_strike", 2), Map.entry("frost_comet", 2), Map.entry("shaper", 2), Map.entry("river_line", 2),
            Map.entry("tinter", 2), Map.entry("repair_pack", 2), Map.entry("static_lance", 2), Map.entry("particle_beam", 3), Map.entry("rain_bringer", 2), Map.entry("dry_wind", 2));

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

    /** The most allied ships that may follow a pilot, as in Spore. */
    public static final int MOST_ALLIES = 5;

    /** Allied ships that may follow a pilot with this many master badges (those at their top tier): one for every two, and one to begin with. */
    public static int fleet(int masters) {
        return Math.max(1, Math.min(MOST_ALLIES, masters / 2));
    }
}
