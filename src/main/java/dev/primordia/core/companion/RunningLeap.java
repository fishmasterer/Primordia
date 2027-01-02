package dev.primordia.core.companion;

import dev.primordia.core.skill.TechniqueRules;

/**
 * A jump out of a long enough sprint goes further ({@code Talent.RUNNING_LEAP}): once a jump, in the first tick off the ground, for the ground would take half of it
 * back. Told once a tick, before the body moves, on the game of whoever moves it.
 */
public final class RunningLeap {
    private int ran;
    private boolean stood, pressed;

    /**
     * @param able    whether it runs on its own feet and knows how: not in water, riding, gliding or flying
     * @param ground  whether it stands on something
     * @param sprints whether it sprints
     * @param jump    whether Jump is held
     * @param up      how fast it goes up
     * @param pounces whether something else has pushed this jump already: a pounce
     * @return whether it gets its push now
     */
    public boolean tick(boolean able, boolean ground, boolean sprints, boolean jump, double up, boolean pounces) {
        boolean leaps = able && stood && pressed && !ground && up > 0 && !pounces && sprints && ran >= TechniqueRules.LEAP_AFTER_TICKS;
        ran = able && sprints ? Math.min(ran + 1, TechniqueRules.LEAP_AFTER_TICKS) : 0;
        stood = ground;
        pressed = jump;
        return leaps;
    }
}
