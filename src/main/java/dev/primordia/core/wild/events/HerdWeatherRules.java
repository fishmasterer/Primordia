package dev.primordia.core.wild.events;

/**
 * Downpour (brief L, event 5): no event of its own, since vanilla weather already picks what spawns. Only the herd's
 * side: in rain a herd goes under cover and its young huddle; in a storm a strike close by makes them bolt. Starfall
 * sends herds for cover too.
 */
public final class HerdWeatherRules {
    private HerdWeatherRules() {}

    /** A strike this close makes a herd bolt. */
    public static final int BOLT_RANGE = 32;
    /** How far a herd member looks for cover. */
    public static final int COVER_RANGE = 12;
    /** Young stay this close to a grown herd member when they huddle. */
    public static final double HUDDLE = 2.5;
    /** A creature starts looking for cover now and then, not all at once: one chance in this many ticks. */
    public static final int COVER_ODDS = 40;

    /** Whether a wild creature out under the sky wants cover: in rain or a storm, or while stars fall. */
    public static boolean wantsCover(boolean raining, boolean underSky, boolean starfall) {
        return underSky && (raining || starfall);
    }
}
