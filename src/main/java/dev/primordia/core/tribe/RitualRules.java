package dev.primordia.core.tribe;

/**
 * The dusk ritual: when the chief stands at the Totem through part of the dusk gathering, the tribe feasts and
 * dances, and is blessed until the next dusk (Tribe vs Civilization split: Tribe keeps its people together face to
 * face, Civilization runs on festivals and goods). A feast costs food per member; the blessing quickens members and
 * keeps one prowler off that night.
 */
public final class RitualRules {
    private RitualRules() {}

    /** How close to the Totem the chief must stand, and for how long (ticks) during the gathering. */
    public static final int NEAR = 6, HOLD_TICKS = 200;
    /** Food each member eats at the feast. */
    public static final int FEAST_PER_MEMBER = 2;
    /** How long the blessing lasts: until the next dusk. */
    public static final int BLESSING_TICKS = 24_000;
    /** Prowlers the blessing keeps off the night it is held. */
    public static final int WARD = 1;

    public static int feast(int population) {
        return Math.max(1, population) * FEAST_PER_MEMBER;
    }

    /** Whether a ritual can be held: not already today, and food for the feast. */
    public static boolean canHold(long day, long lastDay, int food, int population) {
        return day != lastDay && food >= feast(population);
    }

    /** Prowlers tonight after the ritual's ward, if one was held today. */
    public static int warded(int prowlers, boolean heldToday) {
        return heldToday ? Math.max(0, prowlers - WARD) : prowlers;
    }

    /** The tracker's line during the gathering, or {@code null} once the ritual is held. */
    public static String goal(boolean heldToday, boolean gathering) {
        return gathering && !heldToday ? "Join the dusk ritual: stand by the Totem" : null;
    }
}
