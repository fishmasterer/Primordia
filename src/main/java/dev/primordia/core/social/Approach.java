package dev.primordia.core.social;

/**
 * How a wild creature reads the way you come at it, on top of your standing with its species: sneaking and
 * offering food bring you closer before it reacts, sprinting does the opposite. A meat-eater that would attack
 * warns first so you can back away, and a curious creature comes over to look at someone who keeps calm.
 */
public final class Approach {
    private Approach() {}

    /** Multipliers on the distance a creature flees or turns on you at. */
    public static final double CROUCH = 0.6, SPRINT = 1.4, OFFERING = 0.5;

    /** How much nearer (below 1) or further (above 1) it reacts to you, by how you move and what you hold out. */
    public static double factor(boolean crouching, boolean sprinting, boolean offersFood) {
        return (crouching ? CROUCH : 1) * (sprinting && !crouching ? SPRINT : 1) * (offersFood ? OFFERING : 1);
    }

    // ---- the warning ----------------------------------------------------------------------------------------

    /** A warning lasts this long; once it has turned on you it stays turned this long. */
    public static final int WARN_TICKS = 3 * 20, PROVOKED_TICKS = 20 * 20;
    /** Closer than this, or having closed half the distance, is taking the warning as a dare. */
    public static final double TOO_CLOSE = 2.5, CLOSED_SHARE = 0.5;
    /** Out of its range this long, and it stands down. */
    public static final int BACKED_OFF_TICKS = 20;

    public enum Step { WARN, STAND_DOWN, ATTACK }

    /** A species that hates you attacks on sight; so do giants and the apex. Everyone else warns first. */
    public static boolean warns(Reputation.Band band, boolean apexOrGiant) {
        return band != Reputation.Band.HOSTILE && !apexOrGiant;
    }

    /**
     * What a warning creature does next.
     *
     * @param distance      how far you are now
     * @param startDistance how far you were when the warning began
     * @param warnedTicks   how long it has been warning
     * @param outTicks      how long you have been out of its range in a row
     * @param sprinting     whether you are sprinting (at it or not: it can't tell)
     */
    public static Step warning(double distance, double startDistance, int warnedTicks, int outTicks, boolean sprinting) {
        if (outTicks >= BACKED_OFF_TICKS) return Step.STAND_DOWN;
        if (outTicks > 0) return Step.WARN; // backing away: it holds
        if (distance < TOO_CLOSE || distance < startDistance * CLOSED_SHARE) return Step.ATTACK;
        if (sprinting && warnedTicks >= 10 && distance < startDistance) return Step.ATTACK;
        return warnedTicks >= WARN_TICKS ? Step.ATTACK : Step.WARN;
    }

    // ---- curiosity ------------------------------------------------------------------------------------------

    /** How far off a curious creature notices you, and how close it comes at the nearest. */
    public static final double CURIOUS_RANGE = 12, NEAREST = 2.5;
    /** It looks you over for this long, then leaves you be for the cooldown. */
    public static final int LOOK_TICKS = 8 * 20, VISIT_TICKS = 20 * 20, COOLDOWN_TICKS = 60 * 20;
    /** Let it stand by you this long and it has sniffed you: a little standing, once a day for each species. */
    public static final int SNIFF_TICKS = 3 * 20, SNIFF_STANDING = 2;
    /** Moving faster than this (blocks a tick; a walk is about 0.2, a sneak 0.07) is not keeping calm. */
    public static final double CALM_SPEED = 0.15;

    /** About half of all creatures are the curious kind; it is part of the animal, fixed by its id. */
    public static boolean curious(long idBits) {
        long h = idBits * 0x9E3779B97F4A7C15L;
        return ((h ^ (h >>> 32)) & 1) == 0;
    }

    /** Standing still or sneaking, not sprinting. */
    public static boolean calm(boolean sprinting, double speed) {
        return !sprinting && speed < CALM_SPEED;
    }

    /** A species that is Neutral or better may come and look. */
    public static boolean welcome(Reputation.Band band) {
        return band.ordinal() >= Reputation.Band.NEUTRAL.ordinal();
    }

    /** How close it comes: just outside the distance it would shy away at, and never nearer than {@link #NEAREST}. */
    public static double standOff(double fleeDistance) {
        return Math.max(NEAREST, fleeDistance + 1);
    }
}
