package dev.primordia.core.field;

import dev.primordia.core.civ.war.Squad;

/** What two armies that meet on the map can do (docs/battlefields.md, "Meeting an army"). Distances in blocks, times in ticks. */
public final class MeetingRules {
    private MeetingRules() {}

    /** A hostile army is seen from the first, and forgotten past the second. */
    public static final int SEEN = 96, LOST = 128;
    /** They meet this near, and have got away from each other past the second. */
    public static final int CALL = 40, AWAY = 72;
    /** How long an army that wants the fight waits for an answer. */
    public static final int ANSWER = 30 * 20;
    /** How long two armies that have parted leave each other alone. */
    public static final int PARTED = 5 * 60 * 20;
    /** The fewest on each side, and in all, for whom a battlefield is made. */
    public static final int SIDE = 6, BOTH = 16;
    /** How many of a side step out for a fight where they stand. */
    public static final int STEP_OUT = 8;
    /** How much stronger one has to be for the other to give way at a word. */
    public static final double YIELDS = 3;
    /** An army weaker than this share of the other doesn't start the fight itself. */
    public static final double WANTS = 0.75;
    /** The longest a fight where they stand goes on, and how long its winners stay about afterwards. */
    public static final int LONGEST = 3 * 60 * 20, AFTER = 10 * 20;
    /** Whoever leads and goes this far from a fight where they stand has left it. */
    public static final int LEFT = 80;
    /** What a skirmish teaches, beside a battle. */
    public static final double LESSON = 0.25;

    /** Whether so many against so many go to a battlefield; fewer fight where they stand. */
    public static boolean battlefield(int own, int foes) {
        return Math.min(own, foes) >= SIDE && own + foes >= BOTH;
    }

    /** Whether the other side gives way when told to. */
    public static boolean yields(double own, double foes) {
        return own >= foes * YIELDS;
    }

    /** Whether the other side attacks if it gets no answer. */
    public static boolean wants(double own, double foes) {
        return foes >= own * WANTS;
    }

    /** Whether an army gets away from another by turning round: if it is faster, or nobody would follow. */
    public static boolean getsAway(double pace, double foesPace, double own, double foes) {
        return pace > foesPace || !wants(own, foes);
    }

    /** One soldier's worth, a Guard being 1. */
    public static double worth(int tier) {
        return Squad.Rank.at(tier).strength();
    }
}
