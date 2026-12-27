package dev.primordia.core.civ.war;

/**
 * A rival lord who comes to a town of players itself in a war ({@code docs/town-wars.md}). Ours: a town is no fief in Bannerlord. It is
 * fought as a raid on the town ({@link TownRaidRules}) with the lord's own troops, and takes what a raid takes.
 */
public final class LordRaidRules {
    private LordRaidRules() {}

    /** How many of the lord's troops are in the town at once. The others come as these fall. */
    public static final int WAVE = 18;
    /** Online days a town that a lord took from is safe from every lord, as after a siege by another town. */
    public static final int SAFE = PlayerSiegeRules.IMMUNE_ANY;
    /** Online days the same side's lords stay away after one of them came, whoever won. */
    public static final int SAME = PlayerSiegeRules.IMMUNE_SAME;
    /** Blocks from the Hall at which a lord waits for the night. */
    public static final double CAMP = 90;
    /** A lord comes only with at least this many times the strength that stands guard in the town, as at a city. */
    public static final double ODDS = 2;

    /**
     * Whether a lord may come on this online day of the town.
     *
     * @param safe     the day until which no lord comes, or below 0
     * @param same     the day until which this lord's side stays away, or below 0
     * @param lastRaid the day the town was last raided, or below 0: never twice on one day
     */
    public static boolean may(long online, long safe, long same, long lastRaid) {
        return online >= dev.primordia.core.civ.rival.TownWarRules.YOUNG && online >= safe && online >= same && lastRaid != online;
    }

    /** Whether a lord is strong enough to try. */
    public static boolean dares(double lord, double guards) {
        return lord >= ODDS * guards;
    }
}
