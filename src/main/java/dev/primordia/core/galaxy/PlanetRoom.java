package dev.primordia.core.galaxy;

/**
 * How many generated planets a server may have open at once. What one costs is its chunks (docs/runtime-planets.md), so
 * a server with memory to spare has room for more.
 */
public final class PlanetRoom {
    private PlanetRoom() {}

    /** The usual, on any server. As a setting, it also lets a server with the memory open more. */
    public static final int USUAL = 6;
    /** The most a server opens by itself: past this the one thread that runs them all is what gives out. */
    public static final int MOST = 16;
    /** What a planet with one player on it takes at view distance {@link #VIEW}, in MB, with some to spare. */
    private static final int EACH = 128, VIEW = 10;
    /** What is left for the rest of the game, in MB. */
    private static final int REST = 2048;

    /**
     * @param set    the server's setting: any number but {@link #USUAL} is exact
     * @param memory the most memory the game may use, in MB
     * @param view   the server's view distance, in chunks
     */
    public static int most(int set, long memory, int view) {
        if (set != USUAL) return set;
        double wide = (2 * view + 1) / (2.0 * VIEW + 1);
        double each = EACH * Math.max(1, wide * wide);
        return (int) Math.clamp((long) ((memory - REST) / each), USUAL, MOST);
    }
}
