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
        return this != TRADE && this != ROUTE && this != GIFT && this != HOME;
    }

    /** Whether its work goes on with nobody near, so the place is kept loaded while a member of the town is on. */
    public boolean worksAlone() {
        return this == SWAY || this == WELL;
    }

    public static Optional<Errand> byId(String id) {
        for (Errand e : values()) if (e.id.equals(id)) return Optional.of(e);
        return Optional.empty();
    }
}
