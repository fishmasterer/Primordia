package dev.primordia.core.civ.vehicle;

import dev.primordia.core.civ.vehicle.FrameStats.Purpose;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/** Where a crew can be sent with its vehicle, and what for. */
public enum Errand {
    /** To a place pointed at, to park there. */
    MOVE("move", false),
    /** At a foe pointed at. */
    ATTACK("attack", false),
    ATTACK_CITY("attack_city", true, Purpose.MILITARY),
    DEFEND("defend", true, Purpose.MILITARY),
    SWAY("sway", true, Purpose.MISSIONARY),
    TRADE("trade", true, Purpose.TRADER),
    ROUTE("route", true, Purpose.TRADER),
    GIFT("gift", true, Purpose.TRADER),
    WELL("well", false, Purpose.HARVESTER),
    /** Home with what it loaded at a wellspring, and back there for more. No whistle gives this order. */
    HAUL("haul", false, Purpose.HARVESTER),
    SWAY_WELL("sway_well", false, Purpose.MISSIONARY),
    BUY_WELL("buy_well", false, Purpose.TRADER),
    BRIBE_WELL("bribe_well", false, Purpose.TRADER),
    /** Back and forth between a loading post that fills its hold and one that empties it. */
    LOOP("loop", false),
    /** Between a colony's vents and its Outpost block, or out to meet a raid there. No whistle gives this order. */
    COLONY("colony", false),
    HOME("home", false);

    public final String id;
    /** Whether it is about a city. */
    public final boolean toCity;
    private final Set<Purpose> only;

    Errand(String id, boolean toCity, Purpose... only) {
        this.id = id;
        this.toCity = toCity;
        this.only = only.length == 0 ? EnumSet.allOf(Purpose.class) : EnumSet.of(only[0], only);
    }

    /** Whether a vehicle made for {@code purpose} can be sent on it. */
    public boolean suits(Purpose purpose) {
        return only.contains(purpose);
    }

    /** Whether the crew stays there until told otherwise. The others come home when they are done. */
    public boolean stays() {
        return this != TRADE && this != ROUTE && this != GIFT && this != HOME && this != HAUL && this != BUY_WELL && this != BRIBE_WELL;
    }

    /** Whether its work goes on with nobody near, so the place is kept loaded while a member of the town is on. */
    public boolean worksAlone() {
        return this == SWAY || this == WELL || this == LOOP || atCityWell();
    }

    /** Whether it is about a wellspring that a city holds. */
    public boolean atCityWell() {
        return this == SWAY_WELL || this == BUY_WELL || this == BRIBE_WELL;
    }

    /** Whether the whistle offers it. */
    public boolean ordered() {
        return this != HAUL && this != COLONY;
    }

    public static Optional<Errand> byId(String id) {
        for (Errand e : values()) if (e.id.equals(id)) return Optional.of(e);
        return Optional.empty();
    }
}
