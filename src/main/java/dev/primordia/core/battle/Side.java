package dev.primordia.core.battle;

/**
 * The side a blow comes from, as the striker has it: its own right or left, from above or from below. A guard is held to one of them too,
 * and turns a blow aside only where it comes in: a blow from the striker's right lands on the left of whoever faces it.
 */
public enum Side {
    HIGH, LEFT, RIGHT, LOW;

    /** The same side as whoever stands across from the striker has it. */
    public Side across() {
        return switch (this) {
            case LEFT -> RIGHT;
            case RIGHT -> LEFT;
            default -> this;
        };
    }

    /** Whether a guard held to this side, as the one who guards has it, meets a blow from that side of the striker's. */
    public boolean meets(Side blow) {
        return blow != null && this == blow.across();
    }

    /** Whether a kind of blow can come from this side: what comes down hard comes from above, and what sweeps comes round. A shove, and a hold, come straight in. */
    public boolean suits(BlowKind kind) {
        return switch (kind) {
            case QUICK -> true;
            case SWEEP -> this == LEFT || this == RIGHT;
            case HEAVY -> this == HIGH;
            case SHOVE, HOLD -> false;
        };
    }
}
