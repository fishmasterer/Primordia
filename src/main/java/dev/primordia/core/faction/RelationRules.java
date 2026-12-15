package dev.primordia.core.faction;

import dev.primordia.core.social.Reputation;

/** The numbers behind relations and loyalty. Plain Java so they can be tested without Minecraft. */
public final class RelationRules {
    private RelationRules() {}

    public static final int MIN = Reputation.MIN, MAX = Reputation.MAX;

    /** Lowest meter at which an alliance can be made (the Allied band). */
    public static final int ALLY_MIN = 70;
    /** An alliance breaks by itself when the meter falls this low (the Hostile band). */
    public static final int ALLIANCE_BREAKS = -50;
    /** A war can only be ended (back to neutral) once the meter has come up to this (out of Wary). */
    public static final int PEACE_MIN = -9;
    /** Meter change for declaring war, and for walking out of an alliance. */
    public static final int DECLARE_WAR = -40, BREAK_ALLIANCE = -25;
    /** Meter change for making peace and for forming an alliance. */
    public static final int MAKE_PEACE = 10, FORM_ALLIANCE = 5;
    /** A stance can't change again for one in-game day after it last changed, so it can't be flipped for gain. */
    public static final long STANCE_COOLDOWN_TICKS = 24000;

    /** The most one gift can raise the meter, and how fast repeat gifts in a day lose effect (halved each time). */
    public static final int GIFT_MAX = 10;

    public static int clamp(int value) {
        return Math.max(MIN, Math.min(MAX, value));
    }

    /**
     * How much a gift raises the meter. {@code worth} is the caller's own scale (1 for a token gift, more for food
     * or rare items), capped at {@link #GIFT_MAX}; each earlier gift the same day halves it, to a minimum of 0.
     */
    public static int giftDelta(int worth, int giftsToday) {
        int base = Math.max(1, Math.min(GIFT_MAX, worth));
        int halvings = Math.min(giftsToday, 30);
        return base >> halvings;
    }

    // ---- loyalty -------------------------------------------------------------------------------------------

    /** Loyalty of one member to their team, 0 to 100. New members start at {@link #LOYALTY_START}. */
    public static final int LOYALTY_MIN = 0, LOYALTY_MAX = 100, LOYALTY_START = 50;

    public enum Loyalty {
        DEFECTING("Ready to leave"), RESTLESS("Restless"), CONTENT("Content"), DEVOTED("Devoted");

        public final String displayName;

        Loyalty(String displayName) { this.displayName = displayName; }
    }

    public static Loyalty loyaltyBand(int value) {
        if (value <= 10) return Loyalty.DEFECTING;
        if (value < 35) return Loyalty.RESTLESS;
        if (value < 75) return Loyalty.CONTENT;
        return Loyalty.DEVOTED;
    }

    public static int clampLoyalty(int value) {
        return Math.max(LOYALTY_MIN, Math.min(LOYALTY_MAX, value));
    }
}
