package dev.primordia.core.nest;

/**
 * How long a new friend's pop-up waits for a word, and where its two buttons are ({@code client/FriendPopUp}). Time runs only while the
 * pop-up can be seen, so that nobody loses the choice behind another screen.
 */
public final class FriendCall {
    /** In milliseconds. */
    public static final int STAYS = 10_000;
    public static final int SWAP = 0, BOX = 1, NONE = -1;

    private long shown;
    private boolean over;

    /** One frame in which it was seen. True once, when its time has run out. */
    public boolean seen(long ms) {
        if (over) return false;
        shown += Math.clamp(ms, 0, 100);
        return over = shown >= STAYS;
    }

    /** How much of its time has gone, 0 to 1. */
    public double gone() { return Math.min(1, shown / (double) STAYS); }

    /** How long it has been seen, in milliseconds. */
    public long shown() { return shown; }

    /** Which of the places ({@code x, y, wide, high}) a finger is on, or {@link #NONE}. */
    public static int at(double[][] places, double x, double y) {
        for (int i = 0; i < places.length; i++) {
            double[] p = places[i];
            if (x >= p[0] && y >= p[1] && x < p[0] + p[2] && y < p[1] + p[3]) return i;
        }
        return NONE;
    }
}
