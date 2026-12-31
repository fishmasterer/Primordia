package dev.primordia.core.anim;

import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.EndingBeats;
import dev.primordia.core.moment.LightRing.Light;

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

    /** Seconds the people of a city are taken up with the light that went by them. */
    public static final double GLAD = 5;

    /** One of a city that a last act takes, {@code s} seconds after its light went by: bows low to force, cheers for sway, and nods to its neighbour over a bargain. */
    public static FightPose street(Light way, int i, double s) {
        double k = Ease.soft(0, 0.5, s) * (1 - Ease.soft(GLAD - 0.7, GLAD, s)), hop = Math.abs(Math.sin(s * 4.4 + i * 1.3));
        return switch (way) {
            case FORCE -> FightPose.of(ON, 1, LEAN, -0.26 * k, SINK, 0.24 * k, HEAD, 0.5 * k, TAIL, -0.2 * k);
            case TRADE -> FightPose.of(ON, 1, LEAN, -0.08 * k * hop, HEAD, (0.36 * hop - 0.05) * k, TWIST, (i % 2 == 0 ? 0.2 : -0.2) * k, REACH, 0.06 * k, TAIL, 0.2 * k);
            default -> FightPose.of(ON, 1, HOP, i % 3 == 1 ? 0.25 * hop * k : 0, LEAN, 0.14 * hop * k, HEAD, -0.33 * k, JAW, (0.3 + 0.35 * hop) * k, TAIL, 0.5 * k);
        };
    }

    /** A ruler in the ring, who calls as its own light goes up. */
    public static FightPose ruler(int i, int n, double t) {
        double call = Ease.soft(EndingBeats.beam(i, n) - 0.3, EndingBeats.beam(i, n) + 0.2, t);
        return FightPose.of(ON, 1, LEAN, 0.14 * call, HEAD, -0.1 - 0.34 * call, JAW, 0.6 * call * (0.8 + 0.2 * Math.sin(t * 5 + i)), TAIL, 0.4 * call);
    }
}
