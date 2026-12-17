package dev.primordia.core.civ.rival;

/** How a town came to hold a rival city (win-routes 2.4, 3.7 and 4.6; research 8's mop-up). */
public enum HeldKind {
    PARTNER("Partner", "won by trade", "coin"),
    KINDRED("Befriended", "won by influence", "lantern"),
    OCCUPIED("Occupied", "won by force", "blade"),
    JOINED("Joined", "joined when its neighbours did", "banner"),
    /** A city the town founded itself with a Charter (research 12): never on the Atlas, never counted toward the cap. */
    CHARTERED("Chartered", "founded by charter", "crown");

    public final String displayName, how, emblem;

    HeldKind(String displayName, String how, String emblem) {
        this.displayName = displayName;
        this.how = how;
        this.emblem = emblem;
    }

    /** The kind for a saved or sent id ("kindred"), if any. */
    public static java.util.Optional<HeldKind> byId(String id) {
        for (HeldKind k : values()) if (k.name().equalsIgnoreCase(id)) return java.util.Optional.of(k);
        return java.util.Optional.empty();
    }
}
