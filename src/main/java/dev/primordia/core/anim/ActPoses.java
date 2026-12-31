package dev.primordia.core.anim;

import dev.primordia.core.anim.ApexMotion.Clip;
import dev.primordia.core.moment.Ease;

import static dev.primordia.core.anim.ApexMotion.beat;
import static dev.primordia.core.anim.FightPose.Ch.*;

/** How bodies hold themselves while a grand act is seen ({@link dev.primordia.core.moment.ActBeats}). */
public final class ActPoses {
    private ActPoses() {}

    private static final Clip CALLS = new Clip(false, beat(0, HEAD, 0), beat(8, LEAN, -0.12, SINK, 0.2, HEAD, 0.35, TAIL, -0.1), beat(15, LEAN, 0.32, HEAD, -0.5, JAW, 1, TAIL, 0.5, FLARE, 1),
            beat(30, LEAN, 0.3, HEAD, -0.48, JAW, 0.85, TAIL, 0.5, FLARE, 1), beat(40, HEAD, 0));

    /** Whoever calls one gathers itself, rears up and roars. Null once it is over, when the body is its own again. */
    public static FightPose call(double t) { return t < 0 || t >= 2 ? null : CALLS.at(t * 20); }

    /** One of a town on its Quiet Day: it looks to the bell, then lies down as the ring passes and gets up again. */
    public static FightPose rests(double t, double since) {
        double down = Ease.soft(0, 0.8, since) * (1 - Ease.soft(7, 8, t));
        return FightPose.of(ON, 1, HEAD, -0.2 * Ease.soft(0, 0.5, t) * (1 - down) + 0.3 * down, SINK, 0.5 * down, TAIL, -0.1 * down);
    }

    /** One that hears a Good Word: it looks up, then nods to the next. */
    public static FightPose hears(int i, double t) {
        double k = Ease.soft(0.3 + 0.1 * (i % 5), 0.9 + 0.1 * (i % 5), t) * (1 - Ease.soft(5.4, 6, t)), nods = Ease.soft(3, 3.4, t);
        return FightPose.of(ON, 1, HEAD, k * (Ease.mix(-0.4, -0.05, nods) + 0.22 * nods * Math.max(0, Math.sin(t * 6 + i))), TWIST, k * nods * 0.2 * (i % 2 == 0 ? 1 : -1), TAIL, 0.3 * k);
    }

    /** A guard at a Fat Purse, sitting down to count. By night it sleeps there. */
    public static FightPose counts(int i, double t, boolean night) {
        double down = Ease.soft(1.2 + 0.4 * i, 2.2 + 0.4 * i, t);
        return night ? FightPose.of(ON, 1, SINK, 0.55, HEAD, 0.5, TAIL, -0.2)
                : FightPose.of(ON, 1, SINK, 0.42 * down, YAW, (1 - down) * 0.6 * Math.sin(t * 3 + i), HEAD, down * (0.35 + 0.08 * Math.sin(t * 2.2 + i * 2)), PAW, down * Math.max(0, Math.sin(t * 2.2 + i)));
    }
}
