package dev.primordia.core.companion;

/**
 * A pack takes heart from its leader when it fights an apex: its blows count in full only while its owner has harmed
 * the apex a moment ago. Someone who stands back and lets the pack do it gets much less out of it. Pure rules;
 * {@code neoforge.entity.BossHeart} keeps the times.
 */
public final class PackHeart {
    private PackHeart() {}

    /** After its owner's blow or shot lands on the apex, a pack's blows count in full for this long (8 s). */
    public static final int LASTS_TICKS = 160;
    /** The share of a pack creature's blow an apex takes once that has run out. */
    public static final double FAINT = 0.4;
    /** With no blow from the owner or their pack for this long (30 s), the next one starts a fight afresh, in good heart. */
    public static final int FORGOTTEN_TICKS = 600;

    /** The share of a pack creature's blow an apex takes, this long after its owner last harmed it. */
    public static double share(long sinceOwnerStruck) {
        return sinceOwnerStruck <= LASTS_TICKS ? 1 : FAINT;
    }
}
