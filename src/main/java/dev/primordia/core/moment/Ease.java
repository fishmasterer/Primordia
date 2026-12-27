package dev.primordia.core.moment;

/** The curves staged moments move along. Each goes from 0 at {@code a} to 1 at {@code b} and stays there. */
public final class Ease {
    private Ease() {}

    public static double clamp(double x) { return x < 0 ? 0 : Math.min(x, 1); }

    public static double line(double a, double b, double x) { return clamp((x - a) / (b - a)); }

    /** Starts and ends softly. */
    public static double soft(double a, double b, double x) {
        double k = line(a, b, x);
        return k * k * (3 - 2 * k);
    }

    /** Starts slowly and ends at full speed. */
    public static double in(double a, double b, double x) {
        double k = line(a, b, x);
        return k * k * k;
    }

    /** Starts at full speed and settles. */
    public static double out(double a, double b, double x) {
        double k = 1 - line(a, b, x);
        return 1 - k * k * k;
    }

    public static double mix(double a, double b, double k) { return a + (b - a) * k; }
}
