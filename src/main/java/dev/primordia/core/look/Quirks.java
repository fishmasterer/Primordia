package dev.primordia.core.look;

/**
 * Timed idle quirks, seeded per creature so every client sees the same blink: blinks (2 to 3 ticks every
 * 4 to 12 seconds, sometimes twice) and sniffs (head dips for a second every 6 to 14 seconds). Each gap starts
 * after the previous quirk ends, so quirks of one kind never stack.
 */
public final class Quirks {
    private Quirks() {}

    /** Eye expression frames, in sheet order. */
    public enum Eye { OPEN, HALF, CLOSED, HAPPY, ANGRY }

    static final double EPOCH = 60;

    public static boolean blinking(long seed, double t) {
        long e = (long) Math.floor(t / EPOCH);
        double c = e * EPOCH;
        for (int i = 0; i < 16 && c < (e + 1) * EPOCH; i++) {
            double start = c + 4 + 8 * hash(seed, e, i, 1);
            double dur = (hash(seed, e, i, 2) < 0.5 ? 2 : 3) / 20.0;
            if (t >= start && t < start + dur) return true;
            double end = start + dur;
            if (hash(seed, e, i, 3) < 0.25) { // a double blink
                double second = end + 0.15;
                if (t >= second && t < second + 0.1) return true;
                end = second + 0.1;
            }
            if (t < end) return false;
            c = end;
        }
        return false;
    }

    /** Sniff strength, 0 (none) to 1 (head fully dipped), as a smooth one-second bump. */
    public static double sniff(long seed, double t) {
        long e = (long) Math.floor(t / EPOCH);
        double c = e * EPOCH;
        for (int i = 0; i < 12 && c < (e + 1) * EPOCH; i++) {
            double start = c + 6 + 8 * hash(seed ^ 0x5F3759DFL, e, i, 1);
            if (t < start) return 0;
            if (t < start + 1) return Math.sin(Math.PI * (t - start));
            c = start + 1;
        }
        return 0;
    }

    /** Chewing (grazers): two seconds of jaw movement every 5 to 11 seconds, 0 (shut) to 1 (open). */
    public static double chew(long seed, double t) {
        long e = (long) Math.floor(t / EPOCH);
        double c = e * EPOCH;
        for (int i = 0; i < 12 && c < (e + 1) * EPOCH; i++) {
            double start = c + 5 + 6 * hash(seed ^ 0x2545F491L, e, i, 1);
            if (t < start) return 0;
            if (t < start + 2) return 0.5 - 0.5 * Math.cos(2 * Math.PI * 2.5 * (t - start));
            c = start + 2;
        }
        return 0;
    }

    /**
     * Grazing (plant-eaters standing about, like Minecraft's sheep): the head goes down for three seconds every
     * 12 to 22 seconds. 0 (head up) to 1 (nose at the ground), with a half-second ease at each end.
     */
    public static double graze(long seed, double t) {
        double g = burst(seed ^ 0x3C6EF372FE94F82BL, t, 12, 10, 3);
        if (g < 0) return 0;
        return Math.min(1, Math.min(g, 3 - g) / 0.5);
    }

    /**
     * How much a standing body wags its tail, 0 to 1: a few easy swings, then a pause of 4 to 11 seconds. A happy one hardly pauses.
     *
     * @param happy 0 to 1
     */
    public static double wag(long seed, double t, double happy) {
        return Math.max(bout(seed ^ 0x6A09E667F3BCC909L, t, 4, 7), happy * bout(seed ^ 0x3BF7CA38B6A5F1D7L, t, 0.6, 1.8));
    }

    private static double bout(long seed, double t, double gap, double spread) {
        double b = burst(seed, t, gap, spread, 4);
        return b < 0 ? 0 : smooth(Math.min(1, Math.min(b, 4 - b) / 1.2));
    }

    private static double smooth(double x) { return x * x * (3 - 2 * x); }

    /** An ear flick: a quick 0.3-second twitch every 3 to 9 seconds; 0 between flicks, peaking at 1. */
    public static double earFlick(long seed, double t) {
        double f = burst(seed ^ 0x1F83D9ABFB41BD6BL, t, 3, 6, 0.3);
        return f < 0 ? 0 : Math.sin(Math.PI * f / 0.3);
    }

    /** A repeatable pseudo-random number in [0, 1). */
    public static double hash(long seed, long a, long b, long c) {
        long h = seed * 0x9E3779B97F4A7C15L + a * 0xBF58476D1CE4E5B9L + b * 0x94D049BB133111EBL + c * 0x2545F4914F6CDD1DL;
        h ^= h >>> 31;
        h *= 0x7FB5D329728EA185L;
        h ^= h >>> 27;
        h *= 0x81DADEF4BC2DD44DL;
        h ^= h >>> 33;
        return (h >>> 11) * 0x1.0p-53;
    }

    /**
     * A part's own short clip on a timer: every {@code gap} to {@code gap + spread} seconds it plays for
     * {@code length} seconds. Returns the time into the clip, or -1 between plays.
     */
    public static double burst(long seed, double t, double gap, double spread, double length) {
        long e = (long) Math.floor(t / EPOCH);
        double c = e * EPOCH;
        for (int i = 0; i < 24 && c < (e + 1) * EPOCH; i++) {
            double start = c + gap + spread * hash(seed ^ 0x6A09E667F3BCC908L, e, i, 1);
            if (t < start) return -1;
            if (t < start + length) return t - start;
            c = start + length;
        }
        return -1;
    }
}
