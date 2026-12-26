package dev.primordia.core.civ.rival;

import java.util.Optional;

/**
 * One of the three bars a town fills at a city it doesn't hold, each 0 to {@link RivalCityRules#JOIN}. They never add
 * up: each way of winning a city has its own, and a full one wins it in its own way. Force is filled by a won siege,
 * Sway by festivals, landmarks and visitors, Trade by deliveries, after which the city can be bought ({@link CityPrice}).
 * Players know them by the names of the routes: Force, Influence and Trade.
 */
public enum Bar {
    TRADE("Trade", HeldKind.PARTNER),
    SWAY("Influence", HeldKind.KINDRED),
    FORCE("Force", HeldKind.OCCUPIED);

    public final String displayName;
    /** How a city won by this bar is held. */
    public final HeldKind wins;

    Bar(String displayName, HeldKind wins) {
        this.displayName = displayName;
        this.wins = wins;
    }

    /** Its colour wherever it is drawn: its path's (docs/glossary.md). */
    public int colour() {
        return dev.primordia.core.lineage.Path.of(wins).colour;
    }

    /** The bar that wins a city this way; none for one that joined with its neighbours or was founded by charter. */
    public static Optional<Bar> of(HeldKind kind) {
        for (Bar b : values()) if (b.wins == kind) return Optional.of(b);
        return Optional.empty();
    }
}
