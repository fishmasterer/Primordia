package dev.primordia.core.companion;

/**
 * Fighting in a small room (boarding design 5.3): what the walls change. It holds only in the rooms of a ship that is
 * being boarded, and nowhere else: every rule takes whether the fight is in one. The moves, the glints and the two who may
 * strike at someone at once ({@link SignatureMoves#ATTACK_SLOTS}) are the usual ones. Pure.
 */
public final class CloseRules {
    private CloseRules() {}

    /** Someone knocked back at least this hard into a wall this near is staggered for so long... */
    public static final double KNOCK = 0.5, WALL_REACH = 1.2;
    public static final int WALL_STAGGER_TICKS = 10;
    /** ...and not again within this, so nobody is held against a wall. */
    public static final int WALL_EVERY_TICKS = 60;

    /** Whether a move that strikes all round reaches someone: through no wall, in a small room. */
    public static boolean reaches(boolean close, boolean sees) {
        return !close || sees;
    }

    /** Whether a knock into a wall staggers. {@code since}: ticks since the last one that did. */
    public static boolean staggers(boolean close, double knock, boolean wall, long since) {
        return close && wall && knock >= KNOCK && since >= WALL_EVERY_TICKS;
    }

    /** What a dash costs that a wall cuts short: the share of its blocks it went, and never under half. */
    public static double dashCost(boolean close, double cost, double blocks, double free) {
        if (!close || blocks <= 0) return cost;
        return cost * Math.max(0.5, Math.min(1, free / blocks));
    }
}
