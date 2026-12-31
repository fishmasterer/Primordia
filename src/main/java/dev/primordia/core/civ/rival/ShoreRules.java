package dev.primordia.core.civ.rival;

import javax.annotation.Nullable;

/**
 * A neighbour that has seen how a city was won makes itself a little harder to win the same way, for a while: more Defenders after Force,
 * a party after Influence and its own nation's deliveries after Trade. Ours, not Spore's. Pure.
 */
public final class ShoreRules {
    private ShoreRules() {}

    public static final int DAYS = 6, MOST = 2;
    private static final double DEFENDERS = 0.15;
    private static final int MOOD = 10, DELIVERIES = 2, DELIVERY = 6;

    /** What a city does against a way: once or twice over, until a day of the world. */
    public record Shore(Bar way, int times, long until) {}

    /** What it does now that a city near it was won by {@code way}: more of the same, up to a point, or that instead of what it did before. */
    public static Shore next(@Nullable Shore was, Bar way, long today) {
        int times = was != null && was.way() == way && was.until() > today ? Math.min(MOST, was.times() + 1) : 1;
        return new Shore(way, times, today + DAYS);
    }

    private static int times(@Nullable Shore s, Bar way) {
        return s == null || s.way() != way ? 0 : s.times();
    }

    public static int defenders(int sum, @Nullable Shore s) {
        return (int) Math.round(sum * (1 + DEFENDERS * times(s, Bar.FORCE)));
    }

    public static double mood(double mood, @Nullable Shore s) {
        int more = MOOD * times(s, Bar.SWAY);
        return more == 0 ? mood : Math.min(100, mood + more);
    }

    /** What its nation's carts take off whoever leads its Trade, in points a day. */
    public static int trade(@Nullable Shore s) {
        return DELIVERIES * DELIVERY * times(s, Bar.TRADE);
    }
}
