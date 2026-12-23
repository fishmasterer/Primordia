package dev.primordia.core.voyage;

/**
 * Flying together: who shares in a job's pay, and how one ship helps another that is crippled. Pure.
 * <p>
 * Spore has one captain, so all of this is for more than one player. A crew member earns what they would have earned
 * with a job of their own, so riding along is never worth less, and nobody is paid for a ride they did not take.
 */
public final class CrewRules {
    private CrewRules() {}

    /** Seconds someone must have flown with whoever hands a job in to share its pay. */
    public static final int FLOWN_SECONDS = 60;
    /** Seconds since they last flew together after which it no longer counts. */
    public static final int LATELY_SECONDS = 600;
    /** Seconds without looking round or doing anything after which someone aboard is away, and their time stands still. */
    public static final int AWAY_SECONDS = 300;

    /** How long two players have flown together, in seconds, and when they last did (in seconds of the world's clock). */
    public record Flown(int seconds, long last) {
        public static final Flown NONE = new Flown(0, Long.MIN_VALUE / 2);

        /** {@code more} seconds more together, up to {@code now}. A long time apart starts the count again. */
        public Flown and(int more, long now) {
            return new Flown((now - last > LATELY_SECONDS ? 0 : seconds) + more, now);
        }

        /** Whether it is enough, and lately enough, to share a job's pay. */
        public boolean crew(long now) {
            return seconds >= FLOWN_SECONDS && now - last <= LATELY_SECONDS;
        }
    }

    // ---- patching up a crippled ship ----------------------------------------------------------------------------

    /** Blocks between two hulls within which one can patch the other. */
    public static final int PATCH_REACH = 24;
    /** Seconds it must stay that near. */
    public static final int PATCH_SECONDS = 5;
    /** Seconds before the same ship can be patched up by a friend again, so a fight can't go on for ever. */
    public static final int PATCH_AGAIN = 600;

    /** The share of its hull a patched ship has: just enough to be fit. The rest is for a dock. */
    public static double patched(double hull) {
        return Math.max(hull, ShipRules.FIT);
    }

    /** Whether a ship last patched at {@code last} (or never, below 0) may be patched at {@code now}, in seconds. */
    public static boolean mayPatch(long last, long now) {
        return last < 0 || now - last >= PATCH_AGAIN;
    }
}
