package dev.primordia.core.civ.roam;

import java.util.List;

/**
 * Town patrols (docs/roaming-parties.md): a few of a large city's garrison who keep the land round it, as in Bannerlord. They go for
 * robbers, come to a village of the city's that is raided, and go home when they are worn down or have been out long enough. Distances in
 * blocks. None of the numbers is playtested.
 */
public final class PatrolRules {
    private PatrolRules() {}

    /** The least level of a city that has a guard house to send one from, and days it stays out, and at home between two rounds. */
    public static final int LEVEL = 4, DAYS = 2, REST = 1;
    /** How far from its city it goes at least and at most; between those it is half the usual gap between two cities. */
    public static final int NEAR = 120, FAR = 400;
    /** How readily it goes for robbers and raiders: a little more than anybody else does. */
    public static final double NERVE = 1.2;

    /** How much faster it goes than others of its size: it carries no food and no tents, and has to catch robbers, who run a tenth faster than they walk. */
    public static final double LIGHT = 1.3;

    /** How many patrols a world has at once, and how many troops each has at least and at most. */
    public record Size(int most, int least, int full) {}

    /** The Civilization stage, and the full map of a conquest. */
    public static final Size STAGE = new Size(2, 8, 12), CONQUEST = new Size(15, 15, 25);

    /** How many go out: more of them the less safe their city is, from 0 to 100. */
    public static int troops(Size size, double safety) {
        double need = 1 - Math.max(0, Math.min(100, safety)) / 100;
        return (int) Math.round(size.least + need * (size.full - size.least));
    }

    /** How many a garrison can do without: whoever is well beyond three quarters of what it is by itself. */
    public static int spares(int fit, int resting) {
        return Math.max(0, fit - (3 * resting + 3) / 4);
    }

    public static double range(double gap) {
        return Math.max(NEAR, Math.min(FAR, gap / 2));
    }

    /** Whether it goes home: it has been out long enough, or is worn down. */
    public static boolean home(long daysOut, int troops, int fit, Size size) {
        return daysOut >= DAYS || dev.primordia.core.civ.war.PartyWits.worn(troops, fit, size.least);
    }

    /** Which of its stops comes next: any but the last one, if there is another. {@code roll} is from 0 to 1. */
    public static int next(List<java.util.UUID> stops, java.util.UUID last, double roll) {
        List<Integer> other = java.util.stream.IntStream.range(0, stops.size()).filter(i -> !stops.get(i).equals(last)).boxed().toList();
        return other.isEmpty() ? 0 : other.get(Math.min(other.size() - 1, (int) (roll * other.size())));
    }
}
