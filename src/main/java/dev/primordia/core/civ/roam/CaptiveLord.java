package dev.primordia.core.civ.roam;

import java.util.UUID;

/**
 * A rival city's leader whom a town holds since its army beat their party (docs/leaders.md, "Captive leaders"). Pure.
 *
 * @param city   the city they lead
 * @param leader who they are: an heir who follows them is somebody else, and free
 * @param holder the town that holds them
 * @param since  the day they were taken
 */
public record CaptiveLord(UUID city, UUID leader, UUID holder, long since) {
    /** What their side pays for one who leads a city of this level: Bannerlord's 200 for each step of rank and standing, a fifth of it as all our sums are, and a ruler's is worth 2.4 lords. */
    public static final int EACH = 100;
    public static final double RULER = 2.4;
    /** It grows by this share for each of these days they are held, so many times at most. */
    public static final double GROWS = 0.3;
    public static final int STEP_DAYS = 7, STEPS = 8;
    /** What their city thinks better of a town that lets them go for nothing. */
    public static final int GOODWILL = 10;

    public static int ransom(int level, boolean ruler, long daysHeld) {
        double base = EACH * (Math.max(1, level) + 2) * (ruler ? RULER : 1);
        return (int) Math.round(base * (1 + GROWS * Math.min(STEPS, Math.max(0, daysHeld) / STEP_DAYS)));
    }
}
