package dev.primordia.core.companion;

/**
 * How a hurt companion gets well by itself: in the box (creature storage) within a day of play, and more slowly beside its owner once a
 * fight is over, so that resting stays the better way. One that has fainted recovers by {@link dev.primordia.core.nest.Recovery} instead.
 * Pure rules; the world side is {@code nest/CreatureStorage} and {@code nest/PackSkills}.
 */
public final class Resting {
    private Resting() {}

    /** From nothing to full health in the box (20 minutes), and with its owner (30). */
    public static final int BOX_TICKS = 24_000, WITH_YOU_TICKS = 36_000;
    /** Beside its owner it starts this long after the last blow it took (15 s), as a boss does. */
    public static final int QUIET_TICKS = RecoveryRules.FIGHT_OVER_TICKS;
    /** How often it mends beside its owner, in ticks. */
    public static final int STEP = 100;

    /** The share of its health one in the box has after {@code ticks} there. */
    public static float inBox(float share, long ticks) {
        return (float) Math.min(1, Math.max(0, share) + Math.max(0, ticks) / (double) BOX_TICKS);
    }

    /** Whether one beside its owner mends now: it fights nobody, and nothing has touched it for a while. */
    public static boolean mends(long now, long lastBlow, boolean fighting) {
        return !fighting && now - lastBlow >= QUIET_TICKS;
    }

    /** The health one {@link #STEP} beside its owner gives back. */
    public static float step(float maxHealth) { return maxHealth * STEP / WITH_YOU_TICKS; }
}
