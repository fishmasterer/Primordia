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
}
