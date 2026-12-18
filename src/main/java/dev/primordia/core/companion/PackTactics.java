package dev.primordia.core.companion;

/**
 * How creatures fight as more than one body: a badly hurt companion falls back to its owner, a second attacker
 * goes round to the target's rear instead of crowding its front, and wildlife that is losing breaks away once.
 * Pure rules; the goals are {@code RetreatGoal} and {@code WindupMeleeGoal}.
 */
public final class PackTactics {
    private PackTactics() {}

    // ---- falling back ---------------------------------------------------------------------------------------

    /** A companion falls back below this share of its health and rejoins the fight above the second. */
    public static final double RETREAT_AT = 0.25, RETURN_AT = 0.5;
    /** It falls back for this long at most, then won't again for the same time: it never sits out a long fight. */
    public static final int RETREAT_TICKS = 30 * 20;
    /** It comes back to within this of its owner. */
    public static final double RETREAT_TO = 3;

    /**
     * Whether a companion in a fight should be falling back now. One told to Hunt fights to the end, and so does
     * one told to Stay or living at the Nest (it has nowhere to fall back to).
     *
     * @param retreating whether it already is (it keeps on until it is back above {@link #RETURN_AT})
     */
    public static boolean fallsBack(double healthShare, Order order, boolean retreating) {
        if (order != Order.FOLLOW) return false;
        return healthShare < (retreating ? RETURN_AT : RETREAT_AT);
    }

    // ---- going round ----------------------------------------------------------------------------------------

    /** A flanker circles this far behind its target, and gives up circling after this long. */
    public static final double FLANK_DISTANCE = 2.0;
    public static final int FLANK_TICKS = 4 * 20;

    /**
     * Whether this attacker goes round the back: someone else already has the target's attention, and it is
     * still in front of it.
     *
     * @param othersOnTarget how many allies (the owner included) are already on the same target, ahead of it
     */
    public static boolean goesRound(int othersOnTarget, MoveRules.Zone from, int flankedTicks) {
        return othersOnTarget > 0 && from == MoveRules.Zone.FRONT && flankedTicks < FLANK_TICKS;
    }

    /**
     * The spot behind a target facing {@code yawDeg} (Minecraft yaw: 0 = +z, 90 = -x), {@code distance} from its
     * middle.
     *
     * @return {x, z}
     */
    public static double[] behind(double x, double z, double yawDeg, double distance) {
        double rad = Math.toRadians(yawDeg);
        return new double[] {x + Math.sin(rad) * distance, z - Math.cos(rad) * distance};
    }

    // ---- wildlife breaking away -----------------------------------------------------------------------------

    /** Free wildlife breaks away below this share of its health, runs this long, and does so once in this time. */
    public static final double ROUT_AT = 0.25;
    public static final int ROUT_TICKS = 8 * 20, ROUT_GAP_TICKS = 60 * 20;

    /**
     * Whether a wild creature that has just been hurt breaks away from the fight. Alphas, young and anything
     * standing its ground (at its nest, for its young) never do, and one that has already run once lately fights
     * on: cornered, it has nothing left but to fight.
     */
    public static boolean breaksAway(double healthShare, boolean standsGround, long sinceLastRout) {
        return !standsGround && healthShare > 0 && healthShare < ROUT_AT && sinceLastRout >= ROUT_GAP_TICKS;
    }
}
