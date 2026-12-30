package dev.primordia.core.anim;

import dev.primordia.core.look.Quirks;
import dev.primordia.core.tribe.TribeMarket.Face;

import static dev.primordia.core.anim.FightPose.Ch.*;

/** How a rival's chief shows what it makes of the goods before it (docs/tribe-market.md): with its body, before any word is read. */
public final class ChiefFace {
    private ChiefFace() {}

    /** How long it takes to go from one to the next, in seconds. */
    public static final double TURNS = 0.25;

    private static final FightPose WAITING = FightPose.of(HEAD, 0.1), FAR = FightPose.of(YAW, -0.85, HEAD, -0.28, TWIST, -0.25, LEAN, 0.05, TAIL, -0.3),
            NEAR = FightPose.of(HEAD, 0.34, ROLL, 0.42, JAW, 0.12, LEAN, -0.04), FAIR = FightPose.of(HEAD, 0.02, LEAN, 0.04, TAIL, 0.3),
            GENEROUS = FightPose.of(HEAD, -0.32, LEAN, 0.16, TAIL, 0.8, FLARE, 1);

    /** Its body {@code t} seconds after it made up its mind: it nods to a fair swap, twice and then now and again, and hops for a generous one. */
    public static FightPose pose(Face f, double t) {
        return switch (f) {
            case WAITING -> WAITING;
            case FAR -> FAR;
            case NEAR -> NEAR;
            case FAIR -> {
                double in = t % 3.2, nod = in < 1.1 ? Math.max(0, Math.sin(in / 1.1 * 4 * Math.PI)) : 0;
                yield FAIR.plus(HEAD, 0.34 * nod).plus(JAW, 0.3 * nod);
            }
            case GENEROUS -> {
                double hop = Math.abs(Math.sin(t * 5.2));
                yield GENEROUS.plus(HOP, 0.32 * hop).plus(JAW, 0.4 + 0.4 * hop);
            }
        };
    }

    /** On the way from what it thought before. */
    public static FightPose pose(Face was, Face is, double t) {
        double k = Math.min(1, t / TURNS);
        return pose(was, 0).to(pose(is, t), k * k * (3 - 2 * k));
    }

    /** How far the whole body turns away, in degrees. */
    public static double turned(Face was, Face is, double t) {
        double k = Math.min(1, t / TURNS);
        return turned(was) + (turned(is) - turned(was)) * k * k * (3 - 2 * k);
    }

    private static double turned(Face f) { return f == Face.FAR ? 34 : f == Face.NEAR ? -12 : 0; }

    public static Quirks.Eye eyes(Face f) {
        return switch (f) {
            case FAR -> Quirks.Eye.ANGRY;
            case NEAR -> Quirks.Eye.HALF;
            case GENEROUS -> Quirks.Eye.HAPPY;
            default -> Quirks.Eye.OPEN;
        };
    }
}
