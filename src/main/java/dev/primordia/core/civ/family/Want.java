package dev.primordia.core.civ.family;

import dev.primordia.core.civ.TownBuilding;

import java.util.Optional;
import java.util.stream.Stream;

/** What a family would like of its home. Each has three: something near, a street, and company. One that isn't met costs nothing. */
public enum Want {
    GARDEN(Kind.NEAR, TownBuilding.GARDEN),
    FOUNTAIN(Kind.NEAR, TownBuilding.FOUNTAIN),
    MARKET(Kind.NEAR, TownBuilding.MARKET),
    PLAYHOUSE(Kind.NEAR, TownBuilding.PLAYHOUSE),
    TEMPLE(Kind.NEAR, TownBuilding.TEMPLE),
    WORKS(Kind.NEAR, TownBuilding.WORKS),
    /** No Works and no Barracks beside the House. */
    QUIET(Kind.STREET, null),
    /** A Market or a Playhouse beside the House. */
    LIVELY(Kind.STREET, null),
    /** A creature the players befriended lives in the House. */
    FRIEND(Kind.COMPANY, null),
    /** A family of the same trade lives next door. */
    SAME_TRADE(Kind.COMPANY, null);

    public enum Kind { NEAR, STREET, COMPANY }

    public final Kind kind;
    /** The building a {@link Kind#NEAR} want asks for, else null. */
    public final TownBuilding building;

    Want(Kind kind, TownBuilding building) {
        this.kind = kind;
        this.building = building;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static Optional<Want> byId(String id) {
        return Stream.of(values()).filter(w -> w.id().equals(id)).findFirst();
    }

    /** Whether a home like this has it. */
    public boolean met(Street s) {
        return switch (this) {
            case QUIET -> !s.beside().contains(TownBuilding.WORKS) && !s.beside().contains(TownBuilding.BARRACKS);
            case LIVELY -> s.beside().contains(TownBuilding.MARKET) || s.beside().contains(TownBuilding.PLAYHOUSE);
            case FRIEND -> s.friend();
            case SAME_TRADE -> s.sameTrade();
            default -> s.near().contains(building);
        };
    }
}
