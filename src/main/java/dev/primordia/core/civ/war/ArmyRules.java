package dev.primordia.core.civ.war;

/**
 * When rival lords gather an army and how long it holds (docs/lord-armies.md), after Bannerlord's sums. They gather only to besiege.
 * None of the numbers is playtested.
 */
public final class ArmyRules {
    private ArmyRules() {}

    /** What a siege with an army has to be worth for one to be gathered: twice what a lord needs to go alone. */
    public static final double GATHERS = 0.2;
    /** What a siege or a defence has to be worth to an army for it to go on. With nothing worth that, it breaks up. */
    public static final double FLOOR = 0.1 / 3;
    /** How full a party has to be to gather an army or to be called to one: more than this share of what it set out with. */
    public static final double FULL = 0.6;
    /** A lord is called from no further than this many times the usual gap between cities. */
    public static final double REACH = 8;
    /** Of a side's lords, the share that may be in armies at once, rounded up. */
    public static final double SHARE = 0.7;
    /** What following the call is worth to a called lord, where everything else is worth about 1; and to one who ran short on the way. */
    public static final double FOLLOWS = 20, SHORT = 10;
    /** An army gathers at a place of its own at least this far from its target, in usual gaps; the wait is counted from when its leader is this near that place. */
    public static final double APART = 0.66, NEAR = 0.4;
    /** For this long the leader waits for nearly everybody; after it for fewer by the hour. */
    public static final long WAITS = 3 * 24000L, HOUR = 1000;
    public static final double NEARLY_ALL = 0.9, LATER = 0.75, BY_THE_HOUR = 0.01;
    /** Cohesion at first; under {@link #WEAK} an army wants less, under {@link #BREAKS} it breaks up unless it is besieging. */
    public static final double COHESION = 100, WEAK = 40, BREAKS = 30;
    /** How much each lord who joined, and each who starves or is down to a handful, takes off the cohesion a day, on top of 2. */
    public static final double EACH = 0.25;
    /** A party of this few or fewer is a handful. */
    public static final int HANDFUL = 10;
    /** Ours, where theirs pays influence: a lord whose army ended gathers no other for this many days. */
    public static final int RESTS = 3;
    /** A lord weighs gathering an army this often, four times a day. */
    public static final long WEIGHS = 6000;

    /** Dawns of food a lord needs to gather an army or to be called: more than half of what one carries, as in Bannerlord. */
    public static final int FED = dev.primordia.core.civ.roam.RoamRules.FOOD / 2 + 1;

    /** Whether a party is full and fed enough: to gather an army, or to be called. */
    public static boolean fit(int troops, int full, int food, int needs) {
        return full > 0 && troops > FULL * full && food >= needs;
    }

    /** How many more of a side's lords may be called. */
    public static int room(int lords, int inArmies) {
        return Math.max(0, (int) Math.ceil(SHARE * lords - inArmies));
    }

    /**
     * Whether a lord gathers an army for a siege. It has to be worth {@link #GATHERS} with everyone's strength, and no less than
     * going alone: where a lord could do it alone both are worth the same, and the army wins. Then by chance, certain from 1.
     */
    public static boolean gathers(double withArmy, double alone, double roll) {
        return withArmy > GATHERS && withArmy >= alone && roll < withArmy;
    }

    /** The share of the called strength that has to stand with the leader before they set out, so long after the wait began. */
    public static double enough(long waited) {
        if (waited <= WAITS) return NEARLY_ALL;
        return Math.max(0, LATER - BY_THE_HOUR * ((waited - WAITS) / HOUR));
    }

    public static boolean setsOut(double joined, double all, long waited) {
        return all <= 0 || joined / all > enough(waited);
    }

    /** What a day takes off an army's cohesion: 2.6 with one lord joined and all well, 2.9 with two. */
    public static double fall(int joined, int starving, int handfuls) {
        return 2 + EACH * (joined + (starving + 1) / 2.0 + 0.5 + (handfuls + 1) / 2.0);
    }

    /** What an army's sieges and defences are worth to it by its cohesion: all from {@link #WEAK} up, nothing at a quarter of that. */
    public static double will(double cohesion) {
        if (cohesion >= WEAK) return 1;
        return cohesion <= WEAK / 4 ? 0 : cohesion / WEAK;
    }

    /** Whether an army breaks up for want of cohesion. One that is besieging holds until nearly none is left. */
    public static boolean breaks(double cohesion, boolean besieging) {
        return besieging ? cohesion <= 0.1 : cohesion < BREAKS;
    }

    /** More than half of its parties starving ends an army. */
    public static boolean starves(int starving, int parties) {
        return starving * 2 > parties;
    }
}
