package dev.primordia.core.wild;

/**
 * Family life in a wild herd: which members are young, how close the young keep to a grown one, who stands up for
 * them, and what happens to a herd that loses its alpha. Pure rules; see {@code neoforge/wild/HerdLives}.
 */
public final class HerdLife {
    private HerdLife() {}

    /** A herd has young from this member on (the third is its alpha), each with this chance. */
    public static final int FIRST_YOUNG = 4;
    public static final double YOUNG_CHANCE = 0.5;
    /** A young one keeps within this of its guardian, and trots back once it is this far off. */
    public static final double STAY_CLOSE = 2.5, TOO_FAR = 5;
    /** Grown herd members this close to a young one that is hurt turn on whoever hurt it. */
    public static final double GUARD_RANGE = 10;
    /** Young ones play (a chase and a hop) for this long, about this often when they have a playmate. */
    public static final int PLAY_TICKS = 4 * 20;
    public static final double PLAY_CHANCE = 0.2;
    /** A herd without its alpha gets a new one after a day: its strongest grown member. */
    public static final int SUCCESSION_TICKS = 24000;

    private static long mix(long seed, int member) {
        long h = (seed + member * 0x9E3779B97F4A7C15L) * 0xBF58476D1CE4E5B9L;
        return h ^ (h >>> 31);
    }

    /** Whether the herd's {@code member}th creature (counted from 1 as they spawn) is young. */
    public static boolean young(long herdSeed, int member) {
        if (member < FIRST_YOUNG) return false;
        return Math.floorMod(mix(herdSeed, member), 1000) < YOUNG_CHANCE * 1000;
    }

    /** How much growing a young one spawned in a herd still has to do, as a share of a full childhood (0.3 to 1). */
    public static double growthLeft(long herdSeed, int member) {
        return 0.3 + 0.7 * Math.floorMod(mix(herdSeed ^ 0x5DEECE66DL, member), 1000) / 999.0;
    }

    /** What a young one does next beside its guardian. */
    public enum Young { STAY, FOLLOW, PLAY }

    /**
     * @param toGuardian how far its guardian is
     * @param playmate   whether another young one is close by
     * @param roll       a random number from 0 to 1
     */
    public static Young next(double toGuardian, boolean playmate, double roll) {
        if (toGuardian > TOO_FAR) return Young.FOLLOW;
        return playmate && roll < PLAY_CHANCE ? Young.PLAY : Young.STAY;
    }
}
