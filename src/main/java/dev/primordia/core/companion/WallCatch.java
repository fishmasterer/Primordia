package dev.primordia.core.companion;

import dev.primordia.core.skill.TechniqueRules;

/**
 * A body that hangs on a wall by its claws ({@link dev.primordia.core.skill.Talent#WALL_CATCH}): when it catches it, how long it holds on, and what ends
 * it. Kept by the game of whoever's body it is. Pure.
 */
public final class WallCatch {
    public enum Does {NOTHING, CATCHES, HANGS, LEAPS}

    /** One tick of a body: whether it may hang at all, where it is, how it moves up or down in blocks a tick, and what is pressed. */
    public record Tick(boolean able, boolean onGround, boolean againstWall, boolean inWater, double up, boolean sneaks, boolean jump) {}

    private int left;
    /** Whether it has caught a wall since it was last on the ground or leapt off one, and whether Jump was down already. */
    private boolean spent, held = true;

    public boolean on() { return left > 0; }

    public Does tick(Tick t) {
        boolean pressed = t.jump && !held;
        held = t.jump;
        if (t.onGround || t.inWater) spent = false;
        if (left > 0) {
            left--;
            if (!t.able || t.onGround || t.inWater || t.sneaks || !t.againstWall) left = 0;
            else if (pressed) {
                left = 0;
                spent = false;
                return Does.LEAPS;
            }
            return left > 0 ? Does.HANGS : Does.NOTHING;
        }
        // On its way up it goes on up: it may be jumping onto the wall, or going over a ledge.
        if (!t.able || spent || t.up > 0 || !TechniqueRules.catches(t.onGround, t.againstWall, t.inWater, -t.up, t.sneaks)) return Does.NOTHING;
        spent = true;
        left = TechniqueRules.CATCH_TICKS;
        return Does.CATCHES;
    }
}
