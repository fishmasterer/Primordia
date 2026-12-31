package dev.primordia.core.civ;

/**
 * Cheer was a second currency until December 2026: citizens dropped it when you helped them, and ringing the bell spent
 * it. A town has one money now, as in Spore. What is left here is what an old world's Cheer is worth, and the thanks
 * citizens still show.
 */
public final class CheerRules {
    private CheerRules() {}

    /** What one old Cheer is worth, once, in the town's fund. */
    public static final int MONEY = 70;
    /** What each town level asked in Cheer while it was spent, level 1 first. */
    private static final int[] ASKED = {0, 10, 25, 45, 70};

    /** The Crier: while it plays in the square, members this near are thanked every so many ticks, once per town however many play. */
    public static final int CRIER_REACH = 16, CRIER_TICKS = 2_400;

    /** What a town's old Cheer pays: only as much as its levels to come would still have asked for. */
    public static int worth(long banked, int level) {
        long asked = 0;
        for (int l = Math.max(0, level); l < ASKED.length; l++) asked += ASKED[l];
        return CivTuning.money(Math.max(0, Math.min(banked, asked)) * MONEY);
    }
}
