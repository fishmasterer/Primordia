package dev.primordia.core.moment;

/**
 * What stands in a town's square while its people celebrate or are up in arms (docs/town-mood.md, "In the square"). All of it is drawn and none of it is
 * there: strings of flags and lanterns from a pole over the Hall, signs, burning barrels, and the coins or the shut chest of a dawn. This says
 * where each piece is, so that it can be tested without the game.
 */
public final class SquareShow {
    private SquareShow() {}

    public enum Kind {
        NONE, PARTY, PROTEST, RIOT,
        /** A dawn that paid double: coins hop from the Hall. */
        COINS,
        /** A dawn that paid half: a shut chest on the Hall's step. */
        CHEST;

        /** Whether it is over by itself after so many {@link #seconds}, and doesn't replace what stands in the square. */
        public boolean brief() { return seconds() > 0; }

        public double seconds() { return this == COINS ? 5 : this == CHEST ? 40 : 0; }

        public static Kind of(int i) { return i < 0 || i >= values().length ? NONE : values()[i]; }
    }

    /** Strings from the pole, how far out they end, and lanterns and flags on each. */
    public static final int STRINGS = 8, LANTERNS = 4, FLAGS = 12;
    public static final double FAR = 11;
    /** Planted signs and burning barrels, and how far from the Hall they stand. */
    public static final int SIGNS = 6, FIRES = 5;
    public static final double SIGNS_FAR = 6, FIRES_FAR = 8.5;
    /** Seconds between two pieces that come or go, and how long each takes. */
    public static final double EACH = 0.12, TAKES = 0.6;

    /** How far a string hangs below the straight line between its ends, at a share of its length: nothing at the ends, most in the middle. */
    public static double sag(double u) { return 4 * u * (1 - u); }

    /**
     * How much of a piece is up, 0 to 1. They go up one after another, and come down the same way.
     *
     * @param i     which one
     * @param since seconds since it began
     * @param ended seconds since it ended, or below 0 while it goes on
     */
    public static double up(int i, double since, double ended) {
        double in = Ease.clamp((since - i * EACH) / TAKES), out = ended < 0 ? 0 : Ease.clamp((ended - i * EACH) / TAKES);
        return in * (1 - out);
    }

    /** Whether so many pieces are all down. */
    public static boolean over(int pieces, double ended) { return ended >= pieces * EACH + TAKES; }

    /** Which way the {@code i}th of {@code n} things round the Hall lies, in radians. */
    public static double way(int i, int n, double turn) { return Math.PI * 2 * (i + turn) / n; }

    /** Coins at a dawn, and where one is after so many seconds: out from the Hall, up from it, and how large. Two hops, then gone. */
    public static final int COINS = 24;

    public static double[] coin(int i, double t) {
        double u = (t - i * 0.12) / 1.6;
        if (u <= 0 || u >= 1) return new double[]{0, 0, 0};
        double hop = u < 0.6 ? u / 0.6 : (u - 0.6) / 0.4, high = u < 0.6 ? 2.6 : 0.8;
        return new double[]{1.5 + u * 3.5, high * 4 * hop * (1 - hop), Math.min(1, (1 - u) * 6)};
    }
}
