package dev.primordia.core.tribe;

/**
 * The crossbeam on top of a founded Totem that its tribe's name is cut into, in sixteenths of a block. It grows with the name up to
 * {@link #MOST}; the letters of a longer name are smaller.
 */
public final class NameBeam {
    private NameBeam() {}

    /** The beam's height, half its depth, and the least and the most it is wide without its wings. */
    public static final double HIGH = 12, DEEP = 6.1, LEAST = 60, MOST = 76;
    /** How large a dot of the letters is, and the wood left free at the two ends together. */
    private static final double DOT = 0.8, FREE = 14;
    /** The wings: how far out each step starts, how high over the beam's foot, and how tall it is. */
    public static final double[][] WINGS = {{0, 2, 13}, {5, 6, 13}, {10, 11, 12}};
    public static final double WING = 5;

    /** How wide the beam is for a name {@code text} dots long. */
    public static double wide(double text) { return Math.clamp(text * DOT + FREE, LEAST, MOST); }

    /** How large a dot of a name {@code text} dots long is. */
    public static double dot(double text) { return text <= 0 ? DOT : Math.min(DOT, (MOST - FREE) / text); }

    /** How high the beam's foot is over the ground: on the bare pole's crown, or on the uppermost of the heads won. */
    public static double foot(int heads) { return heads > 0 ? 32 + 16 * heads : 31; }

    /** The same over the {@code n} small heads round the pole's top, where whole ones have no room. */
    public static double footOverSmall(int n) { return 31 + 3 * n; }

    /** How far the beam reaches from its middle with its wings, in blocks. */
    public static double reach() { return (MOST / 2 + WINGS[WINGS.length - 1][0] + WING) / 16; }
}
