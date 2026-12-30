package dev.primordia.core.tidepool;

/**
 * How the Spawnling's rewards are shown: which note a bite plays, how sparks fly, how the body swells and the screen's edge glows.
 * Everything eases in and out, so nothing flashes, and each kind of moment is plainly bigger than the one under it. Nothing here
 * is left to chance: the same bite always gives the same show, and a run of bites ends without a word.
 */
public final class PoolJoy {
    private PoolJoy() {}

    /** What happened, from the smallest to the biggest. */
    public enum Moment {
        /** A bit eaten, plant or meat. */
        PLANT(5, 0.05, 0, 0), MEAT(5, 0.06, 0, 0),
        /** Weeds swum through at speed, shaking bits loose. */
        WEEDS(18, 0.03, 0, 0),
        /** Something killed, or a hunter driven off. */
        KILL(16, 0.10, 0.12, 0.010), DRIVEN(16, 0.10, 0.16, 0.012),
        /** A size-up inside a step. */
        SIZE(26, 0.20, 0.30, 0.022),
        /** The glowing morsel eaten. */
        GLOW(44, 0.24, 0.45, 0.028),
        /** A growth step. */
        STEP(90, 0.40, 1.0, 0.070);

        /** How many sparks, how much the body swells (a share of its size), how strongly the screen's edge glows (0 to 1) and how far the view widens. */
        public final int sparks;
        public final double swell, edge, wide;

        Moment(int sparks, double swell, double edge, double wide) {
            this.sparks = sparks;
            this.swell = swell;
            this.edge = edge;
            this.wide = wide;
        }

        public static Moment of(int i) {
            return values()[Math.floorMod(i, values().length)];
        }
    }

    // ---- runs of bites -------------------------------------------------------------------------------------

    /** Ticks between two bites that still belong to one run, and the most a run counts for. */
    public static final int RUN_TICKS = 60, RUN_MOST = 8;

    /** The run after a bite this long after the last one. */
    public static int run(int before, long ticksSince) {
        return ticksSince >= 0 && ticksSince <= RUN_TICKS ? Math.min(RUN_MOST, before + 1) : 0;
    }

    /** How rich a bite of this run is, 0 to 1. */
    public static double rich(int run) {
        return Math.clamp(run / (double) RUN_MOST, 0, 1);
    }

    /** Up the scale the pool's music is in (D major pentatonic), as pitches of a D. */
    private static final float[] SCALE = {0.749f, 0.841f, 1, 1.122f, 1.26f, 1.498f, 1.682f, 2};

    /** The pitch of the {@code i}th note up, from 0; the last one again past the end. */
    public static float note(int i) {
        return SCALE[Math.clamp(i, 0, SCALE.length - 1)];
    }

    // ---- sparks --------------------------------------------------------------------------------------------

    /** Ticks a spark lasts. */
    public static final int SPARK_TICKS = 26, STEP_SPARK_TICKS = 46;

    /** Which way spark {@code i} of {@code n} flies: evenly all round, as a unit vector. */
    public static double[] way(int i, int n) {
        double y = 1 - 2 * (i + 0.5) / n, r = Math.sqrt(Math.max(0, 1 - y * y)), a = i * 2.399963;
        return new double[]{Math.cos(a) * r, y, Math.sin(a) * r};
    }

    /** How far out a spark is at this share of its life, 0 to 1: fast at first, then hanging in the water. */
    public static double out(double share) {
        double left = 1 - Math.clamp(share, 0, 1);
        // Already a little way out as they appear: light on one spot adds up to a white blot.
        return 1 - 0.75 * left * left * left;
    }

    /** How big a spark is drawn this far from the eye: right before it, it stays a spark and doesn't fill the view. */
    public static double sized(double size, double far) { return Math.min(size, far * 0.08); }

    /** How bright it is then: in as it spreads, and out slowly. */
    public static double bright(double share) {
        if (share < 0 || share >= 1) return 0;
        return Math.min(1, share * 6 + 0.1) * Math.pow(1 - share, 1.4);
    }

    // ---- the body and the view -----------------------------------------------------------------------------

    /** One tick of a value that is let out by a moment and eases back: how high it is, and how high it is going. */
    public record Ease(double now, double goal) {
        public static final Ease REST = new Ease(0, 0);

        /** A moment pushes it. Two at once are as strong as the stronger one. */
        public Ease push(double by) {
            return new Ease(now, Math.max(goal, by));
        }

        /** Rises over about {@code 1 / quick} ticks while its goal falls away by {@code fade} a tick. */
        public Ease tick(double quick, double fade) {
            double g = goal * fade, n = now + (g - now) * quick;
            return n < 1e-4 && g < 1e-4 ? REST : new Ease(n, g);
        }
    }

    /** How the edge glow rises and falls: no quicker than a seventh of the way a tick, so moments close together make one long glow and never a flicker. */
    public static final double EDGE_QUICK = 0.14, EDGE_FADE = 0.95;
    /** The view widens and comes back over about a second. */
    public static final double WIDE_QUICK = 0.25, WIDE_FADE = 0.88;

    /** One tick of the body's swelling: a spring that is pushed out and wobbles back. {@code {how much, how fast}}. */
    public static double[] spring(double at, double speed) {
        double v = speed + (-0.34 * at - 0.30 * speed);
        double x = at + v;
        return Math.abs(x) < 1e-4 && Math.abs(v) < 1e-4 ? new double[]{0, 0} : new double[]{x, v};
    }

    /** The push that makes a resting body swell by about this much at the most. */
    public static double push(double swell) {
        return swell * 1.05;
    }

    // ---- DNA on its way to the count -----------------------------------------------------------------------

    /** Ticks a bit of DNA flies to its count, ticks between two of them, and the most at once. */
    public static final int FLY_TICKS = 16, FLY_GAP = 2, FLY_MOST = 10;

    /** How many fly for this much DNA. */
    public static int flying(int dna) {
        return dna <= 0 ? 0 : Math.min(FLY_MOST, 1 + dna / 3);
    }

    /** Where bit {@code i} is on its way at this share of it, 0 to 1: it drifts out first, then is drawn in. {@code {along, aside}}. */
    public static double[] fly(int i, double share) {
        double s = Math.clamp(share, 0, 1);
        return new double[]{s * s * (3 - 2 * s) * s, Math.sin(Math.PI * s) * (i % 2 == 0 ? 1 : -1) * (0.5 + 0.5 * ((i * 7) % 5) / 4.0)};
    }

    // ---- the glowing morsel --------------------------------------------------------------------------------

    /** How far through a growth step each of its two glowing morsels comes: always the same, and shown from afar. */
    private static final double[] GLOW_AT = {0.10, 0.55};
    /** Growth and half-hearts from one: three bites'. */
    public static final int GLOW_GROWTH = 3 * TidePoolRules.PLANT_GROWTH;
    public static final float GLOW_HEAL = 3 * TidePoolRules.BITE_HEAL;
    /** How far off one is put, in blocks, for a hatchling and later. */
    public static final double GLOW_NEAR = 7, GLOW_FAR = 12;
    /** How far off its light is seen. */
    public static final double GLOW_SEEN = 20;

    /** How many glowing morsels this much growth has brought in its step. */
    public static int glowsBy(int growth) {
        if (TidePoolRules.fullSize(growth)) return 0;
        int n = 0;
        for (double at : GLOW_AT) if (TidePoolRules.stepProgress(growth) >= at) n++;
        return n;
    }

    // ---- weeds ---------------------------------------------------------------------------------------------

    /**
     * Bits a bed of weeds lets go when a Spawnling swims through it at speed, ticks until the next can, and ticks the
     * weeds around then shed nothing by themselves: the food comes sooner and all at once, not more of it.
     */
    public static final int WEED_BITS = 3, WEED_REST = 160, WEED_HOLD = 120;
    /** How fast that is, in blocks a tick. */
    public static final double WEED_SPEED = 0.07;
}
