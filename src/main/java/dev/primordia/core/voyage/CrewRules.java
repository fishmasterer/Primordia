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

    // ---- jobs for two ships ({@link EmpireJob.Kind#crew}) ------------------------------------------------------

    /** Ships such a job takes. More may come. */
    public static final int SHIPS = 2;
    public static final int ARMADA_PAY = 1_800, SWEEP_PAY = 1_400;
    /** How near each other two ships must be for an armada to come, and to fly past a star side by side. */
    public static final int FIGHT_REACH = 128, BESIDE = 64;
    public static final int BESIDE_SECONDS = 10;
    /** Seconds between an armada's waves, before one called off comes again, how long one stays, and stays with nobody to fight. */
    public static final int WAVE_PAUSE = 15, WAVE_AGAIN = 120, WAVE_LASTS = 420, ALONE_SECONDS = 20;

    /** Corsairs for each ship in the nth wave (from 0): more in the second, and one fewer each once four ships have come. */
    public static int wave(int n, int ships) {
        return Math.max(1, (n == 0 ? 2 : 3) - (ships >= 4 ? 1 : 0));
    }

    /** What each wave or star pays at once to everyone there. */
    public static int part(EmpireJob j) {
        return j.pay() / (j.need() + 1);
    }

    /** What is left for handing it in. */
    public static int last(EmpireJob j) {
        return j.pay() - j.need() * part(j);
    }
}
