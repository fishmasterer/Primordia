package dev.primordia.core.anim;

import dev.primordia.core.civ.rival.CityFront.Kind;

import static dev.primordia.core.anim.FightPose.Ch.*;

/** How the people before a rival's gate hold themselves ({@link dev.primordia.core.civ.rival.CityFront}). Seconds from any time on. */
public final class GatePoses {
    private GatePoses() {}

    /** Seconds from one step of a drill to the next, which is the drum's beat too. */
    public static final double STEP = 2;

    /** @param nth which of them: 0 is the one who leads */
    public static FightPose of(Kind kind, int nth, double t) {
        return switch (kind) {
            case RAIDER -> nth == 10 ? drums(t) : nth == 0 ? calls(t) : drills(t);
            case PREACHER -> nth == 0 ? welcomes(t) : sings(nth, t);
            case TRADER -> nth == 0 ? welcomes(t) : FightPose.of(ON, 1, HEAD, 0.12 + 0.12 * Math.sin(t * 0.9 + nth * 2), YAW, 0.25 * Math.sin(t * 0.6 + nth), TAIL, 0.15 + 0.1 * Math.sin(t * 2 + nth));
            case BUILDER -> nth == 0 ? FightPose.of(ON, 1, LEAN, -0.1, REACH, 0.1, HEAD, -0.35 + 0.06 * Math.sin(t), JAW, Math.max(0, 0.3 * Math.sin(t * 3)), TAIL, 0.3) : works(nth, t);
            case HERMIT -> FightPose.of(ON, 1, HEAD, 0.35);
        };
    }

    /** All of them at once: down, lunge, and back. */
    private static FightPose drills(double t) {
        double u = t % STEP / STEP, out = bump(u, 0.12, 0.42), down = bump(u, 0, 0.2);
        return FightPose.of(ON, 1, LEAN, 0.06 + 0.3 * out, REACH, 0.4 * out, STEP_, 0.35 * out, SINK, 0.16 * down, HEAD, -0.15 * out, JAW, 0.5 * out, TAIL, 0.1 + 0.2 * out);
    }

    private static final FightPose.Ch STEP_ = FightPose.Ch.STEP;

    private static FightPose calls(double t) {
        double u = t % STEP / STEP, k = bump(u, 0, 0.3);
        return FightPose.of(ON, 1, LEAN, 0.12 * k, HEAD, -0.1 - 0.3 * k, JAW, 0.9 * k, TAIL, 0.3);
    }

    private static FightPose drums(double t) {
        double k = bump(t % (STEP / 2) / (STEP / 2), 0, 0.5);
        return FightPose.of(ON, 1, LEAN, 0.2 * k, HEAD, 0.35 - 0.3 * k, TAIL, 0.2);
    }

    private static FightPose welcomes(double t) {
        double k = 0.5 + 0.5 * Math.sin(t * 1.4);
        return FightPose.of(ON, 1, LEAN, 0.1 + 0.12 * k, HEAD, -0.25, ROLL, 0.12 * Math.sin(t * 1.4), JAW, 0.15 + 0.3 * k, TAIL, 0.45);
    }

    private static FightPose sings(int i, double t) {
        double beat = Math.sin(t * 2.6 + i * 0.3);
        return FightPose.of(ON, 1, LEAN, 0.05 + 0.03 * beat, HEAD, -0.32 + 0.05 * beat, JAW, 0.3 + 0.25 * Math.abs(beat), TWIST, 0.1 * Math.sin(t * 1.3), TAIL, 0.35);
    }

    private static FightPose works(int i, double t) {
        double k = bump((t * 0.8 + i * 0.37) % 1, 0.2, 0.7);
        return FightPose.of(ON, 1, LEAN, 0.16 * (1 - k), REACH, 0.12 * k, HEAD, -0.1 + 0.5 * k, TAIL, 0.1);
    }

    /** Up from the first and down again by the second, 0 to 1. */
    private static double bump(double u, double a, double b) { return u <= a || u >= b ? 0 : Math.sin(Math.PI * (u - a) / (b - a)); }
}
