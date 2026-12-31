package dev.primordia.core.tribe;

import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.SquadTuning;

import java.util.ArrayList;
import java.util.List;

/**
 * A tribe's three fighting orders, Follow, Charge and Hold (docs/tribe-tools.md, "Orders in a fight"), the town stage's battles in
 * small: a charge breaks on a line that faces it, and a line is weak from the side and behind. What counts as the front and what a
 * blow from elsewhere does are the town's own numbers ({@link SquadRules}, {@link SquadTuning}). Rivals fight by the same rules.
 */
public final class TribeTactics {
    private TribeTactics() {}

    // ---- the charge -------------------------------------------------------------------------------------------------

    /** How fast they run in, how long a rush lasts at most, and how far they must have run for it to count. */
    public static final double PACE = 1.55, RUN_UP = 4;
    public static final int RUSH_TICKS = 120, REST = SquadRules.CHARGE_REST;
    /** How far from the chief they hear it, and how far off a foe may be. */
    public static final double HEARS = 32, SIGHT = 24;
    /** After the rush they go on fighting those they charged for this long. */
    public static final int FIGHT_ON = 400;
    /** A charge that lands stops its foe this long; one that breaks on a line stops whoever charged. */
    public static final int LANDS = 16, BREAKS = SquadRules.KNOCKED_DOWN;
    /** What a broken charge's blow still does. */
    public static final double BROKEN = 0.5;

    /** What the first blow of a charge does, by how good a hunter the body is (0.5 to 1.5): a fast, hard-hitting one charges better. */
    public static double chargeBlow(double skill) {
        return 1.5 + 0.5 * (clamp(skill) - 1);
    }

    // ---- the line ---------------------------------------------------------------------------------------------------

    /** Somebody in a line leaves its place only for a foe this close to it. */
    public static final double REACH = 3;
    /** How many stand side by side before a second row begins, and the blocks between rows. */
    public static final int ROW = 7;
    public static final double ROW_GAP = 1.8;
    /** A line looks one way for this long before it turns to a foe who has gone round it. */
    public static final int TURNS = 120;
    /** A rival's line stands no longer than this. */
    public static final int STANDS = 60 * 20;

    /** What reaches one who stands in a line, by how good a guard the body is and whether it has a shield: less from the front, more from elsewhere. */
    public static double heldTakes(boolean front, boolean shield, double skill) {
        if (!front) return SquadTuning.now().flank();
        return 1 - (shield ? KinBlows.SHIELD_FRONT : KinBlows.SHIELD_FRONT / 2) - 0.1 * (clamp(skill) - 1);
    }

    /** Whether something {@code dx}, {@code dz} from a body that faces {@code fx}, {@code fz} (of length 1) is before it. */
    public static boolean front(double fx, double fz, double dx, double dz) {
        double d = Math.hypot(dx, dz);
        return d < 1e-6 || (fx * dx + fz * dz) / d >= SquadRules.FRONT;
    }

    /** Blocks between two who stand shoulder to shoulder, the widest of them {@code wide}. */
    public static double gap(double wide) {
        return Math.max(1.25, wide + 0.3);
    }

    /** Where number {@code i} of {@code n} stands: blocks along the line from its middle, and behind its front. */
    public static double[] place(int i, int n, double gap) {
        int row = i / ROW, inRow = Math.min(ROW, n - row * ROW);
        return new double[] {(i % ROW - (inRow - 1) / 2.0) * gap, row * Math.max(ROW_GAP, gap)};
    }

    // ---- who goes for whom ------------------------------------------------------------------------------------------

    /**
     * Shares foes out: each of ours takes the nearest that doesn't have its share of us yet.
     *
     * @param off how far each of ours ({@code [i][]}) is from each foe ({@code [][j]})
     * @return the foe of each of ours, by its place in the list; -1 for all when there are none
     */
    public static int[] share(double[][] off) {
        int[] out = new int[off.length];
        if (off.length == 0) return out;
        int foes = off[0].length, most = foes == 0 ? 0 : (off.length + foes - 1) / foes;
        int[] taken = new int[foes];
        for (int i = 0; i < off.length; i++) {
            int best = -1;
            for (int j = 0; j < foes; j++) if (taken[j] < most && (best < 0 || off[i][j] < off[i][best])) best = j;
            out[i] = best;
            if (best >= 0) taken[best]++;
        }
        return out;
    }

    // ---- standing by each other -------------------------------------------------------------------------------------

    /** Kin this near one who is struck at work drop what they do and help, at most so many. */
    public static final double HELP_RANGE = 12;
    public static final int HELPERS = 3;

    /** The nearest few of those {@code off} blocks away, by their places in the list. */
    public static List<Integer> helpers(double[] off, int already) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < off.length; i++) if (off[i] <= HELP_RANGE) out.add(i);
        out.sort(java.util.Comparator.comparingDouble(i -> off[i]));
        return out.subList(0, Math.min(out.size(), Math.max(0, HELPERS - already)));
    }

    // ---- raids ------------------------------------------------------------------------------------------------------

    /** How a raid fights. */
    public enum Raid {
        /** They run at whoever comes to meet them. */
        CHARGE,
        /** They stand in a line and one goes round it for the food. */
        HOLD
    }

    /** The first raid a tribe ever sees charges, which a line stops. Later ones, with enough of them, may hold ({@code roll} from 0 to 1). */
    public static Raid raid(boolean first, int raiders, boolean openGround, double roll) {
        return raid(first, raiders, openGround, roll, 0.5);
    }

    /** The same for a rival that holds a line {@code holds} of the times it could ({@link RaidWays#holds}). */
    public static Raid raid(boolean first, int raiders, boolean openGround, double roll, double holds) {
        return !first && openGround && raiders >= 3 && roll < holds ? Raid.HOLD : Raid.CHARGE;
    }

    /** How far before the Totem a raid's line stands. */
    public static final double RAID_LINE = 13;

    private static double clamp(double skill) {
        return Math.max(RoleSkills.MIN, Math.min(RoleSkills.MAX, skill));
    }
}
