package dev.primordia.core.tidepool;

/**
 * The zoom-out test: the drawn seabed (never a block) is as many times too big for a small Spawnling as a full-grown one is bigger
 * than it, and eases down to its own size as it grows, while the view widens. So growing looks like the world shrinking. Fewer pieces
 * are drawn while they are big, or they would stand in each other; the rest come up among them as the first ones shrink.
 */
public final class SeaZoom {
    private SeaZoom() {}

    /** The groups pieces come and go in. */
    public static final int RANKS = 8;

    /** How many times its own size the seabed is drawn, for a growth step that may be on its way to the next (as {@link PoolSenses#widen} eases it). */
    public static double scale(double shown) {
        double s = Math.clamp(shown, 0, TidePoolRules.STEPS);
        int lo = Math.min(TidePoolRules.STEPS - 1, (int) s);
        double t = s - lo, eased = t * t * (3 - 2 * t);
        double tall = TidePoolRules.height(lo) + (TidePoolRules.height(lo + 1) - TidePoolRules.height(lo)) * eased;
        return TidePoolRules.height(TidePoolRules.STEPS) / tall;
    }

    /** The share of the pieces that is drawn at this scale, 0 to 1. */
    public static double share(double scale) {
        return Math.min(1, Math.pow(Math.max(1, scale), -1.5));
    }

    /** How much of its size a piece of this rank has then, 0 (not there) to 1. The shader reckons the same. */
    public static double grown(double share, int rank) {
        return Math.clamp((share - rank / (double) RANKS) * RANKS, 0, 1);
    }

    /** Which group a tuft is in: always the same for the same tuft. */
    public static int rank(SeaFlora.Tuft t) {
        double turn = t.phase() / (Math.PI * 2) * 97.3;
        return (int) ((turn - Math.floor(turn)) * RANKS) & RANKS - 1;
    }
}
