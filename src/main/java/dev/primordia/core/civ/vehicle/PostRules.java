package dev.primordia.core.civ.vehicle;

/** Numbers of loading posts, and how long a crew that runs between two of them waits. All ours. */
public final class PostRules {
    private PostRules() {}

    /** Ticks between two stacks: a full hold of 54 takes 27 seconds. */
    public static final int EVERY = 10;
    /** Blocks from a post to the side of a vehicle it serves. */
    public static final double REACH = 7;
    /** Two posts nearer than this may both serve one vehicle, so no crew runs between them. */
    public static final double APART = 2 * REACH + 4;
    /** Slots what touches it must have to count as a chest. */
    public static final int CHEST = 27;
    /** The most items it can be told to keep to, how many of them its title names, and the most letters of a name of its own. */
    public static final int ITEMS = 9, NAMED = 2, NAME = 24;
    /** How far from a post a crew parks, and how much higher or lower. */
    public static final double NEAR = 3, FAR = 5;
    public static final int[] LEVELS = {0, 1, -1, 2, -2};
    /** Ticks with nothing coming aboard after which a crew takes what it has, and after which a hold with no free slot counts as full. */
    public static final int QUIET = 30 * 20, FULL = 2 * 20;

    /** Seconds after which a crew that can't unload says so. */
    public static final int TELLS = 60;

    /** Whether a crew stays to be loaded. One with nothing aboard always does. */
    public static boolean waits(boolean empty, boolean room, long quiet) {
        return empty || quiet < (room ? QUIET : FULL);
    }
}
