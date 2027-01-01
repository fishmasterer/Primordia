package dev.primordia.core.anim;

import dev.primordia.core.anim.ApexMotion.Beat;
import dev.primordia.core.anim.ApexMotion.Clip;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.GrantBeats;

import java.util.Map;

import static dev.primordia.core.anim.ApexMotion.beat;
import static dev.primordia.core.anim.FightPose.Ch.*;

/** How the bodies hold themselves while an apex's move becomes a player's ({@link GrantBeats}). Ticks from the moment the power lands, so what is before it is below 0. */
public final class GrantPoses {
    private GrantPoses() {}

    private static final double START = -GrantBeats.LANDS * 20, FLOWS = (GrantBeats.FLOWS - GrantBeats.LANDS) * 20;

    private static Clip clip(Beat... b) { return new Clip(false, b); }

    /** It bows right down, stays there, comes up and breathes its light out. */
    private static final Clip GIVES = gives(0.1), /* one that stands on its arms, which would leave the ground */ STANDS = gives(0.02);

    private static Clip gives(double up) { return clip(beat(START + 6), beat(START + 30, LEAN, -0.26, SINK, 0.3, HEAD, 0.5, TAIL, 0.3, FLARE, 0.4), beat(FLOWS - 6, LEAN, -0.27, SINK, 0.31, HEAD, 0.54, TAIL, 0.3, FLARE, 0.4),
            beat(FLOWS + 8, LEAN, up, HEAD, -0.1, JAW, 0.3, TAIL, 0.4, FLARE, 1), beat(-14, LEAN, up * 1.3, HEAD, -0.2, JAW, 0.45, TAIL, 0.45, FLARE, 1), beat(-1, LEAN, 0.02, HEAD, 0.1, JAW, 0.1, TAIL, 0.3, FLARE, 0.6)); }

    /** And makes its move beside them, once, and then stands there proudly. */
    private static final Map<String, Clip> SHOWS = MoreGrantPoses.with(MoreGrantPoses.SHOWS, Map.of(
            "mire", clip(beat(-1, SINK, 0.16, HEAD, 0.2, JAW, 0.1), beat(0, LEAN, -0.02, REACH, 0.1, HEAD, -0.12, JAW, 0.95), beat(22, LEAN, 0, REACH, 0.06, HEAD, -0.12, JAW, 0.8), beat(34, LEAN, 0.1, HEAD, -0.25, JAW, 0.2, FLARE, 1), beat(60, LEAN, 0.14, HEAD, -0.35, JAW, 0.7, FLARE, 1)),
            "ravager", clip(beat(-1, SINK, 0.1, HEAD, 0.4), beat(0, LEAN, 0.16, HEAD, -0.2, JAW, 0.7, TAIL, 0.5, FEET, 0.2), beat(16, LEAN, 0.2, HEAD, -0.35, JAW, 0.8, TAIL, 0.6, FEET, 0.2), beat(34, LEAN, 0.06, HEAD, -0.1, JAW, 0.2, TAIL, 0.4), beat(60, LEAN, 0.12, HEAD, -0.3, JAW, 0.6, TAIL, 0.6)),
            "scree", clip(beat(-1, SINK, 0.1, ARMS, 1), beat(0, LEAN, 0, SINK, 0.06, ARMS, 2.3, WIDE, 0.5, ELBOW, 0.3, HEAD, -0.3, JAW, 0.6, FLARE, 1), beat(30, LEAN, 0.05, ARMS, 2.4, WIDE, 0.6, ELBOW, 0.3, HEAD, -0.35, JAW, 0.7, FLARE, 1), beat(52, ARMS, 0.7, WIDE, 0.4, HEAD, -0.15, JAW, 0.2, FLARE, 0.6)),
            "wreck", clip(beat(-1, SINK, 0.1, ARMS, 2.6), beat(0, SINK, 0.1, ARMS, 1.2, WIDE, 0.3, ELBOW, 0.2, HEAD, 0.1, JAW, 0.3), beat(12, SINK, 0.06, ARMS, 2, WIDE, 0.5, ELBOW, 0.4, HEAD, -0.25, JAW, 0.6, WORK, -0.6), beat(40, ARMS, 2.1, WIDE, 0.6, ELBOW, 0.4, HEAD, -0.3, JAW, 0.6, WORK, -1), beat(60, ARMS, 0.8, WIDE, 0.4, HEAD, -0.15, JAW, 0.2))));

    /** Its spirit does the same as the one who beat it, larger. */
    private static final Map<String, Clip> SPIRITS = MoreGrantPoses.with(MoreGrantPoses.SPIRITS, Map.of(
            "mire", clip(beat(-4, SINK, 0.3, HEAD, 0.4), beat(0, LEAN, -0.04, REACH, 0.14, HEAD, -0.12, JAW, 1), beat(20, LEAN, -0.02, REACH, 0.1, HEAD, -0.12, JAW, 0.9), beat(38, LEAN, 0.2, HEAD, -0.35, JAW, 0.9, FLARE, 1)),
            "ravager", clip(beat(-4, SINK, 0.3, HEAD, 0.6), beat(0, LEAN, -0.1, REACH, 0.14, HEAD, 0.4, JAW, 0.6, TAIL, 0.5, PAW, 1), beat(8, LEAN, 0.2, REACH, 0.1, HEAD, -0.45, JAW, 0.8, FEET, 0.4), beat(26, LEAN, 0.22, HEAD, -0.45, JAW, 1, FEET, 0.4), beat(46, LEAN, 0.1, HEAD, -0.2, JAW, 0.6, TAIL, 0.5)),
            "scree", clip(beat(-4, SINK, 0.4, HEAD, 0.4), beat(0, LEAN, 0.2, ARMS, 2.2, WIDE, 0.6, ELBOW, 0.3, HEAD, -0.3, JAW, 0.8, FLARE, 1), beat(40, LEAN, 0.24, ARMS, 2.5, WIDE, 0.8, ELBOW, 0.3, HEAD, -0.4, JAW, 1, FLARE, 1)),
            "wreck", clip(beat(-4, SINK, 0.4, HEAD, 0.4), beat(0, LEAN, 0.2, ARMS, 2.2, WIDE, 0.6, ELBOW, 0.4, HEAD, -0.3, JAW, 0.8, WORK, -1), beat(40, LEAN, 0.24, ARMS, 2.5, WIDE, 0.9, ELBOW, 0.3, HEAD, -0.4, JAW, 1, WORK, -1))));

    private static final Beat LOOKS = beat(START, HEAD, -0.1), BOWS = beat(START + 34, HEAD, -0.05), WAITS = beat(FLOWS, HEAD, -0.25), TAKES = beat(FLOWS + 22, HEAD, -0.3, LEAN, 0.06);

    /** The player of a befriended apex, by its body: watches it bow, is filled with its light, and makes its move. */
    private static final Map<String, Clip> HELPED = MoreGrantPoses.with(MoreGrantPoses.HELPED, Map.of(
            "mire", clip(LOOKS, BOWS, WAITS, TAKES, beat(-10, HEAD, -0.35, LEAN, 0.1, JAW, 0.2), beat(-1, SINK, 0.16, HEAD, 0.2), beat(0, LEAN, -0.06, REACH, 0.12, HEAD, -0.2, JAW, 0.95), beat(24, LEAN, -0.04, REACH, 0.08, HEAD, -0.2, JAW, 0.8), beat(30, SINK, 0.08, HEAD, 0.1, JAW, 0.1), beat(44, HEAD, -0.3, LEAN, 0.1, JAW, 0.4, TAIL, 0.4)),
            "ravager", clip(LOOKS, BOWS, WAITS, TAKES, beat(-10, HEAD, -0.35, LEAN, 0.1, JAW, 0.2), beat(-1, SINK, 0.16, HEAD, 0.5), beat(0, LEAN, -0.12, REACH, 0.14, HEAD, 0.5, JAW, 0.3, TAIL, 0.5), beat(12, LEAN, -0.1, REACH, 0.12, HEAD, 0.45, JAW, 0.3, TAIL, 0.5), beat(28, LEAN, 0.1, HEAD, -0.3, JAW, 0.5, TAIL, 0.5)),
            "scree", clip(LOOKS, BOWS, WAITS, TAKES, beat(-10, HEAD, -0.35, LEAN, 0.1, JAW, 0.2), beat(-1, LEAN, 0.2, HEAD, 0.1, FEET, 0.5), beat(0, SINK, 0.16, LEAN, -0.06, HEAD, 0.2), beat(12, LEAN, 0.1, HEAD, -0.22, JAW, 0.5), beat(50, LEAN, 0.12, HEAD, -0.32, JAW, 0.4, TAIL, 0.3)),
            "wreck", clip(LOOKS, BOWS, WAITS, TAKES, beat(-10, HEAD, -0.35, LEAN, 0.1, JAW, 0.2), beat(-1, LEAN, 0.2, HEAD, -0.4), beat(0, SINK, 0.18, HEAD, 0.3), beat(14, LEAN, 0.1, HEAD, -0.22, JAW, 0.4), beat(50, LEAN, 0.12, HEAD, -0.3, JAW, 0.3, TAIL, 0.3))));

    private static final Beat WARY = beat(START, SINK, 0.12, HEAD, 0.1, JAW, 0.2), STILL = beat(FLOWS - 4, SINK, 0.1, HEAD, 0.08, JAW, 0.15), SWELLS = beat(FLOWS + 20, LEAN, 0.06, HEAD, -0.2, JAW, 0.3, TAIL, 0.2), ROARS = beat(-14, LEAN, 0.14, HEAD, -0.4, JAW, 0.6, TAIL, 0.4);

    /** And of one that was beaten. */
    private static final Map<String, Clip> FOUGHT = MoreGrantPoses.with(MoreGrantPoses.FOUGHT, Map.of(
            "mire", clip(WARY, STILL, SWELLS, ROARS, beat(-1, SINK, 0.18, HEAD, 0.2), beat(0, LEAN, -0.08, REACH, 0.14, HEAD, -0.12, JAW, 1), beat(10, LEAN, -0.04, REACH, 0.1, HEAD, -0.12, JAW, 0.95), beat(18, LEAN, 0.16, REACH, -0.08, HEAD, -0.2, JAW, 0.5), beat(40, LEAN, 0.14, HEAD, -0.4, JAW, 0.7, TAIL, 0.4)),
            "ravager", clip(WARY, STILL, SWELLS, ROARS, beat(-1, SINK, 0.26, LEAN, -0.2, HEAD, 0.9), beat(0, LEAN, -0.16, REACH, 0.16, HEAD, 0.55, JAW, 0.4, TAIL, 0.6), beat(5, LEAN, 0.3, REACH, 0.14, HEAD, -0.7, JAW, 0.6, TAIL, -0.3), beat(18, LEAN, 0.24, REACH, 0.08, HEAD, -0.6, JAW, 0.6), beat(44, LEAN, 0.14, HEAD, -0.35, JAW, 0.6, TAIL, 0.4)),
            "scree", clip(WARY, STILL, SWELLS, ROARS, beat(-1, SINK, 0.3, HEAD, 0.8), beat(0, SINK, 0.4, HEAD, 1), beat(33, SINK, 0.4, HEAD, 0.9), beat(39, LEAN, 0.2, HEAD, -0.4, JAW, 0.8, TAIL, 0.5), beat(60, LEAN, 0.14, HEAD, -0.35, JAW, 0.5, TAIL, 0.4)),
            "wreck", clip(WARY, STILL, SWELLS, ROARS, beat(-6, SINK, 0.34, HEAD, 0.7), beat(-1, SINK, 0.36, HEAD, 0.75), beat(2, LEAN, 0.22, HEAD, -0.35, JAW, 1, TAIL, 0.5), beat(40, LEAN, 0.18, HEAD, -0.35, JAW, 0.9, TAIL, 0.5))));

    private static final FightPose THROWN = FightPose.of(ON, 1, FEET, 1, JAW, 1, KICK, 1, HEAD, -0.3);

    /** A foe on its way through the air, or lying there, so far over onto its side, degrees. */
    public static FightPose thrown(double over) { return over == 0 ? FightPose.NONE : THROWN.with(KEEL, over); }

    /**
     * The tick of its death at which one that was beaten lies there, all through the scene. It has to be the very end: on a tick of the fall
     * that is held for longer than a tick, every frame moves the body on and the next tick throws it back, and it shakes.
     */
    public static int fallen(String body) { return DeathMotion.ticks(body, true); }

    /** How far its colour and light have gone out of it by then, 0 to 1. */
    public static double faded(double t) { return Ease.soft(0.6, GrantBeats.LANDS - 0.4, t); }

    /** @param t seconds since it began */
    public static FightPose apex(String body, double t) {
        double k = (t - GrantBeats.LANDS) * 20;
        return k < -1 ? (body.equals("scree") || body.equals("wreck") || body.equals("colossus") || body.equals("ribwalker") || body.equals("mantis") ? STANDS : GIVES).at(k) : SHOWS.get(body).at(k);
    }

    public static FightPose spirit(String body, double t) { return SPIRITS.get(body).at((t - GrantBeats.LANDS) * 20); }

    public static FightPose player(String body, boolean friend, double t) { return (friend ? HELPED : FOUGHT).get(body).at((t - GrantBeats.LANDS) * 20); }
}
