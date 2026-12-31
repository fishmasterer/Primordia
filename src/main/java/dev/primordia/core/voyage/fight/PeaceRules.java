package dev.primordia.core.voyage.fight;

import dev.primordia.core.voyage.Deals;

/**
 * Peace with the Gloam, the other way to the Kiln. Everyone starts at war with them. Peace is bought at one open price, less for
 * each lot of spice given first; while it lasts nobody waits at the stops, but a town's allies keep their ships at home, every
 * other empire thinks less of it, and nobody new allies with it. It ends when the town says so, or fires on them. Pure.
 */
public final class PeaceRules {
    private PeaceRules() {}

    /** Whether one more lot of spice still makes peace cheaper. The price itself is {@link Deals#gloamPeace}. */
    public static boolean cheaper(long lots) {
        return Deals.gloamPeace(lots) > Deals.GLOAM_LEAST;
    }

    /** Whether a town's allies keep their ships at home on this day: all through the peace, and until the next dawn after it ended. */
    public static boolean grounded(boolean peace, long endedDay, long today) {
        return peace || endedDay == today;
    }
}
