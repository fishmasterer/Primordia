package dev.primordia.core.companion;

import java.util.Locale;

/** What a companion is told to do with the Bone Whistle. Right-click cycles through them in this order. */
public enum Order {
    /** Stay close and defend the owner (the default). */
    FOLLOW,
    /** Sit and don't move until told otherwise. */
    STAY,
    /** Follow, and also attack hostile mobs nearby without waiting for the owner. */
    HUNT,
    /**
     * Live at the owner's Nest: wander around it, guard it, and leave a pack slot free (Cobblemon's pasture and
     * Palworld's base, done with the whistle). Only a single creature is sent home, never the whole pack at once.
     */
    NEST;

    public Order next() {
        return values()[(ordinal() + 1) % values().length];
    }

    /** The next order for a whole group at once: follow, stay and hunt only, so one click never empties the pack. */
    public Order groupNext() {
        Order n = next();
        return n == NEST ? FOLLOW : n;
    }

    /** True if a creature with this order goes with its owner and takes a pack slot. */
    public boolean inPack() { return this != NEST; }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static Order parse(String s) {
        for (Order o : values()) if (o.id().equals(s)) return o;
        return FOLLOW;
    }
}
