package dev.primordia.core.voyage.ship;

import java.util.OptionalDouble;

/**
 * The Workshop's hull mending ({@code docs/shipyard.md}, "Mending"). A little, slowly, out of a fight, and never a crippled
 * ship, which only a dock mends: it saves a trip home after a scrape and never stands in for one after a beating.
 */
public final class Workshop {
    private Workshop() {}

    /** One mend every this many seconds, while someone works at the bench or stands within {@link #NEAR} blocks of it. */
    public static final int EVERY_SECONDS = 3;
    public static final double NEAR = 3;
    /** Each mend: this share of the hull, for one iron ingot from the hold. */
    public static final double SHARE = 0.01;
    public static final String IRON = "minecraft:iron_ingot";
    /** Only after this long unhit, and never past this share of the hull. */
    public static final int QUIET_SECONDS = 30;
    public static final double MOST = 0.60;
    /** What it is with a Welding Arm ({@link AddOn#WELDING_ARM}). */
    public static final double MOST_WELDED = 0.80;

    /**
     * The hull after one mend, or empty when it can't be mended now.
     *
     * @param hull     what it has
     * @param max      what it has whole
     * @param unhit    seconds since it was last hit
     * @param iron     whether there is an iron ingot in the hold to pay with
     * @param bin      whether a Parts Bin aboard makes the ingot go twice as far
     * @param arm      whether a Welding Arm aboard lets it mend further
     */
    public static OptionalDouble mend(double hull, double max, boolean crippled, int unhit, boolean iron, boolean bin, boolean arm) {
        double most = max * (arm ? MOST_WELDED : MOST);
        if (crippled || !iron || unhit < QUIET_SECONDS || max <= 0 || hull >= most) return OptionalDouble.empty();
        return OptionalDouble.of(Math.min(most, hull + max * SHARE * (bin ? 2 : 1)));
    }
}
