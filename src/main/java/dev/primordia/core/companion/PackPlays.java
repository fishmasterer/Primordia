package dev.primordia.core.companion;

import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.companion.PackPlaces.Place;
import dev.primordia.core.companion.SignatureMoves.Signature;

/**
 * How a pack fights an alpha, a giant or an apex together: which signature moves it saves, what each is saved for, and
 * the owner's three fight commands. Making room for a wide move is {@link PackAnswers}'. Pure rules; {@code PackPlan}
 * looks at the fight and {@code AllyMoves} asks before each signature.
 */
public final class PackPlays {
    private PackPlays() {}

    /** What the owner has told the pack to do in this fight. It lasts until another, or until the fight is over. */
    public enum Command {
        NONE,
        /** Everyone on one target. */
        FOCUS,
        /** No places, no falling back, and every signature now. */
        ALL_IN,
        /** Back to the owner, and only what comes at them there. */
        FALL_BACK;

        public static Command of(int ordinal) { return ordinal >= 0 && ordinal < values().length ? values()[ordinal] : NONE; }
    }

    /** No signature is saved for longer than this: 20 s from when it could first have been used. */
    public static final int SAVE_TICKS = 400;
    /** Hold the line: the boss turning to an owner below this share of their health calls for Stand guard. */
    public static final double OWNER_LOW = 0.5;
    /** Tip the stagger: from this share of the bar on, Roar and Charge wait until together they fill the rest. */
    public static final double TIP_FROM = 0.6;
    /** Pin and turn: Pin waits for the owner to be this close to the boss, edge to edge, blocks. */
    public static final double PIN_OWNER_RANGE = 6;
    /** Fall back: it still fights what comes this close to the owner, edge to edge, blocks. */
    public static final double DEFEND_RANGE = 4;
    /** A command, and the wheel without a whistle, end this long after the last sign of a fight (5 s). */
    public static final int FIGHT_OVER_TICKS = 100;

    /**
     * The fight as one companion sees it now.
     *
     * @param opening    the boss lies open for long ({@link #opening})
     * @param between    the boss is between moves
     * @param stagger    how full its stagger bar is, 0 to 1
     * @param tips       how much of the bar the pack's Roars and Charges could add now, those under way included
     * @param line       the boss has turned to someone who needs a Stand guard ({@link #needsGuard})
     * @param ownerNear  the owner is within {@link #PIN_OWNER_RANGE} of the boss
     */
    public record Fight(Command command, boolean opening, boolean between, double stagger, double tips, boolean line, boolean ownerNear) {}

    /** Whether a signature that could be used now is saved for later. {@code saved} is how long it has been already, ticks. */
    public static boolean saves(Signature s, boolean runner, Fight f, long saved) {
        if (f.command == Command.ALL_IN || saved >= SAVE_TICKS) return false;
        return switch (s) {
            case STAND_GUARD -> !f.line;
            case ROAR, CHARGE -> f.stagger >= TIP_FROM && f.stagger + f.tips < 1;
            case MAUL -> !f.opening;
            case PIN -> !(f.ownerNear && f.between);
            case NIP -> runner; // for whoever falls: PackPlan sends it in then
            default -> false;
        };
    }

    /**
     * Punish together: whether the boss is open long enough for the whole pack to leave its places. Staggered always is;
     * spent is when the rest is longer than any one white move's own, so after a parry, a chain or a red move.
     */
    public static boolean opening(Phase phase, int length) {
        return phase == Phase.STUNNED || phase == Phase.RECOVERY && length > MoveRules.Weight.HEAVY.recovery;
    }

    /** What this signature adds to a stagger bar, as a share of it. */
    public static double tips(Signature s) {
        return switch (s) {
            case ROAR -> StaggerRules.ROAR_SHARE;
            case CHARGE -> SignatureMoves.CHARGE_STAGGER_SHARE;
            default -> 0;
        };
    }

    /** Hold the line: a companion the boss has turned to that can't take it (its place, and whether it is falling back). */
    public static boolean needsGuard(Place place, boolean fallingBack) {
        return fallingBack || place == Place.RANGE || place == Place.FAR;
    }

    public static boolean ownerNeedsGuard(double healthShare) { return healthShare < OWNER_LOW; }
}
