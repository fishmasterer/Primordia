package dev.primordia.core.voyage.fight;

/**
 * Peace with the Gloam, the other way to the Kiln. Everyone starts at war with them. Peace is bought at one open price, less for
 * each lot of spice given first; while it lasts nobody waits at the stops, but a town's allies keep their ships at home, every
 * other empire thinks less of it, and nobody new allies with it. It ends when the town says so, or fires on them. Pure.
 */
public final class PeaceRules {
    private PeaceRules() {}

    /** What peace costs, before gifts. */
    public static final int PRICE = 24_000;
    /** How much less it costs for each lot of spice given to them since the last peace, and the least it ever costs. */
    public static final int A_LOT = 500, LEAST = 12_000;

    public static int price(int lots) {
        return (int) Math.max(LEAST, PRICE - (long) A_LOT * Math.max(0, lots));
    }

    /** Whether one more lot still makes it cheaper. */
    public static boolean cheaper(int lots) {
        return price(lots) > LEAST;
    }

    /** Whether a town's allies keep their ships at home on this day: all through the peace, and until the next dawn after it ended. */
    public static boolean grounded(boolean peace, long endedDay, long today) {
        return peace || endedDay == today;
    }
}
