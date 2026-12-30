package dev.primordia.core.tribe;

import java.util.Locale;

/**
 * The tribe order, given by sneak-using the Bone Whistle (Tribe spec, "Orders through the Bone Whistle"). Plain use of
 * the whistle still orders the pack, so creature-stage behaviour is unchanged.
 */
public enum TribeOrder {
    /** Members do their role (the default). */
    WORK("Work", "members do their roles"),
    /**
     * Every member follows the chief and attacks what the chief attacks. A Charge ({@link TribeTactics}) is one rush, given on
     * the order wheel, that ends in this order.
     */
    FOLLOW("Follow", "members follow you and fight beside you"),
    /** Members stand in a line where the chief stands and looks; under the alarm drum, at the Totem. The town stage's words. */
    HOLD("Hold", "members stand in a line, facing the way you look");

    private final String title, hint;

    TribeOrder(String title, String hint) {
        this.title = title;
        this.hint = hint;
    }

    public String title() { return title; }

    public String hint() { return hint; }

    public TribeOrder next() { return values()[(ordinal() + 1) % values().length]; }

    public static TribeOrder parse(String s) {
        if ("RALLY".equalsIgnoreCase(s)) return FOLLOW; // see saved()
        if ("DEFEND".equalsIgnoreCase(s)) return HOLD;
        if (s != null) for (TribeOrder o : values()) if (o.name().equalsIgnoreCase(s)) return o;
        return WORK;
    }

    /** Its name in a save: the one it had when Follow was Rally and Hold was Defend, so saves go on reading and writing alike. */
    public String saved() {
        return switch (this) {
            case WORK -> "WORK";
            case FOLLOW -> "RALLY";
            case HOLD -> "DEFEND";
        };
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }
}
