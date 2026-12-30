package dev.primordia.core.tribe;

import dev.primordia.core.civ.vehicle.GiantCharm;
import dev.primordia.core.progress.GiantRules;

/**
 * Giants in the Tribe stage (docs/tribe-giants.md): how near a camp they come of their own accord, how a band charms one, and how
 * long it stays as the camp's guest. What a song has to reach and how long the charm lasts are the town stage's ({@link GiantCharm}).
 */
public final class TribeGiantRules {
    private TribeGiantRules() {}

    /** A wild giant keeps this far from a tribe's Totem unless it is after somebody, blocks. */
    public static final double BERTH = 48;

    // ---- the song -------------------------------------------------------------------------------------------

    /** It hears an instrument this far off, twice as far as it lets a stranger come; kin this near the player play along. */
    public static final double HEARS = 2 * GiantRules.TERRITORY, BAND_NEAR = 16;
    /** What each of the band adds to a song, up to {@link MusicRules#BAND_FULL} of them. A player alone does what a vehicle's plain horn does. */
    public static final int A_KIN = 5;
    /** One player's songs count this often, ticks. */
    public static final int EVERY = GiantCharm.EVERY_SECONDS * 20;

    public static double song(int band) {
        return GiantCharm.song(1) + A_KIN * Math.max(0, Math.min(MusicRules.BAND_FULL, band));
    }

    // ---- the guest ------------------------------------------------------------------------------------------

    /** Led this near the Totem it is home and stays until morning; it keeps this far from whoever leads it, blocks. */
    public static final double HOME = 20, KEEPS = 10;
    /** In the morning it walks off, and is wild again once this far away or after this long (ticks), whichever comes first. */
    public static final double GONE = 64;
    public static final int LEAVES_WITHIN = 2400;
    private static final long DAY = 24_000L;

    /** The day time of the morning after {@code dayTime}. */
    public static long morning(long dayTime) {
        long today = Math.floorDiv(dayTime, DAY) * DAY + TribeLifeRules.NIGHT_TO;
        return dayTime < today ? today : today + DAY;
    }

    /** Whether a guest that stays until {@code morning} goes now. A clock turned back never keeps it longer than a day. */
    public static boolean leaves(long dayTime, long morning) {
        return dayTime >= morning || morning - dayTime > DAY;
    }

    // ---- keeping clear of camps -----------------------------------------------------------------------------

    /**
     * Whether a walk from one spot to another (offsets from a Totem) keeps clear of the camp. One that is too near already may walk
     * any way that takes it further off all along.
     */
    public static boolean clear(double fromX, double fromZ, double toX, double toZ) {
        double dx = toX - fromX, dz = toZ - fromZ, len = dx * dx + dz * dz;
        double k = len < 1e-9 ? 0 : Math.max(0, Math.min(1, -(fromX * dx + fromZ * dz) / len));
        double near = Math.hypot(fromX + k * dx, fromZ + k * dz);
        return near >= BERTH || k == 0 && len >= 1e-9 && Math.hypot(toX, toZ) > Math.hypot(fromX, fromZ);
    }
}
