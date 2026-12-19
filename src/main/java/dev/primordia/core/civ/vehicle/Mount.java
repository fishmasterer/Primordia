package dev.primordia.core.civ.vehicle;

/**
 * Where a part sits on a chassis (vehicle-design-review.md 3.1). Each part fits only some mounts and each mount holds
 * a fixed number of parts, so where a part goes is a choice that matters: a ram only fits the front, a catapult takes
 * deck room that crates could use, and a boat's mast carries either a sail or a banner, and its sides either oars or
 * plating. Plating on the front shields the crew at a gate; on the sides, from wall archers.
 */
public enum Mount {
    /** Wheels or legs, under a land chassis. */
    UNDER("under", "Under"),
    FRONT("front", "Front"),
    DECK("deck", "Deck"),
    SIDES("sides", "Sides"),
    MAST("mast", "Mast"),
    REAR("rear", "Rear");

    public final String id, title;

    Mount(String id, String title) {
        this.id = id;
        this.title = title;
    }

    /** How many parts this mount holds on a chassis: a heavy deck holds two, every other mount one, and a boat has nothing under it. */
    public int room(VehiclePart chassis) {
        if (this == UNDER) return chassis.domain == VehiclePart.Domain.LAND ? 1 : 0;
        if (this == MAST && chassis.domain == VehiclePart.Domain.AIR) return 0; // the lift bag is where a mast would stand
        if (this == DECK) return chassis.heavy() ? 2 : 1;
        return 1;
    }

    public static java.util.Optional<Mount> byId(String id) {
        for (Mount m : values()) if (m.id.equals(id)) return java.util.Optional.of(m);
        return java.util.Optional.empty();
    }
}
