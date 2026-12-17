package dev.primordia.core.anim;

/**
 * A creature's temperament, for animation only: it picks which idle acts the creature plays while standing about
 * and how often. It comes from the creature's own seed (its UUID), so two members of one species still differ, and
 * every client sees the same one.
 *
 * <p>Sources, so each act has a precedent: Minecraft's cats and foxes (stretch, sit, sleep curled with the tail
 * wrapped round), wolves (sit, shake, scratch), sniffers (look around, yawn), and the idle-fidget variety of
 * Mowzie's Mobs and Alex's Mobs creatures.
 */
public enum Personality {
    /** Sleepy and slow: yawns, sits, stretches, lies down sooner. */
    LAZY(new double[]{1, 3, 3, 1, 3, 0.5, 0}, 10, 12, 200),
    /** Always watching: looks around, sniffs the air, scratches now and then. */
    CURIOUS(new double[]{4, 1, 1, 2, 0.5, 1, 1}, 7, 8, 300),
    /** Bouncy: play bows, hops, shakes itself. */
    PLAYFUL(new double[]{1, 3, 0.5, 1, 0.5, 2, 3}, 6, 8, 360),
    /** Jumpy: quick looks around, shakes off nerves, rarely sits. */
    SKITTISH(new double[]{5, 0.5, 0.5, 1.5, 0, 2, 0.5}, 5, 6, 420);

    /** Idle acts and how long each plays, seconds. */
    public enum Act {
        NONE(0), LOOK_AROUND(3), STRETCH(2.6), YAWN(2.2), SCRATCH(2.4), SIT(6), SHAKE(1.2), HOP(1.6);

        public final double seconds;

        Act(double seconds) { this.seconds = seconds; }
    }

    /** Weights for LOOK_AROUND .. HOP, in {@link Act} order after NONE. */
    private final double[] weights;
    /** Seconds between acts: at least {@code gap}, up to {@code gap + spread}. */
    public final double gap, spread;
    /** Ticks of standing still at night before lying down. */
    public final int restAfter;

    Personality(double[] weights, double gap, double spread, int restAfter) {
        this.weights = weights;
        this.gap = gap;
        this.spread = spread;
        this.restAfter = restAfter;
    }

    /** The temperament for a seed. */
    public static Personality of(long seed) {
        Personality[] v = values();
        return v[(int) Math.floorMod(mix(seed, 0x71), v.length)];
    }

    /** Which way a body curls when it sleeps: +1 head and tail round to its right, -1 to its left. */
    public static int sleepSide(long seed) {
        return (mix(seed, 0x5E) & 1) == 0 ? 1 : -1;
    }

    /** The n-th act this temperament plays, chosen by weight. */
    public Act pick(long seed, int n) {
        double total = 0;
        for (double w : weights) total += w;
        double r = unit(seed, n) * total;
        for (int i = 0; i < weights.length; i++) {
            r -= weights[i];
            if (r < 0) return Act.values()[i + 1];
        }
        return Act.LOOK_AROUND;
    }

    /** Seconds to wait before the n-th act. */
    public double pause(long seed, int n) {
        return gap + spread * unit(seed ^ 0x9E3779B97F4A7C15L, n);
    }

    static double unit(long seed, long n) {
        return (mix(seed, n) >>> 11) * 0x1.0p-53;
    }

    static long mix(long seed, long n) {
        long h = seed * 0x9E3779B97F4A7C15L + n * 0xBF58476D1CE4E5B9L;
        h ^= h >>> 31;
        h *= 0x7FB5D329728EA185L;
        h ^= h >>> 27;
        h *= 0x81DADEF4BC2DD44DL;
        h ^= h >>> 33;
        return h;
    }
}
