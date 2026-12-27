package dev.primordia.core.dwell;

import dev.primordia.core.wild.spawn.Niche;

import java.util.Locale;

/**
 * Where a creature or a people is at home ({@code docs/dwellings.md}). It says where they belong, not where they are:
 * a land creature may dive and a water one may come ashore. Saved by {@link #id}; what has none saved lives on land.
 */
public enum Dwelling {
    LAND, WATER, UNDERGROUND, AIR;

    public String id() { return name().toLowerCase(Locale.ROOT); }

    /** The dwelling saved as {@code id}; land for none, or for one this version doesn't know. */
    public static Dwelling byId(String id) {
        for (Dwelling d : values()) if (d.id().equals(id)) return d;
        return LAND;
    }

    /** Where a wild creature of a niche is at home. */
    public static Dwelling of(Niche.Context context) {
        return switch (context) {
            case LAND -> LAND;
            case WATER, SURFACE -> WATER;
            case CAVE -> UNDERGROUND;
            case AIR -> AIR;
        };
    }

    /**
     * Whether a camp or a city of this dwelling is built on dry land, by the builders and movers that go by it. One that
     * isn't must never be put on land instead, or moved there as if it had been misplaced: a camp of the sea or the caves
     * has a builder of its own (docs/low-tribes.md), and a city of them keeps its record and waits, unplaced.
     */
    public boolean buildable() { return this == LAND; }
}
