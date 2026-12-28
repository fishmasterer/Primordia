package dev.primordia.core.civ.rival;

/**
 * Who the guards let into a lord's great hall (docs/city-folk.md, "Who gets in"). As in Bannerlord somebody of standing walks in, somebody
 * nobody knows pays the guards, and an enemy is kept out unless they slip past in other clothes.
 */
public final class HallGate {
    private HallGate() {}

    public enum Access { FREE, BRIBE, SHUT }

    /** What a place must think of a town for its people to walk in. */
    public static final int KNOWN = 20;
    /** Days a bribe or a disguise holds, the day it was made counted. */
    public static final int BRIBED = 3, UNSEEN = 1;
    /** What the guards ask: so much, and as much again for each level of the place over the first by half. */
    private static final double BRIBE = 100;

    /**
     * @param town     whether they are of a town at all
     * @param war      whether it is at war with the place
     * @param relation what the place thinks of it
     */
    public static Access access(boolean town, boolean war, int relation) {
        if (!town) return Access.BRIBE;
        if (war || relation <= RivalCityRules.HOSTILE) return Access.SHUT;
        return relation >= KNOWN ? Access.FREE : Access.BRIBE;
    }

    public static double bribe(int level) {
        return BRIBE * (1 + 0.5 * (Math.max(1, level) - 1));
    }

    /** The chance to get by the guards in other clothes: even, better in the dark, and worse where the place is on its guard for a war. */
    public static double unseen(boolean night, boolean war) {
        return 0.5 + (night ? 0.2 : 0) - (war ? 0.1 : 0);
    }

    /** Whether leave until a day, that day counted, still holds. */
    public static boolean holds(long until, long today) {
        return until >= today;
    }
}
