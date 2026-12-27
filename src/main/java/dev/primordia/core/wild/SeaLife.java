package dev.primordia.core.wild;

import java.util.Map;

/**
 * How the kinds of life in the sea live (docs/habitats.md, "Life in the sea"), and what a school does about a hunter: it
 * balls up and circles where it is, in place of running to a point as a herd does. A way of life belongs to the niche,
 * by its id, so nothing about it is saved. Pure.
 */
public final class SeaLife {
    private SeaLife() {}

    /** A way of life. {@code SCHOOL} is every other swimmer's. */
    public enum Way {
        /** Big slow schools in the kelp. */
        GRAZE,
        /** Small and quick; into the coral when chased. */
        HIDE,
        /** Armoured, on the floor; closes up when bitten. */
        CREEP,
        /** Lies on the bottom and lunges at what comes by. */
        LURK,
        /** Three together, round a school before they strike. */
        PACK,
        /** Hangs in the upper water and stings what touches it. */
        DRIFT,
        SCHOOL
    }

    private static final Map<String, Way> WAYS = Map.of("kelp_grazers", Way.GRAZE, "reef_pickers", Way.HIDE, "shellers", Way.CREEP,
            "lurkers", Way.LURK, "sea_pack", Way.PACK, "drifters", Way.DRIFT);

    public static Way of(String niche) { return WAYS.getOrDefault(niche == null ? "" : niche, Way.SCHOOL); }

    /** Whether it keeps to the floor. */
    public static boolean onTheFloor(Way way) { return way == Way.CREEP || way == Way.LURK; }

    /** How fast it swims about with nothing on its mind. */
    public static double pace(Way way) {
        return switch (way) {
            case CREEP, DRIFT -> 0.35;
            case GRAZE, LURK -> 0.6;
            default -> 0.8;
        };
    }

    // ---- hunting ---------------------------------------------------------------------------------------------------

    /** A lurker lunges at what comes this close. */
    public static final double LUNGE = 7;
    /** Pack hunters go round a school this far out, and strike when all are there or after so many ticks. */
    public static final double RING = 9, IN_PLACE = 3;
    public static final int RING_TICKS = 10 * 20;

    /** Whether a hunt has come to the strike. {@code inPlace}: every one of a pack stands where it should. */
    public static boolean strikes(Way way, double distance, boolean inPlace, int stalked) {
        return switch (way) {
            case LURK -> distance <= LUNGE;
            case PACK -> distance <= FoodChain.POUNCE_RANGE || inPlace || stalked >= RING_TICKS;
            default -> distance <= FoodChain.POUNCE_RANGE;
        };
    }

    /** Where the {@code i}th of {@code n} pack hunters goes, from the prey. {@code from} is the angle the first comes from. @return {x, z} */
    public static double[] ring(int i, int n, double from) {
        double a = from + 2 * Math.PI * i / Math.max(1, n);
        return new double[]{Math.cos(a) * RING, Math.sin(a) * RING};
    }

    /** The way round to a place on that ring: the next point to swim to, so that nobody cuts across under the prey's nose. Offsets from the prey. */
    public static double[] round(double x, double z, double toX, double toZ) {
        double now = Math.atan2(z, x), turn = Math.atan2(toZ, toX) - now;
        turn = Math.atan2(Math.sin(turn), Math.cos(turn));
        double a = now + Math.clamp(turn, -0.8, 0.8);
        return new double[]{Math.cos(a) * RING, Math.sin(a) * RING};
    }

    // ---- being hunted ----------------------------------------------------------------------------------------------

    /** A ball turns once in this many ticks, and gives way this far a tick. */
    public static final int TURN = 80;
    public static final double DRIFTS = 0.03;
    /** How often a bite at one in a ball finds nothing: they are hard to pick out. */
    public static final double MISSES = 0.5;
    /** What a closed sheller takes of a blow. */
    public static final double CLOSED = 0.35;
    /** How far a picker looks for coral or weed to hide in. */
    public static final int HIDES_WITHIN = 10;

    /** How wide a ball of {@code n} is. */
    public static double ballRadius(int n) { return 0.8 + 0.35 * Math.sqrt(Math.max(1, n)); }

    /** Where the {@code i}th of {@code n} in a ball is after {@code ticks}, from its middle. @return {x, y, z} */
    public static double[] ball(int i, int n, long ticks) {
        double a = 2 * Math.PI * ((double) i / Math.max(1, n) + (double) ticks / TURN), r = ballRadius(n);
        return new double[]{Math.cos(a) * r, (i % 3 - 1) * 0.7, Math.sin(a) * r};
    }

    /** Health a drifter's sting takes, and how often it can sting one player. */
    public static final float STING = 2;
    public static final int STING_TICKS = 30;

    // ---- what a sea player eats --------------------------------------------------------------------------------------

    /** Hunger points: a bite of sea plant, and what is in one shell bed. A bed closes again after a day. */
    public static final int PLANT_MEAL = 2, SHELL_MEAL = 4, SHELLS_GROW = 24000;
}
