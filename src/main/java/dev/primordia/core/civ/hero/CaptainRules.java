package dev.primordia.core.civ.hero;


/** How a hero leads a party of their own, and which way they go. How their fights end that nobody sees is {@link dev.primordia.core.civ.war.UnseenFight}. Pure. Distances in blocks. None of the numbers is playtested. */
public final class CaptainRules {
    private CaptainRules() {}

    /** How many of a player's heroes may lead a party at once, until names have ranks. */
    public static final int MOST = 1;
    /** A captain goes for foes this near the spot or the road they keep, and only this near when they go with somebody. */
    public static final int KEEPS = 128, BESIDE = 40;
    /** They fight this near those they go for, and are caught this near by those they run from. */
    public static final int MEETS = 24, CAUGHT = 12;
    /** The most troops of a player and their captains together in one battle. */
    public static final int TOGETHER = 96;
    /** The way a patrol is said to go, against what the party could walk: it always catches up. */
    private static final double STROLL = 0.8;

    /** How far along a road of this length a patrol is at this time, walking it to and fro at so many blocks a second. */
    public static double along(double length, double pace, long ticks) {
        if (length <= 0) return 0;
        double at = ticks / 20.0 * pace * STROLL % (2 * length);
        return at <= length ? at : 2 * length - at;
    }
}
