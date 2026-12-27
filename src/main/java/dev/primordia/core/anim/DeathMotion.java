package dev.primordia.core.anim;

import dev.primordia.core.anim.ApexMotion.Beat;
import dev.primordia.core.anim.ApexMotion.Clip;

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

    private static final Map<String, Death> OWN = Map.of(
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
            // It cuts twice at nobody and stands quite still. For a moment it might not be dead at all; then it tips over, stiff as a stalk.
            "mantis", new Death(88, 66, 74, clip(ALIVE,
                    beat(4, LEAN, 0.12, REACH, -0.1, HEAD, -0.2, JAW, 0.5),
                    beat(10, SINK, 0.1, SPIN, -40, TWIST, -0.2, ARMS, 1.3, WIDE, 0.5),
                    beat(14, SINK, 0.12, SPIN, 45, TWIST, 0.2, ARMS, 0.4),
                    beat(20, SINK, 0.1, SPIN, 60, TWIST, 0.2, ARMS, 1.3, WIDE, 0.5),
                    beat(24, SINK, 0.14, SPIN, -30, TWIST, -0.2, ARMS, 0.4),
                    beat(34, LEAN, 0.12, HEAD, -0.05, ARMS, 1.1, ELBOW, 0.9),
                    beat(54, LEAN, 0.12, HEAD, -0.05, ARMS, 1.1, ELBOW, 0.9),
                    beat(66, LEAN, 0.1, KEEL, 88, ARMS, 1.1, ELBOW, 0.9),
                    beat(69, LEAN, 0.1, HOP, 0.03, KEEL, 80, ARMS, 1.0, ELBOW, 0.8),
                    beat(73, LEAN, 0.1, KEEL, 85, ARMS, 1.0, ELBOW, 0.8),
                    beat(82, LEAN, 0.06, KEEL, 85, ARMS, 0.7, ELBOW, 1, HEAD, 0.15))));

    /** @param body the sculpted body of an apex ({@link dev.primordia.core.look.ApexLook}), or null */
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
