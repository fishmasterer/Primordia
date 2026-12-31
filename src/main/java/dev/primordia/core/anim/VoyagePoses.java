package dev.primordia.core.anim;

import dev.primordia.core.moment.Ease;

import static dev.primordia.core.anim.FightPose.Ch.*;

/** How bodies hold themselves in the space stage's big moments (docs/space-moments.md). Seconds are the moment's. */
public final class VoyagePoses {
    private VoyagePoses() {}

    /** One who stops and looks up, from {@code from}; {@code i} of a few, who don't all do it at once. */
    public static FightPose looksUp(int i, double from, double t) {
        double k = Ease.soft(from + i * 0.12, from + 0.8 + i * 0.12, t);
        return FightPose.of(ON, 1, LEAN, 0.1 * k, HEAD, -0.42 * k + 0.02 * Math.sin(t * 1.7 + i), TAIL, 0.25 * k);
    }

    /** One who sets something down by {@code set}, straightens up from {@code up}, and looks after the light that goes up from it. */
    public static FightPose setsDown(double set, double up, double t) {
        double k = Ease.soft(0.1, set, t) * (1 - Ease.soft(up, up + 0.7, t));
        return FightPose.of(ON, 1, LEAN, -0.22 * k, REACH, 0.3 * k, HEAD, 0.2 * k - 0.35 * Ease.soft(up, up + 0.7, t), TAIL, 0.3);
    }
}
