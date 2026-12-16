package dev.primordia.core.civ.war;

import dev.primordia.core.civ.CitySize;

/**
 * The siege's meters (civilization-win-routes.md 4.3 and 4.4), the same for a siege on a rival city and a raid on
 * yours. Times are in ticks. Pure: each tick the mod side reports who stands where and these rules move the meters.
 */
public final class SiegeRules {
    private SiegeRules() {}

    public static final int SECOND = 20, MINUTE = 60 * SECOND;

    // ---- the gate -------------------------------------------------------------------------------------------------

    /** Ticks for attackers on foot at a gate to fill its meter: 2 minutes for a palisade, 4 for stone, however many. */
    public static int gateOnFoot(boolean stone) {
        return (stone ? 4 : 2) * MINUTE;
    }

    /** With a ram at the gate: 30 s for a palisade, 60 for stone (the vehicles' SiegeHooks give the same rate). */
    public static int gateWithRam(boolean stone) {
        return (stone ? 60 : 30) * SECOND;
    }

    /** Holding the winch inside the gate opens it in 10 s. */
    public static final int WINCH = 10 * SECOND;

    /**
     * One tick at a gate: the meter (0 to 1) rises at the faster of foot and ram while attackers work it; it doesn't
     * fall back (walls and gates never break, but nor does progress on them).
     */
    public static double gateTick(double meter, boolean stone, boolean attackersAtGate, boolean ram) {
        if (!attackersAtGate && !ram) return meter;
        int ticks = ram ? gateWithRam(stone) : gateOnFoot(stone);
        return Math.min(1, meter + 1.0 / ticks);
    }

    // ---- the square -------------------------------------------------------------------------------------------------

    /** Ticks of clean holding a siege needs: 3 minutes for a village, 4 for a town, 5 for a city (4.4). */
    public static int hold(CitySize size) {
        return switch (size) {
            case VILLAGE -> 3 * MINUTE;
            case TOWN -> 4 * MINUTE;
            case CITY -> 5 * MINUTE;
        };
    }

    /** A large body fills the meter this much faster (4.4, section 9.2). More attackers don't. */
    public static final double LARGE_BODY = 1.5;

    /**
     * One tick of the siege meter: fills while an attacker stands in the square and no defender does; pauses while a
     * defender is there; drains at twice the fill rate when no attacker is, unless a crewed catapult sees the square.
     */
    public static double meterTick(double meter, CitySize size, boolean attackerInSquare, boolean defenderInSquare,
                                   boolean largeBody, boolean catapultWatching) {
        double rate = 1.0 / hold(size);
        if (attackerInSquare && !defenderInSquare) return Math.min(1, meter + rate * (largeBody ? LARGE_BODY : 1));
        if (attackerInSquare) return meter;
        if (catapultWatching) return meter;
        return Math.max(0, meter - 2 * rate);
    }

    /** What the defence does as the meter passes its marks (4.5 steps 5 and 6). */
    public enum Beat { NONE, RALLY, CAPTAIN }

    public static Beat beat(double before, double after) {
        if (before < 1 && after >= 1) return Beat.CAPTAIN;
        if (before < 0.5 && after >= 0.5) return Beat.RALLY;
        return Beat.NONE;
    }

    /** The chief yields at a quarter health; then the bell rope is held 5 s. */
    public static final double CHIEF_YIELDS = 0.25;
    public static final int BELL_HOLD = 5 * SECOND;

    // ---- the night --------------------------------------------------------------------------------------------------

    /** If dawn comes first: half the meter is kept for the next night if the War Banner still stands, else nothing. */
    public static double kept(double meter, boolean bannerStands) {
        return bannerStands ? meter / 2 : 0;
    }

    /** A War Banner must stand this close to the gate (4.1). */
    public static final int BANNER_RANGE = 64;

    /** Relation changes on declaring: with the city, with every other rival, and its enemies' gain with you (4.1). */
    public static final int DECLARE_CITY = -40, DECLARE_OTHERS = -10, DECLARE_ENEMIES = 15;

    /** The share of a city's stockpile the winner takes, the same share a lost raid costs (4.6, section 9.4). */
    public static final double LOOT = 0.2;

    public static long loot(long stock, boolean hermit) {
        return hermit ? 0 : (long) Math.floor(stock * LOOT);
    }

    /** Online days after any siege during which other cities send the besieger no visitors (4.6). */
    public static final int NO_VISITORS_DAYS = 3;
    /** Loyalty an Occupied city joins at (4.6). */
    public static final int OCCUPIED_JOINS_AT = 50;
}
