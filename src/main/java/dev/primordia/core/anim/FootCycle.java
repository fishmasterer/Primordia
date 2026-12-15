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

    public static boolean isPlanted(double phase, double duty) {
        return wrap(phase) < duty;
    }

    public static double wrap(double phase) {
        double p = phase % 1.0;
        return p < 0 ? p + 1.0 : p;
    }
}
