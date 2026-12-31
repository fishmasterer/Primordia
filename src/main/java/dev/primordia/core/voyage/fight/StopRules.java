package dev.primordia.core.voyage.fight;

/**
 * The stops of the Crossing: the Gloam's stars on the way to the Kiln, for a town at war with them. Three interceptors rise at
 * each. While one flies near, the drive charges slowly, so running past is hard; nothing fills the tank there; every ally
 * sends a ship, and each takes one interceptor on itself; and a stop that is beaten stays clear for a while. Pure.
 */
public final class StopRules {
    private StopRules() {}

    /** The most interceptors that rise at a stop, however many pilots of the town are there. */
    public static final int MOST = 5;
    /** The most ships allies send to one pilot there, whatever the pilot's badges. */
    public static final int ALLIES = 5;
    /** The drive takes this many times as long to charge while an interceptor flies near: 40 seconds instead of 8. */
    public static final int SLOW = 5;
    /** How near that is, in blocks. */
    public static final double NEAR = 64;
    /** Dawns a stop stays clear once its interceptors are beaten, and when one of them was taken whole. */
    public static final int CLEAR_DAWNS = 1, TAKEN_DAWNS = 3;

    /** How many interceptors rise: three for one pilot, and one more for each other pilot of their town there. */
    public static int rise(int pilots) {
        return Math.min(MOST, FleetRules.INTERCEPTORS + Math.max(0, pilots - 1));
    }

    /** Whether the drive's charge stands still this tick, held back by a ship near: it gets one tick in {@link #SLOW}. */
    public static boolean held(long tick) {
        return Math.floorMod(tick, SLOW) != 0;
    }

    /** Ticks a charge still takes at this rate. */
    public static int left(int ticks, boolean held) {
        return held ? ticks * SLOW : ticks;
    }

    /** How many of a stop's interceptors are left for the pilots, once each allied ship has taken one. */
    public static int faced(int interceptors, int allies) {
        return Math.max(0, interceptors - allies);
    }
}
