package dev.primordia.core.civ.vehicle;

/** The numbers of the vehicle editor that belong to no one part. All but the shares of a hull are ours: Spore's rules for these have no match here. */
public final class VehicleTuning {
    private VehicleTuning() {}

    // ---- how much a vehicle may have ----
    /** The most parts, and characters in its code. */
    public static final int MOST_PARTS = 40, MOST_CODE = 2000;
    /** The most seats and hull that count. */
    public static final int MOST_SEATS = 6, MOST_HULL = 200;
    /** What a hull is worth on the water and in the air against one on land, as in Spore: 200 and 100 against 150. */
    public static final double SEA_HULL = 4 / 3.0, AIR_HULL = 2 / 3.0;
    /** The Deck parts it takes to walk about on one. */
    public static final int WALK_DECKS = 4;

    // ---- moving ----
    /** The weight a crew moves by itself. */
    public static final int CREW_PULL = 20;
    /** The weight over what is pulled that costs one speed. */
    public static final double OVER_A_SPEED = 10;
    /** A vehicle over this weight is heavy: it turns slowly, and with no engine only a large body can drive it. */
    public static final int HEAVY = 30;
    /** Degrees a second a vehicle turns. */
    public static final int TURN_LIGHT = 80, TURN_HEAVY = 50, TURN_BALLOON = 30, TURN_PLANE = 45;
    /** The most speed a propeller gives under a gas bag, and a plane on floats on the water. */
    public static final int BALLOON_TOP = 6, FLOATS_TOP = 8;
    /** The speed on the ground or water a plane needs to take off. */
    public static final double TAKE_OFF = 5;
    /** How long an air vehicle takes to build. */
    public static final int AIR_BUILD_TICKS = 6 * 60 * 20;
    /** The cities a town must hold, its own counted, to build one. */
    public static final int AIR_CITIES = 4;

    // ---- size in the world ----
    public static final double LEAST_WIDE = 1.4, MOST_WIDE = 2.6, LEAST_TALL = 0.8, MOST_TALL = 1.5;

    // ---- the three bars, which are full at these ----
    public static final double FULL_SPEED = 12, FULL_HEALTH = 120, FULL_POWER = 10;
}
