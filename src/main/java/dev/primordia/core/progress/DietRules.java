package dev.primordia.core.progress;

/** How much hunger a food gives a creature body, by diet. Vanilla adds the full amount first; this is taken back. */
public final class DietRules {
    private DietRules() {}

    /** Wrong food gives only this share of its hunger. */
    public static final double WRONG_FOOD_SHARE = 0.25;
    /** Omnivores get a little less from everything. */
    public static final double OMNIVORE_SHARE = 0.85;

    /** Hunger points to take back after vanilla fed {@code nutrition}. */
    public static int hungerPenalty(Diet diet, boolean rightFood, int nutrition) {
        if (nutrition <= 0) return 0;
        if (!rightFood) return nutrition - (int) Math.floor(nutrition * WRONG_FOOD_SHARE);
        if (diet == Diet.OMNIVORE) return nutrition - (int) Math.ceil(nutrition * OMNIVORE_SHARE);
        return 0;
    }

    /** Bodies up to this complexity cost no extra hunger. */
    public static final int UPKEEP_FREE_COMPLEXITY = 25;
    /** Extra food exhaustion per second at the complexity cap (4 exhaustion = 1 hunger point). */
    public static final double UPKEEP_AT_CAP = 0.05;
    /** Upkeep is full at this complexity; the growth steps' extra 10 points (cap 110) cost no more. */
    public static final int UPKEEP_FULL_COMPLEXITY = 100;

    /**
     * Metabolic upkeep: a bigger, more complex body burns food faster, so hunger stays a real cost of a strong
     * design. 0 for a starter body; at the 100 cap it's 0.05 exhaustion a second, about 0.75 hunger a minute on
     * top of vanilla, so a steak covers roughly 25 minutes of upkeep.
     */
    public static double upkeepExhaustionPerSecond(int complexity) {
        int over = complexity - UPKEEP_FREE_COMPLEXITY;
        if (over <= 0) return 0;
        return UPKEEP_AT_CAP * Math.min(1.0, over / (double) (UPKEEP_FULL_COMPLEXITY - UPKEEP_FREE_COMPLEXITY));
    }
}
