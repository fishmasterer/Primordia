package dev.primordia.core.voyage.ship;

/**
 * The Sick bay's healing ({@code docs/ship-interiors.md}). Spore heals the captain between fights; here everyone aboard a
 * ship with a working Sick bay, players and creatures, mends slowly once they and the ship are out of a fight. It is
 * rest, not a potion: it never works under fire, and it never mends the hull.
 */
public final class SickBay {
    private SickBay() {}

    /** One health every this many seconds. */
    public static final int EVERY_SECONDS = 2;
    public static final float HEAL = 1;
    /** Only after the one mended has gone this long unhurt, and the ship this long unhit. */
    public static final int UNHURT_SECONDS = 10, QUIET_SECONDS = 30;

    /**
     * Whether someone aboard mends now.
     *
     * @param unhurt seconds since they were last hurt
     * @param unhit  seconds since the ship was last hit
     * @param since  seconds since they last mended here
     */
    public static boolean mends(float health, float max, int unhurt, int unhit, int since) {
        return health > 0 && health < max && unhurt >= UNHURT_SECONDS && unhit >= QUIET_SECONDS && since >= EVERY_SECONDS;
    }
}
