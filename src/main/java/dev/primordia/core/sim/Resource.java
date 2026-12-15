package dev.primordia.core.sim;

import java.util.Optional;

/**
 * A shared resource a group stockpiles. DNA is not one of them: it stays per player.
 * The ids are what saves and commands use, so never rename one.
 */
public enum Resource {
    /** Eaten every day by every member; a surplus lets the group grow. */
    FOOD("food"),
    /** Wood, stone, bone: spent on building and on growing a camp into a village. */
    MATERIALS("materials"),
    /** Trade goods (Civilization); tribes gather a little from trinkets. */
    WEALTH("wealth"),
    /** Burnt by vehicles and ships (Civilization, Voyage). */
    FUEL("fuel");

    private final String id;

    Resource(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static Optional<Resource> byId(String id) {
        for (Resource r : values()) if (r.id.equals(id)) return Optional.of(r);
        return Optional.empty();
    }
}
