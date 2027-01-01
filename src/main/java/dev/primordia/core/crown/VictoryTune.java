package dev.primordia.core.crown;

/** The tune played in an arena that is won, until everyone is taken home: which of its lengths fits the wait. They are made by {@code tools/sounds/victory.py}. */
public final class VictoryTune {
    private VictoryTune() {}

    /** Ticks each takes, its last chord included, shortest first: after a scene for a beaten apex, for a friend, and with no scene. */
    private static final int[] TICKS = {267, 334, 467};
    /** With less time than this left nothing starts. */
    private static final int LEAST = 100;

    public static int lengths() { return TICKS.length; }

    public static int ticks(int which) { return TICKS[which]; }

    /** The longest that ends in time; the shortest, cut off, if none does; -1 for none at all. */
    public static int pick(int left) {
        if (left < LEAST) return -1;
        int which = 0;
        for (int i = 1; i < TICKS.length; i++) if (TICKS[i] <= left) which = i;
        return which;
    }
}
