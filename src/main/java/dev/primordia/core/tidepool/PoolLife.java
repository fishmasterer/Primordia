package dev.primordia.core.tidepool;

import dev.primordia.core.anim.GaitPlanner;
import dev.primordia.core.anim.RigAnimator;

/**
 * The small moving things in a Spawnling's water, for the client alone: plankton that hangs still by day and glows by
 * night, bubbles that climb from a vent, and shapes that pass at the edge of the murk. Plankton and bubbles come from
 * the place and the time alone, so nothing is kept for them and they are the same for everyone.
 */
public final class PoolLife {
    private PoolLife() {}

    /** How far from the eyes plankton shows, in blocks, and the share of blocks that hold a speck, or a big bright mote. */
    public static final int SPECK_RANGE = 5;
    private static final double SPECKS = 0.8, MOTES = 0.12;
    /** Colours at night, when the water glows. */
    private static final int[] NIGHT = {0x5FE8C8, 0x6FB0FF, 0x7CF0A0, 0x58D8E8};

    /** One speck: where it is, its half-size in blocks, its colour, and whether it is one of the big motes. */
    public record Speck(double x, double y, double z, double size, int rgb, boolean mote) {}

    /** The speck that hangs in this block of water, or null. {@code glow}: how far the night has come, 0 to 1. */
    public static Speck speck(int x, int y, int z, double seconds, double glow) {
        if (SeaFlora.unit(x, y, z, 300) >= SPECKS) return null;
        double a = SeaFlora.unit(x, y, z, 301) * Math.PI * 2, b = SeaFlora.unit(x, y, z, 302) * Math.PI * 2, t = seconds * (0.15 + 0.2 * SeaFlora.unit(x, y, z, 303));
        // It wanders inside its own block, so it never has to jump to another.
        double px = 0.5 + 0.28 * Math.cos(a) + 0.2 * Math.sin(t + b), py = 0.5 + 0.28 * Math.sin(b) + 0.2 * Math.sin(t * 0.7 + a), pz = 0.5 + 0.28 * Math.sin(a) + 0.2 * Math.cos(t * 0.8 + b);
        int[] colours = glow > SeaFlora.unit(x, y, z, 304) ? NIGHT : SeaFlora.PLANKTON_COLORS;
        boolean mote = SeaFlora.unit(x, y, z, 305) < MOTES;
        return new Speck(x + px, y + py, z + pz, (mote ? 0.014 : 0.007) + 0.005 * SeaFlora.unit(x, y, z, 306), colours[(int) (SeaFlora.unit(x, y, z, 307) * colours.length)], mote);
    }

    /** How bright a speck is now, 0 to 1: it twinkles slowly, more by night. */
    public static double twinkle(double x, double z, double seconds, double glow) {
        double wave = 0.5 + 0.5 * Math.sin(seconds * 1.1 + x * 3.7 + z * 5.3);
        return (0.45 + 0.55 * glow) * (1 - (0.3 + 0.4 * glow) * wave);
    }

    // ---- bubbles ----------------------------------------------------------------------------------------------

    /** Bubbles on their way up from one vent at a time, and how high they climb, in blocks. */
    public static final int BUBBLES = 14;
    public static final double CLIMB = 5;

    /** One bubble: where it is over the vent's block, its half-size, and how solid it looks, 0 to 1. */
    public record Bubble(double x, double y, double z, double size, double bright) {}

    /** Bubble {@code i} of the vent in the seabed block at (x, y, z). It grows and wobbles more as it climbs. */
    public static Bubble bubble(int x, int y, int z, int i, double seconds) {
        double own = SeaFlora.unit(x, y, z, 320 + i), up = (seconds * 0.17 + i / (double) BUBBLES + own * 0.05) % 1;
        double wide = 0.015 + 0.09 * up, turn = seconds * 2.2 + own * 12 + i;
        return new Bubble(x + 0.5 + Math.sin(turn) * wide, y + 1 + up * CLIMB, z + 0.5 + Math.cos(turn * 0.8) * wide, (0.010 + 0.012 * own) * (0.7 + 0.8 * up), Math.min(1, up * 20) * Math.min(1, (1 - up) * 5));
    }

    // ---- shapes at the edge of the murk -----------------------------------------------------------------------

    /** Ticks between one passing shape and the next, at least and at most, and blocks a tick it swims. */
    public static final int PASS_LEAST = 500, PASS_MOST = 1300;
    public static final double PASS_SPEED = 0.07;
    /** How far off a shape passes and how near it lets you come, as shares of the murk. */
    public static final double PASS_AT = 0.62, PASS_SHY = 0.42;

    /** Whether the next shape is one big animal; otherwise it is a shoal of small ones. */
    public static boolean big(double roll) {
        return roll < 0.4;
    }

    /** Where one of a shoal swims, beside its middle: along the way it goes, up, and across. Each drifts about in it at a pace of its own. */
    public static double[] place(int i, double seconds) {
        double turn = i * 2.4, out = 0.27 * Math.sqrt(i), pace = 0.7 + 0.06 * (i * 5 % 11);
        return new double[]{Math.cos(turn) * out * 1.6 + 0.16 * Math.sin(seconds * pace + i), Math.sin(i * 1.7) * 0.3 + 0.09 * Math.sin(seconds * pace * 0.8 + i * 2), Math.sin(turn) * out + 0.14 * Math.sin(seconds * pace * 1.2 + i * 2.7)};
    }

    /** How much of the way round to where it is going a shape turns in a tick: some of a shoal are quicker than others. */
    public static float turns(int i) {
        return 0.1f + 0.03f * (i * 3 % 5);
    }

    /** Ticks a shape has swum already as it comes in: long enough to be in full stroke, and another number for each of a shoal, so that they don't beat as one. */
    public static int swum(int i) {
        return 30 + i * 7;
    }

    /** One tick of a passing shape's swimming. It is always in open water, whatever the game knows of it: it is not in the level. */
    public static void swim(RigAnimator body, GaitPlanner.GaitPlan plan, double length, double dx, double dy, double dz, double turned) {
        body.tick(plan, length, new RigAnimator.Move(dx, dz, dy, false, turned, 1, true, false, false));
    }
}
