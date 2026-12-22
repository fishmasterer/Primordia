package dev.primordia.core.companion;

/**
 * When a wild alpha, giant or apex counts as stuck, and what it does about it. One instance per creature; the entity
 * calls {@link #check} every {@link #CHECK_TICKS} ticks while it has something to fight and carries out the
 * {@link Step} it gets back. Standing below a player it can't reach is stuck too: that is how one was shot down for
 * free. Pure rules; {@code neoforge.entity.BossUnstick} looks at the world and does the steps.
 */
public final class BossStuck {
    /** What to do now. */
    public enum Step {
        NONE,
        /** Look for a way to its target, and leap or break out if there is none. */
        FREE_ITSELF,
        /** Nothing worked: go back to its lair at full health. */
        GO_HOME
    }

    public static final int CHECK_TICKS = 10;
    /** Checks without progress before the first try (3 s), and between tries (1.5 s). */
    public static final int FIRST_TRY = 6, RETRY = 3;
    /** Checks without progress before it goes home (20 s). */
    public static final int HOME_AT = 40;
    /** Getting this much nearer to its target is progress. */
    public static final double CLOSER = 1.0;

    /** The deepest drop it walks off, in blocks. Anything deeper it treats as a wall. */
    public static final int MAX_DROP = 3;
    /** How high a leap takes it out of a hole, and how far across. */
    public static final int LEAP_UP = 12, LEAP_ACROSS = 6;
    /** It breaks through walls this many blocks thick, of blocks no harder than this (iron bars yes, obsidian no). */
    public static final int WALL = 4;
    public static final float MAX_HARDNESS = 5;

    private int stalled;
    private double best = Double.MAX_VALUE;

    /**
     * One check during a fight.
     *
     * @param progress whether it is getting somewhere: it landed a blow, has its target in reach, or is walking a way
     *                 that leads all the way there
     * @param distance how far off its target is
     */
    public Step check(boolean progress, double distance) {
        if (progress || distance <= best - CLOSER) {
            best = distance;
            stalled = 0;
            return Step.NONE;
        }
        stalled++;
        if (stalled >= HOME_AT) {
            reset();
            return Step.GO_HOME;
        }
        return stalled >= FIRST_TRY && (stalled - FIRST_TRY) % RETRY == 0 ? Step.FREE_ITSELF : Step.NONE;
    }

    /** No fight, or a new target: start over. */
    public void reset() {
        stalled = 0;
        best = Double.MAX_VALUE;
    }

    public int stalled() { return stalled; }

    /** Whether a block this hard ({@code destroySpeed}, negative for unbreakable) gives way to it. */
    public static boolean breaks(float hardness) {
        return hardness >= 0 && hardness <= MAX_HARDNESS;
    }
}
