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
                    beat(94, KEEL, 141, HEAD, -0.1, JAW, 0.4, FEET, 0.3, KICK, 0.1))));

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
