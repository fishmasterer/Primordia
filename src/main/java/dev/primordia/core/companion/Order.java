package dev.primordia.core.companion;

import java.util.Locale;

/** What a companion is told to do with the Bone Whistle. Right-click cycles through them in this order. */
public enum Order {
    /** Stay close and defend the owner (the default). */
    FOLLOW,
    /** Sit and don't move until told otherwise. */
    STAY,
    /** Follow, and also attack hostile mobs nearby without waiting for the owner. */
    HUNT;

    public Order next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static Order parse(String s) {
        for (Order o : values()) if (o.id().equals(s)) return o;
        return FOLLOW;
    }
}
