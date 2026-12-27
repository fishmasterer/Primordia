package dev.primordia.core.weapon;

import java.util.Optional;
import java.util.random.RandomGenerator;

/** How well a weapon came out, Bannerlord's six steps. It moves damage a little and worth a lot. */
public enum Quality {
    POOR("Poor", .95, .3, -1.5), INFERIOR("Inferior", .97, .6, -.7), PLAIN("Plain", 1, 1, .9), FINE("Fine", 1.02, 1.2, 1.7),
    MASTERWORK("Masterwork", 1.035, 1.5, 2.5), LEGENDARY("Legendary", 1.05, 1.8, Double.POSITIVE_INFINITY);

    private static final double SPREAD = .8;
    /** How far ten points of skill over a design's difficulty move the middle of the spread. */
    private static final double PER_TEN = .5;

    public final String title;
    public final double damage, worth;
    /** A roll below this comes out as this quality, if it wasn't a lower one. */
    private final double below;

    Quality(String title, double damage, double worth, double below) {
        this.title = title;
        this.damage = damage;
        this.worth = worth;
        this.below = below;
    }

    public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

    public static Optional<Quality> byId(String id) { return java.util.Arrays.stream(values()).filter(q -> q.id().equals(id)).findFirst(); }

    /** The best a design can come out: only one of tier II and up can be a masterwork, and of tier III and up legendary. */
    static Quality best(Design d) { return d.tier() >= 3 ? LEGENDARY : d.tier() >= 2 ? MASTERWORK : FINE; }

    static double difficulty(Design d) { return d.tier() * 25; }

    private static double middle(double skill, Design d) { return (skill - difficulty(d)) / 10 * PER_TEN; }

    public static Quality roll(double skill, Design d, RandomGenerator random) {
        double r = middle(skill, d) + random.nextGaussian() * SPREAD;
        for (Quality q : values()) if (r < q.below) return q.compareTo(best(d)) > 0 ? best(d) : q;
        throw new AssertionError();
    }

    /** The chance of each quality, in order, for someone of this skill making this design. They add up to 1. */
    public static double[] odds(double skill, Design d) {
        double[] out = new double[values().length];
        double under = 0;
        for (Quality q : values()) {
            double to = q == LEGENDARY ? 1 : share((q.below - middle(skill, d)) / SPREAD);
            out[Math.min(q.ordinal(), best(d).ordinal())] += to - under;
            under = to;
        }
        return out;
    }

    /** The share of a normal spread that lies below {@code z} (Abramowitz and Stegun 26.2.17). */
    private static double share(double z) {
        double t = 1 / (1 + .2316419 * Math.abs(z));
        double tail = Math.exp(-z * z / 2) / Math.sqrt(2 * Math.PI)
                * t * (.319381530 + t * (-.356563782 + t * (1.781477937 + t * (-1.821255978 + t * 1.330274429))));
        return z < 0 ? tail : 1 - tail;
    }
}
