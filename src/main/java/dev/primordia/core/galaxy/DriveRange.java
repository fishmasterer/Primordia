package dev.primordia.core.galaxy;

/**
 * How far a drive hops, and what a hop costs. A drive's level is the number the old chart called its ring, so the
 * three drives there are reach what they always did: the home star's planets, then the first neighbour, then the
 * second. Levels four and five are earned among the empires
 * ({@code DriveLicences}), and only they reach the heart of the Gloam's space ({@link CoreSpace}).
 *
 * <p>A hop costs as many units as the level of the weakest drive that could make it. A ship's tank always holds at
 * least its drive's level ({@code FlightCheck}), so a full tank makes any hop its drive can.
 */
public final class DriveRange {
    private DriveRange() {}

    /** The first neighbour is this far from the home star, and the second this far; every other star is further. */
    public static final double NEAR = 20, FAR = 34;

    /** How far from the home star the planets of a level are. */
    public static double fromHome(int level) {
        return level <= 1 ? 0 : level == 2 ? NEAR : FAR;
    }

    /** By drive level. Level one never leaves its star: stars are further apart than that ({@link Galaxy#SPACING}). */
    private static final double[] RANGE = {0, 5, 26, 44, 64, 90};
    public static final int MAX_LEVEL = RANGE.length - 1;

    public static double of(int level) {
        return RANGE[Math.max(0, Math.min(MAX_LEVEL, level))];
    }

    /** Whether a drive makes a hop this long. */
    public static boolean reaches(int level, double distance) {
        return distance <= of(level);
    }

    /** What a hop this long costs: 1 within a star's own planets, up to one more than the best drive's level. */
    public static int cost(double distance) {
        for (int level = 1; level <= MAX_LEVEL; level++) if (distance <= RANGE[level]) return level;
        return MAX_LEVEL + 1;
    }

    /**
     * What going down to a planet costs. In orbit of its star the hop is already paid for. From anywhere else it is
     * the hop's cost, and never more than the planet's old price, its ring: nothing on the old chart got dearer.
     *
     * @param ringCost what the old chart asked ({@code PlanetRules.fuel})
     * @param distance from the star the ship is at to the planet's
     * @param orbiting the ship hopped to that star and is still there
     */
    public static int planetCost(int ringCost, double distance, boolean orbiting) {
        return orbiting ? 0 : Math.min(ringCost, cost(distance));
    }
}
