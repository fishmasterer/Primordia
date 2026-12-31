package dev.primordia.core.voyage;

import dev.primordia.core.civ.Ending;

/** What the way a town ended its Civilization stage gives its Voyage (docs/city-moments.md). Ours, all of it. */
public final class EndingGifts {
    private EndingGifts() {}

    /** Lots a dawn that a city won one by one sends to the Launch Pad, one that a last act took, and an ally of a union. */
    public static final double ONE_BY_ONE = 1, LAST_ACT = 0.5, ALLY = 0.25;
    /** The same for each city of a town that finished before the game kept how. It is given nothing else. */
    public static final double BEFORE = 0.5;
    /** The most all of them send in a dawn, in lots. */
    public static final int MOST_LOTS = 6;
    /** How many of a pilot's first flights to another star an ally's ship comes along on, and for how long it stays at each stop. */
    public static final int FLIGHTS = 3, STAYS_SECONDS = 180;
    /** What the first empire a town meets thinks better of it for its union, and one led by an envoy a little more: the row is {@link EmpireDeeds#UNION_ENDED}. */
    public static final int WARMER = 20;
    /** After a last act this share of the Launch Pad's iron and obsidian comes back, once. */
    public static final double PAD_BACK = 0.5;

    /**
     * What one city sends at dawn, in items.
     * @param old    the town finished before the game kept how
     * @param held   it is the town's own, not an ally's
     * @param taken  a last act took it
     * @param ruined a last act by force took it, and it is not mended yet
     */
    public static int items(boolean old, boolean held, boolean taken, boolean ruined) {
        if (taken && ruined) return 0;
        return (int) Math.round(ColonyRules.LOT * (!held ? ALLY : old ? BEFORE : taken ? LAST_ACT : ONE_BY_ONE));
    }

    /** What still fits of a dawn's goods, with so many sent already and so many lying at the pad. */
    public static int fits(int items, int sent, int lying, int cap) { return Math.clamp(Math.min(MOST_LOTS * ColonyRules.LOT - sent, cap - lying), 0, items); }

    /** How many of so many pieces come back. */
    public static int back(int pieces) { return (int) (pieces * PAD_BACK); }

    /** Whether an ally's ship comes along: after a union, on a flight that is not the way home, while some are left. */
    public static boolean along(Ending how, int flown, boolean home) { return how == Ending.UNION && !home && flown < FLIGHTS; }
}
