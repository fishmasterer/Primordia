package dev.primordia.core.civ.roam;

import dev.primordia.core.civ.rival.RivalTrait;

/**
 * Which of an enemy's places a lord goes for (docs/wars.md), as in Bannerlord: rich ones, near their own border, more readily when their own
 * city is poor, less so when they like whoever owns it. Each is a factor on what raiding or besieging a place is worth, and 1 for a place
 * like any other. Pure. How much each counts follows Bannerlord; the scales are ours, and none is playtested.
 */
public final class TargetRules {
    private TargetRules() {}

    /** How many places round one tell whose land it lies in. */
    public static final int ROUND = 5;
    /** A city with food for fewer days than this is poor, and with none as poor as can be. */
    public static final int DAYS = 4;

    /**
     * How a place lies: {@code ours} of the {@link #ROUND} places nearest to it are the lord's side's. One deep in the enemy's land counts three quarters; Bannerlord's
     * lords never besiege one, but with our few places that would end wars between sides with one city each.
     */
    public static double border(int ours, int round) {
        return round <= 0 ? 1 : 0.75 + 0.5 * Math.min(1, 2.0 * ours / round);
    }

    /** A place's worth against what others of its kind are worth on average, for a siege. */
    public static double rich(double worth, double average) {
        return grows(worth, average, 0.33);
    }

    /** The same for a tribe, by its members, for a raid: there it counts for more. */
    public static double richTribe(int members, double average) {
        return grows(members, average, 0.5);
    }

    private static double grows(double worth, double average, double power) {
        return average <= 0 ? 1 : Math.max(0.6, Math.min(1.5, Math.pow(Math.max(0, worth) / average, power)));
    }

    /** What an empty store at home makes of a raid: up to half as much again. */
    public static double poor(long food, long aDay) {
        return aDay <= 0 ? 1 : 1 + 0.5 * (1 - Math.min(1, Math.max(0, food) / (double) (DAYS * aDay)));
    }

    /** What a lord thinks of the place's owner, -100 to 100: liking them takes up to four fifths off a raid, and disliking them adds a tenth. */
    public static double raidLiking(int opinion) {
        return liking(opinion, 0.8);
    }

    /** The same for a siege, of which it takes up to two fifths. */
    public static double siegeLiking(int opinion) {
        return liking(opinion, 0.4);
    }

    private static double liking(int opinion, double most) {
        double o = Math.max(-100, Math.min(100, opinion)) / 100.0;
        return o > 0 ? 1 - most * o : 1 - 0.1 * o;
    }

    /** A martial lord goes to war sooner than others, and a merchant or a devout one later. */
    public static double temper(RivalTrait trait) {
        return trait == RivalTrait.MARTIAL ? 1.15 : trait == RivalTrait.MERCHANT || trait == RivalTrait.DEVOUT ? 0.9 : 1;
    }

    /** How merciful a lord is to a city they took, by the temperament of theirs: from -2 for cruel to 2 ({@link dev.primordia.core.civ.war.LordSiegeRules#spoils}). */
    public static int mercy(RivalTrait trait) {
        return trait == RivalTrait.MARTIAL ? -1 : trait == RivalTrait.MERCHANT || trait == RivalTrait.DEVOUT ? 1 : 0;
    }

    /** What enemies seen near the end of a road add to keeping it, before distance: as much as {@link #SEEN} for those as strong as the lord. */
    public static final double SEEN = 1.5;

    public static double seen(double foes, double own) {
        return foes <= 0 ? 0 : SEEN * Math.min(1, Math.sqrt(foes / Math.max(0.01, own)));
    }
}
