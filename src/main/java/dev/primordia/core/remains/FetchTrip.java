package dev.primordia.core.remains;

/** How long a companion is gone to fetch what lies in its owner's old bones. */
public final class FetchTrip {
    private FetchTrip() {}

    /** Digging, and the least it takes, seconds. */
    private static final int LEAST = 15;
    /** Blocks a second it covers, there and back. */
    private static final double SPEED = 10;
    /** The longest trip, and the one to bones that lie in another world. */
    public static final int ANOTHER_WORLD = 180;

    /** Seconds until it is back from bones so many blocks away. */
    public static int seconds(double blocks) { return (int) Math.min(ANOTHER_WORLD, LEAST + 2 * Math.max(0, blocks) / SPEED); }
}
