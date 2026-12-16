package dev.primordia.core.tribe;

/**
 * Numbers for roles and orders (Tribe spec, "Numbers" and "Core systems"). All invented, test at checkpoint H.
 */
public final class TribeWorkRules {
    private TribeWorkRules() {}

    /** Each member re-checks its role this often, so a target change ripples in over half a minute. */
    public static final int ROLE_RECHECK_TICKS = 600;
    /** Rally reaches members this close to the chief. */
    public static final int RALLY_RANGE = 64;
    /** Gatherers and hunters hand in food within this many blocks of the Totem or a Larder. */
    public static final int HAND_IN_RANGE = 3;
    /** Gatherers and hunters look for work this far from the Totem once the claim has none. */
    public static final int WORK_RANGE = 48;
    /** Hunters never leave fewer than this many animals of a kind within {@link #BREEDING_FLOOR_RANGE}. */
    public static final int BREEDING_FLOOR = 2, BREEDING_FLOOR_RANGE = 32;
    /** Food points a gatherer or hunter carries before it walks home. */
    public static final int CARRY_FOOD = 24;
    /** Omnivore tribes get this share of each harvest and hunt. */
    public static final double OMNIVORE_YIELD = 0.8;
    /** Ticks between two harvests for a skill-1.0 gatherer; divided by skill. */
    public static final int HARVEST_TICKS = 40;

    /**
     * When nothing is ripe, gatherers forage instead of idling (0.19.0 playtest: "members just dance around the Totem"):
     * fishing at open water like Spore's fishers, else roots and seeds from grass. Slower and leaner than a farm, so
     * farming still pays. A spot rests a while after use so foragers spread out. Invented, test at checkpoint.
     */
    public static final int FISH_FOOD = 3, FORAGE_FOOD = 1, FORAGE_RANGE = 24, FORAGE_SLOWDOWN = 2;
    public static final long SPOT_REST_TICKS = 1200;

    /** Ticks between two actions at this skill (0.5 to 1.5): a skill of 1.5 works three times as fast as 0.5. */
    public static int ticksFor(int base, double skill) {
        return Math.max(1, (int) Math.round(base / Math.max(0.5, skill)));
    }

    /** Food points a harvest or kill gives, after skill and the omnivore share. */
    public static int yield(int nutrition, double skill, boolean omnivore) {
        double v = nutrition * Math.max(0.5, Math.min(1.5, skill)) * (omnivore ? OMNIVORE_YIELD : 1);
        return Math.max(1, (int) Math.round(v));
    }

    /** May a hunter kill one of these, with {@code nearby} of the kind (counting this one) within range? */
    public static boolean aboveBreedingFloor(int nearby) {
        return nearby - 1 >= BREEDING_FLOOR;
    }
}
