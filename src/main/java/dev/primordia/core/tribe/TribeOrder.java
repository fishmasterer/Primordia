package dev.primordia.core.tribe;

import java.util.Locale;

/**
 * The tribe order, given by sneak-using the Bone Whistle (Tribe spec, "Orders through the Bone Whistle"). Plain use of
 * the whistle still orders the pack, so creature-stage behaviour is unchanged.
 */
public enum TribeOrder {
    /** Members do their role (the default). */
    WORK("Work", "members do their roles"),
    /** Every member within {@link TribeWorkRules#RALLY_RANGE} follows the chief and attacks what the chief attacks. */
    RALLY("Rally", "members follow you and fight beside you"),
    /** Every member goes to the Totem and fights anything hostile in the claim. */
    DEFEND("Defend", "members hold the Totem");

    private final String title, hint;

    TribeOrder(String title, String hint) {
        this.title = title;
        this.hint = hint;
    }

    public String title() { return title; }

    public String hint() { return hint; }

    public TribeOrder next() { return values()[(ordinal() + 1) % values().length]; }

    public static TribeOrder parse(String s) {
        if (s != null) for (TribeOrder o : values()) if (o.name().equalsIgnoreCase(s)) return o;
        return WORK;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }
}
