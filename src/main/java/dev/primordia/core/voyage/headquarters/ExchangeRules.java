package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;

/**
 * What a headquarters' Exchange pays: every spice, every day, at its plain worth, though it tires of one as a post does
 * ({@link SpiceRules#glutFactor}). So a post's good day still pays more. A Trader's Floor pays what the best post of the empire pays
 * today, once in a while. Pure.
 */
public final class ExchangeRules {
    private ExchangeRules() {}

    /** What a capital sells of the blocks it is built of: so many at a time, and what they cost. */
    public static final int BLOCKS = 16, BLOCKS_PRICE = 100;
    /** How many kinds of them are shown at once. */
    public static final int BLOCKS_SHOWN = 5;

    /** What a lot fetches, of a spice sold here lately so many times. */
    public static int pays(int worth, int glut) {
        return Math.max(1, (int) Math.round(worth * SpiceRules.glutFactor(glut)));
    }

    /** What so many lots fetch one after the other. */
    public static int pays(int worth, int glut, int lots) {
        int sum = 0;
        for (int i = 0; i < lots; i++) sum += pays(worth, SpiceRules.glutAfterSale(glut, i));
        return sum;
    }

    /** The worth of a lot on the Floor: the best price a post pays today, and never less than the Exchange's. */
    public static int floor(Spice s, int best) {
        return Math.max(s.base, best);
    }
}
