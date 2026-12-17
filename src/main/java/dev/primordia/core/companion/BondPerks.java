package dev.primordia.core.companion;

import dev.primordia.core.companion.Bond.Tier;

/**
 * What each bond tier unlocks in a fight (combat-allies-reputation plan, A4), on top of the stats the bond gives.
 * Familiar: follow up on your hit on an open target. Trusted: cover you when a heavy move hits you. Loyal: stand
 * over you when a hit would kill you, once per in-game day. Devoted: its signature move recharges faster. Pure rules.
 */
public final class BondPerks {
    private BondPerks() {}

    /** Follow up: one hit of its own, at most this often (4 s), from this close. */
    public static final int FOLLOW_UP_COOLDOWN_TICKS = 80;
    public static final double FOLLOW_UP_RANGE = 6;
    /** Cover: draws the attacker's attention this long (3 s), from this close. */
    public static final int COVER_TICKS = 60;
    public static final double COVER_RANGE = 16;
    /** Stands over you: from this close, and it gets you up after this long (10 s) if it is still standing. */
    public static final double STAND_OVER_RANGE = 16;
    public static final int STAND_OVER_REVIVE_TICKS = 200;
    /** A Devoted ally's signature move recharges in 6 s. */
    public static final int DEVOTED_COOLDOWN_TICKS = 120;

    public static boolean followsUp(Tier t) { return t.ordinal() >= Tier.FAMILIAR.ordinal(); }

    public static boolean covers(Tier t) { return t.ordinal() >= Tier.TRUSTED.ordinal(); }

    public static boolean standsOver(Tier t) { return t.ordinal() >= Tier.LOYAL.ordinal(); }

    /** Ticks between signature moves at this tier. */
    public static int signatureCooldown(Tier t) {
        return t == Tier.DEVOTED ? DEVOTED_COOLDOWN_TICKS : SignatureMoves.COOLDOWN_TICKS;
    }

    /** Whether "stands over you" is still unused today: it was last used on {@code lastDay} (-1: never). */
    public static boolean standOverReady(long lastDay, long today) {
        return lastDay < today;
    }

    /** One line per tier for the Pack page: what it unlocks in a fight. */
    public static String describe(Tier t) {
        return switch (t) {
            case WARY -> "Nothing yet";
            case FAMILIAR -> "Follows up when you hit an open target";
            case TRUSTED -> "Covers you when a heavy move hits you";
            case LOYAL -> "Stands over you if a hit would kill you (once a day)";
            case DEVOTED -> "Its signature move recharges in 6 s";
        };
    }
}
