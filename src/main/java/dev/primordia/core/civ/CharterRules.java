package dev.primordia.core.civ;

/**
 * Charters (research 12, charters-design.md): a town earns one at level 3 and another at level 5, and founds a city of
 * its own with each on one of its Claim Posts, well away from its Hall and every other city.
 */
public final class CharterRules {
    private CharterRules() {}

    public static final int FIRST_LEVEL = 3, SECOND_LEVEL = 5, MAX = 2;
    /** A Charter city stands at least this far from the town's Hall and from any other city. */
    public static final int MIN_DISTANCE = 256;

    /** Charters a town has earned at a level. */
    public static int earned(int level) {
        return (level >= FIRST_LEVEL ? 1 : 0) + (level >= SECOND_LEVEL ? 1 : 0);
    }

    /** Charters still owed to a town that has taken {@code taken}. */
    public static int owed(int level, int taken) {
        return Math.max(0, earned(level) - taken);
    }

    /** Why a Charter can't found a city here, or null if it can. */
    public static String refusal(boolean ownPost, double fromHall, double nearestCity, int founded) {
        if (!ownPost) return "Use a Charter on one of your town's Claim Posts.";
        if (founded >= MAX) return "Your town has founded all the cities its Charters allow.";
        if (fromHall < MIN_DISTANCE) return "Too near your Hall: a Charter city needs " + MIN_DISTANCE + " blocks (" + (int) fromHall + " here).";
        if (nearestCity < MIN_DISTANCE) return "Too near another city: a Charter city needs " + MIN_DISTANCE + " blocks (" + (int) nearestCity + " here).";
        return null;
    }
}
