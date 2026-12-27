package dev.primordia.core.tidepool;

import dev.primordia.core.tidepool.MicroSwimmers.Kind;

/**
 * How the Tide Pool looks and sounds from inside a Spawnling: how far it sees through the murk, how narrow its view is,
 * when something is a shape and when it is a creature it has met, and what it hears. Everything here is for the client
 * alone; no rule of the stage reads it. {@code shown} is the growth step the view has eased to, 0 to
 * {@link TidePoolRules#STEPS}, with fractions while it widens.
 */
public final class PoolSenses {
    private PoolSenses() {}

    /**
     * Blocks to where the murk closes in, at each growth step, before {@link #clarity}. A hatchling's covers its feeding
     * spot (6 to 12 blocks off) and hides most of the band swimmers appear in (8 to 14), so they come out of the murk.
     */
    private static final double[] MURK = {12, 15, 19, 26, 38, 60};
    /** The view's width at each growth step, as a share of the player's own setting. */
    private static final double[] VIEW = {0.78, 0.82, 0.87, 0.92, 0.96, 1.0};
    /** Ticks the view takes to widen by one step. */
    public static final int WIDEN_TICKS = 50;

    private static double at(double[] table, double shown) {
        double s = Math.max(0, Math.min(table.length - 1, shown));
        int i = (int) s;
        return i >= table.length - 1 ? table[table.length - 1] : table[i] + (table[i + 1] - table[i]) * (s - i);
    }

    /** Better eyes see a little further: blocks added to the murk for a body that senses this far ({@link FeedingSpots#senseRange}). */
    public static double clarity(double senseRange) {
        return Math.max(0, senseRange - FeedingSpots.SENSE_BASE) / 3;
    }

    /** Blocks to where nothing shows any more. */
    public static double murk(double shown, double clarity) {
        return at(MURK, shown) + clarity;
    }

    /** Where the murk starts, in blocks (below 0: already a little thick at the eye, as the game's own water is). */
    public static double murkStart(double shown) {
        return -8 * grown(shown);
    }

    /** The share of the player's field of view a Spawnling has. */
    public static double view(double shown) {
        return at(VIEW, shown);
    }

    /** How grown the view is, 0 to 1. */
    public static double grown(double shown) {
        return Math.max(0, Math.min(1, shown / TidePoolRules.STEPS));
    }

    /** The view a tick later: it eases to a bigger step, and drops back at once (a new hatchling). */
    public static double widen(double shown, int step) {
        return step <= shown ? step : Math.min(step, shown + 1.0 / WIDEN_TICKS);
    }

    // ---- meeting ----------------------------------------------------------------------------------------------

    /** Kinds that are met: everything but a Linkworm's segments, which come with their head. */
    public static boolean met(Kind k) {
        return k != Kind.LINK_SEGMENT;
    }

    /** Within this distance a shape is close enough to make out; it is known at any angle when it is right beside you. */
    public static double clear(double murk) {
        return murk * 0.45;
    }

    public static final double BESIDE = 2;
    /** Ticks something must stay in clear sight before you know it. */
    public static final int LOOK_TICKS = 20;

    // ---- sound ------------------------------------------------------------------------------------------------

    /** How far off a hunter is heard in your own pulse, in blocks. */
    public static final double PULSE_RANGE = 10;

    /** Ticks between heartbeats with a hunter this far off: faster as it closes. */
    public static int pulseTicks(double distance) {
        return (int) Math.round(11 + 15 * near(distance));
    }

    /** How loud the pulse is with a hunter this far off. */
    public static float pulseVolume(double distance) {
        return (float) (0.9 - 0.55 * near(distance));
    }

    private static double near(double distance) {
        return Math.max(0, Math.min(1, (distance - 1.5) / (PULSE_RANGE - 1.5)));
    }

    /** Something this many times your length gets the deep note as it comes out of the murk. */
    public static final double GIANT = 1.8;

    /** The deep note's pitch for something {@code ratio} times your length: lower the bigger it is. */
    public static float giantPitch(double ratio) {
        double p = 1.25 - 0.22 * Math.log(Math.max(1, ratio)) / Math.log(2);
        return (float) Math.max(0.55, Math.min(1.2, p));
    }

    /** The layers of the pool's music heard at this growth step: one for a hatchling, one more each step. */
    public static int layers(int step) {
        return 1 + Math.max(0, Math.min(TidePoolRules.STEPS, step));
    }

    // ---- crawling out -----------------------------------------------------------------------------------------

    /** Ticks of held breath after crawling out, before the title, the stage's music and the Journal's lines. */
    public static final int BREATH_TICKS = 40;
    /** Ticks the eyes take to rise to land height, and to get used to the light. */
    public static final int RISE_TICKS = 50, DAZZLE_TICKS = 60;

    /** How far up the eyes are, 0 to 1, this many ticks after crawling out: slow, then quick, then slow. */
    public static double rise(double ticks) {
        double t = Math.max(0, Math.min(1, ticks / RISE_TICKS));
        return t * t * (3 - 2 * t);
    }

    /**
     * How a body on new legs heaves the view, in degrees, this many ticks after crawling out: down and up, and over to
     * the side. Three pulls, each weaker than the last, that end as the eyes reach land height.
     */
    public static double[] heave(double ticks) {
        double t = ticks / RISE_TICKS;
        if (t <= 0 || t >= 1) return new double[2];
        double left = (1 - t) * (1 - t);
        return new double[]{9 * left * Math.sin(t * Math.PI * 6), 5 * left * Math.sin(t * Math.PI * 3)};
    }

    /** Ticks sea water runs off the eyes, and how many drops of it. */
    public static final int RUN_TICKS = 70, DROPS = 34;

    /** How far up the view the sea still reaches, 1 (all of it) to 0, as the eyes break the surface. */
    public static double sheet(double ticks) {
        double t = Math.max(0, Math.min(1, ticks / 12));
        return 1 - t * t * (3 - 2 * t);
    }

    /** One drop on the eyes: across and down the view (0 to 1), how long its trail is, and how solid it looks (0: gone). */
    public record Drop(double x, double y, double trail, double solid) {}

    /** Drop {@code i}, this many ticks after crawling out: it hangs a while, then runs. */
    public static Drop drop(int i, double ticks) {
        double hangs = 4 + 34 * SeaFlora.unit(i, 0, 0, 400), runs = Math.max(0, ticks - hangs) / 26;
        double y = 0.9 * SeaFlora.unit(i, 0, 0, 401) + runs * runs * 1.1 + 0.0004 * ticks;
        return new Drop(SeaFlora.unit(i, 0, 0, 402) + 0.004 * Math.sin(y * 30 + i), y, Math.min(0.16, runs * 0.2),
                ticks <= 0 || y > 1.1 ? 0 : Math.max(0, Math.min(1, (RUN_TICKS - ticks) / 15)));
    }

    /** How strongly the daylight dazzles, 0 to 1, this many ticks after crawling out. */
    public static double dazzle(double ticks) {
        double t = Math.max(0, Math.min(1, ticks / DAZZLE_TICKS));
        return (1 - t) * (1 - t);
    }
}
