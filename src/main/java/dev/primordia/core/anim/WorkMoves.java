package dev.primordia.core.anim;

import dev.primordia.core.anim.FightPose.Ch;

/**
 * How a body does each kind of work ({@link Activity}), so that a job can be told from afar: a pose that moves with time, laid over
 * the walk by {@link RigAnimator}. Arms swing where there are any; the lean, the head and the reach tell it for a body without.
 * Every move comes round again after so many ticks, and lands on one of them ({@link #strikes}), when the dust flies.
 */
public final class WorkMoves {
    private WorkMoves() {}

    /** A pose and the tick it is reached. */
    private record Key(double at, FightPose pose) {}

    /** @param strike the tick its blow lands on, or -1; {@code again} whether it comes round, or is done once and held */
    private record Move(int length, int strike, boolean again, Key... keys) {}

    /** From this tick of a catch the fish is in the hand. */
    public static final int LANDED = 7;
    /** Ticks it takes to bend down for something and have it up: the first part of {@link Activity#LIFT}. */
    public static final int PICK_UP = 16;
    /** Ticks handing goods over takes, and the tick they are on the ground. */
    public static final int GIVE_TICKS = 42, GIVEN = 22;
    /** Ticks a catch is shown for. */
    public static final int CATCH_TICKS = 32;

    /** Whether what was plucked is still in the hand so long after a harvester began: until it is over the shoulder. */
    public static boolean holds(int ticks) {
        int t = ticks % HARVEST.length;
        return t >= HARVEST.strike && t < 31;
    }

    /** A work that says how its tool is tipped aims it too, so that a hand holds it as a jaw does. */
    private static Key key(double at, Object... v) {
        if (!java.util.Arrays.asList(v).contains(Ch.TOOL)) return new Key(at, FightPose.of(v));
        Object[] aimed = java.util.Arrays.copyOf(v, v.length + 2);
        aimed[v.length] = Ch.AIM;
        aimed[v.length + 1] = 1;
        return new Key(at, FightPose.of(aimed));
    }

    private static final Object[] STALK = {Ch.LEAN, -0.16, Ch.SINK, 0.3, Ch.HEAD, 0.4, Ch.ARMS, 1.1, Ch.ELBOW, 0.3, Ch.TAIL, 0.25, Ch.TOOL, 1.75};
    private static final Object[] STAB = {Ch.LEAN, -0.42, Ch.SINK, 0.35, Ch.REACH, 0.2, Ch.HEAD, 0.75, Ch.ARMS, 0.55, Ch.ELBOW, -0.8, Ch.TAIL, 0.7, Ch.TOOL, 2.15};

    private static final Move FISH = new Move(76, 57, true,
            key(0, STALK),
            key(22, Ch.LEAN, -0.18, Ch.SINK, 0.34, Ch.HEAD, 0.45, Ch.YAW, 0.28, Ch.ARMS, 1.15, Ch.ELBOW, 0.3, Ch.TAIL, 0.25, Ch.CURL, 0.4, Ch.TOOL, 1.8),
            key(42, Ch.LEAN, -0.18, Ch.SINK, 0.34, Ch.HEAD, 0.45, Ch.YAW, -0.25, Ch.ARMS, 1.15, Ch.ELBOW, 0.3, Ch.TAIL, 0.25, Ch.CURL, -0.4, Ch.TOOL, 1.8),
            key(53, Ch.LEAN, 0.16, Ch.SINK, 0.1, Ch.REACH, -0.1, Ch.HEAD, 0.05, Ch.ARMS, 2.3, Ch.ELBOW, 0.5, Ch.TAIL, -0.1, Ch.TOOL, 1.6),
            key(57, STAB),
            key(64, STAB),
            key(76, STALK));

    private static final Move CATCH = new Move(CATCH_TICKS, 4, false,
            key(0, Ch.LEAN, 0.1, Ch.HEAD, 0.1, Ch.ARMS, 2.1, Ch.ELBOW, 0.4, Ch.TOOL, 1.6),
            key(4, STAB),
            key(LANDED, STAB),
            key(13, Ch.LEAN, 0.3, Ch.HEAD, -0.45, Ch.ARMS, 2.2, Ch.ELBOW, -0.2, Ch.TAIL, 0.6, Ch.CURL, 0.8, Ch.TOOL, 0.35),
            key(18, Ch.LEAN, 0.26, Ch.HEAD, -0.4, Ch.ARMS, 2.1, Ch.ELBOW, -0.2, Ch.TAIL, 0.6, Ch.CURL, -0.8, Ch.TOOL, 0.35),
            key(23, Ch.LEAN, 0.3, Ch.HEAD, -0.45, Ch.ARMS, 2.2, Ch.ELBOW, -0.2, Ch.TAIL, 0.6, Ch.CURL, 0.8, Ch.TOOL, 0.35),
            key(CATCH_TICKS, STALK));

    private static final Move HARVEST = new Move(40, 17, true,
            key(0, Ch.LEAN, -0.2, Ch.SINK, 0.25, Ch.HEAD, 0.4, Ch.ARMS, 0.6),
            key(9, Ch.LEAN, -0.42, Ch.SINK, 0.45, Ch.REACH, 0.1, Ch.HEAD, 0.85, Ch.ARMS, 0.5, Ch.ELBOW, -0.7, Ch.TAIL, 0.4),
            key(14, Ch.LEAN, -0.42, Ch.SINK, 0.45, Ch.REACH, 0.12, Ch.HEAD, 0.9, Ch.YAW, 0.15, Ch.ARMS, 0.4, Ch.ELBOW, -0.7, Ch.TAIL, 0.4),
            key(18, Ch.LEAN, 0.02, Ch.SINK, 0.1, Ch.REACH, -0.08, Ch.HEAD, 0.1, Ch.ARMS, 1.4, Ch.ELBOW, 0.4),
            key(26, Ch.LEAN, 0.16, Ch.HEAD, -0.35, Ch.YAW, 0.7, Ch.TWIST, 0.2, Ch.ARMS, 2.6, Ch.ELBOW, 1.0),
            key(31, Ch.LEAN, 0.12, Ch.HEAD, -0.25, Ch.YAW, 0.6, Ch.TWIST, 0.2, Ch.ARMS, 2.5, Ch.ELBOW, 0.9),
            key(40, Ch.LEAN, -0.2, Ch.SINK, 0.25, Ch.HEAD, 0.4, Ch.ARMS, 0.6));

    private static final Move HAMMER = new Move(18, 11, true,
            key(0, Ch.LEAN, 0.04, Ch.HEAD, 0.1, Ch.ARMS, 1.2, Ch.ELBOW, 0.2, Ch.TOOL, 0.3),
            key(7, Ch.LEAN, 0.24, Ch.HEAD, -0.35, Ch.ARMS, 2.5, Ch.ELBOW, 0.6, Ch.TAIL, -0.15, Ch.TOOL, -0.5),
            key(11, Ch.LEAN, -0.2, Ch.SINK, 0.2, Ch.REACH, 0.08, Ch.HEAD, 0.6, Ch.ARMS, 0.8, Ch.ELBOW, -0.5, Ch.TAIL, 0.45, Ch.TOOL, 1.4),
            key(13, Ch.LEAN, -0.16, Ch.SINK, 0.18, Ch.REACH, 0.06, Ch.HEAD, 0.5, Ch.ARMS, 0.9, Ch.ELBOW, -0.4, Ch.TAIL, 0.35, Ch.TOOL, 1.25),
            key(18, Ch.LEAN, 0.04, Ch.HEAD, 0.1, Ch.ARMS, 1.2, Ch.ELBOW, 0.2, Ch.TOOL, 0.3));

    private static final Move HEW = new Move(28, 16, true,
            key(0, Ch.TWIST, 0.1, Ch.ARMS, 1.2, Ch.TOOL, 0.5),
            key(11, Ch.LEAN, 0.1, Ch.TWIST, 0.55, Ch.REACH, -0.1, Ch.HEAD, -0.1, Ch.YAW, 0.55, Ch.ROLL, 0.3, Ch.ARMS, 1.9, Ch.SWAY, 0.5, Ch.ELBOW, 0.7, Ch.WIDE, 0.7, Ch.TOOL, -0.2),
            key(16, Ch.LEAN, -0.08, Ch.TWIST, -0.35, Ch.REACH, 0.18, Ch.HEAD, 0.25, Ch.YAW, -0.35, Ch.ROLL, -0.2, Ch.ARMS, 1.3, Ch.SWAY, -0.3, Ch.ELBOW, -0.6, Ch.TAIL, 0.3, Ch.TOOL, 1.4),
            key(19, Ch.LEAN, -0.06, Ch.TWIST, -0.3, Ch.REACH, 0.15, Ch.HEAD, 0.2, Ch.YAW, -0.3, Ch.ROLL, -0.2, Ch.ARMS, 1.3, Ch.SWAY, -0.3, Ch.ELBOW, -0.5, Ch.TAIL, 0.3, Ch.TOOL, 1.4),
            key(28, Ch.TWIST, 0.1, Ch.ARMS, 1.2, Ch.TOOL, 0.5));

    private static final Move DRUM = new Move(20, 4, true,
            key(0, Ch.LEAN, -0.06, Ch.SINK, 0.15, Ch.HEAD, -0.15, Ch.ARMS, 1.5, Ch.SWAY, 0.5, Ch.ELBOW, 0.4, Ch.ROLL, 0.15),
            key(4, Ch.LEAN, -0.16, Ch.SINK, 0.24, Ch.HEAD, 0.45, Ch.ARMS, 1.0, Ch.SWAY, -0.5, Ch.ELBOW, 0.1, Ch.ROLL, 0.15, Ch.TAIL, 0.35),
            key(10, Ch.LEAN, -0.06, Ch.SINK, 0.15, Ch.HEAD, -0.15, Ch.ARMS, 1.5, Ch.SWAY, -0.5, Ch.ELBOW, 0.4, Ch.ROLL, -0.15),
            key(14, Ch.LEAN, -0.16, Ch.SINK, 0.24, Ch.HEAD, 0.45, Ch.ARMS, 1.0, Ch.SWAY, 0.5, Ch.ELBOW, 0.1, Ch.ROLL, -0.15, Ch.TAIL, 0.35),
            key(20, Ch.LEAN, -0.06, Ch.SINK, 0.15, Ch.HEAD, -0.15, Ch.ARMS, 1.5, Ch.SWAY, 0.5, Ch.ELBOW, 0.4, Ch.ROLL, 0.15));

    private static final Move CRAFT = new Move(36, 26, true,
            key(0, Ch.LEAN, -0.12, Ch.SINK, 0.12, Ch.HEAD, 0.45, Ch.YAW, 0.2, Ch.ARMS, 1.1, Ch.SWAY, 0.3, Ch.ELBOW, 0.3, Ch.TOOL, 0.9),
            key(8, Ch.LEAN, -0.16, Ch.SINK, 0.14, Ch.HEAD, 0.6, Ch.YAW, -0.2, Ch.ARMS, 1.0, Ch.SWAY, -0.3, Ch.ELBOW, 0.2, Ch.TOOL, 1.1),
            key(16, Ch.LEAN, -0.12, Ch.SINK, 0.12, Ch.HEAD, 0.45, Ch.YAW, 0.2, Ch.ARMS, 1.1, Ch.SWAY, 0.3, Ch.ELBOW, 0.3, Ch.TOOL, 0.9),
            key(22, Ch.LEAN, 0.06, Ch.HEAD, -0.1, Ch.ARMS, 1.7, Ch.ELBOW, 0.6, Ch.TOOL, 0.2),
            key(26, Ch.LEAN, -0.2, Ch.SINK, 0.16, Ch.HEAD, 0.65, Ch.ARMS, 1.0, Ch.ELBOW, 0, Ch.TAIL, 0.3, Ch.TOOL, 1.3),
            key(36, Ch.LEAN, -0.12, Ch.SINK, 0.12, Ch.HEAD, 0.45, Ch.YAW, 0.2, Ch.ARMS, 1.1, Ch.SWAY, 0.3, Ch.ELBOW, 0.3, Ch.TOOL, 0.9));

    private static final Move POUR = new Move(20, 10, true,
            key(0, Ch.LEAN, 0.08, Ch.HEAD, -0.15, Ch.ARMS, 1.6, Ch.ELBOW, 0.5),
            key(10, Ch.LEAN, -0.22, Ch.SINK, 0.15, Ch.REACH, 0.06, Ch.HEAD, 0.5, Ch.ROLL, 0.55, Ch.ARMS, 1.3, Ch.ELBOW, -0.2, Ch.TAIL, 0.3),
            key(15, Ch.LEAN, -0.22, Ch.SINK, 0.15, Ch.REACH, 0.06, Ch.HEAD, 0.55, Ch.YAW, -0.35, Ch.ROLL, 0.6, Ch.ARMS, 1.3, Ch.ELBOW, -0.2, Ch.TAIL, 0.3),
            key(20, Ch.LEAN, 0.08, Ch.HEAD, -0.15, Ch.ARMS, 1.6, Ch.ELBOW, 0.5));

    private static final Move KINDLE = new Move(40, 12, true,
            key(0, Ch.LEAN, -0.26, Ch.SINK, 0.4, Ch.HEAD, 0.25, Ch.ARMS, 0.8, Ch.TAIL, 0.4, Ch.TOOL, 0.7),
            key(8, Ch.LEAN, -0.2, Ch.SINK, 0.38, Ch.REACH, -0.08, Ch.HEAD, 0, Ch.ARMS, 0.8, Ch.TAIL, 0.4, Ch.TOOL, 0.6),
            key(12, Ch.LEAN, -0.36, Ch.SINK, 0.45, Ch.REACH, 0.12, Ch.HEAD, 0.45, Ch.JAW, 0.35, Ch.ARMS, 0.7, Ch.TAIL, 0.6, Ch.TOOL, 0.9),
            key(20, Ch.LEAN, -0.36, Ch.SINK, 0.45, Ch.REACH, 0.12, Ch.HEAD, 0.5, Ch.JAW, 0.35, Ch.ARMS, 0.7, Ch.TAIL, 0.6, Ch.TOOL, 0.9),
            key(28, Ch.LEAN, -0.26, Ch.SINK, 0.4, Ch.HEAD, 0.35, Ch.YAW, 0.6, Ch.ARMS, 1.1, Ch.SWAY, 0.4, Ch.TAIL, 0.4, Ch.TOOL, 0.8),
            key(34, Ch.LEAN, -0.26, Ch.SINK, 0.4, Ch.HEAD, 0.35, Ch.YAW, -0.5, Ch.ARMS, 1.1, Ch.SWAY, -0.4, Ch.TAIL, 0.4, Ch.TOOL, 0.8),
            key(40, Ch.LEAN, -0.26, Ch.SINK, 0.4, Ch.HEAD, 0.25, Ch.ARMS, 0.8, Ch.TAIL, 0.4, Ch.TOOL, 0.7));

    private static final Move HEAL = new Move(48, 24, true,
            key(0, Ch.LEAN, -0.1, Ch.SINK, 0.15, Ch.HEAD, 0.3, Ch.ARMS, 1.2, Ch.ELBOW, 0.3, Ch.TOOL, 0.3),
            key(12, Ch.LEAN, 0.06, Ch.SINK, 0.05, Ch.HEAD, -0.25, Ch.YAW, 0.4, Ch.ARMS, 2.2, Ch.SWAY, 0.3, Ch.ELBOW, 0.4, Ch.TOOL, 0.1),
            key(24, Ch.LEAN, -0.2, Ch.SINK, 0.22, Ch.REACH, 0.06, Ch.HEAD, 0.45, Ch.ARMS, 1.4, Ch.ELBOW, 0, Ch.TAIL, 0.4, Ch.TOOL, 0.95),
            key(36, Ch.LEAN, -0.2, Ch.SINK, 0.22, Ch.REACH, 0.06, Ch.HEAD, 0.4, Ch.YAW, -0.4, Ch.ARMS, 1.4, Ch.SWAY, -0.4, Ch.ELBOW, 0, Ch.TAIL, 0.4, Ch.TOOL, 0.95),
            key(48, Ch.LEAN, -0.1, Ch.SINK, 0.15, Ch.HEAD, 0.3, Ch.ARMS, 1.2, Ch.ELBOW, 0.3, Ch.TOOL, 0.3));

    private static final Move LIFT = new Move(48, -1, true,
            key(0),
            key(6, Ch.LEAN, -0.36, Ch.SINK, 0.4, Ch.REACH, 0.08, Ch.HEAD, 0.8, Ch.ARMS, 0.5, Ch.ELBOW, -0.6, Ch.TAIL, 0.4),
            key(9, Ch.LEAN, -0.36, Ch.SINK, 0.42, Ch.REACH, 0.08, Ch.HEAD, 0.85, Ch.ARMS, 0.4, Ch.ELBOW, -0.6, Ch.TAIL, 0.4),
            key(16, Ch.LEAN, 0.14, Ch.HEAD, -0.2, Ch.ARMS, 1.5, Ch.ELBOW, 0.9, Ch.TAIL, -0.1),
            key(26, Ch.LEAN, 0.1, Ch.TWIST, 0.3, Ch.HEAD, -0.15, Ch.YAW, 0.8, Ch.ARMS, 1.5, Ch.ELBOW, 0.9),
            key(33, Ch.LEAN, -0.26, Ch.SINK, 0.35, Ch.TWIST, 0.3, Ch.HEAD, 0.65, Ch.YAW, 0.8, Ch.ARMS, 0.6, Ch.ELBOW, -0.4, Ch.TAIL, 0.3),
            key(37, Ch.LEAN, -0.26, Ch.SINK, 0.35, Ch.TWIST, 0.3, Ch.HEAD, 0.65, Ch.YAW, 0.8, Ch.ARMS, 0.6, Ch.ELBOW, -0.4, Ch.TAIL, 0.3),
            key(48));

    private static final Move DRILL = new Move(32, 15, true,
            key(0, Ch.SINK, 0.12, Ch.HEAD, 0.05, Ch.ARMS, 1.1, Ch.ELBOW, 0.7, Ch.TOOL, 0.95),
            key(10, Ch.LEAN, 0.06, Ch.SINK, 0.2, Ch.REACH, -0.14, Ch.HEAD, 0.05, Ch.ARMS, 0.8, Ch.ELBOW, 1.3, Ch.TOOL, 1.1),
            key(15, Ch.LEAN, -0.08, Ch.SINK, 0.12, Ch.REACH, 0.24, Ch.HEAD, 0.1, Ch.ARMS, 1.5, Ch.ELBOW, 0, Ch.TAIL, 0.3, Ch.TOOL, 1.15),
            key(19, Ch.LEAN, -0.08, Ch.SINK, 0.12, Ch.REACH, 0.24, Ch.HEAD, 0.1, Ch.ARMS, 1.5, Ch.ELBOW, 0, Ch.TAIL, 0.3, Ch.TOOL, 1.15),
            key(32, Ch.SINK, 0.12, Ch.HEAD, 0.05, Ch.ARMS, 1.1, Ch.ELBOW, 0.7, Ch.TOOL, 0.95));

    private static final Move WAVE = new Move(24, -1, true,
            key(0, Ch.LEAN, 0.14, Ch.HEAD, -0.35, Ch.ROLL, 0.35, Ch.ARMS, 2.6, Ch.SWAY, 0.4, Ch.TWIST, 0.12),
            key(6, Ch.LEAN, 0.04, Ch.HEAD, -0.05, Ch.ARMS, 2.0, Ch.ELBOW, 0.4),
            key(12, Ch.LEAN, 0.14, Ch.HEAD, -0.35, Ch.ROLL, -0.35, Ch.ARMS, 2.6, Ch.SWAY, -0.4, Ch.TWIST, -0.12),
            key(18, Ch.LEAN, 0.04, Ch.HEAD, -0.05, Ch.ARMS, 2.0, Ch.ELBOW, 0.4),
            key(24, Ch.LEAN, 0.14, Ch.HEAD, -0.35, Ch.ROLL, 0.35, Ch.ARMS, 2.6, Ch.SWAY, 0.4, Ch.TWIST, 0.12));

    private static final Move GIVE = new Move(GIVE_TICKS, -1, false,
            key(0, Ch.LEAN, 0.1, Ch.HEAD, -0.15, Ch.ARMS, 1.3, Ch.ELBOW, 0.9),
            key(9, Ch.LEAN, 0.06, Ch.REACH, 0.12, Ch.HEAD, -0.1, Ch.ARMS, 1.6, Ch.ELBOW, 0.1, Ch.TAIL, 0.3),
            key(15, Ch.LEAN, 0.06, Ch.REACH, 0.12, Ch.HEAD, -0.1, Ch.ARMS, 1.6, Ch.ELBOW, 0.1, Ch.TAIL, 0.3, Ch.CURL, 0.4),
            key(GIVEN, Ch.LEAN, -0.36, Ch.SINK, 0.38, Ch.REACH, 0.14, Ch.HEAD, 0.75, Ch.ARMS, 0.7, Ch.ELBOW, -0.4, Ch.TAIL, 0.5),
            key(26, Ch.LEAN, -0.34, Ch.SINK, 0.34, Ch.REACH, 0.1, Ch.HEAD, 0.7, Ch.ARMS, 0.6, Ch.ELBOW, -0.3, Ch.TAIL, 0.5),
            key(33, Ch.LEAN, 0.1, Ch.HEAD, -0.3, Ch.TAIL, 0.4, Ch.CURL, -0.4),
            key(GIVE_TICKS));

    private static final Move PAVE = new Move(56, 40, true,
            key(0, Ch.LEAN, -0.1, Ch.SINK, 0.12, Ch.HEAD, 0.4, Ch.ARMS, 1.0, Ch.ELBOW, 0.2),
            key(9, Ch.LEAN, -0.32, Ch.SINK, 0.34, Ch.REACH, 0.14, Ch.HEAD, 0.7, Ch.ARMS, 0.6, Ch.ELBOW, -0.5, Ch.TAIL, 0.4),
            key(13, Ch.LEAN, -0.32, Ch.SINK, 0.34, Ch.REACH, 0.18, Ch.HEAD, 0.65, Ch.ARMS, 0.7, Ch.ELBOW, -0.5, Ch.TAIL, 0.4),
            key(21, Ch.LEAN, 0.12, Ch.TWIST, 0.35, Ch.HEAD, -0.2, Ch.YAW, 0.7, Ch.ROLL, 0.3, Ch.ARMS, 1.7, Ch.SWAY, 0.4, Ch.ELBOW, 0.5),
            key(27, Ch.LEAN, 0.06, Ch.TWIST, 0.2, Ch.HEAD, 0, Ch.YAW, 0.4, Ch.ROLL, -0.4, Ch.ARMS, 1.4, Ch.SWAY, 0.2),
            key(35, Ch.LEAN, 0.14, Ch.HEAD, -0.3, Ch.ARMS, 1.9, Ch.ELBOW, 0.6),
            key(40, Ch.LEAN, -0.24, Ch.SINK, 0.24, Ch.REACH, 0.08, Ch.HEAD, 0.65, Ch.ARMS, 0.8, Ch.ELBOW, -0.4, Ch.TAIL, 0.4),
            key(45, Ch.LEAN, 0.02, Ch.SINK, 0.08, Ch.HEAD, 0.1, Ch.ARMS, 1.4, Ch.ELBOW, 0.3),
            key(50, Ch.LEAN, -0.22, Ch.SINK, 0.22, Ch.REACH, 0.06, Ch.HEAD, 0.6, Ch.ARMS, 0.8, Ch.ELBOW, -0.4, Ch.TAIL, 0.4),
            key(56, Ch.LEAN, -0.1, Ch.SINK, 0.12, Ch.HEAD, 0.4, Ch.ARMS, 1.0, Ch.ELBOW, 0.2));

    private static Move of(Activity a) {
        return switch (a) {
            case FISH -> FISH;
            case CATCH -> CATCH;
            case HARVEST -> HARVEST;
            case HAMMER -> HAMMER;
            case HEW -> HEW;
            case DRUM -> DRUM;
            case CRAFT -> CRAFT;
            case POUR -> POUR;
            case KINDLE -> KINDLE;
            case HEAL -> HEAL;
            case LIFT -> LIFT;
            case DRILL -> DRILL;
            case WAVE -> WAVE;
            case GIVE -> GIVE;
            case PAVE -> PAVE;
            default -> null;
        };
    }

    /** Whether this work has a move of its own. */
    public static boolean has(Activity a) {
        return of(a) != null;
    }

    /** The pose so many ticks after the work began. */
    public static FightPose pose(Activity a, double ticks) {
        Move m = of(a);
        if (m == null) return FightPose.NONE;
        double t = m.again ? ticks % m.length : Math.min(ticks, m.length);
        for (int i = 1; i < m.keys.length; i++) {
            Key to = m.keys[i], from = m.keys[i - 1];
            if (t > to.at) continue;
            double k = (t - from.at) / (to.at - from.at);
            // A blow speeds up until it lands; everything else eases in and out.
            return from.pose.to(to.pose, to.at == m.strike ? k * k : k * k * (3 - 2 * k));
        }
        return m.keys[m.keys.length - 1].pose;
    }

    /** Whether its blow lands on this tick after the work began. */
    public static boolean strikes(Activity a, int tick) {
        Move m = of(a);
        return m != null && m.strike >= 0 && (m.again ? tick % m.length : tick) == m.strike;
    }

    /** The ticks one round of it takes, 0 for work with no move of its own. */
    public static int length(Activity a) {
        Move m = of(a);
        return m == null ? 0 : m.length;
    }
}
