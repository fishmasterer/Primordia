package dev.primordia.core.contest;

import dev.primordia.core.contest.TrialTuning.Key;
import dev.primordia.core.people.Contest;

import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/** How the contest of a people is held (docs/championships.md): which one it is, when somebody is out of it and who goes on, and what a lord on the road makes of a challenge. */
public final class TrialRules {
    private TrialRules() {}

    // ---- which one -----------------------------------------------------------------------------------------------------

    /** How a people's own contest is held. The hunt and the dig aren't made yet, so those who respect them hold the fight. */
    public static Contest held(Contest of) { return of == Contest.HUNT || of == Contest.DIG ? Contest.FIGHT : of; }

    /** What a city holds. One whose people respect no contest holds that of the nearest city whose people do, and the fight if there is none. */
    public static Contest holds(Contest own, Supplier<List<Contest>> nearest) {
        if (own != Contest.NONE) return held(own);
        return nearest.get().stream().filter(c -> c != Contest.NONE).findFirst().map(TrialRules::held).orElse(Contest.FIGHT);
    }

    public static boolean race(Contest c) { return c == Contest.AIR_COURSE || c == Contest.SEA_RACE; }

    /** Ticks a match may take. */
    public static int ticks(Contest c) {
        return race(c) ? RaceRules.limit() : c == Contest.STAND ? seconds(Key.STAND_SECONDS) : c == Contest.LONG_BOUT ? seconds(Key.BOUT_SECONDS) : ColosseumRules.MATCH;
    }

    private static int seconds(Key k) { return (int) Math.round(TrialTuning.now(k) * 20); }

    /** Whether a blow leaves so little that its fighter yields. */
    public static boolean yields(Contest c, double health, double blow, double max) {
        return health - blow <= max * (c == Contest.LONG_BOUT ? TrialTuning.now(Key.BOUT_YIELD) : ContestRules.YIELD);
    }

    // ---- the stand -----------------------------------------------------------------------------------------------------

    /** Blocks from the middle of the sand to the edge of the ring. */
    public static double ring() { return TrialTuning.now(Key.STAND_RADIUS); }

    public static boolean inRing(double x, double z) { return Math.hypot(x, z) <= ring(); }

    /** What a push is multiplied by for a body that stands in the ring: the big hold their ground, and so do those who live on plants alone. */
    public static double pushed(double size, boolean grazes) { return (grazes ? TrialTuning.now(Key.GRAZER_PUSH) : 1) * RaceRules.clamp(TrialTuning.now(Key.PUSH_SIZE) / Math.max(.01, size), TrialTuning.now(Key.PUSH_LEAST), TrialTuning.now(Key.PUSH_MOST)); }

    /** What the harm of a blow is multiplied by for a body that stands in the ring. Without it a herd would win no more stands than anybody else. */
    public static double harmed(boolean grazes) { return grazes ? TrialTuning.now(Key.GRAZER_HARM) : 1; }

    /** Where a creature in a stand goes, who would go {@code go} of its own accord: into the ring, and not out of it again after a foe. */
    public static double[] holds(double x, double z, double[] go) {
        double r = Math.hypot(x, z), edge = ring();
        if (!keeps(x, z)) return new double[] {-x / r, -z / r};
        double out = r < 1e-6 ? 0 : (go[0] * x + go[1] * z) / r;
        return r <= edge - 2 * INNER || out <= 0 ? go : new double[] {go[0] - out * x / r, go[1] - out * z / r};
    }

    /** Whether it is as far in the ring as they like to be. */
    public static boolean keeps(double x, double z) { return Math.hypot(x, z) <= ring() - INNER; }

    /** Blocks from the edge of the ring that they keep. */
    private static final double INNER = 1.5;

    /** Whether nothing can change who goes on any more: no more sides stand than go on, and each has more points than every side that is out. */
    public static boolean settled(int[] points, Set<Integer> stand, int through) {
        if (stand.isEmpty()) return true;
        if (stand.size() > through) return false;
        for (int on : stand) for (int i = 0; i < points.length; i++) if (!stand.contains(i) && points[i] >= points[on]) return false;
        return true;
    }

    // ---- what nobody watches ---------------------------------------------------------------------------------------------

    /** What a fighter of a grade is worth in a contest that nobody watches: in a stand size and defence count, else how well they fight. A race is run by its times ({@link Championship#settle}). */
    public static double might(Contest c, Build b, int grade) {
        return c == Contest.STAND ? b.size() * (1 + b.defence() + ContestRules.strength(grade).armour()) : ContestRules.might(grade);
    }

    // ---- a lord on the road ----------------------------------------------------------------------------------------------

    /** How good a lord is at it, as one of those who enter a championship. */
    public static final int LORD = 5;

    /** What a lord says to a challenge. */
    public enum Answer { /** They know a champion of their people. */ CHAMPION, WILL, MARTIAL, /** They were challenged a short while ago. */ RESTS, /** Their city thinks ill of the town. */ WONT;

        public boolean yes() { return this == CHAMPION || this == WILL || this == MARTIAL; }

        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    /**
     * @param champion whether the one who asks is a champion of the lord's people
     * @param since    days since anybody challenged them, or -1
     * @param thinks   what their city thinks of the town
     */
    public static Answer answers(boolean champion, long since, int thinks, boolean martial) {
        if (since >= 0 && since < TrialTuning.now(Key.LORD_RESTS)) return Answer.RESTS;
        if (champion) return Answer.CHAMPION;
        return thinks >= 0 ? Answer.WILL : martial ? Answer.MARTIAL : Answer.WONT;
    }
}
