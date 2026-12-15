package dev.primordia.core.claim;

/** Things a claim can allow or refuse. Members of the owner may always do all of them. */
public enum ClaimAction {
    /** Breaking blocks. */
    BREAK,
    /** Placing blocks. */
    PLACE,
    /** Using blocks that aren't containers: doors, buttons, levers, beds, the Nest. */
    USE,
    /** Opening chests, barrels, furnaces and anything else with an inventory. */
    OPEN_CONTAINERS,
    /** Hurting animals and creatures on the land (befriended ones included). */
    HURT_ANIMALS;

    public static java.util.Optional<ClaimAction> byName(String name) {
        for (ClaimAction a : values()) if (a.name().equalsIgnoreCase(name)) return java.util.Optional.of(a);
        return java.util.Optional.empty();
    }
}
