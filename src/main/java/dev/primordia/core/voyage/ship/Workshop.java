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

    /**
     * The hull after one mend, or empty when it can't be mended now.
     *
     * @param hull     what it has
     * @param max      what it has whole
     * @param unhit    seconds since it was last hit
     * @param iron     whether there is an iron ingot in the hold to pay with
     */
    public static OptionalDouble mend(double hull, double max, boolean crippled, int unhit, boolean iron) {
        if (crippled || !iron || unhit < QUIET_SECONDS || max <= 0 || hull >= max * MOST) return OptionalDouble.empty();
        return OptionalDouble.of(Math.min(max * MOST, hull + max * SHARE));
    }
}
