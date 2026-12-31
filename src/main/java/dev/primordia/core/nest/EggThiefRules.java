package dev.primordia.core.nest;

/**
 * Egg thieves (hatchery plan): one of a Nest raid goes for an egg set down near the Nest instead of the food, and
 * runs with it. Caught, it drops the egg as far along as it was; else it sets it down some way off and the egg goes
 * on growing there. The first raid on a player takes food only. Pure rules.
 */
public final class EggThiefRules {
    private EggThiefRules() {}

    /** Eggs this close to the Nest are seen, this far up or down. */
    public static final int NEAR = 20, UP = 8;
    /** A thief this close to an egg takes it, if nothing solid stands between them. */
    public static final double REACH = 2;
    /** After this long without reaching it, a thief goes for the food like the others. */
    public static final int SEEKS_TICKS = 45 * 20;
    /** It runs until it is this far from the Nest, or for this long: one that is shut in sets the egg down where it is. */
    public static final double HIDES = 56;
    public static final int RUNS_TICKS = 60 * 20;
    /** Its walk with the egg, so that a player who runs gains on it. */
    public static final double RUN_SPEED = 1.0;
    /** An egg they set down has at least this long left, so there is time to go after it. */
    public static final int LEAST_LEFT = 5 * 60 * 20;
    /** One of their kind this close to the egg as it hatches raises the hatchling. */
    public static final double KEEPS = 16;

    /** Whether one of a raid of {@code raiders} looks for eggs: never the leader, and never in a player's first raid. */
    public static boolean comes(boolean raidedBefore, int raiders) {
        return raidedBefore && raiders >= 2;
    }

    /** How far along an egg is once they have it, of {@code total}. */
    public static int held(int progress, int total) {
        return Math.max(0, Math.min(progress, total - LEAST_LEFT));
    }

    /** Whether a thief stops running. */
    public static boolean stops(double fromNest, long ran) {
        return fromNest >= HIDES || ran >= RUNS_TICKS;
    }
}
