package dev.primordia.core.companion;

/**
 * What the two apexes that don't live on the ground do differently: Undertow swims and Highwing flies. Their charge is
 * a surge and a dive, and both are open for a while once they are on land again. Everything else is the same as for
 * any apex ({@link BossPhases}). Pure rules; {@code neoforge.entity.ApexRush} runs them.
 */
public final class WaterAndAir {
    private WaterAndAir() {}

    // ---- Undertow, and in part the Tidecrown Elder and the Drifting Giant ------------------------------------

    /** Someone in water this close to it counts as in reach, blocks. */
    public static final double SWIM_REACH = 12;
    /** Its surge runs at swim speed, blocks per tick. */
    public static final double SURGE_SPEED = MoveRules.CHARGE_RUN_SPEED * CompanionRules.SWIM_MULTIPLIER;
    /** Deeper in the water than this it rises as it surges, so it clears the step from the deep to the shallows, blocks. */
    public static final double SURGE_DRAUGHT = 0.8;
    /** One that swims at any depth rises or sinks towards its target by no more than this as it surges, blocks per tick. */
    public static final double SURGE_CLIMB = 0.12;
    /** Its signature draws in everyone this near, by this much, or this much on steady legs or braced; blocks. */
    public static final double PULL_REACH = 8, PULL = 4, PULL_STEADY = 1;

    // ---- Highwing -------------------------------------------------------------------------------------------

    /** How high it rises over where it stood, and how wide it circles while it picks its spot, blocks. */
    public static final double RISE = 6, CIRCLE = 2.5;
    /** Speed of the climb, of the circling and of the dive, blocks per tick. */
    public static final double CLIMB_SPEED = 0.5, CIRCLE_SPEED = 0.35, DIVE_SPEED = 1;
    /** A dive that has come down on nothing after this long is over. With the longest wind-up it stays under {@link #AIR_MAX_TICKS}. */
    public static final int DIVE_MAX_TICKS = 30;
    /** It is never in the air for longer than this (4 s). */
    public static final int AIR_MAX_TICKS = 80;
    /** Where it lands it hits everyone this near its body, blocks. */
    public static final double DIVE_REACH = 1.5;

    // ---- both -----------------------------------------------------------------------------------------------

    /** After a dive, or a surge that ends on land, it lies spent this long (2 s) whatever its phase, hit or miss. */
    public static final int LANDED_REST_TICKS = 40;
}
