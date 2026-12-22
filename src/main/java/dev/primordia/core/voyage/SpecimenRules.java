package dev.primordia.core.voyage;

import java.util.Collection;

/**
 * Specimens: creatures the Lift beam has brought aboard. Each takes up part of the bay, by its size, until it is set
 * down again. Pure; the game side is {@code neoforge.voyage.Specimens}.
 */
public final class SpecimenRules {
    private SpecimenRules() {}

    /** The Lift beam reaches this far under the ship. */
    public static final double REACH = 24;
    /** It picks up what is this close to straight under the ship. */
    public static final double COLUMN = 3;
    /** How fast a lifted thing rises, in blocks a tick. */
    public static final double RISE = 0.45;

    public static final int SMALL = 3, MIDDLE = 6, LARGE = 9;

    /** The bay slots a creature takes, by the longer of its width and height in blocks: a chicken 3, a cow 6, a ravager 9. */
    public static int slots(double width, double height) {
        double size = Math.max(width, height);
        return size <= 1 ? SMALL : size <= 2 ? MIDDLE : LARGE;
    }

    public static int used(Collection<Integer> specimens) {
        return specimens.stream().mapToInt(Integer::intValue).sum();
    }

    /**
     * The bay slots left for items once the specimens have theirs.
     *
     * @param pens slots of specimen pens, which fill first and hold no items
     */
    public static int itemSlots(int cargo, int pens, int used) {
        return Math.max(0, cargo - Math.max(0, used - pens));
    }

    /**
     * Whether a creature fits: it needs room next to the specimens and the stacks already aboard.
     *
     * @param cargo  the bay's slots
     * @param pens   slots of specimen pens
     * @param used   slots the specimens take
     * @param stacks slots that hold items
     */
    public static boolean fits(int cargo, int pens, int used, int stacks, int slots) {
        return used + slots <= cargo + pens && Math.max(0, used + slots - pens) + stacks <= cargo;
    }
}
