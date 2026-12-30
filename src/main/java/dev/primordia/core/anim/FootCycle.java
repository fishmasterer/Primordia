package dev.primordia.core.anim;

/**
 * Where a foot should be, relative to its rest position under the hip, at a point in its step cycle.
 * x = sideways (unused, 0), y = lift, z = forward.
 */
public final class FootCycle {
    private FootCycle() {}

    /**
     * @param phase      this leg's phase in [0, 1): global cycle phase + the leg's offset, wrapped
     * @param duty       fraction of the cycle the foot is planted
     * @param stepLength how far the foot travels per step, in blocks
     * @param lift       peak swing height, in blocks
     */
    public static Vec3 footOffset(double phase, double duty, double stepLength, double lift) {
        double p = wrap(phase);
        double half = stepLength / 2;
        if (p < duty) {
            // Stance: planted foot moves backwards at constant speed relative to the body.
            double s = p / duty;
            return new Vec3(0, 0, half - s * stepLength);
        }
        // Swing: foot lifts and returns forward, eased so it lands softly.
        double s = (p - duty) / (1 - duty);
        double eased = s * s * (3 - 2 * s);
        return new Vec3(0, lift * Math.sin(Math.PI * s), -half + eased * stepLength);
    }

    /**
     * How a foot tips on its way through the air, as Spore's do: heel up and toes down as it leaves the ground (up to 1), toes a
     * third as far up before it lands (below 0), and flat at both ends and all the while it stands.
     *
     * @param forwards whether the foot goes the way its toes point; one that steps back does the same the other way round
     */
    public static double roll(double phase, double duty, boolean forwards) {
        double p = wrap(phase);
        if (p < duty || duty >= 1) return 0;
        double s = (p - duty) / (1 - duty), b = forwards ? s : 1 - s;
        return b * (1 - b) * (ROLL_OVER - b) / ROLL_PEAK;
    }

    /** How far through its swing a foot goes from toes down to toes up, and what the curve comes to at its highest. */
    private static final double ROLL_OVER = 0.65, ROLL_PEAK = 0.0752;

    public static boolean isPlanted(double phase, double duty) {
        return wrap(phase) < duty;
    }

    public static double wrap(double phase) {
        double p = phase % 1.0;
        return p < 0 ? p + 1.0 : p;
    }
}
