package dev.primordia.core.companion;

/**
 * Jump pressed a moment too late, just off an edge, or a moment too early, just before landing, still jumps. It never adds a jump: from the
 * edge it is the one the body had not used, and before landing it is the next one. Told once a tick, before the body moves.
 */
public final class JumpGrace {
    /** How long after walking off an edge a jump still counts, ticks; and for a body whose Jump does something else in the air, which has it from the third. */
    public static final int LATE = 4, LATE_WINGED = 2;
    /** How long before landing a press is kept. */
    public static final int EARLY = 4;

    public enum Does { NOTHING, JUMP_NOW, PRESS }

    private boolean held, walkedOff;
    private int aloft, kept;

    /**
     * @param jump   whether Jump is held
     * @param ground whether the body stands on something
     * @param able   whether it moves on its own feet: not in water, on a ladder, riding or flying
     * @param airs   whether Jump in the air is already for something: wings, or a jump pack
     * @param up     how fast it goes up
     * @return JUMP_NOW to jump off the edge it has just left, PRESS to hold Jump for this tick
     */
    public Does tick(boolean jump, boolean ground, boolean able, boolean airs, double up) {
        boolean pressed = jump && !held;
        held = jump;
        if (!able) {
            reset();
            return Does.NOTHING;
        }
        if (ground) {
            boolean press = kept > 0 && !jump;
            kept = aloft = 0;
            walkedOff = true;
            return press ? Does.PRESS : Does.NOTHING;
        }
        aloft++;
        if (up > 0) walkedOff = false; // it jumped, or was thrown
        kept = Math.max(0, kept - 1);
        if (!pressed) return Does.NOTHING;
        if (walkedOff && aloft <= (airs ? LATE_WINGED : LATE)) {
            walkedOff = false;
            return Does.JUMP_NOW;
        }
        if (!airs) kept = EARLY;
        return Does.NOTHING;
    }

    private void reset() {
        walkedOff = false;
        aloft = kept = 0;
    }
}
