package dev.primordia.core.anim;

import dev.primordia.core.anim.ApexMotion.Beat;
import dev.primordia.core.anim.ApexMotion.Clip;

import java.util.HashMap;
import java.util.Map;

import static dev.primordia.core.anim.ApexMotion.beat;
import static dev.primordia.core.anim.FightPose.Ch.*;

/**
 * How a body dies. Any creature's legs go and it tips onto its flank; an apex takes its time over it, in its own way. What is
 * left of it afterwards lies exactly as the fall ended ({@link #lying}), so nothing jumps when one takes the other's place.
 */
public final class DeathMotion {
    private DeathMotion() {}

    /**
     * @param ticks how long it takes, all of it
     * @param lands when the weight of the body comes down
     * @param shuts when its eyes close
     */
    private record Death(int ticks, int lands, int shuts, Clip clip) {}

    private static Clip clip(Beat... beats) { return new Clip(false, beats); }

    private static final Beat ALIVE = new Beat(0, FightPose.NONE);

    private static final Death PLAIN = new Death(20, 12, 8, clip(ALIVE,
            beat(4, SINK, 0.22, HEAD, 0.25, JAW, 0.3),
            beat(12, KEEL, 86, HEAD, 0.15, JAW, 0.35, FEET, 0.4),
            beat(14, KEEL, 78, HEAD, 0.1, JAW, 0.3, FEET, 0.2),
            beat(17, KEEL, 82, HEAD, 0.12, JAW, 0.25)));

    /** An apex with no way of its own: it sways, tries to stay up, and goes. */
    private static final Death GREAT = new Death(56, 34, 40, clip(ALIVE,
            beat(4, LEAN, 0.14, REACH, -0.1, HEAD, -0.3, JAW, 0.7),
            beat(12, SINK, 0.24, HEAD, 0.5, JAW, 0.2, KEEL, -6),
            beat(20, SINK, 0.1, HEAD, 0.1, JAW, 0.5, KEEL, 7),
            beat(26, SINK, 0.3, HEAD, 0.6, JAW, 0.3, KEEL, 12),
            beat(34, KEEL, 88, HEAD, 0.2, JAW, 0.5, FEET, 0.5),
            beat(37, KEEL, 77, HEAD, 0.1, JAW, 0.4, FEET, 0.3),
            beat(41, KEEL, 82, HEAD, 0.14, JAW, 0.3),
            beat(56, KEEL, 82, HEAD, 0.12, JAW, 0.25)));

    private static final Map<String, Death> OWN = new HashMap<>(Map.of(
            // It reels, fills itself up for one more croak that breaks halfway, tips, and rolls right over with its legs in
            // the air. They kick, and are still.
            "mire", new Death(100, 72, 86, clip(ALIVE,
                    beat(4, LEAN, 0.16, REACH, -0.12, HEAD, -0.3, JAW, 0.8),
                    beat(13, SINK, 0.26, HEAD, 0.4, JAW, 0.15, KEEL, -5),
                    beat(22, SINK, 0.14, HEAD, 0.25, JAW, 0.3, KEEL, 5, TWIST, 0.12),
                    beat(38, LEAN, 0.3, HEAD, -0.42, KEEL, 0),
                    beat(41, LEAN, 0.27, HEAD, -0.36, KEEL, 2),
                    beat(44, LEAN, 0.33, HEAD, -0.42, KEEL, -2),
                    beat(48, SINK, 0.24, LEAN, -0.1, REACH, 0.12, HEAD, 0.05, JAW, 1),
                    beat(52, SINK, 0.18, LEAN, 0.04, HEAD, -0.1, JAW, 0.5),
                    beat(55, SINK, 0.26, LEAN, -0.05, REACH, 0.06, HEAD, 0.1, JAW, 0.8),
                    beat(62, SINK, 0.2, HEAD, 0.3, JAW, 0.4, KEEL, -9),
                    beat(72, KEEL, 118, HEAD, -0.1, JAW, 0.7, FEET, 0.7),
                    beat(76, KEEL, 150, HEAD, -0.15, JAW, 0.6, FEET, 1, KICK, 0.3),
                    beat(80, KEEL, 139, HEAD, -0.1, JAW, 0.5, FEET, 0.4, KICK, 0.8),
                    beat(83, KEEL, 143, HEAD, -0.12, JAW, 0.5, FEET, 0.9, KICK, 0.1),
                    beat(87, KEEL, 141, HEAD, -0.1, JAW, 0.45, FEET, 0.3, KICK, 0.4),
                    beat(94, KEEL, 141, HEAD, -0.1, JAW, 0.4, FEET, 0.3, KICK, 0.1))),
            // It scrapes the ground for one more charge, lurches into it, and its front goes from under it: it ploughs to a stop on
            // its tusks and the rest of it comes down sideways.
            "ravager", new Death(86, 52, 72, clip(ALIVE,
                    beat(4, LEAN, 0.1, REACH, -0.12, HEAD, -0.3, JAW, 0.6),
                    beat(12, SINK, 0.18, HEAD, 0.5, JAW, 0.2, KEEL, -4),
                    beat(18, SINK, 0.12, HEAD, 0.45, PAW, 1, TAIL, 0.4),
                    beat(30, SINK, 0.16, HEAD, 0.6, REACH, -0.1, PAW, 1, TAIL, 0.6),
                    beat(35, SINK, 0.05, LEAN, -0.08, REACH, 0.3, HEAD, 0.4, JAW, 0.5, TAIL, 0.2),
                    beat(41, SINK, 0.36, LEAN, -0.34, REACH, 0.36, HEAD, 0.75, JAW, 0.3, TAIL, 0.7, KEEL, 8),
                    beat(46, SINK, 0.34, LEAN, -0.26, REACH, 0.34, HEAD, 0.6, JAW, 0.3, TAIL, 0.3, KEEL, 14),
                    beat(52, KEEL, 88, REACH, 0.3, HEAD, 0.2, JAW, 0.5, TAIL, -0.3, FEET, 0.6),
                    beat(56, KEEL, 74, REACH, 0.3, HEAD, 0.1, JAW, 0.35, TAIL, 0.2, FEET, 0.3),
                    beat(61, KEEL, 80, REACH, 0.3, HEAD, 0.14, JAW, 0.3, TAIL, -0.1),
                    beat(70, KEEL, 80, REACH, 0.3, HEAD, 0.1, JAW, 0.3, KICK, 0.35),
                    beat(76, KEEL, 80, REACH, 0.3, HEAD, 0.12, JAW, 0.25, TAIL, -0.1))),
            // It springs for the leaves once more, gets nowhere near them, and lands on its side; it curls up under those that fall after it.
            "stalker", new Death(88, 32, 70, clip(ALIVE,
                    beat(4, LEAN, 0.12, REACH, -0.12, HEAD, -0.3, JAW, 0.8, TAIL, 0.6),
                    beat(12, SINK, 0.3, REACH, -0.1, HEAD, -0.3, TAIL, 0.2, CURL, 0.3),
                    beat(18, SINK, 0.34, REACH, -0.14, HEAD, -0.5, TAIL, 0.1, CURL, -0.3),
                    beat(24, LEAN, 0.45, HOP, 0.75, HEAD, -0.4, JAW, 0.6, TAIL, -0.5, FEET, 0.8),
                    beat(32, LEAN, 0, HOP, 0, KEEL, 88, HEAD, 0.2, JAW, 0.7, TAIL, 0.5, FEET, 1),
                    beat(35, HOP, 0.06, KEEL, 80, HEAD, 0.1, JAW, 0.5, TAIL, 0.3, FEET, 0.5),
                    beat(39, KEEL, 84, HEAD, 0.1, JAW, 0.4, TAIL, 0.1, FEET, 0.3),
                    beat(48, KEEL, 84, YAW, 0.4, HEAD, -0.3, JAW, 0.6, TWIST, 0.15, CURL, 0.5, KICK, 0.3),
                    beat(60, KEEL, 84, YAW, 0.1, HEAD, 0.35, JAW, 0.2, TWIST, 0.4, CURL, 1.1),
                    beat(72, KEEL, 84, HEAD, 0.5, JAW, 0.15, TWIST, 0.5, CURL, 1.4))),
            // It beats the ground with both fists, a little weaker the second time, draws itself up, and comes down on its face like a wall of snow.
            "colossus", new Death(100, 72, 86, clip(ALIVE,
                    beat(4, LEAN, 0.14, REACH, -0.1, HEAD, -0.3, JAW, 0.8),
                    beat(14, LEAN, 0.2, HEAD, -0.35, JAW, 1, ARMS, 2.4, ELBOW, 0.3),
                    beat(20, LEAN, -0.16, SINK, 0.1, HEAD, 0.3, JAW, 0.4, ARMS, 0.6),
                    beat(32, LEAN, 0.12, HEAD, -0.2, JAW, 0.8, ARMS, 1.9, ELBOW, 0.4, KEEL, 4),
                    beat(38, LEAN, -0.12, SINK, 0.16, HEAD, 0.4, JAW, 0.3, ARMS, 0.6),
                    beat(50, SINK, 0.34, LEAN, -0.1, HEAD, 0.6, JAW, 0.2, ARMS, 0.4, KEEL, -6),
                    beat(60, SINK, 0.3, LEAN, 0.16, HEAD, -0.3, JAW, 0.6, ARMS, 0.7, KEEL, 7),
                    beat(72, SINK, 0.4, LEAN, -0.44, REACH, 0.2, HEAD, 0.5, JAW, 0.5, ARMS, 1.5, WIDE, 0.5),
                    beat(76, SINK, 0.36, LEAN, -0.36, REACH, 0.2, HEAD, 0.35, JAW, 0.4, ARMS, 1.35, WIDE, 0.6),
                    beat(81, SINK, 0.4, LEAN, -0.42, REACH, 0.2, HEAD, 0.5, JAW, 0.3, ARMS, 1.5, WIDE, 0.6),
                    beat(92, SINK, 0.4, LEAN, -0.42, REACH, 0.2, HEAD, 0.55, ROLL, 0.3, JAW, 0.25, ARMS, 1.5, WIDE, 0.6, KEEL, 5))),
            // It tries to dig itself in, the sand throws it out again on its back, and its legs fold up over it.
            "dune", new Death(92, 50, 78, clip(ALIVE,
                    beat(4, LEAN, 0.14, REACH, -0.1, HEAD, -0.2, WORK, -1, TAIL, 0.6),
                    beat(12, SINK, 0.25, HEAD, 0.4, WORK, 0.4, TAIL, 0.3),
                    beat(20, SINK, 0.38, LEAN, -0.2, HEAD, 0.6, SPIN, 25, TAIL, 0.8, PAW, 1),
                    beat(28, SINK, 0.38, LEAN, -0.22, HEAD, 0.6, SPIN, -25, TAIL, 0.9, PAW, 1),
                    beat(36, SINK, 0.38, LEAN, -0.1, HEAD, 0.4, TAIL, 0.5, KEEL, 12),
                    beat(43, HOP, 0.5, KEEL, 95, HEAD, -0.3, WORK, -1, TAIL, -0.2, FEET, 0.6),
                    beat(50, KEEL, 184, HEAD, 0, WORK, -0.8, TAIL, 0.2, FEET, 1, KICK, 0.6),
                    beat(54, HOP, 0.05, KEEL, 170, WORK, -0.4, TAIL, 0.5, FEET, 0.4, KICK, 1),
                    beat(59, KEEL, 176, WORK, -0.8, TAIL, 0.2, FEET, 1, KICK, 0.3),
                    beat(65, KEEL, 173, WORK, 0.2, TAIL, 0.6, FEET, 0.4, KICK, 0.9),
                    beat(80, KEEL, 174, WORK, 0.6, TAIL, 0.9, HEAD, 0.2, FEET, 0.9, KICK, 0.8))),
            // It rears and calls, goes down on its knees, bows its crown to the ground, and lies down as it would to sleep.
            "hart", new Death(104, 76, 90, clip(ALIVE,
                    beat(4, LEAN, 0.1, REACH, -0.1, HEAD, -0.25, JAW, 0.5),
                    beat(18, LEAN, 0.5, HEAD, -0.35, JAW, 0.7, FEET, 1),
                    beat(26, LEAN, 0.54, HEAD, -0.45, JAW, 0.9, FEET, 0.7),
                    beat(36, SINK, 0.2, LEAN, -0.06, HEAD, 0.3, JAW, 0.2),
                    beat(48, SINK, 0.34, LEAN, -0.28, HEAD, 0.4, JAW, 0.2),
                    beat(60, SINK, 0.38, LEAN, -0.3, HEAD, 0.75, JAW, 0.1),
                    beat(68, SINK, 0.38, LEAN, -0.2, HEAD, 0.6, KEEL, 12),
                    beat(76, KEEL, 80, HEAD, 0.2, JAW, 0.2, FEET, 0.2),
                    beat(80, KEEL, 74, HEAD, 0.12, JAW, 0.15),
                    beat(92, KEEL, 78, HEAD, 0.2, JAW, 0.1))),
            // Its legs give on one side and then the other. It throws up both scythes, drives them into the ground and hangs on them, shaking, until
            // one slips; it goes over onto its back, kicks at the sky, and folds up as dead insects do.
            "mantis", new Death(112, 66, 96, clip(ALIVE,
                    beat(4, LEAN, 0.18, REACH, -0.12, HEAD, -0.35, JAW, 0.8, ARMS, 1.7, WIDE, 1),
                    beat(12, SINK, 0.3, KEEL, -15, HEAD, 0.35, JAW, 0.2, ARMS, 0.7, SWAY, -0.4, ELBOW, -0.4),
                    beat(18, SINK, 0.06, KEEL, 4, HEAD, -0.05, JAW, 0.4, ARMS, 1.2, WIDE, 0.5),
                    beat(23, SINK, 0.28, KEEL, 13, HEAD, 0.3, ARMS, 0.8, SWAY, 0.4, ELBOW, -0.3),
                    beat(31, LEAN, 0.4, KEEL, 0, HEAD, -0.35, JAW, 1, ARMS, 2.6, ELBOW, -1.1, WIDE, 0.3, FEET, 0.5),
                    beat(34, LEAN, 0.42, KEEL, 0, HEAD, -0.35, JAW, 1, ARMS, 2.7, ELBOW, -1.1, WIDE, 0.3, FEET, 0.5),
                    beat(37, LEAN, -0.3, SINK, 0.28, REACH, 0.22, HEAD, 0.4, JAW, 0.3, ARMS, 0.6),
                    beat(43, LEAN, -0.12, SINK, 0.12, REACH, 0.16, HEAD, 0.1, JAW, 0.6, ARMS, 0.75, KEEL, 3),
                    beat(46, LEAN, -0.16, SINK, 0.17, REACH, 0.18, HEAD, 0.18, JAW, 0.5, ARMS, 0.7, KEEL, -3),
                    beat(49, LEAN, -0.12, SINK, 0.12, REACH, 0.16, HEAD, 0.1, JAW, 0.6, ARMS, 0.75, KEEL, 3),
                    beat(54, LEAN, -0.3, SINK, 0.36, REACH, 0.2, HEAD, 0.5, JAW, 0.3, ARMS, 0.7, SWAY, 0.9, WIDE, 0.5, KEEL, 26),
                    beat(60, HOP, 0.18, KEEL, 100, HEAD, -0.2, JAW, 0.7, ARMS, 1.3, WIDE, 1.2, FEET, 0.8, KICK, 0.4),
                    beat(66, KEEL, 184, HEAD, -0.1, JAW, 0.6, ARMS, 1.5, WIDE, 1.5, FEET, 1, KICK, 0.9),
                    beat(70, HOP, 0.06, KEEL, 168, HEAD, 0.1, JAW, 0.5, ARMS, 1.2, WIDE, 0.7, FEET, 0.2, KICK, 0.2),
                    beat(74, KEEL, 176, HEAD, 0, JAW, 0.6, ARMS, 1.6, WIDE, 1.2, FEET, 1, KICK, 0.9),
                    beat(79, KEEL, 172, HEAD, 0.15, JAW, 0.4, ARMS, 1.2, WIDE, 0.6, ELBOW, 0.4, FEET, 0.2, KICK, 0.3, FOLD, 0.3),
                    beat(84, KEEL, 175, HEAD, 0.05, JAW, 0.5, ARMS, 1.4, WIDE, 0.8, ELBOW, 0.2, FEET, 0.7, KICK, 0.7, FOLD, 0.2),
                    beat(94, KEEL, 173, HEAD, 0.35, JAW, 0.2, ARMS, 1.1, WIDE, -0.1, ELBOW, 1, FOLD, 0.8),
                    beat(98, KEEL, 173, HEAD, 0.3, JAW, 0.25, ARMS, 1.15, WIDE, 0, ELBOW, 0.9, FOLD, 0.68),
                    beat(106, KEEL, 173, HEAD, 0.45, JAW, 0.15, ARMS, 1, WIDE, -0.25, ELBOW, 1.3, FOLD, 1)))));

    static {
        // It cuts at the air once more, the fire in it climbs out of its ribs, and with nothing left to hold it up it folds onto its face.
        OWN.put("ribwalker", new Death(94, 64, 60, clip(ALIVE,
                beat(4, LEAN, 0.16, REACH, -0.12, HEAD, -0.3, JAW, 0.9),
                beat(12, SINK, 0.1, SPIN, 45, TWIST, 0.25, ARMS, 1.4, WIDE, 0.6),
                beat(16, SINK, 0.16, SPIN, -50, TWIST, -0.25, ARMS, 0.5, HEAD, 0.2),
                beat(26, SINK, 0.2, SPIN, -10, HEAD, 0.4, ARMS, 0.3, KEEL, -6),
                beat(38, LEAN, 0.26, HEAD, -0.5, JAW, 1, ARMS, 1.2, WIDE, 0.8),
                beat(50, LEAN, 0.3, HEAD, -0.55, JAW, 1, ARMS, 1.3, WIDE, 0.9),
                beat(56, SINK, 0.36, LEAN, 0, HEAD, 0.3, JAW, 0.4, ARMS, 0.4),
                beat(64, KEEL, 86, HEAD, 0.3, JAW, 0.6, ARMS, 0.5, ELBOW, 0.4, FEET, 0.5),
                beat(67, KEEL, 76, HEAD, 0.1, JAW, 0.4, ARMS, 0.3, ELBOW, 0.6, FEET, 0.3),
                beat(72, KEEL, 82, HEAD, 0.3, JAW, 0.3, ARMS, 0.3, ELBOW, 0.8))));
        // One leg goes, and it catches itself; another, and it doesn't. It comes down as slowly as anything that tall does.
        OWN.put("warden", new Death(104, 74, 90, clip(ALIVE,
                beat(4, LEAN, 0.1, REACH, -0.1, HEAD, -0.2, JAW, 0.5),
                beat(12, SINK, 0.22, KEEL, -14, HEAD, 0.3, FEET, 0.3),
                beat(18, SINK, 0.08, KEEL, 6, HEAD, 0),
                beat(28, SINK, 0.3, KEEL, 16, HEAD, 0.4, FEET, 0.4),
                beat(34, SINK, 0.12, KEEL, -5, HEAD, 0.1),
                beat(46, LEAN, 0.16, HEAD, -0.4, JAW, 0.6),
                beat(56, LEAN, 0.1, HEAD, -0.2, KEEL, 12),
                beat(64, LEAN, 0.06, KEEL, 32, HEAD, 0, FEET, 0.4),
                beat(74, KEEL, 88, HEAD, 0.3, JAW, 0.4, FEET, 0.8),
                beat(77, HOP, 0.03, KEEL, 80, HEAD, 0.1, JAW, 0.3, FEET, 0.5, KICK, 0.3),
                beat(82, KEEL, 84, HEAD, 0.2, FEET, 0.3, KICK, 0.6),
                beat(94, KEEL, 84, HEAD, 0.25, FEET, 0.6, KICK, 0.2))));
        // It rolls as it would with something in its jaws, all the way round, and stops with its belly up.
        OWN.put("undertow", new Death(90, 46, 74, clip(ALIVE,
                beat(4, LEAN, 0.12, REACH, -0.1, HEAD, -0.3, JAW, 1, TAIL, 0.6),
                beat(12, SINK, 0.24, HEAD, 0.3, JAW, 0.2, TAIL, -0.6, SPIN, 14),
                beat(20, SINK, 0.24, HEAD, 0.1, JAW, 0.9, TAIL, 0.7, SPIN, -14),
                beat(26, SINK, 0.3, HEAD, 0.2, JAW, 0.1, KEEL, -12),
                beat(33, HOP, 0.2, KEEL, 120, HEAD, 0, JAW, 0.3, TAIL, -0.5, FEET, 0.8),
                beat(39, HOP, 0.15, KEEL, 270, HEAD, 0, JAW, 0.6, TAIL, 0.6, FEET, 0.4),
                beat(46, KEEL, 420, HEAD, 0.1, JAW, 0.8, TAIL, -0.4, FEET, 1),
                beat(52, HOP, 0.04, KEEL, 530, HEAD, -0.1, JAW, 0.7, TAIL, 0.3, FEET, 0.8, KICK, 0.6),
                beat(58, KEEL, 515, HEAD, 0, JAW, 0.5, TAIL, -0.1, FEET, 0.5, KICK, 0.9),
                beat(66, KEEL, 520, HEAD, -0.05, JAW, 0.6, TAIL, 0.1, FEET, 0.9, KICK, 0.2),
                beat(78, KEEL, 520, HEAD, -0.05, JAW, 0.5, FEET, 0.4, KICK, 0.4))));
        // It coughs, once and again, and nothing comes; then all that is left in it does. It settles on its feet and goes out like a hearth.
        OWN.put("cinder", new Death(108, 62, 84, clip(ALIVE,
                beat(4, LEAN, 0.1, REACH, -0.1, HEAD, -0.2, JAW, 0.7),
                beat(12, SINK, 0.16, HEAD, 0.3, JAW, 0.2),
                beat(16, SINK, 0.04, HEAD, -0.1, JAW, 0.9),
                beat(26, SINK, 0.2, HEAD, 0.35, JAW, 0.2, KEEL, 5),
                beat(30, SINK, 0.06, HEAD, -0.15, JAW, 1, KEEL, -3),
                beat(44, SINK, 0.26, HEAD, 0.4, JAW, 0.1),
                beat(50, SINK, 0, LEAN, 0.2, HEAD, -0.5, JAW, 1),
                beat(56, SINK, 0, LEAN, 0.22, HEAD, -0.5, JAW, 1),
                beat(62, SINK, 0.42, HEAD, 0.2, JAW, 0.5, KEEL, 4, FEET, 0.4),
                beat(65, SINK, 0.36, HEAD, 0.3, JAW, 0.3, KEEL, 2),
                beat(70, SINK, 0.42, HEAD, 0.35, JAW, 0.3, KEEL, 7),
                beat(84, SINK, 0.42, HEAD, 0.6, JAW, 0.15, KEEL, 9),
                beat(96, SINK, 0.44, HEAD, 0.7, JAW, 0.1, KEEL, 9))));
        // It fills itself with all the air in the hall for one more bellow, and gets half of it out. The rest leaves it slowly as it sinks, and it goes flat.
        OWN.put("bellow", new Death(110, 78, 94, clip(ALIVE,
                beat(4, LEAN, 0.1, REACH, -0.12, HEAD, -0.3, JAW, 0.8),
                beat(12, SINK, 0.2, KEEL, -8, HEAD, 0.45, JAW, 0.2),
                beat(18, SINK, 0.08, KEEL, 5, HEAD, 0.15, JAW, 0.4),
                beat(28, SINK, 0.24, LEAN, -0.12, HEAD, 0.6, JAW, 0.3, FLARE, 1),
                beat(34, SINK, 0.26, LEAN, -0.14, HEAD, 0.62, JAW, 0.1, FLARE, 1),
                beat(38, LEAN, 0.42, REACH, 0.12, HEAD, -0.55, JAW, 1.15, FEET, 0.8),
                beat(42, LEAN, 0.44, REACH, 0.12, HEAD, -0.6, JAW, 1.1, TWIST, 0.08, FEET, 0.7),
                beat(46, LEAN, 0.4, REACH, 0.1, HEAD, -0.5, JAW, 1.15, TWIST, -0.08, FEET, 0.6),
                beat(52, SINK, 0.34, LEAN, -0.2, REACH, 0.1, HEAD, 0.55, JAW, 0.4),
                beat(60, SINK, 0.24, LEAN, -0.04, HEAD, 0.2, JAW, 0.7, KEEL, -6),
                beat(70, SINK, 0.4, LEAN, -0.1, HEAD, 0.5, JAW, 0.5, KEEL, 14),
                beat(78, KEEL, 80, HEAD, 0.25, JAW, 0.6, FEET, 0.4),
                beat(81, KEEL, 73, HEAD, 0.1, JAW, 0.5, FEET, 0.2),
                beat(86, KEEL, 78, HEAD, 0.16, JAW, 0.7, FLARE, 0.4),
                beat(100, KEEL, 79, HEAD, 0.24, JAW, 0.2))));
        // It calls, and what answers runs by without stopping. It goes down in front, then behind, and lies over.
        OWN.put("rime", new Death(112, 80, 98, clip(ALIVE,
                beat(4, LEAN, 0.08, REACH, -0.1, HEAD, -0.2, JAW, 0.5),
                beat(14, SINK, 0.1, HEAD, 0.4, KEEL, -4),
                beat(22, LEAN, 0.2, HEAD, -0.6, JAW, 1),
                beat(34, LEAN, 0.22, HEAD, -0.65, JAW, 1),
                beat(44, SINK, 0.16, LEAN, -0.14, HEAD, 0.2, JAW, 0.3),
                beat(54, SINK, 0.26, LEAN, -0.26, HEAD, 0.3, JAW, 0.2, SPIN, -10),
                beat(66, SINK, 0.4, LEAN, -0.04, HEAD, 0.4, JAW, 0.2, KEEL, 8),
                beat(80, KEEL, 82, HEAD, 0.2, JAW, 0.4, FEET, 0.4),
                beat(83, KEEL, 74, HEAD, 0.05, JAW, 0.3, FEET, 0.2),
                beat(88, KEEL, 79, HEAD, 0.12, JAW, 0.25),
                beat(100, KEEL, 79, HEAD, 0.2, JAW, 0.2))));
        // Its light comes and goes. It turns to look at it, curls up round it, and it is out.
        OWN.put("gloam", new Death(98, 58, 82, clip(ALIVE,
                beat(4, LEAN, 0.2, REACH, -0.14, HEAD, -0.3, JAW, 1, TAIL, 0.5),
                beat(12, SINK, 0.2, HEAD, 0.4, JAW, 0.2, TAIL, -0.3, KEEL, -8),
                beat(22, SINK, 0.1, LEAN, 0.2, HEAD, -0.2, JAW, 0.5, TAIL, 0.4, KEEL, 6),
                beat(34, SINK, 0.24, HEAD, 0.4, YAW, 0.4, JAW, 0.2, TAIL, 0.2),
                beat(46, SINK, 0.34, HEAD, 0.5, YAW, 0.5, JAW, 0.15, CURL, 0.5, KEEL, 10),
                beat(58, KEEL, 78, HEAD, 0.2, YAW, 0.2, JAW, 0.5, CURL, 0.7, FEET, 0.4),
                beat(61, KEEL, 70, HEAD, 0.1, JAW, 0.4, CURL, 0.8),
                beat(68, KEEL, 75, HEAD, 0.3, JAW, 0.3, CURL, 1.1, TWIST, 0.2),
                beat(84, KEEL, 75, HEAD, 0.5, JAW, 0.15, CURL, 1.5, TWIST, 0.4))));
        // It beats itself off the ground, gets as high as its own head, and the air lets go of it.
        OWN.put("highwing", new Death(90, 46, 72, clip(ALIVE,
                beat(4, LEAN, 0.14, REACH, -0.1, HEAD, -0.3, JAW, 0.9, WORK, -0.8, FLARE, 0.8),
                beat(12, SINK, 0.24, HEAD, 0.3, JAW, 0.2, WORK, 0.3, FLARE, 0.3),
                beat(18, HOP, 0.2, LEAN, 0.3, HEAD, -0.3, WORK, -1, FLARE, 1),
                beat(23, HOP, 0.35, LEAN, 0.3, HEAD, -0.3, WORK, 0.6, FLARE, 0.3, FEET, 0.6),
                beat(28, HOP, 0.75, LEAN, 0.4, HEAD, -0.4, JAW, 0.7, WORK, -1, FLARE, 1, FEET, 0.8),
                beat(33, HOP, 0.95, LEAN, 0.4, HEAD, -0.5, JAW, 1, WORK, 0.5, FLARE, 0.3, FEET, 0.8, KEEL, 10),
                beat(38, HOP, 0.9, LEAN, 0.1, HEAD, -0.2, JAW, 0.6, WORK, -0.9, FLARE, 0.9, FEET, 1, KEEL, 50),
                beat(46, KEEL, 96, HEAD, 0.3, JAW, 0.7, WORK, -0.7, FLARE, 0.7, FEET, 0.8),
                beat(49, HOP, 0.12, KEEL, 82, HEAD, 0, JAW, 0.5, WORK, 0.2, FLARE, 0, FEET, 0.5),
                beat(54, KEEL, 88, HEAD, 0.2, JAW, 0.4, WORK, 0.5, FLARE, 0, KICK, 0.5),
                beat(62, KEEL, 86, HEAD, 0.1, JAW, 0.3, WORK, 0.3, FLARE, 0, KICK, 0.1),
                beat(74, KEEL, 86, HEAD, 0.25, JAW, 0.2, WORK, 0.4, FLARE, 0, FEET, 0.3))));
        // It blazes once more and it gutters. Then it turns round once, as a lion does where it means to sleep, and lies down for good.
        OWN.put("sun", new Death(116, 72, 92, clip(ALIVE,
                beat(5, LEAN, 0.1, REACH, -0.1, HEAD, -0.25, JAW, 0.8, TAIL, 0.5),
                beat(14, SINK, 0.16, REACH, -0.1, HEAD, 0.6, JAW, 0.1, TAIL, 0.1),
                beat(20, LEAN, 0.2, REACH, 0.06, HEAD, -0.5, JAW, 1, FEET, 0.4, TAIL, 0.6),
                beat(30, LEAN, 0.16, REACH, 0.04, HEAD, -0.45, JAW, 0.9, FEET, 0.2, TAIL, 0.5),
                beat(38, SINK, 0.14, HEAD, 0.3, JAW, 0.3, TAIL, 0),
                beat(48, SINK, 0.1, SPIN, -120, TWIST, -0.3, HEAD, 0.25, YAW, -0.3, CURL, 0.5),
                beat(60, SINK, 0.16, SPIN, -300, TWIST, -0.3, HEAD, 0.25, YAW, -0.3, CURL, 0.6),
                beat(65, SINK, 0.24, SPIN, -345, TWIST, -0.15, HEAD, 0.1, CURL, 0.6),
                beat(72, SINK, 0.5, SPIN, -360, KEEL, 8, HEAD, -0.2, CURL, 0.7),
                beat(76, SINK, 0.48, SPIN, -360, KEEL, 7, HEAD, -0.25, CURL, 0.8),
                beat(88, SINK, 0.5, SPIN, -360, KEEL, 10, HEAD, -0.2, JAW, 0.2, CURL, 1),
                beat(100, SINK, 0.5, SPIN, -360, KEEL, 24, HEAD, 0.5, YAW, 0.2, TWIST, 0.12, CURL, 1.1),
                beat(106, SINK, 0.5, SPIN, -360, KEEL, 26, HEAD, 0.55, YAW, 0.25, TWIST, 0.15, CURL, 1.1))));
        // It turns up to the light, blows its last breath at it, and rolls over; and it goes down through the water slowly, like something let go of.
        OWN.put("elder", new Death(120, 84, 100, clip(ALIVE,
                beat(5, LEAN, 0.12, REACH, -0.1, HEAD, -0.3, JAW, 0.9, TWIST, 0.2, CURL, 0.6),
                beat(14, LEAN, -0.08, HEAD, 0.3, JAW, 0.2, TWIST, -0.3, CURL, -0.8, KEEL, -14),
                beat(24, HEAD, 0.1, JAW, 0.4, TWIST, 0.28, CURL, 0.8, KEEL, 12),
                beat(38, LEAN, 0.42, HOP, 0.5, HEAD, -0.4, JAW, 0.5, TAIL, -0.3, CURL, -0.3),
                beat(46, LEAN, 0.46, HOP, 0.62, HEAD, -0.5, JAW, 1.1, TAIL, -0.35, CURL, 0.3),
                beat(54, LEAN, 0.4, HOP, 0.58, HEAD, -0.4, JAW, 0.9, TAIL, -0.2, CURL, -0.2, KEEL, 14),
                beat(68, LEAN, 0.06, HOP, 0.42, HEAD, 0.2, JAW, 0.4, TWIST, 0.15, TAIL, 0.3, CURL, 0.5, KEEL, 74),
                beat(84, HOP, 0, KEEL, 152, HEAD, 0.1, JAW, 0.6, TWIST, 0.22, TAIL, 0.35, CURL, 0.8),
                beat(89, HOP, 0.05, KEEL, 144, HEAD, 0, JAW, 0.45, TWIST, 0.18, TAIL, 0.2, CURL, 0.6),
                beat(96, KEEL, 148, HEAD, 0.08, JAW, 0.4, TWIST, 0.2, TAIL, 0.1, CURL, 0.9),
                beat(112, KEEL, 148, HEAD, 0.12, JAW, 0.3, TWIST, 0.24, TAIL, 0, CURL, 1.1))));
        // It strikes the beat it has always kept, slower and slower, and its last blow never lands. It cools where it stands, and tips.
        OWN.put("keeper", new Death(110, 80, 70, clip(ALIVE,
                beat(4, LEAN, 0.1, REACH, -0.08, HEAD, -0.2, JAW, 0.5),
                beat(10, LEAN, 0.12, HEAD, -0.2, ARMS, 2.2, ELBOW, 0.4),
                beat(14, LEAN, -0.12, SINK, 0.1, HEAD, 0.3, ARMS, 0.6),
                beat(27, LEAN, 0.1, HEAD, -0.1, ARMS, 2, ELBOW, 0.4, KEEL, 3),
                beat(32, LEAN, -0.1, SINK, 0.14, HEAD, 0.35, ARMS, 0.6),
                beat(48, LEAN, 0.1, HEAD, 0, ARMS, 1.9, ELBOW, 0.5, KEEL, -3),
                beat(56, LEAN, 0.08, HEAD, 0.1, ARMS, 1.8, ELBOW, 0.5, KEEL, -3),
                beat(68, LEAN, 0.06, HEAD, 0.2, ARMS, 1.75, ELBOW, 0.5, KEEL, 4),
                beat(80, SINK, 0.3, LEAN, -0.42, REACH, 0.2, HEAD, 0.4, ARMS, 1.5, ELBOW, 0.3, KEEL, 6),
                beat(83, SINK, 0.26, LEAN, -0.35, REACH, 0.2, HEAD, 0.3, ARMS, 1.4, ELBOW, 0.3, KEEL, 5),
                beat(88, SINK, 0.32, LEAN, -0.42, REACH, 0.2, HEAD, 0.45, ARMS, 1.5, ELBOW, 0.3, KEEL, 7))));
        // It reaches out for something with its great claw, finds nothing, and draws it in and shuts its door. The wreck settles, once and again.
        OWN.put("wreck", new Death(106, 56, 74, clip(ALIVE,
                beat(4, LEAN, 0.1, REACH, -0.1, HEAD, -0.2, JAW, 0.6, KEEL, -5),
                beat(12, SINK, 0.2, HEAD, 0.3, KEEL, 9, ARMS, 0.4),
                beat(20, SINK, 0.12, HEAD, 0.1, KEEL, -6, ARMS, 0.5),
                beat(34, SINK, 0.14, LEAN, 0.06, REACH, 0.16, HEAD, -0.2, JAW, 0.4, ARMS, 1.6, WIDE, 0.6, ELBOW, -0.3),
                beat(42, SINK, 0.16, LEAN, 0.04, REACH, 0.18, HEAD, -0.15, JAW, 0.3, ARMS, 1.5, WIDE, 0.7, ELBOW, -0.3, KEEL, 3),
                beat(56, HOP, -0.7, SINK, 0.5, REACH, -0.1, HEAD, 0.4, ARMS, 1.3, WIDE, -0.4, ELBOW, 0.7, KEEL, 12, FEET, 0.3),
                beat(59, HOP, -0.65, SINK, 0.46, REACH, -0.1, HEAD, 0.4, ARMS, 1.3, WIDE, -0.45, ELBOW, 0.7, KEEL, 8),
                beat(68, HOP, -0.7, SINK, 0.52, REACH, -0.12, HEAD, 0.5, ARMS, 1.3, WIDE, -0.55, ELBOW, 0.75, KEEL, 10),
                beat(80, HOP, -0.7, SINK, 0.52, REACH, -0.12, HEAD, 0.5, ARMS, 1.3, WIDE, -0.55, ELBOW, 0.75, KEEL, 17),
                beat(84, HOP, -0.7, SINK, 0.52, REACH, -0.12, HEAD, 0.5, ARMS, 1.3, WIDE, -0.55, ELBOW, 0.75, KEEL, 15))));
        // Its slates come off it one at a time. It looks at them, curls up as it always has, and this time does not uncurl.
        OWN.put("scree", new Death(108, 66, 82, clip(ALIVE,
                beat(4, LEAN, 0.12, REACH, -0.1, HEAD, -0.25, JAW, 0.6, FLARE, 0.8),
                beat(12, SINK, 0.16, HEAD, 0.35, FLARE, 0.2, KEEL, 5),
                beat(20, SINK, 0.1, HEAD, 0.5, YAW, 0.6, FLARE, 0.6, ARMS, 0.6, KEEL, -3),
                beat(32, SINK, 0.14, HEAD, 0.55, YAW, 0.6, FLARE, -0.4, ARMS, 0.5),
                beat(42, SINK, 0.18, HEAD, 0.55, YAW, -0.5, FLARE, 0.2, ARMS, 0.4, KEEL, 4),
                beat(54, SINK, 0.36, LEAN, -0.3, HEAD, 0.9, FLARE, -0.8, ARMS, 0.5, WIDE, -0.4, ELBOW, 1, TAIL, -0.4),
                beat(66, SINK, 0.46, LEAN, -0.36, HEAD, 1.2, FLARE, -1, ARMS, 0.5, WIDE, -0.5, ELBOW, 1.3, TAIL, -0.7, KEEL, 62, CURL, 0.6),
                beat(70, SINK, 0.42, LEAN, -0.36, HEAD, 1.2, FLARE, -1, ARMS, 0.5, WIDE, -0.5, ELBOW, 1.3, TAIL, -0.7, KEEL, 52, CURL, 0.7),
                beat(76, SINK, 0.44, LEAN, -0.36, HEAD, 1.2, FLARE, -1, ARMS, 0.5, WIDE, -0.5, ELBOW, 1.3, TAIL, -0.7, KEEL, 57, CURL, 0.8),
                beat(94, SINK, 0.44, LEAN, -0.38, HEAD, 1.25, FLARE, -0.8, ARMS, 0.5, WIDE, -0.5, ELBOW, 1.3, TAIL, -0.75, KEEL, 57, CURL, 1))));
    }

    /** @param body the sculpted body of an apex ({@link dev.primordia.core.look.ApexLook}), or null */
    /** Whether an apex with this body has a way of its own to die. */
    public static boolean own(String body) { return body != null && OWN.containsKey(body); }

    private static Death of(String body, boolean apex) { return apex ? OWN.getOrDefault(body == null ? "" : body, GREAT) : PLAIN; }

    /** How many ticks it takes to die. */
    public static int ticks(String body, boolean apex) { return of(body, apex).ticks; }

    /** The tick its weight comes down on the ground. */
    public static int lands(String body, boolean apex) { return of(body, apex).lands; }

    /** Whether its eyes have closed, so many ticks into it. */
    public static boolean shut(String body, boolean apex, double t) { return t >= of(body, apex).shuts; }

    public static FightPose pose(String body, boolean apex, double t) { return of(body, apex).clip.at(t); }

    /** As it lies when it is over. */
    public static FightPose lying(String body, boolean apex) { return pose(body, apex, 1e6); }
}
