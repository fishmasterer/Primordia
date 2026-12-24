package dev.primordia.core.companion;

/**
 * Saddlebags (Palworld audit, idea 4): a chest on a strong pack creature, as on a donkey. Its Hauler field skill then
 * puts what it picks up into the bags.
 *
 * <p>Balance: 9 slots at two Hauler pips and 15 at three, the donkey's own numbers. At most {@link #MAX_WORN} pack
 * creatures wear bags at once, so a pack carries 45 slots at most. The bags drop where the creature faints, and it must
 * be emptied before it goes into Storage.
 */
public final class Saddlebags {
    private Saddlebags() {}

    /** Hauler pips needed to wear bags, and the pips for the bigger bags. */
    public static final int PIPS = 2, STRONG_PIPS = 3;
    /** Slots at two pips and at three (a donkey's chest holds 15). */
    public static final int SLOTS = 9, SLOTS_STRONG = 15;
    /** Pack creatures of one owner that may wear bags at once. */
    public static final int MAX_WORN = 3;

    /** Slots the bags hold for a creature with this many Hauler pips; 0 when it is too weak to wear them. */
    public static int slots(int haulerPips) {
        return haulerPips >= STRONG_PIPS ? SLOTS_STRONG : haulerPips >= PIPS ? SLOTS : 0;
    }

    /** Whether a creature with these pips may take bags while its owner's pack already has {@code worn} on. */
    public static boolean mayWear(int haulerPips, int worn) {
        return slots(haulerPips) > 0 && worn < MAX_WORN;
    }
}
