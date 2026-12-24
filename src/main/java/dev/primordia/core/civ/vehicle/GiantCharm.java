package dev.primordia.core.civ.vehicle;

import java.util.UUID;

/**
 * How far vehicles have charmed a giant, and for whom (docs/giants-in-civ.md). A giant takes {@link #NEEDED} points, then is a
 * town's for {@link #SECONDS}; singing on through that starts it anew. Both are Spore's own, as is whose points count: the last
 * town's to sing, all its vehicles together.
 *
 * @param town   whose vehicles sang last
 * @param points how far they are
 * @param until  the game time it is theirs until, 0 if it never was
 * @param whose  the town it is, or was last, charmed by; null if none
 */
public record GiantCharm(UUID town, double points, long until, UUID whose) {
    /** Spore's own numbers: what it takes, and how long it lasts. */
    public static final double NEEDED = 40;
    public static final int SECONDS = 90;
    /** One vehicle's song, as Spore's land vehicles hit: 10, and 10 more for each step of its fitting. A song every 2 seconds is ours. */
    public static final int SONG = 10, A_STEP = 10, EVERY_SECONDS = 2;

    /** What a vehicle with a voice this strong does at a time. */
    public static double song(int voice) {
        return voice <= 0 ? 0 : SONG + A_STEP * (voice - 1);
    }

    /** After a vehicle of this town has sung to it. */
    public static GiantCharm sung(GiantCharm was, UUID by, double song, long now) {
        double points = was != null && by.equals(was.town) ? was.points + song : song;
        long until = was == null ? 0 : was.until;
        UUID whose = was == null ? null : was.whose;
        return points >= NEEDED ? new GiantCharm(by, 0, now + SECONDS * 20L, by) : new GiantCharm(by, points, until, whose);
    }

    /** Whether it is a town's now. */
    public boolean holds(long now) {
        return whose != null && now < until;
    }

    /** Whether that town has it now. */
    public boolean holds(UUID by, long now) {
        return holds(now) && whose.equals(by);
    }
}
