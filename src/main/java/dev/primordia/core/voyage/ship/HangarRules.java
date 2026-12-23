package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.ShipRecord;

import java.util.Map;

/** How many ships a pilot may own, and what one is worth taken apart. */
public final class HangarRules {
    private HangarRules() {}

    /** The most ships a pilot of this rank may own, with the one that is out. */
    public static int slots(int rank) {
        return 3 + (rank >= 5 ? 1 : 0) + (rank >= 8 ? 1 : 0);
    }

    /** What scrapping a ship gives back: what it is worth less what it owes. */
    public static Map<String, Integer> scrap(ShipRecord r) {
        return ShipCost.refit(r.design(), ShipLayout.empty(r.design().name()), r.owed()).back();
    }
}
