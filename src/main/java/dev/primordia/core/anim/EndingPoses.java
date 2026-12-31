package dev.primordia.core.anim;

import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.EndingBeats;

import static dev.primordia.core.anim.FightPose.Ch.*;

/** How the bodies hold themselves as the stage ends ({@link EndingBeats}). Seconds from its start. */
public final class EndingPoses {
    private EndingPoses() {}

    /** The one who ended it: looks up, and calls out as the look begins. */
    public static FightPose hero(double t) {
        double up = Ease.soft(0.3, 1.6, t), call = Ease.soft(EndingBeats.OPENS - 1, EndingBeats.OPENS - 0.4, t) * (1 - Ease.soft(EndingBeats.CARD, EndingBeats.CARD + 1, t));
        return FightPose.of(ON, 1, LEAN, 0.16 * call, HEAD, -0.12 - 0.36 * up, JAW, 0.9 * call, TAIL, 0.2 + 0.3 * call);
    }

    /** One of the town's own, glad and then still under the stars. */
    public static FightPose town(int i, double t) {
        double glad = Ease.soft(1.4 + 0.2 * (i % 4), 2.2 + 0.2 * (i % 4), t) * (1 - Ease.soft(EndingBeats.STARS - 0.5, EndingBeats.STARS + 0.3, t)), hop = Math.abs(Math.sin(t * 4.2 + i * 1.3));
        return FightPose.of(ON, 1, HOP, i % 3 == 1 ? 0.22 * hop * glad : 0, LEAN, 0.08 * hop * glad, HEAD, -0.36, JAW, (0.2 + 0.4 * hop) * glad, TAIL, 0.4);
    }

    /** A ruler in the ring, who calls as its own light goes up. */
    public static FightPose ruler(int i, int n, double t) {
        double call = Ease.soft(EndingBeats.beam(i, n) - 0.3, EndingBeats.beam(i, n) + 0.2, t);
        return FightPose.of(ON, 1, LEAN, 0.14 * call, HEAD, -0.1 - 0.34 * call, JAW, 0.6 * call * (0.8 + 0.2 * Math.sin(t * 5 + i)), TAIL, 0.4 * call);
    }
}
