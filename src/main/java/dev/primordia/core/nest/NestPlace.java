package dev.primordia.core.nest;

import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.dwell.Elements;

/**
 * Where a Nest stands and what follows from it (docs/nest.md, "A home in any layer"). A Nest is one on land, a Reef Nest
 * on the seabed ({@link Dwelling#WATER}) or a Den in the rock ({@link Dwelling#UNDERGROUND}). It is read from the blocks
 * round the Nest, never chosen and never saved, so building or digging round one can change it. Pure.
 */
public final class NestPlace {
    private NestPlace() {}

    /** Blocks of water from a Reef Nest up, its own among them. In less it is a Nest on land with wet feet. */
    public static final int REEF_DEPTH = 4;
    /** Solid blocks over a Den, there and a little way out on each side: a roof of planks is no cave. */
    public static final int DEN_ROCK = 4;
    /** How far out the rock over a Den is looked at. */
    public static final int DEN_SIDES = 4;
    /** A Reef Nest keeps this far from an ocean monument. */
    public static final int MONUMENT = 96;
    /** Light at a Den from which everyone there can see to work. */
    public static final int LIT = Elements.DARK_BELOW;
    /** How fast one works that can't see what it does. */
    public static final double IN_THE_DARK = 0.5;

    /**
     * The layer a Nest is in.
     *
     * @param water blocks of water from the Nest up, one on another
     * @param sky   whether any daylight reaches it
     * @param rock  the fewest solid blocks over it and the ground beside it
     */
    public static Dwelling of(int water, boolean sky, int rock) {
        if (water >= REEF_DEPTH) return Dwelling.WATER;
        return !sky && rock >= DEN_ROCK ? Dwelling.UNDERGROUND : Dwelling.LAND;
    }

    /** Why no Nest may stand here, as a lang key under {@code primordia.msg.}, or "" if one may. */
    public static String refusal(Dwelling place, boolean monumentNear, boolean deepDark) {
        if (place == Dwelling.WATER && monumentNear) return "entity.nest_block.near_monument";
        if (place == Dwelling.UNDERGROUND && deepDark) return "entity.nest_block.deep_dark";
        return "";
    }

    /** How fast one with this sight works at a Nest: in a Den with no light only who sees in the dark works as elsewhere. */
    public static double speed(Dwelling place, boolean seesInDark, int light) {
        return place == Dwelling.UNDERGROUND && !seesInDark && light < LIT ? IN_THE_DARK : 1;
    }
}
