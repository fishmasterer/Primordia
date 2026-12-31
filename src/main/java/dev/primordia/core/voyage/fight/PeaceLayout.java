package dev.primordia.core.voyage.fight;

/** Where the words of the war or peace screen stand, by the window's width in fine pixels, so that a test can measure them. Pure. */
public final class PeaceLayout {
    private PeaceLayout() {}

    /** The room at the window's sides, and between two words that can be pressed. */
    public static final int EDGE = 9, GAP = 11;

    /** A window too narrow for the long words. */
    public static boolean narrow(double w) {
        return w < 640;
    }

    /** Where the column for war and the one for peace begin, and where the table ends. */
    public static double war(double w) {
        return narrow(w) ? w * 0.29 : w * 0.148;
    }

    public static double peace(double w) {
        return narrow(w) ? w * 0.6 : w * 0.333;
    }

    public static double end(double w) {
        return narrow(w) ? w - 5 : w * 0.5;
    }
}
