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
    record Beat(double at, FightPose pose) {}

    /** @param held it keeps the pose of the blow for as long as the strike lasts, and only then goes on */
    record Clip(boolean held, Beat... beats) {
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

    static Beat beat(double at, Object... v) { return new Beat(at, FightPose.of(v).with(ON, 1)); }

    static final Beat READY = new Beat(-1, FightPose.NONE);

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

    /** The Vinefang Stalker: belly low and never still; it coils, and then it is somewhere else. */
    private static final Map<Kind, Clip> STALKER = new EnumMap<>(Map.of(
            // Flat to the ground, looking up at the leaves, and gone; it lands on all fours, jaws first.
            Kind.DROP, new Clip(false, READY,
                    beat(-0.6, SINK, 0.26, REACH, -0.08, HEAD, -0.35, TAIL, 0.2, CURL, 0.3),
                    beat(-0.15, SINK, 0.34, REACH, -0.12, HEAD, -0.6, TAIL, 0.1, CURL, -0.3),
                    beat(0, LEAN, 0.4, HOP, 0.1, HEAD, -0.4, TAIL, -0.5, REACH, 0.08),
                    beat(4, LEAN, 0.5, HEAD, -0.3, TAIL, -0.7),
                    beat(20, LEAN, -0.3, HEAD, 0.2, TAIL, 0.8, JAW, 0.6, FEET, 0.6),
                    beat(25, LEAN, -0.2, HEAD, 0.3, TAIL, 0.9, JAW, 0.7, FEET, 0.4),
                    beat(28, SINK, 0.34, HEAD, 0.35, TAIL, 0.3, JAW, 0.1),
                    beat(36, SINK, 0.2, HEAD, 0.1, TAIL, 0.1),
                    over(46)),
            // Shoulders down, tail drawn right back along its side, then all the way round an inch over the ground.
            Kind.SNARE, new Clip(false, READY,
                    beat(-0.5, SINK, 0.24, TWIST, 0.3, CURL, 1.2, TAIL, 0.1, YAW, 0.6, HEAD, 0.15),
                    beat(-0.2, SINK, 0.32, TWIST, 0.42, CURL, 1.6, TAIL, -0.05, YAW, 0.7, HEAD, 0.2, SPIN, 25),
                    beat(0, SINK, 0.32, TWIST, -0.3, CURL, -1.3, TAIL, -0.15, SPIN, -190),
                    beat(4, SINK, 0.28, TWIST, -0.25, CURL, -1.1, TAIL, -0.1, SPIN, -330),
                    beat(9, SINK, 0.24, TWIST, -0.05, CURL, -0.4, SPIN, -366),
                    new Beat(18, FightPose.of(SPIN, -360))),
            // Three slashes: one side, the other, and then both at once from above.
            Kind.RAKE, new Clip(false, READY,
                    beat(-0.4, SINK, 0.12, LEAN, 0.14, TWIST, -0.25, YAW, -0.3, SPIN, -18, REACH, -0.08, FEET, 0.5),
                    beat(0, LEAN, 0.1, TWIST, 0.15, YAW, 0.2, SPIN, 12, REACH, 0.14, FEET, 0.6, JAW, 0.2),
                    beat(3, SINK, 0.14, TWIST, 0.3, YAW, 0.4, SPIN, 26, REACH, 0.1, JAW, 0.3),
                    beat(7, SINK, 0.12, LEAN, 0.16, TWIST, 0.28, YAW, 0.35, SPIN, 22, REACH, -0.06, FEET, 0.5),
                    beat(10, LEAN, 0.1, TWIST, -0.15, YAW, -0.2, SPIN, -12, REACH, 0.14, FEET, 0.6, JAW, 0.2),
                    beat(13, SINK, 0.14, TWIST, -0.3, YAW, -0.4, SPIN, -26, REACH, 0.1, JAW, 0.3),
                    beat(17, LEAN, 0.45, HEAD, -0.2, REACH, -0.1, FEET, 1, TAIL, -0.3, JAW, 0.4),
                    beat(20, LEAN, -0.05, SINK, 0.1, REACH, 0.2, HEAD, 0.3, JAW, 0.7, TAIL, 0.5),
                    beat(24, SINK, 0.24, REACH, 0.12, HEAD, 0.35, TAIL, 0.4),
                    over(32)),
            // Coiled right back on its hind legs, then flat out in the air.
            Kind.POUNCE, new Clip(true, READY,
                    beat(-0.6, SINK, 0.24, REACH, -0.08, HEAD, 0.2, TAIL, 0.25, CURL, 0.35),
                    beat(-0.35, SINK, 0.28, REACH, -0.12, HEAD, 0.22, TAIL, 0.25, CURL, -0.35),
                    beat(-0.12, SINK, 0.34, REACH, -0.18, HEAD, 0.25, TAIL, 0.2, CURL, 0.3),
                    beat(0, LEAN, 0.16, REACH, 0.2, HEAD, -0.1, JAW, 0.8, TAIL, -0.2, FEET, 1),
                    beat(4, SINK, 0.28, REACH, 0.1, HEAD, 0.35, TAIL, 0.4, JAW, 0.2),
                    over(14))));

    /** The Frostmane Colossus: slow, upright and heavy. Everything it does it does with its arms. */
    private static final Map<Kind, Clip> COLOSSUS = new EnumMap<>(Map.of(
            // Up to its full height with both fists over its head, held there, and down.
            Kind.AVALANCHE, new Clip(false, READY,
                    beat(-0.55, LEAN, 0.16, ARMS, 1.9, ELBOW, -0.4, HEAD, -0.3),
                    beat(-0.18, LEAN, 0.26, ARMS, 2.8, ELBOW, -0.7, HEAD, -0.45, HOP, 0.03, JAW, 0.6),
                    beat(0, LEAN, -0.34, SINK, 0.2, ARMS, 0.75, ELBOW, -0.9, HEAD, 0.35, REACH, 0.12, JAW, 0.3),
                    beat(8, LEAN, -0.3, SINK, 0.18, ARMS, 0.7, ELBOW, -0.85, HEAD, 0.3, REACH, 0.1),
                    beat(16, LEAN, -0.22, SINK, 0.14, ARMS, 0.55, ELBOW, -0.6, HEAD, 0.2, REACH, 0.06),
                    over(32)),
            // Digs both hands in, heaves the lump up, and throws it from over one shoulder.
            Kind.BOULDER, new Clip(false, READY,
                    beat(-0.7, LEAN, -0.34, SINK, 0.2, ARMS, 0.6, ELBOW, -0.7, HEAD, 0.4),
                    beat(-0.5, LEAN, -0.3, SINK, 0.24, ARMS, 0.5, ELBOW, -0.5, HEAD, 0.45),
                    beat(-0.18, LEAN, 0.24, ARMS, 2.6, SWAY, 0.2, ELBOW, 0.1, TWIST, 0.15, SPIN, 14, HEAD, -0.2),
                    beat(0, LEAN, -0.08, REACH, 0.14, ARMS, 1.6, SWAY, 0.2, ELBOW, -0.8, TWIST, -0.1, SPIN, -10, JAW, 0.5),
                    beat(4, LEAN, -0.26, REACH, 0.14, ARMS, 0.7, SWAY, 0.1, ELBOW, -0.7, TWIST, -0.15, SPIN, -14, HEAD, 0.2),
                    over(18)),
            // Arms thrown wide, chest out, a slow step in, and shut.
            Kind.HUG, new Clip(true, READY,
                    beat(-0.6, LEAN, 0.1, ARMS, 1.0, WIDE, 1.3, ELBOW, -0.6, JAW, 0.3),
                    beat(-0.2, LEAN, 0.16, REACH, -0.08, ARMS, 1.3, WIDE, 1.8, ELBOW, -0.8, HEAD, -0.25, JAW, 0.7),
                    beat(0, LEAN, -0.08, REACH, 0.12, ARMS, 1.15, WIDE, -0.3, ELBOW, 0.35, HEAD, 0.3, SINK, 0.06),
                    beat(6, LEAN, 0.1, ARMS, 1.2, WIDE, 1.1, ELBOW, -0.6, HEAD, -0.1, JAW, 0.4),
                    over(20)),
            // One fist, then the other, then both arms up and it bellows at the sky.
            Kind.WHITEOUT, new Clip(false, READY,
                    beat(-0.8, LEAN, 0.16, ARMS, 1.0, SWAY, 0.5, ELBOW, 0.9, WIDE, 0.6, HEAD, -0.2),
                    beat(-0.65, LEAN, 0.16, ARMS, 0.9, SWAY, -0.5, ELBOW, 1.2, WIDE, 0.1, HEAD, -0.25, JAW, 0.3),
                    beat(-0.5, LEAN, 0.18, ARMS, 1.0, SWAY, 0.5, ELBOW, 0.9, WIDE, 0.6, HEAD, -0.25),
                    beat(-0.35, LEAN, 0.18, ARMS, 0.9, SWAY, -0.5, ELBOW, 1.2, WIDE, 0.1, HEAD, -0.3, JAW, 0.4),
                    beat(-0.2, LEAN, 0.18, ARMS, 1.0, SWAY, 0.5, ELBOW, 0.9, WIDE, 0.6, HEAD, -0.3),
                    beat(0, LEAN, 0.24, ARMS, 2.2, ELBOW, -0.8, WIDE, 1.2, HEAD, -0.7, JAW, 1),
                    beat(5, LEAN, 0.24, ARMS, 2.3, ELBOW, -0.8, WIDE, 1.3, HEAD, -0.75, JAW, 1),
                    over(14)),
            // A backhand one way and then the other.
            Kind.DOUBLE_SWIPE, new Clip(false, READY,
                    beat(-0.35, LEAN, 0.08, ARMS, 0.9, SWAY, 0.7, ELBOW, -0.3, WIDE, 0.7, SPIN, 26, TWIST, 0.12),
                    beat(0, LEAN, -0.04, REACH, 0.1, ARMS, 1.0, SWAY, 0.5, ELBOW, -0.8, WIDE, 0.3, SPIN, -8, JAW, 0.3),
                    beat(3, ARMS, 0.8, SWAY, 0.1, ELBOW, -0.6, WIDE, 0.3, SPIN, -30, TWIST, -0.12),
                    beat(7, LEAN, 0.08, ARMS, 0.9, SWAY, -0.7, ELBOW, -0.3, WIDE, 0.7, SPIN, -28, TWIST, -0.12),
                    beat(10, LEAN, -0.04, REACH, 0.1, ARMS, 1.0, SWAY, -0.5, ELBOW, -0.8, WIDE, 0.3, SPIN, 8, JAW, 0.3),
                    beat(13, ARMS, 0.8, SWAY, -0.1, ELBOW, -0.6, WIDE, 0.3, SPIN, 30, TWIST, 0.12),
                    over(20))));

    /** The Ashen Ribwalker: all reach and no weight. It holds dead still, and then it is in the next pose. */
    private static final Map<Kind, Clip> RIBWALKER = new EnumMap<>(Map.of(
            // One arm drawn right round behind it, held far too long, and then all the way across.
            Kind.REAP, new Clip(false, READY,
                    beat(-0.8, SPIN, 40, TWIST, 0.15, ARMS, 1.1, SWAY, 0.6, WIDE, 1.4, ELBOW, -0.8, HEAD, 0.15),
                    beat(-0.72, SPIN, 58, TWIST, 0.2, ARMS, 1.2, SWAY, 0.7, WIDE, 1.7, ELBOW, -1.1, HEAD, 0.25, YAW, -0.5),
                    beat(-0.14, SPIN, 64, TWIST, 0.22, ARMS, 1.2, SWAY, 0.7, WIDE, 1.8, ELBOW, -1.1, HEAD, 0.3, YAW, -0.6),
                    beat(0, SPIN, 0, LEAN, -0.12, ARMS, 1.3, SWAY, 0.4, WIDE, 1.2, ELBOW, -1.3, JAW, 0.4),
                    beat(4, SPIN, -78, LEAN, -0.16, TWIST, -0.2, ARMS, 1.2, SWAY, 0.3, WIDE, 1.2, ELBOW, -1.2, JAW, 0.5),
                    beat(12, SPIN, -84, LEAN, -0.12, TWIST, -0.2, ARMS, 0.9, WIDE, 0.8, ELBOW, -0.9, SINK, 0.08),
                    over(24)),
            // Both hands pushed down at the ground, and then lifted slowly, palms up, pulling something out of it.
            Kind.GRASP, new Clip(false, READY,
                    beat(-0.75, LEAN, -0.25, SINK, 0.14, ARMS, 0.5, ELBOW, -1.0, WIDE, 0.4, HEAD, 0.4),
                    beat(-0.35, LEAN, -0.28, SINK, 0.18, ARMS, 0.5, ELBOW, -1.1, WIDE, 0.5, HEAD, 0.45),
                    beat(0, LEAN, 0.12, ARMS, 1.6, ELBOW, 0.3, WIDE, 0.9, HEAD, -0.4, JAW, 0.6, HOP, 0.05),
                    beat(8, LEAN, 0.16, ARMS, 2.0, ELBOW, 0.4, WIDE, 1.0, HEAD, -0.5, JAW, 0.8, HOP, 0.08),
                    over(24)),
            // Arms folded over itself, head down, very small.
            Kind.SHROUD, new Clip(false, READY,
                    beat(-0.5, ARMS, 1.4, WIDE, 1.6, ELBOW, -0.8, LEAN, 0.1),
                    beat(0, ARMS, 0.45, WIDE, -0.6, ELBOW, 0.1, LEAN, -0.1, SINK, 0.16, HEAD, 0.6),
                    beat(6, ARMS, 0.45, WIDE, -0.6, ELBOW, 0.1, LEAN, -0.1, SINK, 0.18, HEAD, 0.65),
                    over(14)),
            // Rises off the ground with its arms spread, hangs there, and comes down out of it reaching.
            Kind.POUNCE, new Clip(true, READY,
                    beat(-0.75, SINK, 0.18, ARMS, 0.2, WIDE, 0.8, HEAD, 0.3),
                    beat(-0.6, HOP, 0.12, LEAN, 0.1, ARMS, 1.4, WIDE, 2.0, ELBOW, -1.1, HEAD, -0.2),
                    beat(-0.1, HOP, 0.2, LEAN, 0.14, ARMS, 1.5, WIDE, 2.2, ELBOW, -1.2, HEAD, -0.3, JAW, 0.3),
                    beat(0, LEAN, -0.35, ARMS, 1.7, WIDE, 1.2, ELBOW, -1.2, HEAD, -0.2, JAW, 0.9, REACH, 0.1),
                    beat(4, SINK, 0.24, LEAN, -0.2, ARMS, 0.6, ELBOW, -0.8, HEAD, 0.3),
                    over(14)),
            // Head thrown right back, arms hanging.
            Kind.ROAR, new Clip(false, READY,
                    beat(-0.5, SINK, 0.14, HEAD, 0.5, ARMS, 0.4, WIDE, 0.2, LEAN, -0.1),
                    beat(0, LEAN, 0.16, HEAD, -0.9, JAW, 1.1, ARMS, -0.3, WIDE, 1.1, ELBOW, -0.8),
                    beat(8, LEAN, 0.16, HEAD, -0.85, JAW, 1.0, ARMS, -0.3, WIDE, 1.1, ELBOW, -0.8),
                    over(16))));

    /** The Stillwarden: weightless, so nothing it does is sudden but the leg that comes down. */
    private static final Map<Kind, Clip> WARDEN = new EnumMap<>(Map.of(
            // Draws itself up until only its hind legs hold it, and drops a leg; and again, and again.
            Kind.STILTS, new Clip(false, READY,
                    beat(-0.55, LEAN, 0.3, HOP, 0.06, HEAD, 0.5, FEET, 0.6),
                    beat(-0.15, LEAN, 0.46, HOP, 0.1, HEAD, 0.75, FEET, 1, TWIST, 0.15),
                    beat(0, LEAN, -0.2, SINK, 0.1, REACH, 0.12, HEAD, 0.3, TWIST, -0.1),
                    beat(4, LEAN, 0.1, HOP, 0.03, HEAD, 0.4, FEET, 0.4),
                    beat(8, LEAN, 0.44, HOP, 0.1, HEAD, 0.75, FEET, 1, TWIST, -0.18),
                    beat(11, LEAN, -0.2, SINK, 0.1, REACH, 0.12, HEAD, 0.3, TWIST, 0.1),
                    beat(15, LEAN, 0.1, HOP, 0.03, HEAD, 0.4, FEET, 0.4),
                    beat(19, LEAN, 0.5, HOP, 0.12, HEAD, 0.8, FEET, 1),
                    beat(22, LEAN, -0.26, SINK, 0.16, REACH, 0.14, HEAD, 0.35),
                    beat(30, LEAN, -0.16, SINK, 0.12, HEAD, 0.25),
                    over(44)),
            // Turns its lantern as far to one side as it goes, opens it, and brings it slowly round to the other.
            Kind.LANTERN, new Clip(false, READY,
                    beat(-0.6, SINK, 0.14, SPIN, -30, YAW, -0.3, HEAD, 0.15, FLARE, 0.4),
                    beat(-0.15, SINK, 0.18, SPIN, -55, YAW, -0.1, HEAD, 0.2, FLARE, 1),
                    beat(0, SINK, 0.18, SPIN, -55, HEAD, 0.25, JAW, 0.7, FLARE, 1),
                    beat(12, SINK, 0.14, SPIN, 0, HEAD, 0.25, JAW, 0.8, FLARE, 1),
                    beat(24, SINK, 0.18, SPIN, 55, HEAD, 0.25, JAW, 0.7, FLARE, 1),
                    beat(30, SINK, 0.12, SPIN, 40, HEAD, 0.35),
                    over(46)),
            // Folds its legs, lets go of the ground, drifts over with all of them hanging, and settles.
            Kind.DUST_STEP, new Clip(false, READY,
                    beat(-0.5, SINK, 0.24, HEAD, 0.25, TAIL, 0.1),
                    beat(-0.12, SINK, 0.34, REACH, -0.08, HEAD, 0.3, TAIL, 0.2),
                    beat(0, HOP, 0.06, LEAN, 0.2, REACH, 0.08, HEAD, -0.1, TAIL, -0.3),
                    beat(10, LEAN, 0.24, HEAD, 0.2, TAIL, -0.4, FEET, 0.8, FLARE, 0.6),
                    beat(19, LEAN, -0.12, HEAD, 0.45, TAIL, 0.4, FEET, 0.4, FLARE, 0.6),
                    beat(24, SINK, 0.3, HEAD, 0.4, TAIL, 0.3),
                    beat(32, SINK, 0.16, HEAD, 0.2),
                    over(46)),
            // Its head sinks, and with it the light.
            Kind.BLACKOUT, new Clip(false, READY,
                    beat(-0.5, LEAN, 0.12, HEAD, -0.4, FLARE, 1),
                    beat(0, SINK, 0.2, HEAD, 0.9, FLARE, -1),
                    beat(5, SINK, 0.2, HEAD, 0.9, FLARE, -1),
                    over(12))));

    /** Undertow: long, low and winding; it never stops bending. */
    private static final Map<Kind, Clip> UNDERTOW = new EnumMap<>(Map.of(
            // Bends into a bow, and its tail comes round and slaps down ahead of it.
            Kind.TAIL_WAVE, new Clip(false, READY,
                    beat(-0.55, SINK, 0.1, TWIST, 0.3, CURL, 0.9, TAIL, 0.4, YAW, -0.3, SPIN, 25),
                    beat(-0.2, SINK, 0.16, TWIST, 0.45, CURL, 1.3, TAIL, 0.9, YAW, -0.4, SPIN, 45),
                    beat(0, SINK, 0.1, TWIST, -0.2, CURL, -0.6, TAIL, -0.35, SPIN, -165),
                    beat(5, SINK, 0.14, TWIST, -0.25, CURL, -0.4, TAIL, -0.3, SPIN, -195),
                    beat(16, SINK, 0.08, TWIST, -0.2, CURL, -0.3, TAIL, 0.1, SPIN, -320),
                    new Beat(26, FightPose.of(SPIN, -360))),
            // Draws back with its jaws wide, bites, and goes over and over with it.
            Kind.DEATH_ROLL, new Clip(false, READY,
                    beat(-0.5, REACH, -0.1, HEAD, -0.3, JAW, 0.6, TWIST, 0.2, CURL, 0.5),
                    beat(-0.18, REACH, -0.18, HEAD, -0.45, JAW, 1.1, TWIST, 0.3, CURL, 0.7),
                    beat(0, REACH, 0.2, HEAD, 0.1, JAW, 0.25, TAIL, 0.2),
                    beat(4, REACH, 0.1, HEAD, 0.05, JAW, 0.2, TWIST, 0.15, KEEL, 40, HOP, 0.05),
                    beat(16, REACH, 0.1, JAW, 0.2, TWIST, -0.15, CURL, -0.4, KEEL, 380, HOP, 0.12),
                    beat(28, REACH, 0.1, JAW, 0.2, TWIST, 0.1, CURL, 0.4, KEEL, 700, HOP, 0.05),
                    beat(32, REACH, 0.05, LEAN, 0.1, HEAD, -0.3, JAW, 0.9, KEEL, 720),
                    new Beat(42, FightPose.of(KEEL, 720))),
            // Down flat until only the sail stands up, and then all of it at once.
            Kind.CHARGE, new Clip(true, READY,
                    beat(-0.6, SINK, 0.3, HEAD, 0.1, CURL, 0.6, TWIST, 0.15, FLARE, 1),
                    beat(-0.3, SINK, 0.36, REACH, -0.1, HEAD, 0.1, CURL, -0.6, TWIST, -0.15, FLARE, 1),
                    beat(-0.1, SINK, 0.36, REACH, -0.16, HEAD, 0.15, CURL, 0.4, TWIST, 0.1, FLARE, 1),
                    beat(0, LEAN, 0.12, REACH, 0.18, HEAD, -0.1, JAW, 0.9, TAIL, -0.2),
                    beat(5, SINK, 0.24, HEAD, 0.3, JAW, 0.3, TAIL, 0.2),
                    over(16)),
            // Round and round itself, drinking the pool in.
            Kind.PULL, new Clip(false, READY,
                    beat(-0.8, SINK, 0.12, TWIST, 0.4, CURL, 1.1, SPIN, 60),
                    beat(-0.5, SINK, 0.16, TWIST, 0.5, CURL, 1.3, SPIN, 260, JAW, 0.3),
                    beat(-0.2, SINK, 0.16, TWIST, 0.5, CURL, 1.3, SPIN, 540, JAW, 0.7),
                    beat(0, REACH, -0.1, HEAD, -0.2, SPIN, 720, JAW, 1.1),
                    new Beat(10, FightPose.of(SPIN, 720)))));

    /** Cinderback: a hill that walks. It heaves, and everything on it comes down again. */
    private static final Map<Kind, Clip> CINDER = new EnumMap<>(Map.of(
            // Swells, swells again, and coughs from the back.
            Kind.EMBERS, new Clip(false, READY,
                    beat(-0.7, SINK, 0.12, HEAD, 0.3, FLARE, 0.3),
                    beat(-0.45, LEAN, -0.08, HOP, 0.03, HEAD, 0.4, FLARE, 0.6),
                    beat(-0.2, SINK, 0.2, HEAD, 0.5, LEAN, -0.12, FLARE, 0.4),
                    beat(0, LEAN, -0.22, HOP, 0.05, HEAD, 0.45, TAIL, 0.4, FLARE, 1),
                    beat(3, SINK, 0.16, LEAN, -0.08, HEAD, 0.4, FLARE, 0.5),
                    beat(7, LEAN, -0.18, HOP, 0.04, HEAD, 0.45, FLARE, 1),
                    beat(10, SINK, 0.14, HEAD, 0.35, FLARE, 0.4),
                    beat(14, LEAN, -0.14, HOP, 0.03, HEAD, 0.4, FLARE, 0.9),
                    over(24)),
            // Scrapes its belly on the ground, head down, and simply walks.
            Kind.LAVA_TRAIL, new Clip(true, READY,
                    beat(-0.65, SINK, 0.12, HEAD, 0.4, PAW, 1, FLARE, 0.4),
                    beat(-0.2, SINK, 0.24, REACH, -0.08, HEAD, 0.55, PAW, 1, FLARE, 0.8),
                    beat(0, SINK, 0.18, REACH, 0.06, HEAD, 0.45, JAW, 0.5, FLARE, 1),
                    beat(5, SINK, 0.1, HEAD, 0.2, JAW, 0.3, FLARE, 0.4),
                    over(20)),
            // Up on its toes, legs gone, and the whole hill drops.
            Kind.SHELL_DROP, new Clip(false, READY,
                    beat(-0.5, HOP, 0.05, HEAD, 0.2),
                    beat(-0.2, HOP, 0.16, HEAD, 0.6, FEET, 0.4, LEAN, 0.04),
                    beat(-0.08, HOP, 0.22, HEAD, 0.8, FEET, 0.8, LEAN, 0.02),
                    beat(0, SINK, 0.5, HOP, -0.42, HEAD, 0.7, TAIL, 0.3),
                    beat(3, SINK, 0.5, HOP, -0.32, HEAD, 0.65, TAIL, 0.1),
                    beat(6, SINK, 0.5, HOP, -0.42, HEAD, 0.65),
                    beat(16, SINK, 0.5, HOP, -0.38, HEAD, 0.5),
                    over(28)),
            // Shut up tight, shaking harder and harder, and then open; it is left lying flat.
            Kind.ERUPT, new Clip(false, READY,
                    beat(-0.8, SINK, 0.3, HEAD, 0.6, FLARE, -1),
                    beat(-0.6, SINK, 0.4, HEAD, 0.75, TWIST, 0.05, FLARE, -1),
                    beat(-0.5, SINK, 0.36, HEAD, 0.75, TWIST, -0.06, FLARE, -1),
                    beat(-0.4, SINK, 0.42, HEAD, 0.78, TWIST, 0.08, FLARE, -1),
                    beat(-0.3, SINK, 0.36, HEAD, 0.78, TWIST, -0.09, FLARE, -1),
                    beat(-0.22, SINK, 0.42, HEAD, 0.8, TWIST, 0.1, FLARE, -1),
                    beat(-0.14, SINK, 0.36, HEAD, 0.8, TWIST, -0.1, FLARE, -1),
                    beat(-0.07, SINK, 0.44, HEAD, 0.8, TWIST, 0.1, FLARE, -1),
                    beat(0, HOP, 0.14, HEAD, -0.6, JAW, 1, FLARE, 1),
                    beat(5, SINK, 0.2, HEAD, -0.3, JAW, 0.7, FLARE, 1),
                    beat(10, HOP, 0.1, HEAD, -0.6, JAW, 1, FLARE, 1),
                    beat(15, SINK, 0.2, HEAD, -0.3, JAW, 0.7, FLARE, 1),
                    beat(20, HOP, 0.08, HEAD, -0.6, JAW, 1, FLARE, 1),
                    beat(27, SINK, 0.5, HOP, -0.38, HEAD, 0.5, JAW, 0.4, FLARE, 0.5),
                    beat(46, SINK, 0.5, HOP, -0.36, HEAD, 0.45, JAW, 0.3),
                    over(60))));

    /** Old Rime: the heaviest of them all. Everything takes its time to start, and then nothing stops it. */
    private static final Map<Kind, Clip> RIME = new EnumMap<>(Map.of(
            // Tusks set to the ground, weight back, and it walks.
            Kind.PLOUGH, new Clip(true, READY,
                    beat(-0.65, SINK, 0.08, HEAD, 0.5, PAW, 1),
                    beat(-0.2, SINK, 0.16, REACH, -0.12, LEAN, -0.1, HEAD, 0.75, PAW, 1),
                    beat(0, SINK, 0.1, REACH, 0.1, LEAN, -0.1, HEAD, 0.7),
                    beat(5, LEAN, 0.08, REACH, 0.06, HEAD, -0.35, JAW, 0.4),
                    over(20)),
            // A breath in that lifts its whole front, held, and then out along the ground from side to side.
            Kind.BLAST, new Clip(false, READY,
                    beat(-0.6, LEAN, 0.12, REACH, -0.06, HEAD, -0.5, WORK, -0.6),
                    beat(-0.15, LEAN, 0.2, REACH, -0.12, HEAD, -0.8, JAW, 0.3, WORK, -1),
                    beat(0, LEAN, -0.08, REACH, 0.1, HEAD, 0.2, JAW, 0.8, WORK, 1),
                    beat(8, SINK, 0.06, REACH, 0.08, HEAD, 0.25, YAW, -0.35, JAW, 0.8, WORK, 1),
                    beat(18, SINK, 0.06, REACH, 0.08, HEAD, 0.25, YAW, 0.35, JAW, 0.8, WORK, 1),
                    beat(30, SINK, 0.08, REACH, 0.06, HEAD, 0.3, JAW, 0.7, WORK, 1),
                    beat(36, SINK, 0.1, HEAD, 0.4, JAW, 0.2),
                    over(50)),
            // Right up on its hind legs, hangs there, and all of it comes down at once.
            Kind.HEAVY_STOMP, new Clip(false, READY,
                    beat(-0.5, LEAN, 0.3, HEAD, -0.2, FEET, 0.5, WORK, 0.5),
                    beat(-0.12, LEAN, 0.56, HEAD, -0.4, FEET, 1, JAW, 0.5, WORK, 1),
                    beat(0, LEAN, -0.12, SINK, 0.24, HEAD, 0.45, REACH, 0.06),
                    beat(4, SINK, 0.18, HEAD, 0.35),
                    beat(10, SINK, 0.22, HEAD, 0.4),
                    beat(18, SINK, 0.12, HEAD, 0.25),
                    over(30)),
            // Head and trunk to the sky, one front foot stamping: a call.
            Kind.HERD, new Clip(false, READY,
                    beat(-0.75, LEAN, 0.1, HEAD, 0.4, PAW, 1),
                    beat(-0.45, LEAN, 0.24, HEAD, -0.6, JAW, 0.7, FEET, 0.4, WORK, 1),
                    beat(-0.15, LEAN, 0.34, HEAD, -0.9, JAW, 1.1, FEET, 0.7, WORK, 1),
                    beat(0, SINK, 0.1, HEAD, -0.5, JAW, 1, WORK, 1),
                    beat(12, SINK, 0.06, HEAD, -0.6, JAW, 0.9, WORK, 1),
                    beat(23, HEAD, 0.1),
                    over(34)),
            Kind.CHARGE, new Clip(true, READY,
                    beat(-0.65, SINK, 0.1, HEAD, 0.45, PAW, 1),
                    beat(-0.15, SINK, 0.2, REACH, -0.14, LEAN, -0.06, HEAD, 0.6, PAW, 1),
                    beat(0, SINK, 0.06, REACH, 0.12, LEAN, -0.08, HEAD, 0.5, JAW, 0.4),
                    over(12))));

    /** Gloamjaw: up on its coils, always swaying a little, and then so fast that only the end of it is seen. */
    private static final Map<Kind, Clip> GLOAM = new EnumMap<>(Map.of(
            // Rises, hood shut, and rocks from side to side with its light; the bite comes out of the middle of a sway.
            Kind.LURE, new Clip(false, READY,
                    beat(-0.6, LEAN, 0.2, HEAD, 0.2, FLARE, -0.6, TWIST, 0.15, CURL, 0.4),
                    beat(-0.2, LEAN, 0.34, HEAD, 0.45, FLARE, -0.8, TWIST, -0.15, YAW, 0.2, CURL, -0.4),
                    beat(0, LEAN, 0.36, HEAD, 0.45, FLARE, -0.8, TWIST, 0.3, YAW, -0.35, SPIN, -10, CURL, 0.5),
                    beat(8, LEAN, 0.38, HEAD, 0.45, FLARE, -0.8, TWIST, -0.3, YAW, 0.35, SPIN, 10, CURL, -0.5),
                    beat(16, LEAN, 0.38, HEAD, 0.45, FLARE, -0.8, TWIST, 0.3, YAW, -0.35, SPIN, -10, CURL, 0.5),
                    beat(24, LEAN, 0.4, HEAD, 0.4, FLARE, -0.2, TWIST, -0.25, YAW, 0.3, SPIN, 8, CURL, -0.4),
                    beat(29, LEAN, 0.44, REACH, -0.14, HEAD, 0.1, JAW, 0.9, FLARE, 1),
                    beat(32, LEAN, -0.1, REACH, 0.24, HEAD, 0.1, JAW, 0.1, FLARE, 0.6),
                    beat(38, SINK, 0.12, REACH, 0.08, HEAD, 0.35),
                    over(54)),
            // Swallows, swells, and shakes them out one after another with its mouth to the sky.
            Kind.SPORES, new Clip(false, READY,
                    beat(-0.5, LEAN, 0.1, HEAD, 0.6, FLARE, 0.3),
                    beat(-0.15, LEAN, 0.26, REACH, -0.1, HEAD, 0.4, FLARE, 1),
                    beat(0, LEAN, 0.3, REACH, 0.08, HEAD, -0.7, JAW, 1, FLARE, 0.2),
                    beat(4, LEAN, 0.26, HEAD, -0.6, YAW, 0.45, JAW, 0.8, FLARE, 0.5),
                    beat(8, LEAN, 0.3, HEAD, -0.7, YAW, -0.45, JAW, 1, FLARE, 0.2),
                    beat(12, LEAN, 0.26, HEAD, -0.6, YAW, 0.45, JAW, 0.8, FLARE, 0.5),
                    beat(17, LEAN, 0.28, HEAD, -0.6, JAW, 0.9),
                    over(28)),
            // The hood opens wide, everything goes still, and it is stretched out flat along the ground.
            Kind.HOOD, new Clip(false, READY,
                    beat(-0.65, LEAN, 0.3, REACH, -0.08, HEAD, 0.3, FLARE, 0.6, TWIST, 0.12, CURL, 0.5),
                    beat(-0.4, LEAN, 0.44, REACH, -0.16, HEAD, 0.4, FLARE, 1.3, JAW, 0.3, CURL, 0.7),
                    beat(-0.08, LEAN, 0.48, REACH, -0.2, HEAD, 0.35, FLARE, 1.4, JAW, 0.7, CURL, 0.7),
                    beat(0, LEAN, -0.14, REACH, 0.5, HEAD, -0.05, JAW, 0.75, FLARE, 0.9, TAIL, 0.2),
                    beat(3, LEAN, -0.16, REACH, 0.52, HEAD, 0.1, JAW, 0.2, FLARE, 0.4, TAIL, 0.2),
                    beat(12, SINK, 0.18, REACH, 0.3, HEAD, 0.35, FLARE, -0.4),
                    beat(18, SINK, 0.1, REACH, 0.1, HEAD, 0.3, FLARE, -0.4),
                    over(32)),
            // Its head goes down over its light, and it is gone; it sways where nobody can see it.
            Kind.FALSE_LIGHTS, new Clip(false, READY,
                    beat(-0.5, LEAN, 0.2, HEAD, 0.1, FLARE, 0.6),
                    beat(0, SINK, 0.3, HEAD, 0.9, FLARE, -1, CURL, 1),
                    beat(10, LEAN, 0.3, HEAD, 0.4, FLARE, -0.8, TWIST, 0.3),
                    beat(20, LEAN, 0.3, HEAD, 0.4, FLARE, -0.8, TWIST, -0.3),
                    beat(34, LEAN, 0.3, HEAD, 0.35, FLARE, 0.2),
                    over(44))));

    /** Highwing: proud and light on its feet. It struts, it shows off, and it is never on the ground for long. */
    private static final Map<Kind, Clip> HIGHWING = new EnumMap<>(Map.of(
            // Up on its toes with its wings thrown back, and three great beats that rock it each time.
            Kind.GALE, new Clip(false, READY,
                    beat(-0.55, SINK, 0.14, HEAD, 0.3, FLARE, 0.5, WORK, -0.5),
                    beat(-0.15, LEAN, 0.34, HOP, 0.06, HEAD, -0.2, FLARE, 1, WORK, -1, TAIL, -0.3),
                    beat(0, LEAN, 0.05, SINK, 0.08, REACH, 0.08, HEAD, 0.25, JAW, 0.5, FLARE, 0.4, WORK, 1),
                    beat(3, LEAN, 0.04, SINK, 0.1, HEAD, 0.25, WORK, 1),
                    beat(8, LEAN, 0.34, HOP, 0.08, HEAD, -0.2, FLARE, 1, WORK, -1, TAIL, -0.3),
                    beat(11, LEAN, 0.05, SINK, 0.08, REACH, 0.08, HEAD, 0.25, JAW, 0.5, FLARE, 0.4, WORK, 1),
                    beat(14, LEAN, 0.04, SINK, 0.1, HEAD, 0.25, WORK, 1),
                    beat(19, LEAN, 0.38, HOP, 0.1, HEAD, -0.25, FLARE, 1, WORK, -1, TAIL, -0.3),
                    beat(22, LEAN, -0.05, SINK, 0.14, REACH, 0.1, HEAD, 0.3, JAW, 0.7, FLARE, 0.4, WORK, 1),
                    over(40)),
            // Turns its shoulder, snaps round, and stands with its crest up until they come home.
            Kind.FEATHERS, new Clip(false, READY,
                    beat(-0.5, SPIN, 35, TWIST, 0.2, YAW, -0.5, FLARE, 0.5, WORK, -0.4),
                    beat(-0.15, SPIN, 60, TWIST, 0.3, YAW, -0.8, SINK, 0.1, FLARE, 1, WORK, -1),
                    beat(0, SPIN, -10, TWIST, -0.2, LEAN, 0.12, REACH, 0.08, JAW, 0.5, FLARE, 0.5, WORK, 1),
                    beat(5, SPIN, -30, TWIST, -0.2, HEAD, 0.1, YAW, 0.3, WORK, 0.6),
                    beat(14, LEAN, 0.16, HEAD, -0.25, FLARE, 1, ROLL, 0.35),
                    beat(23, LEAN, 0.3, HOP, 0.03, HEAD, -0.35, JAW, 0.7, FLARE, 1, WORK, -0.8),
                    beat(33, LEAN, 0.05, SINK, 0.12, HEAD, 0.2, WORK, 0.3),
                    over(48)),
            // Round and round looking down, and then feet first.
            Kind.CHARGE, new Clip(true, READY,
                    beat(-0.92, SINK, 0.2, HEAD, 0.1),
                    beat(-0.75, LEAN, 0.12, HEAD, 0.45, YAW, -0.4, FLARE, 0.6, TAIL, -0.2),
                    beat(-0.2, LEAN, 0.12, HEAD, 0.6, YAW, -0.3, FLARE, 1, TAIL, -0.2),
                    beat(0, LEAN, 0.5, HEAD, 0.7, JAW, 0.8, FEET, 1, FLARE, 1, WORK, -0.8, TAIL, -0.5),
                    beat(3, SINK, 0.34, LEAN, 0.05, HEAD, 0.3, TAIL, 0.3),
                    beat(14, SINK, 0.2, HEAD, 0.45, FLARE, -0.6),
                    over(34))));

    /** The Keeper: at work, and in no hurry. Each blow is the same as the last. */
    private static final Map<Kind, Clip> KEEPER = new EnumMap<>(Map.of(
            // Both hammers up, and down; one, two, three.
            Kind.HAMMERS, new Clip(false, READY,
                    beat(-0.6, LEAN, 0.12, ARMS, 1.6, ELBOW, 0.4, HEAD, 0.2),
                    beat(-0.2, LEAN, 0.22, ARMS, 2.5, ELBOW, 0.2, HEAD, 0.1),
                    beat(0, LEAN, -0.1, SINK, 0.1, REACH, 0.08, ARMS, 0.7, ELBOW, -0.5, HEAD, 0.4),
                    beat(3, LEAN, -0.06, SINK, 0.08, ARMS, 0.8, ELBOW, -0.4, HEAD, 0.35),
                    beat(9, LEAN, 0.2, ARMS, 2.3, SWAY, 0.4, ELBOW, 0.2, HEAD, 0.15),
                    beat(14, LEAN, -0.1, SINK, 0.1, REACH, 0.08, ARMS, 0.7, ELBOW, -0.5, HEAD, 0.4),
                    beat(17, LEAN, -0.06, SINK, 0.08, ARMS, 0.8, ELBOW, -0.4, HEAD, 0.35),
                    beat(23, LEAN, 0.24, ARMS, 2.5, ELBOW, 0.2, HEAD, 0.1),
                    beat(28, LEAN, -0.16, SINK, 0.14, REACH, 0.1, ARMS, 0.6, ELBOW, -0.6, HEAD, 0.45),
                    beat(36, LEAN, -0.1, SINK, 0.1, ARMS, 0.55, ELBOW, -0.4, HEAD, 0.35),
                    over(52)),
            // Looks along the floor for the crack, then one blow on the end of it.
            Kind.FORGE_LINE, new Clip(false, READY,
                    beat(-0.7, SINK, 0.1, HEAD, 0.55, YAW, -0.2, ARMS, 0.4),
                    beat(-0.5, SINK, 0.1, HEAD, 0.4, YAW, 0.1, ARMS, 0.9, SWAY, 0.4),
                    beat(-0.15, LEAN, 0.26, SPIN, 12, ARMS, 2.5, SWAY, 0.5, ELBOW, 0.4, HEAD, 0.2),
                    beat(0, LEAN, -0.2, SINK, 0.2, REACH, 0.12, SPIN, -6, ARMS, 0.55, ELBOW, -0.7, HEAD, 0.45, JAW, 0.3),
                    beat(12, LEAN, -0.18, SINK, 0.18, REACH, 0.1, ARMS, 0.5, ELBOW, -0.6, HEAD, 0.1, FLARE, 0.8),
                    beat(24, LEAN, -0.08, SINK, 0.1, ARMS, 0.4, ELBOW, -0.3, HEAD, 0.15),
                    over(42)),
            // Holds them up to see how hot they are, and pushes both in to the wrist.
            Kind.QUENCH, new Clip(false, READY,
                    beat(-0.65, LEAN, 0.1, ARMS, 1.7, ELBOW, 0.7, HEAD, -0.1, FLARE, 1),
                    beat(-0.25, LEAN, 0.18, ARMS, 1.9, ELBOW, 0.6, HEAD, -0.2, FLARE, 1),
                    beat(0, LEAN, -0.26, SINK, 0.26, ARMS, 0.35, ELBOW, -0.2, HEAD, 0.6, FLARE, -1),
                    beat(12, LEAN, -0.24, SINK, 0.24, ARMS, 0.35, ELBOW, -0.2, HEAD, 0.55, FLARE, -1),
                    over(28)),
            // Beats one hammer on the other, and holds them up white hot.
            Kind.REFORGE, new Clip(false, READY,
                    beat(-0.7, ARMS, 1.3, WIDE, 0.8, ELBOW, 0.4, HEAD, 0.35),
                    beat(-0.45, ARMS, 1.2, WIDE, -0.5, ELBOW, 0.5, HEAD, 0.4, SINK, 0.05, FLARE, 0.4),
                    beat(-0.25, ARMS, 1.4, WIDE, 0.9, ELBOW, 0.4, HEAD, 0.3, FLARE, 0.4),
                    beat(0, ARMS, 1.2, WIDE, -0.5, ELBOW, 0.5, HEAD, 0.4, SINK, 0.08, FLARE, 1),
                    beat(5, LEAN, 0.18, ARMS, 2.6, WIDE, 0.6, ELBOW, 0.1, HEAD, -0.5, JAW, 0.6, FLARE, 1),
                    over(16)),
            // Cinderback's: it shakes the sparks off its back.
            Kind.EMBERS, new Clip(false, READY,
                    beat(-0.6, SINK, 0.16, ARMS, 0.6, HEAD, 0.5, FLARE, 0.5),
                    beat(-0.15, SINK, 0.24, ARMS, 0.4, ELBOW, 0.3, HEAD, 0.6, FLARE, 1),
                    beat(0, LEAN, 0.2, HOP, 0.05, ARMS, 2.0, WIDE, 1.0, ELBOW, -0.3, HEAD, -0.5, JAW, 0.8, FLARE, 1),
                    beat(10, LEAN, 0.2, ARMS, 2.1, WIDE, 1.1, ELBOW, -0.3, HEAD, -0.5, JAW, 0.8, FLARE, 1),
                    over(24)),
            // The Stillwarden's, made with a hammer: right, left, and both.
            Kind.STILTS, new Clip(false, READY,
                    beat(-0.5, LEAN, 0.16, SPIN, 14, ARMS, 1.9, SWAY, 0.8, ELBOW, 0.3),
                    beat(-0.15, LEAN, 0.24, SPIN, 20, ARMS, 2.1, SWAY, 0.8, ELBOW, 0.2),
                    beat(0, LEAN, -0.16, SINK, 0.1, REACH, 0.12, SPIN, -12, ARMS, 1.1, SWAY, 0.3, ELBOW, -0.9, HEAD, 0.35),
                    beat(8, LEAN, 0.24, SPIN, -20, ARMS, 2.1, SWAY, -0.8, ELBOW, 0.2),
                    beat(11, LEAN, -0.16, SINK, 0.1, REACH, 0.12, SPIN, 12, ARMS, 1.1, SWAY, -0.3, ELBOW, -0.9, HEAD, 0.35),
                    beat(19, LEAN, 0.28, ARMS, 2.7, ELBOW, 0.1, HEAD, -0.1),
                    beat(22, LEAN, -0.2, SINK, 0.16, REACH, 0.14, ARMS, 1.0, ELBOW, -1.0, HEAD, 0.4),
                    over(40)),
            // Old Rime's: its front feet and both hammers at once.
            Kind.HEAVY_STOMP, new Clip(false, READY,
                    beat(-0.5, LEAN, 0.28, ARMS, 1.8, ELBOW, 0.3, FEET, 0.5),
                    beat(-0.12, LEAN, 0.48, ARMS, 2.7, ELBOW, 0.1, HEAD, -0.2, FEET, 1, JAW, 0.5),
                    beat(0, LEAN, -0.18, SINK, 0.26, ARMS, 0.5, ELBOW, -0.5, HEAD, 0.45),
                    beat(12, LEAN, -0.12, SINK, 0.2, ARMS, 0.5, ELBOW, -0.4, HEAD, 0.4),
                    over(30))));

    /** The Dunesting Tyrant: head low, tail high, and patient. The tail does one thing while the jaws do another. */
    private static final Map<Kind, Clip> DUNE = new EnumMap<>(Map.of(
            // Crouches, and the sting comes over its head and hangs there, following; then it stabs and has to be pulled out.
            Kind.STING, new Clip(false, READY,
                    beat(-0.6, SINK, 0.14, HEAD, 0.15, OVER, 0.35, JAW, 0.2),
                    beat(-0.2, SINK, 0.2, LEAN, -0.06, HEAD, 0.3, OVER, 0.85, YAW, 0.12),
                    beat(0, SINK, 0.22, LEAN, -0.08, HEAD, 0.35, OVER, 0.95, YAW, -0.1),
                    beat(9, SINK, 0.24, LEAN, -0.1, REACH, -0.06, HEAD, 0.4, OVER, 0.8, JAW, 0.3),
                    beat(12, SINK, 0.1, LEAN, -0.42, REACH, 0.22, HEAD, 0.35, YAW, 0.75, ROLL, 0.3, OVER, 1.08, WORK, 1, JAW, 0.5),
                    beat(20, SINK, 0.1, LEAN, -0.4, REACH, 0.2, HEAD, 0.35, YAW, 0.7, ROLL, 0.3, OVER, 1.08, WORK, 1),
                    beat(25, SINK, 0.16, REACH, -0.04, HEAD, 0.2, OVER, 0.7),
                    over(39)),
            // Draws its tail round to one side, low, and cuts it across the sand in front of it.
            Kind.SAND_SCYTHE, new Clip(false, READY,
                    beat(-0.5, SINK, 0.14, TWIST, -0.35, HEAD, 0.2, OVER, 0.5),
                    beat(-0.15, SINK, 0.2, TWIST, -0.55, YAW, -0.3, HEAD, 0.25, OVER, 0.7),
                    beat(0, SINK, 0.24, TWIST, 0.2, OVER, 0.9, TAIL, 0.4),
                    beat(4, SINK, 0.2, TWIST, 0.7, YAW, 0.4, OVER, 0.3, TAIL, 0.6),
                    beat(10, SINK, 0.14, TWIST, 0.5, YAW, 0.3, OVER, 0.2),
                    over(26)),
            // A nip to see what you do, jaws wide, and the whole head goes in.
            Kind.CLAMP, new Clip(false, READY,
                    beat(-0.5, SINK, 0.12, REACH, -0.08, HEAD, 0.2, YAW, -0.35, ROLL, -0.2, JAW, 0.2),
                    beat(-0.15, SINK, 0.16, REACH, -0.12, HEAD, 0.25, YAW, -0.45, ROLL, -0.3, JAW, 0.6),
                    beat(0, REACH, 0.1, HEAD, 0.1, YAW, 0.15, JAW, 0),
                    beat(3, REACH, 0.04, HEAD, 0.05, YAW, 0.2, JAW, 0.1),
                    beat(9, SINK, 0.1, LEAN, 0.16, REACH, -0.14, HEAD, -0.2, ROLL, 0.25, JAW, 1.1, TAIL, 0.3),
                    beat(11, SINK, 0.1, LEAN, 0.18, REACH, -0.16, HEAD, -0.2, ROLL, 0.25, JAW, 1.15, TAIL, 0.3),
                    beat(13, SINK, 0.08, LEAN, -0.08, REACH, 0.24, HEAD, 0.2, JAW, 0),
                    beat(20, SINK, 0.1, REACH, 0.16, HEAD, 0.35, YAW, 0.2, JAW, 0.05),
                    over(34)),
            // Scrapes itself down into the sand, and comes up out of it all at once.
            Kind.SAND_SWIM, new Clip(false, READY,
                    beat(-0.6, SINK, 0.2, HEAD, 0.45, PAW, 1, TWIST, 0.15),
                    beat(-0.3, SINK, 0.3, HEAD, 0.55, PAW, 1, TWIST, -0.2),
                    beat(0, SINK, 0.42, LEAN, -0.2, HEAD, 0.7, TWIST, 0.2),
                    beat(5, SINK, 0.9, LEAN, -0.35, REACH, 0.1, HEAD, 0.9),
                    beat(30, SINK, 0.9, LEAN, 0.2, HEAD, -0.2, JAW, 0.6),
                    beat(35, LEAN, 0.5, HOP, 0.3, HEAD, -0.5, JAW, 1.1, FEET, 1, OVER, 0.3),
                    beat(39, LEAN, 0.3, HOP, 0.1, HEAD, -0.2, JAW, 0.8, FEET, 0.6),
                    beat(43, SINK, 0.28, HEAD, 0.4, JAW, 0.2),
                    over(60)),
            // Settles into the middle with its mouth open, sting swaying over it, and waits.
            Kind.SINKHOLE, new Clip(false, READY,
                    beat(-0.5, SINK, 0.24, TWIST, 0.25, PAW, 1, HEAD, 0.2),
                    beat(0, SINK, 0.42, LEAN, 0.12, HEAD, -0.15, JAW, 0.7, OVER, 0.4),
                    beat(8, SINK, 0.45, LEAN, 0.12, TWIST, 0.2, HEAD, -0.15, YAW, 0.3, JAW, 1, OVER, 0.5),
                    beat(16, SINK, 0.45, LEAN, 0.12, TWIST, -0.2, HEAD, -0.15, YAW, -0.3, JAW, 0.7, OVER, 0.5),
                    beat(24, SINK, 0.45, LEAN, 0.12, TWIST, 0.2, HEAD, -0.15, YAW, 0.3, JAW, 1, OVER, 0.5),
                    beat(32, SINK, 0.4, LEAN, 0.12, HEAD, -0.1, JAW, 1, OVER, 0.4),
                    over(42)),
            Kind.GORE_SWEEP, RAVAGER.get(Kind.GORE_SWEEP),
            // Looks round, draws the sting up tight, and lays the whole tail out flat behind it.
            Kind.TAIL_SLAM, new Clip(false, READY,
                    beat(-0.4, LEAN, -0.1, YAW, 0.6, HEAD, 0.15, TWIST, 0.15, OVER, 0.4),
                    beat(-0.18, LEAN, -0.18, YAW, 0.7, HEAD, 0.15, TWIST, 0.18, OVER, 0.55, HOP, 0.03),
                    beat(0, LEAN, 0.14, SINK, 0.24, YAW, 0.4, OVER, -1),
                    beat(5, LEAN, 0.1, SINK, 0.2, YAW, 0.2, OVER, -1),
                    over(16))));

    /** The Rootcrown Hart: tall, slow and sure of itself. Nothing it does is hurried but the blow. */
    private static final Map<Kind, Clip> HART = new EnumMap<>(Map.of(
            // Its whole crown goes down to the ground and to one side, and comes up under you.
            Kind.TOSS, new Clip(false, READY,
                    beat(-0.6, HEAD, 0.5, YAW, -0.2, PAW, 1, SINK, 0.06),
                    beat(-0.2, SINK, 0.18, LEAN, -0.2, REACH, -0.1, HEAD, 0.95, YAW, -0.3, ROLL, -0.25),
                    beat(0, SINK, 0.06, LEAN, -0.05, REACH, 0.18, HEAD, 0.4, YAW, 0, JAW, 0.3),
                    beat(3, LEAN, 0.42, REACH, 0.16, HEAD, -0.5, YAW, 0.15, JAW, 0.4, FEET, 0.4),
                    beat(8, LEAN, 0.36, REACH, 0.1, HEAD, -0.42, ROLL, 0.2, JAW, 0.3, FEET, 0.3),
                    beat(16, SINK, 0.08, HEAD, 0.2),
                    over(30)),
            // Rears up slowly to its full height, comes down, and leans on its front feet while the roots run.
            Kind.ROOT_ROWS, new Clip(false, READY,
                    beat(-0.6, SINK, 0.1, HEAD, 0.4),
                    beat(-0.2, LEAN, 0.55, HEAD, -0.15, FEET, 1, JAW, 0.3),
                    beat(-0.08, LEAN, 0.6, HEAD, -0.2, FEET, 1, JAW, 0.4),
                    beat(0, SINK, 0.24, LEAN, -0.14, HEAD, 0.75, REACH, 0.08),
                    beat(10, SINK, 0.2, LEAN, -0.12, HEAD, 0.65, YAW, 0.12, REACH, 0.06),
                    beat(18, SINK, 0.23, LEAN, -0.13, HEAD, 0.72, YAW, -0.12, REACH, 0.07),
                    beat(26, SINK, 0.2, LEAN, -0.12, HEAD, 0.65, YAW, 0.12, REACH, 0.06),
                    beat(34, SINK, 0.23, LEAN, -0.13, HEAD, 0.72, REACH, 0.07),
                    over(54)),
            // Lifts its crown to the sky and shakes it, long and slow.
            Kind.LEAF_FALL, new Clip(false, READY,
                    beat(-0.55, HEAD, 0.35, SINK, 0.08),
                    beat(-0.1, LEAN, 0.16, HEAD, -0.34, JAW, 0.4),
                    beat(0, LEAN, 0.18, HEAD, -0.3, YAW, 0.35, ROLL, 0.35, JAW, 0.35),
                    beat(6, LEAN, 0.16, HEAD, -0.34, YAW, -0.35, ROLL, -0.35, JAW, 0.2),
                    beat(12, LEAN, 0.18, HEAD, -0.3, YAW, 0.35, ROLL, 0.35, JAW, 0.35),
                    beat(18, LEAN, 0.16, HEAD, -0.34, YAW, -0.35, ROLL, -0.35, JAW, 0.2),
                    beat(25, LEAN, 0.16, HEAD, -0.3, YAW, 0.25, ROLL, 0.25, JAW, 0.2),
                    beat(33, LEAN, 0.1, HEAD, -0.18),
                    over(50)),
            // Bows until its crown is on the ground, and holds it there while they come up.
            Kind.OLD_GROWTH, new Clip(false, READY,
                    beat(-0.5, SINK, 0.12, HEAD, 0.6),
                    beat(0, SINK, 0.3, LEAN, -0.22, HEAD, 1.05),
                    beat(10, SINK, 0.3, LEAN, -0.22, HEAD, 1.05, JAW, 0.2),
                    over(24))));

    /** The Miremother: a great weight that sits still, swells, and then is all at once somewhere else. */
    private static final Map<Kind, Clip> MIRE = new EnumMap<>(Map.of(
            // Leans back with its mouth shut; the whole head goes after the tongue, tugs, tugs, and gulps.
            Kind.TONGUE, new Clip(false, READY,
                    beat(-0.5, LEAN, 0.12, REACH, -0.1, HEAD, -0.1),
                    beat(-0.12, LEAN, 0.2, REACH, -0.18, HEAD, 0.05, SINK, 0.06),
                    beat(0, LEAN, -0.1, REACH, 0.2, HEAD, -0.12, JAW, 0.9),
                    beat(6, LEAN, 0.06, REACH, 0.04, HEAD, -0.08, JAW, 0.7),
                    beat(10, LEAN, -0.05, REACH, 0.14, HEAD, -0.08, JAW, 0.8),
                    beat(16, LEAN, 0.1, REACH, 0, HEAD, -0.08, JAW, 0.7),
                    beat(20, LEAN, -0.06, REACH, 0.16, HEAD, 0.1, JAW, 0.9),
                    beat(23, LEAN, 0.1, HEAD, -0.3, JAW, 0),
                    beat(30, SINK, 0.1, HEAD, 0.1),
                    over(44)),
            // Squats lower and lower; goes up with its legs trailing, hangs, and lands flat on its belly.
            Kind.FLOP, new Clip(false, READY,
                    beat(-0.6, SINK, 0.2, HEAD, 0.15),
                    beat(-0.1, SINK, 0.34, LEAN, 0.06, HEAD, -0.2),
                    beat(0, SINK, 0, LEAN, 0.4, HEAD, -0.1, FEET, 0.6),
                    beat(8, LEAN, 0.25, HEAD, 0.1, FEET, 1),
                    beat(16, LEAN, -0.15, HEAD, 0.3, FEET, 1),
                    beat(23, LEAN, -0.1, HEAD, -0.1, FEET, 0.8, JAW, 0.3),
                    beat(25, SINK, 0.42, HEAD, 0.3, JAW, 0.7),
                    beat(30, SINK, 0.3, HEAD, 0.1, JAW, 0.2),
                    beat(38, SINK, 0.36, HEAD, 0.15),
                    over(56)),
            // Its throat swells, and out they come one by one.
            Kind.BUBBLES, new Clip(false, READY,
                    beat(-0.5, SINK, 0.1, HEAD, 0.35),
                    beat(-0.1, LEAN, 0.12, HEAD, -0.2),
                    beat(0, LEAN, 0.04, REACH, 0.08, HEAD, -0.05, JAW, 0.6),
                    beat(6, LEAN, 0.1, HEAD, -0.2, JAW, 0.1),
                    beat(8, LEAN, 0.04, REACH, 0.08, HEAD, -0.05, JAW, 0.6),
                    beat(14, LEAN, 0.1, HEAD, -0.2, JAW, 0.1),
                    beat(16, LEAN, 0.04, REACH, 0.08, HEAD, -0.05, JAW, 0.6),
                    over(34)),
            // Fills itself up, and three times the whole of it goes into one croak.
            Kind.CROAK, new Clip(false, READY,
                    beat(-0.5, SINK, 0.16, HEAD, 0.3),
                    beat(-0.1, LEAN, 0.2, HEAD, -0.25),
                    beat(0, LEAN, 0.24, HEAD, -0.3),
                    beat(9, LEAN, 0.24, HEAD, -0.3),
                    beat(11, SINK, 0.16, LEAN, -0.08, REACH, 0.1, HEAD, 0.05, JAW, 0.7),
                    beat(18, LEAN, 0.28, HEAD, -0.35, JAW, 0.1),
                    beat(22, SINK, 0.2, LEAN, -0.1, REACH, 0.12, HEAD, 0.05, JAW, 0.85),
                    beat(29, LEAN, 0.32, HEAD, -0.4, JAW, 0.1),
                    beat(33, SINK, 0.26, LEAN, -0.14, REACH, 0.14, HEAD, 0.05, JAW, 1),
                    beat(42, SINK, 0.2, HEAD, 0.2, JAW, 0.3),
                    over(58))));

    /** Goldenreap: sways like grass, and between two sways it has already cut. */
    private static final Map<Kind, Clip> MANTIS = new EnumMap<>(Map.of(
            // Folded up tight, then out and back before you see it.
            Kind.SCYTHE, new Clip(false, READY,
                    beat(-0.6, LEAN, 0.1, REACH, -0.1, ARMS, 1.5, ELBOW, -1.2, HEAD, 0.1),
                    beat(-0.2, LEAN, 0.16, REACH, -0.16, ARMS, 1.9, ELBOW, -1.5, HEAD, 0.15, FEET, 0.3),
                    beat(0, LEAN, -0.22, REACH, 0.3, ARMS, 1.3, ELBOW, 0.3, HEAD, 0.2, JAW, 0.7),
                    beat(3, LEAN, -0.16, REACH, 0.22, ARMS, 0.7, ELBOW, 0.1, HEAD, 0.2, JAW, 0.4),
                    beat(8, ARMS, 1.3, ELBOW, -1.1, HEAD, 0.1),
                    over(16)),
            // Upright, its scythes swinging across: left, right, left.
            Kind.MOW, new Clip(false, READY,
                    beat(-0.6, LEAN, 0.16, ARMS, 1.4, SWAY, -0.4, ELBOW, -0.4, TWIST, 0.12),
                    beat(-0.15, LEAN, 0.2, ARMS, 1.5, SWAY, -0.8, ELBOW, -0.2, TWIST, 0.25, SPIN, 24, HEAD, 0.1),
                    beat(0, LEAN, -0.06, REACH, 0.12, ARMS, 1.0, SWAY, 0.5, TWIST, -0.12, SPIN, -14, HEAD, 0.2, JAW, 0.4),
                    beat(3, REACH, 0.08, ARMS, 1.0, SWAY, 0.8, TWIST, -0.24, SPIN, -26, HEAD, 0.15),
                    beat(8, LEAN, 0.12, ARMS, 1.4, SWAY, 0.8, TWIST, -0.25, SPIN, -24, HEAD, 0.1),
                    beat(11, LEAN, -0.06, REACH, 0.12, ARMS, 1.0, SWAY, -0.5, TWIST, 0.12, SPIN, 14, HEAD, 0.2, JAW, 0.4),
                    beat(14, REACH, 0.08, ARMS, 1.0, SWAY, -0.8, TWIST, 0.24, SPIN, 26, HEAD, 0.15),
                    beat(19, LEAN, 0.12, ARMS, 1.4, SWAY, -0.8, TWIST, 0.25, SPIN, 24, HEAD, 0.1),
                    beat(22, LEAN, -0.14, REACH, 0.16, ARMS, 0.9, SWAY, 0.5, TWIST, -0.12, SPIN, -14, HEAD, 0.25, JAW, 0.7),
                    beat(26, LEAN, -0.1, REACH, 0.12, ARMS, 0.7, SWAY, 0.8, TWIST, -0.24, SPIN, -26, HEAD, 0.25),
                    over(44)),
            // Down, up and over with its arms spread; lands folded, and opens like a trap.
            Kind.HUSK, new Clip(false, READY,
                    beat(-0.6, SINK, 0.3, LEAN, -0.08, ARMS, 1.0, ELBOW, -0.8, HEAD, 0.15),
                    beat(-0.12, SINK, 0.62, LEAN, -0.12, REACH, -0.1, ARMS, 0.4, ELBOW, -1.0, HEAD, -0.25),
                    beat(0, LEAN, 0.5, REACH, 0.14, ARMS, 1.9, WIDE, 0.5, HEAD, -0.2, JAW, 0.5),
                    beat(4, LEAN, 0.42, ARMS, 2.2, WIDE, 1.0, HEAD, -0.05, JAW, 0.5),
                    beat(8, LEAN, 0.02, ARMS, 1.5, WIDE, 1.5, HEAD, 0.25),
                    beat(12, LEAN, 0.08, ARMS, 1.9, WIDE, 1.1, HEAD, 0.3),
                    beat(15.5, LEAN, 0.2, ARMS, 2.3, WIDE, 0.6, HEAD, 0.3, JAW, 0.4),
                    beat(17.5, SINK, 0.66, LEAN, -0.2, ARMS, 0.8, ELBOW, -0.6, HEAD, 0.35),
                    beat(21, SINK, 0.34, LEAN, 0.02, ARMS, 1.2, ELBOW, -1.2, HEAD, 0.1),
                    beat(25, SINK, 0.26, ARMS, 1.5, ELBOW, -1.4, SPIN, -20, HEAD, 0.2),
                    beat(28, SINK, 0.08, ARMS, 1.1, WIDE, 1.5, ELBOW, 0.2, SPIN, 200, JAW, 0.7),
                    beat(33, SINK, 0.1, ARMS, 1.0, WIDE, 1.2, SPIN, 350, JAW, 0.2),
                    new Beat(48, FightPose.of(SPIN, 360))),
            // Raises both scythes and rocks once, twice, and stops.
            Kind.STILLNESS, new Clip(false, READY,
                    beat(-0.75, LEAN, 0.12, ARMS, 1.4, ELBOW, -0.9, SWAY, 0.2, TWIST, 0.08),
                    beat(-0.5, LEAN, 0.2, ARMS, 2.0, ELBOW, -1.1, SWAY, -0.2, TWIST, -0.08),
                    beat(-0.25, LEAN, 0.26, ARMS, 2.4, ELBOW, -1.2, SWAY, 0.1, TWIST, 0.04),
                    beat(0, LEAN, 0.28, ARMS, 2.5, ELBOW, -1.2, HEAD, 0.1),
                    beat(33, LEAN, 0.28, ARMS, 2.5, ELBOW, -1.2, HEAD, 0.1),
                    beat(36, LEAN, -0.2, REACH, 0.12, SINK, 0.1, ARMS, 0.6, ELBOW, 0, HEAD, 0.3),
                    over(60))));

    /** Nightbellow: a hunched back, a deep throat. It fills, and empties. */
    private static final Map<Kind, Clip> BELLOW = new EnumMap<>(Map.of(
            // Draws a long breath with its head down, then throws it up and lets go; the roar shakes it from end to end.
            Kind.SNUFF, new Clip(false, READY,
                    beat(-0.7, SINK, 0.14, HEAD, 0.3, FLARE, 0.5),
                    beat(-0.3, SINK, 0.24, LEAN, -0.1, HEAD, 0.55, FLARE, 1),
                    beat(-0.1, SINK, 0.26, LEAN, -0.14, HEAD, 0.6, FLARE, 1),
                    beat(0, LEAN, 0.2, REACH, 0.1, HEAD, -0.55, JAW, 1.1, FEET, 0.4),
                    beat(6, LEAN, 0.22, REACH, 0.12, HEAD, -0.6, JAW, 1.15, TWIST, 0.06, FEET, 0.4),
                    beat(12, LEAN, 0.2, REACH, 0.1, HEAD, -0.5, JAW, 1, TWIST, -0.06),
                    over(24))));
    /** The Sunmane Sovereign: never in a hurry, head high, until it is all at once in the air. */
    private static final Map<Kind, Clip> SUN = new EnumMap<>(Map.of(
            // Sits back on its haunches and hits like a cat: one paw across, and then the other with its whole back behind it.
            Kind.SWAT, new Clip(false, READY,
                    beat(-0.55, LEAN, 0.16, REACH, -0.08, TWIST, 0.2, SPIN, 14, HEAD, -0.15, FEET, 0.6, TAIL, 0.3, CURL, 0.4),
                    beat(-0.15, LEAN, 0.24, REACH, -0.12, TWIST, 0.3, SPIN, 24, HEAD, -0.2, FEET, 1, TAIL, 0.35, CURL, 0.7, JAW, 0.2),
                    beat(0, LEAN, 0.06, REACH, 0.12, TWIST, -0.2, SPIN, -14, HEAD, 0.1, FEET, 0.6, JAW, 0.5, TAIL, 0.2, CURL, -0.4),
                    beat(3, LEAN, 0.02, REACH, 0.1, TWIST, -0.3, SPIN, -24, HEAD, 0.15, FEET, 0.2, JAW, 0.4, CURL, -0.7),
                    beat(9, LEAN, 0.32, REACH, -0.14, TWIST, -0.38, SPIN, -34, HEAD, -0.25, FEET, 1, TAIL, 0.5, CURL, -0.9, JAW, 0.7),
                    beat(13, LEAN, 0.02, REACH, 0.2, TWIST, 0.28, SPIN, 20, HEAD, 0.2, FEET, 0.5, JAW, 0.9, TAIL, 0.1, CURL, 0.7),
                    beat(17, SINK, 0.1, REACH, 0.14, TWIST, 0.34, SPIN, 30, HEAD, 0.25, JAW, 0.5, CURL, 0.9),
                    over(30)),
            // Down in the grass, hindquarters treading, tail twitching; then one long leap that comes down paws first.
            Kind.PRIDE, new Clip(false, READY,
                    beat(-0.65, SINK, 0.26, REACH, -0.08, HEAD, -0.1, TAIL, 0.1, CURL, 0.5),
                    beat(-0.45, SINK, 0.3, REACH, -0.1, TWIST, 0.06, HEAD, -0.12, TAIL, 0.1, CURL, -0.5),
                    beat(-0.28, SINK, 0.32, REACH, -0.12, TWIST, -0.06, HEAD, -0.14, TAIL, 0.12, CURL, 0.5),
                    beat(-0.1, SINK, 0.36, REACH, -0.18, HEAD, -0.15, TAIL, 0.1, CURL, -0.2),
                    beat(0, LEAN, 0.4, REACH, 0.14, HEAD, -0.2, TAIL, -0.3, FEET, 1, JAW, 0.3),
                    beat(7, LEAN, 0.12, REACH, 0.14, HEAD, 0, TAIL, 0.3, FEET, 1, JAW, 0.9, KICK, 0.6),
                    beat(14, LEAN, -0.26, REACH, 0.1, HEAD, 0.1, TAIL, 0.8, FEET, 0.8, JAW, 1),
                    beat(17, SINK, 0.32, LEAN, -0.08, HEAD, 0.35, TAIL, 0.5, JAW, 0.2),
                    beat(23, SINK, 0.2, HEAD, 0.2, TAIL, 0.2),
                    over(34)),
            // Strikes its tail on the ground until it catches, then runs low with it dragging behind.
            Kind.GRASS_FIRE, new Clip(true, READY,
                    beat(-0.7, SINK, 0.08, HEAD, -0.1, TAIL, 0.9, YAW, 0.5, CURL, 0.3),
                    beat(-0.55, SINK, 0.12, HEAD, 0.05, TAIL, -0.3, YAW, 0.5, CURL, 0.2),
                    beat(-0.4, SINK, 0.08, HEAD, -0.1, TAIL, 0.9, YAW, -0.5, CURL, -0.3),
                    beat(-0.22, SINK, 0.12, HEAD, 0.05, TAIL, -0.3, YAW, -0.5, CURL, -0.2, JAW, 0.4),
                    beat(0, SINK, 0.16, REACH, 0.06, HEAD, 0.2, TAIL, -0.4, TWIST, 0.08, JAW, 0.3),
                    beat(5, SINK, 0.08, HEAD, 0, TAIL, -0.1),
                    over(16)),
            // Walks its front up, draws its head right down against its chest, and throws it back.
            Kind.HIGH_NOON, new Clip(false, READY,
                    beat(-0.7, SINK, 0.1, REACH, -0.08, HEAD, 0.6, TAIL, 0.2),
                    beat(-0.3, SINK, 0.16, REACH, -0.14, HEAD, 0.85, TAIL, 0.1, CURL, 0.3),
                    beat(-0.08, SINK, 0.18, REACH, -0.16, HEAD, 0.9, TAIL, 0.1, CURL, -0.3),
                    beat(0, LEAN, 0.2, REACH, 0.08, HEAD, -0.5, JAW, 0.9, FEET, 0.4, TAIL, 0.7),
                    beat(8, LEAN, 0.24, REACH, 0.06, HEAD, -0.6, JAW, 1, FEET, 0.5, TAIL, 0.8),
                    beat(22, LEAN, 0.18, REACH, 0.04, HEAD, -0.5, JAW, 0.9, FEET, 0.2, TAIL, 0.7),
                    over(36))));

    /** The Wreckback: a slow old house that something quick lives in. Out of it, it never goes straight at anything. */
    private static final Map<Kind, Clip> WRECK = new EnumMap<>(Map.of(
            // Draws in under its shell and brings the claw across; it creaks behind it, and then it throws the door open.
            Kind.DOOR_SHUT, new Clip(false, READY,
                    beat(-0.6, SINK, 0.08, REACH, -0.08, ARMS, 0.7, WIDE, 0.7, HEAD, 0.1),
                    beat(-0.2, SINK, 0.2, REACH, -0.14, ARMS, 1.2, WIDE, 0.2, HEAD, 0.3, KEEL, -3),
                    beat(0, SINK, 0.3, REACH, -0.16, ARMS, 1.35, WIDE, -0.5, ELBOW, 0.7, HEAD, 0.45),
                    beat(7, SINK, 0.32, REACH, -0.16, ARMS, 1.35, WIDE, -0.55, ELBOW, 0.75, HEAD, 0.45, KEEL, 3),
                    beat(14, SINK, 0.3, REACH, -0.16, ARMS, 1.35, WIDE, -0.55, ELBOW, 0.75, HEAD, 0.45, KEEL, -3),
                    beat(23, SINK, 0.36, REACH, -0.22, ARMS, 1.5, WIDE, -0.55, ELBOW, 0.9, HEAD, 0.45),
                    beat(28, LEAN, 0.06, REACH, 0.24, ARMS, 1.2, WIDE, 0.8, ELBOW, -0.2, HEAD, 0, JAW, 0.8),
                    beat(33, SINK, 0.12, REACH, 0.16, ARMS, 0.7, WIDE, 0.5, HEAD, 0.2, JAW, 0.3),
                    over(46)),
            // Winds itself right round, and lets the anchor pull it back the other way.
            Kind.ANCHOR, new Clip(false, READY,
                    beat(-0.65, LEAN, 0.08, SPIN, -20, TWIST, 0.1, ARMS, 1.0, SWAY, -0.4, HEAD, 0.1),
                    beat(-0.15, LEAN, 0.2, SPIN, -62, TWIST, 0.2, ARMS, 1.5, SWAY, -0.8, WIDE, 0.4, KEEL, -6, HEAD, 0),
                    beat(0, LEAN, 0.1, SPIN, -50, TWIST, 0.1, ARMS, 1.4, SWAY, 0, WIDE, 0.6, KEEL, 4, JAW, 0.6),
                    beat(5, SPIN, 0, ARMS, 1.3, SWAY, 0.6, WIDE, 0.6, KEEL, 9, HEAD, 0.15, JAW, 0.7),
                    beat(11, SPIN, 58, TWIST, -0.2, SINK, 0.08, ARMS, 1.1, SWAY, 0.9, WIDE, 0.6, KEEL, 7, HEAD, 0.2, JAW, 0.4),
                    beat(17, SPIN, 64, TWIST, -0.24, SINK, 0.14, ARMS, 0.8, SWAY, 0.6, KEEL, -5, HEAD, 0.3),
                    over(36)),
            // Tips the wreck back, and back, and what is in it comes out at the front.
            Kind.BROADSIDE, new Clip(false, READY,
                    beat(-0.65, LEAN, 0.14, KEEL, -5, HEAD, 0.1, ARMS, 0.5, WIDE, 0.4),
                    beat(-0.4, LEAN, 0.2, KEEL, 6, HEAD, 0.1, ARMS, 0.7, WIDE, 0.7),
                    beat(-0.12, LEAN, 0.32, REACH, -0.12, HEAD, 0.2, ARMS, 1.0, WIDE, 1.1),
                    beat(0, LEAN, -0.24, SINK, 0.16, REACH, 0.1, HEAD, 0.4, JAW, 0.9, ARMS, 1.0, WIDE, 1.3),
                    beat(6, LEAN, -0.18, SINK, 0.18, HEAD, 0.3, JAW, 0.5, ARMS, 0.8, WIDE, 1.1),
                    beat(12, LEAN, 0.04, SINK, 0.06, KEEL, 4),
                    over(26)),
            // Shudders, strains, and is suddenly not in there any more.
            Kind.ABANDON, new Clip(false, READY,
                    beat(-0.7, SINK, 0.2, HEAD, 0.4, KEEL, -8, ARMS, 0.5, WIDE, 0.8),
                    beat(-0.5, SINK, 0.24, HEAD, 0.2, KEEL, 9, ARMS, 0.5, WIDE, 0.9),
                    beat(-0.3, SINK, 0.3, HEAD, 0.4, KEEL, -9, ARMS, 0.4, WIDE, 1),
                    beat(-0.08, SINK, 0.42, REACH, -0.1, HEAD, 0.5, ARMS, 0.3, WIDE, 0.6),
                    beat(0, LEAN, 0.3, SPIN, 60, HEAD, -0.4, JAW, 1, ARMS, 1.8, WIDE, 0.8, FEET, 1),
                    beat(6, LEAN, 0.1, SPIN, 80, HEAD, -0.2, JAW, 0.7, ARMS, 1.5, WIDE, 1.1, FEET, 1, KICK, 0.6),
                    beat(9, SINK, 0.24, SPIN, 88, HEAD, 0.2, ARMS, 0.8, WIDE, 0.6),
                    over(16)),
            // Side on, both claws up, all legs at once.
            Kind.SCUTTLE, new Clip(true, READY,
                    beat(-0.5, SINK, 0.16, SPIN, 60, HEAD, -0.1, ARMS, 1.2, WIDE, 0.7),
                    beat(-0.1, SINK, 0.26, SPIN, 90, KEEL, -6, YAW, -0.5, HEAD, -0.1, ARMS, 1.7, WIDE, 0.9, JAW, 0.3),
                    beat(0, SINK, 0.18, SPIN, 90, KEEL, 7, YAW, -0.6, HEAD, -0.1, ARMS, 1.5, WIDE, 1.1, JAW, 0.8),
                    beat(5, SINK, 0.2, SPIN, 50, HEAD, 0.1, ARMS, 0.8, WIDE, 0.6),
                    over(12)),
            // Low, arms over its bare back, and nothing in its mind but the shell.
            Kind.HOMEWARD, new Clip(true, READY,
                    beat(-0.4, SINK, 0.3, HEAD, 0.3, YAW, 0.6, ARMS, 0.4),
                    beat(-0.15, SINK, 0.3, HEAD, 0.2, YAW, -0.6, ARMS, 0.4),
                    beat(0, SINK, 0.3, REACH, 0.08, HEAD, 0.3, ARMS, 1.9, WIDE, -0.3, ELBOW, 0.9),
                    beat(4, SINK, 0.3, HEAD, 0.4, ARMS, 1.2, KEEL, 5),
                    over(12))));

    /** The Screeback: unhurried and heavy, on its hind legs with its claws tucked in, until it is a ball. */
    private static final Map<Kind, Clip> SCREE = new EnumMap<>(Map.of(
            // Tucks its nose in, its claws after it, and tips forward into the roll. Uncurls and shakes its head clear.
            Kind.ROLL_UP, new Clip(true, READY,
                    beat(-0.6, LEAN, 0.14, HEAD, 0.4, ARMS, 0.8, ELBOW, 0.8, FLARE, 0.8),
                    beat(-0.25, SINK, 0.2, LEAN, -0.16, HEAD, 0.9, ARMS, 0.6, WIDE, -0.4, ELBOW, 1.1, TAIL, -0.4, FLARE, -0.5),
                    beat(0, SINK, 0.42, LEAN, -0.5, HEAD, 1.3, ARMS, 0.5, WIDE, -0.5, ELBOW, 1.3, TAIL, -0.8, FLARE, -1),
                    beat(4, SINK, 0.36, LEAN, -0.2, HEAD, 0.8, ARMS, 0.7, TAIL, -0.3),
                    beat(9, LEAN, 0.08, HEAD, 0.1, ROLL, 0.3, ARMS, 0.5, WIDE, 0.4, FLARE, 0.5),
                    beat(12, LEAN, 0.06, HEAD, 0.15, ROLL, -0.3, ARMS, 0.4),
                    over(20)),
            // All its slates stand up and rattle; it turns its back on you, and they are gone.
            Kind.SLATES, new Clip(false, READY,
                    beat(-0.65, SINK, 0.1, HEAD, 0.3, FLARE, 0.6, ARMS, 0.5, KEEL, 3),
                    beat(-0.45, SINK, 0.12, HEAD, 0.35, FLARE, 1, ARMS, 0.5, KEEL, -3),
                    beat(-0.25, SINK, 0.16, HEAD, 0.4, FLARE, 1, ARMS, 0.6, KEEL, 3, SPIN, 30, TWIST, 0.2),
                    beat(-0.08, SINK, 0.2, HEAD, 0.4, FLARE, 1, ARMS, 0.6, SPIN, 70, TWIST, 0.3),
                    beat(0, LEAN, -0.12, SPIN, 150, TWIST, -0.2, HEAD, 0.2, FLARE, -1, ARMS, 1.2, WIDE, 0.9, TAIL, 0.6),
                    beat(5, SPIN, 330, TWIST, -0.2, HEAD, 0.1, FLARE, -1, ARMS, 1.0, WIDE, 0.8, TAIL, 0.3),
                    beat(10, SINK, 0.08, SPIN, 360, HEAD, 0.2, FLARE, -0.6, ARMS, 0.6),
                    new Beat(26, FightPose.of(SPIN, 360))),
            // As tall as it can make itself. You have all the time in the world, and so has it.
            Kind.DIG, new Clip(false, READY,
                    beat(-0.75, LEAN, 0.1, ARMS, 1.0, ELBOW, 0.6, HEAD, 0.1),
                    beat(-0.35, LEAN, 0.3, ARMS, 2.4, WIDE, 0.3, ELBOW, 0.3, HEAD, -0.25, JAW, 0.4),
                    beat(-0.1, LEAN, 0.36, HOP, 0.03, ARMS, 2.8, WIDE, 0.3, ELBOW, 0.2, HEAD, -0.35, JAW, 0.7, FLARE, 0.6),
                    beat(0, LEAN, -0.34, SINK, 0.2, REACH, 0.2, ARMS, 0.7, ELBOW, -0.4, HEAD, 0.4, JAW, 0.5),
                    beat(4, LEAN, -0.3, SINK, 0.22, REACH, 0.16, ARMS, 0.6, ELBOW, -0.4, HEAD, 0.45),
                    beat(12, LEAN, -0.26, SINK, 0.18, REACH, 0.06, ARMS, 0.6, ELBOW, 0.2, HEAD, 0.4),
                    beat(18, LEAN, 0.12, ARMS, 1.0, ELBOW, 0.5, HEAD, 0, FLARE, 0.4),
                    over(32)),
            // Up on its toes with its arms wide, and down on the hill with everything it weighs.
            Kind.LANDSLIDE, new Clip(false, READY,
                    beat(-0.7, SINK, 0.26, LEAN, -0.1, HEAD, 0.5, ARMS, 0.6, FLARE, -0.5),
                    beat(-0.3, LEAN, 0.3, ARMS, 2.2, WIDE, 0.8, HEAD, -0.4, JAW, 0.8, FLARE, 1),
                    beat(-0.1, LEAN, 0.4, HOP, 0.45, ARMS, 2.6, WIDE, 0.6, HEAD, -0.4, JAW, 1, FLARE, 1),
                    beat(0, LEAN, -0.3, SINK, 0.36, ARMS, 0.7, WIDE, 0.4, ELBOW, -0.4, HEAD, 0.5, FLARE, -1),
                    beat(5, LEAN, -0.24, SINK, 0.3, ARMS, 0.7, WIDE, 0.5, HEAD, 0.4, FLARE, 0.4),
                    beat(18, LEAN, -0.1, SINK, 0.18, ARMS, 0.6, HEAD, 0.1, JAW, 0.5, FLARE, 0.2),
                    over(34))));

    /** Whether the apex with this body makes a move in its own way. */
    public static boolean owns(String body, Kind k) { return clip(body, k) != null; }

    private static Clip clip(String body, Kind k) {
        if (body == null) return null;
        return switch (body) {
            case "ravager" -> RAVAGER.get(k);
            case "stalker" -> STALKER.get(k);
            case "colossus" -> COLOSSUS.get(k);
            case "ribwalker" -> RIBWALKER.get(k);
            case "warden" -> WARDEN.get(k);
            case "undertow" -> UNDERTOW.get(k);
            // It swims as Undertow does. Its rings go out from a sweep of its tail, and it gapes for its riptide as the Miremother does to blow.
            case "elder" -> k == Kind.BUBBLES || k == Kind.RIPTIDE ? MIRE.get(Kind.BUBBLES) : k == Kind.TIDE_RING ? UNDERTOW.get(Kind.TAIL_WAVE) : k == Kind.DEATH_ROLL ? null : UNDERTOW.get(k);
            case "cinder" -> CINDER.get(k);
            case "rime" -> RIME.get(k);
            case "gloam" -> GLOAM.get(k);
            case "highwing" -> HIGHWING.get(k);
            case "keeper" -> KEEPER.get(k);
            case "dune" -> DUNE.get(k);
            case "hart" -> HART.get(k);
            case "mire" -> MIRE.get(k);
            case "mantis" -> MANTIS.get(k);
            case "bellow" -> k == Kind.RAKE ? STALKER.get(k) : k == Kind.EMBERS ? CINDER.get(k) : BELLOW.get(k);
            case "sun" -> SUN.get(k);
            case "wreck" -> WRECK.get(k);
            case "scree" -> SCREE.get(k);
            default -> null;
        };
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
