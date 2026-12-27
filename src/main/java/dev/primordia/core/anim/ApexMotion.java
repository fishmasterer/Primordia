package dev.primordia.core.anim;

import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;

import java.util.EnumMap;
import java.util.Map;

import static dev.primordia.core.anim.FightPose.Ch.*;

/**
 * How an apex carries itself through its moves, in place of the poses every creature shares. A move is a few held poses on
 * its own clock: the wind-up as a share of the tell, so that it always lands when the blow does, then ticks from the blow on.
 * It is read straight off that clock ({@link Clock}), so a full turn is never drawn unwinding. A body leans, turns and drops its head by shares of
 * its own size ({@link FightPose}), so these fit any sculpture; {@link dev.primordia.core.look.ApexLook} names them.
 */
public final class ApexMotion {
    private ApexMotion() {}

    /** One held pose. {@code at} runs from -1, the start of the tell, to 0, the blow, and then on in ticks. */
    private record Beat(double at, FightPose pose) {}

    /** @param held it keeps the pose of the blow for as long as the strike lasts, and only then goes on */
    private record Clip(boolean held, Beat... beats) {
        FightPose at(double t) {
            if (t <= beats[0].at) return beats[0].pose;
            for (int i = 1; i < beats.length; i++) {
                if (t > beats[i].at) continue;
                double k = (t - beats[i - 1].at) / (beats[i].at - beats[i - 1].at);
                // A blow comes faster and faster; everything else eases in and out.
                return beats[i - 1].pose.to(beats[i].pose, beats[i].at == 0 ? k * k : k * k * (3 - 2 * k));
            }
            return beats[beats.length - 1].pose;
        }
    }

    private static Beat beat(double at, Object... v) { return new Beat(at, FightPose.of(v).with(ON, 1)); }

    private static final Beat READY = new Beat(-1, FightPose.NONE);

    private static Beat over(double at) { return new Beat(at, FightPose.NONE); }

    /** The Redcrag Ravager: all weight, low to the ground, and it leads with its head or its club. */
    private static final Map<Kind, Clip> RAVAGER = new EnumMap<>(Map.of(
            // Scrapes, digs its tusks in, shoves off and rips them up out of the clay.
            Kind.FURROW, new Clip(false, READY,
                    beat(-0.75, SINK, 0.12, HEAD, 0.4, PAW, 1, TAIL, 0.4),
                    beat(-0.35, SINK, 0.2, LEAN, -0.12, REACH, -0.1, HEAD, 0.75, PAW, 1, TAIL, 0.6),
                    beat(-0.15, SINK, 0.27, LEAN, -0.22, REACH, -0.14, HEAD, 0.95, TAIL, 0.8),
                    beat(0, SINK, 0.12, LEAN, -0.08, REACH, 0.12, HEAD, 0.6, TAIL, -0.1, JAW, 0.3),
                    beat(3, LEAN, 0.32, REACH, 0.16, HEAD, -0.75, JAW, 0.6, TAIL, -0.4),
                    beat(9, LEAN, 0.26, REACH, 0.12, HEAD, -0.65, JAW, 0.5, TAIL, -0.3),
                    over(18)),
            // Winds its club back to one side, looking over its shoulder, then goes all the way round.
            Kind.WHIRL, new Clip(false, READY,
                    beat(-0.55, SINK, 0.16, TWIST, -0.35, CURL, -1.1, YAW, -0.5, TAIL, 0.3, HEAD, 0.2, SPIN, -20),
                    beat(-0.3, SINK, 0.2, TWIST, -0.45, CURL, -1.4, YAW, -0.6, TAIL, 0.35, HEAD, 0.25, SPIN, -32),
                    beat(0, SINK, 0.08, HOP, 0.05, TWIST, 0.35, CURL, 1.3, YAW, 0.4, TAIL, 0.1, SPIN, 170),
                    beat(4, SINK, 0.1, HOP, 0.02, TWIST, 0.3, CURL, 1.2, YAW, 0.3, SPIN, 320),
                    beat(9, SINK, 0.2, TWIST, 0.1, CURL, 0.5, HEAD, 0.2, SPIN, 368),
                    new Beat(17, FightPose.of(SPIN, 360))),
            // Up on its front feet, and the back ones kick: one, two, and then both.
            Kind.DUST_KICK, new Clip(false, READY,
                    beat(-0.65, SINK, 0.1, LEAN, -0.16, HEAD, 0.3, TAIL, 0.7),
                    beat(-0.48, LEAN, -0.26, HOP, 0.07, TWIST, 0.22, HEAD, 0.35, TAIL, 0.9, KICK, 0.55),
                    beat(-0.34, LEAN, -0.16, TWIST, -0.05, HEAD, 0.3, TAIL, 0.7),
                    beat(-0.18, LEAN, -0.26, HOP, 0.07, TWIST, -0.22, HEAD, 0.35, TAIL, 0.9, KICK, 0.55),
                    beat(0, LEAN, -0.38, HOP, 0.16, HEAD, 0.45, TAIL, 1, KICK, 1),
                    beat(4, SINK, 0.18, LEAN, -0.05, HEAD, 0.3, TAIL, 0.3),
                    over(9))));

    static {
        // Head down, scraping, then rocked back; it runs with its horns level.
        RAVAGER.put(Kind.CHARGE, new Clip(true, READY,
                beat(-0.7, SINK, 0.14, HEAD, 0.45, PAW, 1, TAIL, 0.4),
                beat(-0.25, SINK, 0.18, HEAD, 0.6, REACH, -0.08, PAW, 1, TAIL, 0.6),
                beat(-0.1, SINK, 0.25, LEAN, -0.08, REACH, -0.15, HEAD, 0.65, TAIL, 0.7),
                beat(0, SINK, 0.1, LEAN, -0.1, REACH, 0.12, HEAD, 0.55, JAW, 0.2, TAIL, 0.2),
                over(8)));
        // Tusks low on one side, then up and across to the other.
        RAVAGER.put(Kind.GORE_SWEEP, new Clip(false, READY,
                beat(-0.45, SINK, 0.14, HEAD, 0.45, YAW, -0.75, ROLL, -0.35, TWIST, -0.2),
                beat(-0.2, SINK, 0.18, HEAD, 0.55, YAW, -0.9, ROLL, -0.4, TWIST, -0.28, REACH, -0.06),
                beat(0, SINK, 0.08, HEAD, 0.3, YAW, 0.15, TWIST, 0.08, REACH, 0.12, JAW, 0.3),
                beat(3, HEAD, -0.3, YAW, 0.95, ROLL, 0.45, TWIST, 0.28, LEAN, 0.12, REACH, 0.1, JAW, 0.5),
                beat(7, HEAD, -0.2, YAW, 0.8, ROLL, 0.35, TWIST, 0.22, LEAN, 0.08, JAW, 0.3),
                over(15)));
        // Looks back at whoever is behind it, club high, and drops the whole of its hind end on them.
        RAVAGER.put(Kind.TAIL_SLAM, new Clip(false, READY,
                beat(-0.4, LEAN, -0.16, TAIL, 1, YAW, 0.6, HEAD, 0.15, TWIST, 0.15),
                beat(-0.18, LEAN, -0.22, TAIL, 1.25, YAW, 0.7, HEAD, 0.15, TWIST, 0.18, HOP, 0.03),
                beat(0, LEAN, 0.12, SINK, 0.24, TAIL, -0.6, YAW, 0.4),
                beat(5, LEAN, 0.08, SINK, 0.2, TAIL, -0.4, YAW, 0.2),
                over(13)));
    }

    /** Whether the apex with this body makes a move in its own way. */
    public static boolean owns(String body, Kind k) { return clip(body, k) != null; }

    private static Clip clip(String body, Kind k) {
        return "ravager".equals(body) ? RAVAGER.get(k) : null;
    }

    /**
     * The pose for a moment of a move, or null if the body has no way of its own to make it.
     *
     * @param ticks  how long it has been in this phase, with the part of a tick
     * @param length how long the tell is
     * @param strike how long the strike took, for the recovery after it
     */
    public static FightPose pose(String body, Kind k, Phase p, double ticks, double length, double strike) {
        Clip c = clip(body, k);
        if (c == null) return null;
        return switch (p) {
            case TELL -> c.at(Math.min(0, ticks / Math.max(1, length) - 1));
            case STRIKE -> c.at(c.held ? 0 : ticks);
            case RECOVERY -> c.at(c.held ? ticks : strike + ticks);
            default -> null;
        };
    }

    /** One body's place in its move, told once a tick. */
    static final class Clock {
        /** How many ticks it takes to come out of a move that was cut short. */
        private static final int EASE = 5;

        private String body;
        private Kind kind;
        private Phase phase = Phase.NONE;
        private int ticks, length, strike, eased = EASE;
        private FightPose left = FightPose.NONE;

        /** @param body the sculpted body it wears, or null */
        void tick(String body, RigAnimator.Combat c) {
            // A tell with no length is only a borrowed pose (a snort), and no move.
            Phase now = owns(body, c.kind()) && !(c.phase() == Phase.TELL && c.length() <= 0) ? c.phase() : Phase.NONE;
            if (now != Phase.TELL && now != Phase.STRIKE && now != Phase.RECOVERY) now = Phase.NONE;
            if (now == phase && (now == Phase.NONE || c.kind() == kind)) {
                ticks++;
                if (eased < EASE) eased++;
                return;
            }
            // From wherever it had got to, the short way round.
            if (now == Phase.NONE || now == Phase.TELL) {
                left = pose(1).unwound();
                eased = 0;
            }
            strike = now == Phase.RECOVERY && phase == Phase.STRIKE && c.kind() == kind ? ticks + 1 : 0;
            this.body = body;
            kind = c.kind();
            phase = now;
            length = c.length();
            ticks = 0;
        }

        boolean on() { return phase != Phase.NONE; }

        FightPose pose(float pt) {
            FightPose p = on() ? ApexMotion.pose(body, kind, phase, ticks + pt, length, strike) : FightPose.NONE;
            double t = eased + pt;
            return t >= EASE ? p : left.to(p, t / EASE);
        }
    }
}
