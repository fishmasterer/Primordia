package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.BeltRules;

import java.util.Optional;

/**
 * Star travel's numbers (parts-and-flight.md section 2): Spore's energy bar that comes back by itself after a quiet spell,
 * a refill priced by how empty the tank is, a hop the tank can't pay that the hull pays instead, the drive's spool before a
 * warp and the trip's time by distance. Pure; the game side is {@code neoforge.voyage.space.Warps} and {@code ShipTools}.
 *
 * <p>Energy is in hundredths of a unit ({@link BeltRules#UNIT}), as the tank keeps it.
 */
public final class StarTravel {
    private StarTravel() {}

    /** How long the drive takes to charge with a Flywheel aboard ({@link AddOn#FLYWHEEL}), in hundredths of what it took. */
    public static final int FLYWHEEL_PERCENT = 80;

    // ---- energy that comes back by itself -----------------------------------------------------------------------

    /** Seconds with nothing spent before the reactor starts filling the tank (Spore's recharge delay). */
    public static final int QUIET_SECONDS = 30;
    /** A reactor fills the tank at its output over this many units a second: a class A reactor (10) a unit in 20 seconds. */
    public static final int OUTPUT_A_UNIT = 200;

    /**
     * Hundredths the reactor puts back in one second, once the ship has spent nothing for {@link #QUIET_SECONDS}.
     *
     * @param made      what the reactor makes
     * @param scoopHigh a Star scoop is fitted and the ship is above the clouds or in the Deep: twice as fast
     */
    public static int recharge(int made, boolean scoopHigh) {
        int perSecond = Math.max(0, made) * BeltRules.UNIT / OUTPUT_A_UNIT;
        return scoopHigh ? perSecond * 2 : perSecond;
    }

    /** Whether the reactor refills now: this many seconds since the tank last went down. */
    public static boolean quiet(long secondsSinceSpent) {
        return secondsSinceSpent >= QUIET_SECONDS;
    }

    // ---- paying for a refill ----------------------------------------------------------------------------------

    /** Credits a whole empty tank costs at a post that sells energy, for each ship class (A is 1). */
    public static final int REFILL = 600;

    /**
     * What filling the tank costs where it isn't free: the base for the ship's class times the share that is missing,
     * as Spore prices its energy (base x (max - current) / max). Never under one credit for a tank that isn't full.
     */
    public static int refillPrice(ShipClass c, int hundredths, int full) {
        if (full <= 0 || hundredths >= full) return 0;
        int base = REFILL * (c.ordinal() + 1);
        return Math.max(1, (int) Math.ceil(base * (full - Math.max(0, hundredths)) / (double) full));
    }

    /** Who fills a ship's tank at a post, and for what. */
    public enum Refill { FREE, PAID, REFUSED }

    /**
     * How a post treats a ship: its own town's colonies and outposts and an ally's post fill it free, any other post it
     * trades with sells energy, and a post at war refuses.
     */
    public static Refill refill(boolean home, boolean ally, boolean trades) {
        if (home || ally) return Refill.FREE;
        return trades ? Refill.PAID : Refill.REFUSED;
    }

    // ---- a hop the tank can't pay -----------------------------------------------------------------------------

    /** The share of the hull each unit short of a hop's cost takes. */
    public static final double HULL_A_UNIT = 0.10;
    /** A hop that would leave less than this share of the hull is refused. */
    public static final double HULL_LEFT = 0.10;

    /**
     * The hull left after a hop costing {@code cost} units with {@code units} in the tank: each unit short costs a tenth
     * of the whole hull. Empty when that would leave under a tenth, so a short hop never wrecks or strands anyone. With
     * enough in the tank it is the hull as it is.
     */
    public static Optional<Double> hullAfter(int cost, int units, double hull, double maxHull) {
        int shortBy = Math.max(0, cost - Math.max(0, units));
        double after = hull - shortBy * HULL_A_UNIT * maxHull;
        if (shortBy > 0 && after < HULL_LEFT * maxHull) return Optional.empty();
        return Optional.of(after);
    }

    // ---- the spool ------------------------------------------------------------------------------------------------

    /** Seconds the drive spools with the DRIVE system at what it wants, with none, and taken off for each boost pip. */
    public static final double SPOOL = 8, SPOOL_UNPOWERED = 14, SPOOL_A_BOOST = 1.5;

    /**
     * Ticks the drive takes to charge for a warp: 8 seconds with the DRIVE system at what it wants, 14 with nothing, and 5
     * with both boost pips.
     *
     * @param share how much of what the drive wants it has, 0 to 1
     * @param boost pips past what it wants, 0 to {@link PowerRules#BOOST}
     */
    public static int spoolTicks(double share, int boost) {
        double s = Math.max(0, Math.min(1, share));
        double seconds = SPOOL_UNPOWERED - (SPOOL_UNPOWERED - SPOOL) * s - SPOOL_A_BOOST * Math.max(0, Math.min(PowerRules.BOOST, boost));
        return (int) Math.round(seconds * 20);
    }

    /**
     * Ticks left on a spool after a hit gets through the shield: half of what was charged is lost.
     *
     * @param left  ticks it still had to go
     * @param total ticks the whole spool takes
     */
    public static int knocked(int left, int total) {
        int charged = Math.max(0, total - left);
        return Math.min(total, total - charged / 2);
    }

    // ---- the trip -------------------------------------------------------------------------------------------------

    /** A warp lasts this long, and a second more for each {@link #TRIP_DISTANCE} of the galaxy map, to {@link #TRIP_MOST}. */
    public static final double TRIP_LEAST = 2, TRIP_DISTANCE = 15, TRIP_MOST = 7;

    /** Ticks a warp between two stars this far apart takes, once the drive has spooled (Spore: distance over warp speed). */
    public static int tripTicks(double distance) {
        return (int) Math.round(Math.min(TRIP_MOST, TRIP_LEAST + Math.max(0, distance) / TRIP_DISTANCE) * 20);
    }
}
