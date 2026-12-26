package dev.primordia.core.civ;

/**
 * How many families a town has places for, and when they come ({@code core.civ.family.FamilyPrice} is what they cost). The
 * places won from rival tribes have no beds of their own and always stay free for the players' own creatures.
 */
public final class FamilyRules {
    private FamilyRules() {}

    /** Ticks a family that was paid for is on the road: two minutes. */
    public static final int ROAD = 2 * 60 * 20;
    /** Days nobody moves in after a lost raid. */
    public static final int SCARED_DAYS = 2;
    /** The most citizens that arrive together. */
    public static final int FAMILY = 4;

    /**
     * Places families may take.
     *
     * @param population citizens now
     * @param cap        the most the town may have
     * @param won        how many of those are places won from rival tribes
     * @param houses     citizens its finished Houses make room for; none, no families
     * @param most       families stop at this many citizens
     */
    public static int room(int population, int cap, int won, int houses, int most) {
        return houses <= 0 ? 0 : Math.max(0, Math.min(cap - won, most) - population);
    }

    /** Whether families stay away for now: nothing to eat, or a town so unhappy that people would rather leave it. */
    public static boolean held(int food, boolean unhappy) {
        return food <= 0 || unhappy;
    }

    /** Whether families stay away because the town lost a raid. */
    public static boolean scared(long raidDay, boolean beaten, long online) {
        return !beaten && raidDay >= 0 && online - raidDay < SCARED_DAYS;
    }

    /** How many of a family live in a House of this many places before it stops hatching young: the last place is a friend's, unless one has it. */
    public static int grown(int places, boolean friend) {
        return friend ? places - 1 : Math.max(Math.min(FAMILY, places), places - 1);
    }
}
