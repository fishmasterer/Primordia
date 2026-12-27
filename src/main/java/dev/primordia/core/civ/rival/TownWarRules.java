package dev.primordia.core.civ.rival;

/**
 * A town of players, with the towns allied to it, as one side in the wars of {@link Wars} ({@code docs/town-wars.md}). It is weighed
 * like any other side. What is here is ours: what spares players who are new or away.
 */
public final class TownWarRules {
    private TownWarRules() {}

    /** Dawns between a war declared on players and the first move in it. */
    public static final int WARNING = 1;
    /** Days a town has stood before anyone declares war on it. */
    public static final int YOUNG = 3;
    /** Ticks nobody of a side has been there before its wars stand still: 10 minutes. */
    public static final long AWAY = 12000;
    /** Ticks a war players declared themselves goes on whether they are there or not: a day. */
    public static final long OWN = 24000;
    /** Dawns before a town that asked for peace and was refused may ask again. */
    public static final int ASK_AGAIN = 2;
    /** What being a ruler's nemesis adds to how much that ruler dislikes a town, of 100. */
    public static final double NEMESIS = 25;

    /**
     * Whether a war of players stands still.
     *
     * @param away     ticks since any of them was there, 0 while one is
     * @param declared ticks since they declared it themselves, or under 0 if they did not
     */
    public static boolean still(long away, long declared) {
        return away >= AWAY && (declared < 0 || declared >= OWN);
    }

    /** Whether war may be declared on a town: someone is there, it has stood long enough, and nothing it did or agreed spares it. */
    public static boolean open(boolean on, long daysStood, boolean spared) {
        return on && daysStood >= YOUNG && !spared;
    }

    /** Why a side went to war, as the screen names it. */
    public enum Reason {STRENGTH, BORDER, LAND}

    /**
     * The first reason that holds: they are clearly stronger, most of what lies next to them is yours, or else the land to gain.
     *
     * @param border of all that lies next to them, the share that is yours
     */
    public static Reason reason(double theirStrength, double yourStrength, double border) {
        return theirStrength >= 1.5 * yourStrength ? Reason.STRENGTH : border >= 0.5 ? Reason.BORDER : Reason.LAND;
    }

    public static boolean mayAsk(long day, long refused) {
        return refused < 0 || day - refused >= ASK_AGAIN;
    }
}
