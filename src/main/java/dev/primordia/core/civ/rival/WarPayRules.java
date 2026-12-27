package dev.primordia.core.civ.rival;

/**
 * Money paid for peace: the side that is behind in a war pays the one ahead for a while after it ({@code docs/wars.md}). As in
 * Bannerlord a part of what the payer takes in each day, more the further behind it is. Ours: the sum is fixed at the peace and it
 * ends by itself.
 */
public final class WarPayRules {
    private WarPayRules() {}

    /** Dawns a payment runs. */
    public static final int DAYS = 25;
    /** Dawns a town may fail to pay before the truce of that peace is over. */
    public static final int MISSES = 2;
    /** How much of the share named is really asked. */
    public static final double RATE = 0.35;

    /**
     * The part of its daily income a side pays: nothing for the side ahead or level, 5 percent in an almost even war, then 5, 10 or 15 percent by how far behind it is.
     *
     * @param ours   the payer's score in the war ({@link WarRules#tally}), and {@code theirs} the other's
     */
    public static double share(double ours, double theirs) {
        double behind = theirs - ours;
        if (behind <= 0) return 0;
        if (behind <= WarRules.EVEN) return 0.05; // an almost even war: the one behind still pays, the least
        double third = (WarRules.MOST - WarRules.EVEN) / 3;
        return behind <= WarRules.EVEN + third ? 0.05 : behind <= WarRules.EVEN + 2 * third ? 0.10 : 0.15;
    }

    /** The sum a dawn, at least 1 when anything is owed at all. */
    public static int daily(int income, double share) {
        if (share <= 0 || income <= 0) return 0;
        return Math.max(1, (int) Math.round(income * share * RATE));
    }

    /** Whether a town that has missed so often has lost the truce. */
    public static boolean broken(WarPayment p) {
        return p.missed() >= MISSES;
    }
}
