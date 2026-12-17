package dev.primordia.core.wild.spawn;

/**
 * A herd's day (step 4 of the wild spawning design): forage, drink, gather and sleep, set by its niche's rhythm, so
 * the same meadow looks different at noon, dusk and midnight. A pure function of the time and the herd's id.
 */
public final class HerdRhythm {
    private HerdRhythm() {}

    public enum Phase { FORAGE, DRINK, GATHER, SLEEP }

    /** Each herd's clock is shifted by up to this much (from its id), so a valley doesn't lie down in one tick. */
    public static final int MAX_OFFSET = 30 * 20;
    /** Restless herds (the Nether, caves) forage this long, then rest for {@link #RESTLESS_REST}. */
    public static final int RESTLESS_FORAGE = 3 * 60 * 20, RESTLESS_REST = 40 * 20;
    /** A woken herd goes back to sleep after this long without alarm. */
    public static final int CALM_TICKS = 2 * 60 * 20;
    /** How far a herd walks to drink, and how far a sleeper notices a player (a sentry: double). */
    public static final int DRINK_RANGE = 32, SLEEPER_NOTICE = 8, SENTRY_NOTICE = 16;

    /** The herd's clock offset, 0 to {@link #MAX_OFFSET} ticks. */
    public static int offset(long herdId) {
        long h = herdId * 0x9E3779B97F4A7C15L;
        return (int) Math.floorMod(h ^ (h >>> 29), MAX_OFFSET + 1);
    }

    /**
     * The phase now.
     *
     * @param dayTime  the level's day time (ignored for restless herds)
     * @param gameTime the level's game time (used by restless herds)
     */
    public static Phase phase(Niche.Rhythm rhythm, long dayTime, long gameTime, long herdId) {
        int off = offset(herdId);
        if (rhythm == Niche.Rhythm.RESTLESS) {
            long t = Math.floorMod(gameTime + off * 7L, (long) RESTLESS_FORAGE + RESTLESS_REST);
            return t < RESTLESS_FORAGE ? Phase.FORAGE : Phase.SLEEP;
        }
        int t = (int) Math.floorMod(dayTime - off, 24000L);
        return switch (rhythm) {
            // Up at dawn, a drink around noon, home at dusk, asleep through the night.
            case DIURNAL -> t < 5000 || t >= 23000 ? Phase.FORAGE : t < 7000 ? Phase.DRINK : t < 12000 ? Phase.FORAGE
                    : t < 13500 ? Phase.GATHER : Phase.SLEEP;
            // Asleep in cover through the day, a drink at dusk, out all night, back to cover at dawn.
            case NOCTURNAL -> t < 1000 || t >= 23000 ? Phase.GATHER : t < 11000 ? Phase.SLEEP : t < 12500 ? Phase.DRINK
                    : Phase.FORAGE;
            // Out at dawn and dusk; rests at midday and midnight, with a drink before the midday rest.
            case CREPUSCULAR -> t >= 22000 || t < 3000 ? Phase.FORAGE : t < 4000 ? Phase.DRINK : t < 10500 ? Phase.SLEEP
                    : t < 14500 ? Phase.FORAGE : t < 15000 ? Phase.GATHER : Phase.SLEEP;
            default -> Phase.FORAGE;
        };
    }

    /**
     * Whether a sleeper notices a player: a crouching player is never noticed by a sleeper, only by the sentry, and
     * a sleeper notices others at half range.
     */
    public static boolean notices(boolean sentry, boolean crouching, double distance) {
        if (sentry) return distance < SENTRY_NOTICE;
        return !crouching && distance < SLEEPER_NOTICE;
    }
}
