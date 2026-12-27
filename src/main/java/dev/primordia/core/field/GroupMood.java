package dev.primordia.core.field;

/** How a group in a battle holds, in the words a player is told instead of its Nerve. Pure. */
public enum GroupMood {
    STEADY, SHAKEN, WAVERING, RUNNING;

    /** The nerve under which a steady group is shaken, and a shaken one wavers. */
    private static final double SHAKES = 65, WAVERS = 35;
    /** How far above that it has to come before it is better again, so that the word doesn't flicker. */
    private static final double BACK = 7;

    /** What it is now, having been {@code was}. */
    public static GroupMood of(GroupMood was, double nerve, boolean broken) {
        if (broken) return RUNNING;
        if (nerve < WAVERS + (was == WAVERING ? BACK : 0)) return WAVERING;
        return nerve < SHAKES + (was == SHAKEN || was == WAVERING ? BACK : 0) ? SHAKEN : STEADY;
    }
}
