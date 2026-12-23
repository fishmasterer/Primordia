package dev.primordia.core.voyage;

/**
 * How a hazard's exposure meter ({@link PlanetRules#expose}) is told to the player: a row of ten marks of what the
 * hazard takes from the body, a word for how it feels, and how far it closes in from the edge of the screen. Pure.
 */
public final class HazardSense {
    private HazardSense() {}

    /** Marks in the row. */
    public static final int MARKS = 10;
    /** From here on it is failing: the server's warning, and the seconds left. */
    public static final double FAILING = 0.5;
    /** The edge of the screen starts to close in here. */
    public static final double EDGE_FROM = 0.2;

    public enum Mark {
        WHOLE(""), GOING("_going"), SPENT("_spent");

        /** What the mark's sprite name ends with. */
        public final String suffix;

        Mark(String suffix) { this.suffix = suffix; }
    }

    /** How the body feels, each a line of its own for each hazard: {@code voyage.hazard.<hazard>.<id>}. */
    public enum Feel {
        STARTED, FAILING, GONE, EASING;

        public final String id = name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Mark {@code i} of the row, 0 being the last to go. */
    public static Mark mark(double meter, int i) {
        double left = (1 - meter) * MARKS - i;
        return left > 0.5 ? Mark.WHOLE : left > 1e-6 ? Mark.GOING : Mark.SPENT;
    }

    /** How it feels after a second that took the meter from {@code before} to {@code after}, or {@code was} if nothing moved; null when it is over. */
    public static Feel feel(Feel was, double before, double after) {
        if (after <= 0) return null;
        if (after >= 1) return Feel.GONE;
        if (after < before) return Feel.EASING;
        if (after > before) return after >= FAILING ? Feel.FAILING : Feel.STARTED;
        return was;
    }

    /** Whole seconds until the meter is full at the last second's pace, or -1 when it isn't filling. */
    public static int secondsLeft(double before, double after) {
        if (after <= before || after >= 1) return -1;
        return (int) Math.ceil((1 - after) / (after - before) - 1e-3);
    }

    /** How far the hazard has closed in from the edge of the screen, 0 to 1. */
    public static double edge(double meter) {
        double t = Math.max(0, Math.min(1, (meter - EDGE_FROM) / (1 - EDGE_FROM)));
        return t * (2 - t) * 0.9;
    }
}
