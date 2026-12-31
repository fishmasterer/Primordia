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

    /** Days between two sales on a Trader's Floor. */
    public static final int FLOOR_DAYS = 3;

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

    /** Days until the Floor is open to a town again, 0 if it is now. */
    public static long rest(long last, long day) {
        return last < 0 ? 0 : Math.max(0, FLOOR_DAYS - (day - last));
    }
}
