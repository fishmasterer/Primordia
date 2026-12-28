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
    /** How many of a side stand in a fight where they met; the next steps out when one falls. */
    public static final int STEP_OUT = 8;
    /** How much stronger one has to be for the other to give way at a word. */
    public static final double YIELDS = 3;
    /** An army weaker than this share of the other doesn't start the fight itself; a martial city's is bolder. */
    public static final double WANTS = 1, WANTS_MARTIAL = 0.75;
    /** How long a fight where they stand goes on with nobody falling, and how long its winners stay about afterwards. */
    public static final int QUIET = 3 * 60 * 20, AFTER = 10 * 20;
    /** Whoever leads and goes this far from a fight where they stand has left it. */
    public static final int LEFT = 80;
    /** What a skirmish teaches, beside a battle. */
    public static final double LESSON = 0.25;

    /** Whether so many against so many go to a battlefield; fewer fight where they stand. */
    public static boolean battlefield(int own, int foes) {
        return Math.min(own, foes) >= SIDE && own + foes >= BOTH;
    }

    /** Whether a side that came with so many has lost a fight where they stand: a handful fights to the last, more give up when half have fallen. */
    public static boolean beaten(int came, int fallen) {
        return fallen >= came || came > STEP_OUT && fallen >= Math.max(STEP_OUT, (came + 1) / 2);
    }

    /** Whether the other side gives way when told to: a martial city's never does. */
    public static boolean yields(double own, double foes, boolean martial) {
        return !martial && own >= foes * YIELDS;
    }

    /** Whether the other side attacks if it gets no answer. */
    public static boolean wants(double own, double foes, boolean martial) {
        return foes >= own * (martial ? WANTS_MARTIAL : WANTS);
    }

    /** Whether an army gets away from another by turning round: if it is faster, or nobody would follow. */
    public static boolean getsAway(double pace, double foesPace, double own, double foes, boolean martial) {
        return pace > foesPace || !wants(own, foes, martial);
    }

    /** What a lord asks of a weaker army's leader to let it pass: this share of their purse at least, so much more the weaker they are, and half as much again because it is a lord who asks. */
    public static final double PASSAGE = 0.05, PASSAGE_WEAK = 0.20, PASSAGE_LORD = 1.5;
    /** The least a lord takes for it, on the money scale of whoever pays, and for how long their side then leaves that leader alone. */
    public static final int PASSAGE_LEAST = 50, PASSAGE_LASTS = 24000;

    /** What safe passage costs a leader with so much in their purse, before so much strength. */
    public static int passage(double own, double foes, int purse) {
        double weaker = foes <= 0 ? 0 : 1 - Math.max(0, Math.min(1, own / foes));
        return (int) Math.max(PASSAGE_LEAST, Math.round(Math.max(0, purse) * (PASSAGE + PASSAGE_WEAK * weaker) * PASSAGE_LORD));
    }

    /**
     * A caravan before an army that threatens it, by the same chance as robbers ({@link #gives}): it hands its goods over at even odds when it is
     * three tenths of the army's strength, and pays to go on at half. It pays this share of what it has in money and goods, and no more than the most.
     */
    public static final double[] CARAVAN_SURRENDERS = {0.30, 10}, CARAVAN_BRIBES = {0.52, 10};
    public static final double CARAVAN_BRIBE = 0.05;
    public static final int CARAVAN_BRIBE_MOST = 2000;

    public static int caravanPays(double worth) {
        return (int) Math.min(CARAVAN_BRIBE_MOST, Math.round(Math.max(0, worth) * CARAVAN_BRIBE));
    }

    /** Robbers who have come after somebody ask an eighth of what a lord would for letting them go, and this at least. */
    public static final int TOLL_LEAST = 10;

    /** What robbers ask of one with so much in their purse, before so much strength. They then leave whoever paid alone as long as a lord's side would. */
    public static int toll(double own, double foes, int purse) {
        double weaker = foes <= 0 ? 0 : 1 - Math.max(0, Math.min(1, own / foes));
        return (int) Math.max(TOLL_LEAST, Math.round(Math.max(0, purse) * (PASSAGE + PASSAGE_WEAK * weaker) / 8));
    }

    /** The share of their purse robbers take from one they brought down who travelled alone. */
    public static final double ROBBED = 0.10;

    public static int robbed(int purse) {
        return (int) Math.round(Math.max(0, purse) * ROBBED);
    }

    /**
     * What one who travels alone is worth in a fight, on the measure a troop's health times its blow is: their own health, which armour
     * stretches as it does in the world (a twenty-fifth less of each blow a point, to four fifths), times their blow with what they hold.
     */
    public static double alone(double health, double armour, double blow) {
        return Math.max(0, health) / (1 - 0.04 * Math.max(0, Math.min(20, armour))) * Math.max(1, blow);
    }

    /**
     * Robbers before an army that speaks to them. They give themselves up, or pay to be left alone, by chance: even odds when their strength is this share of the
     * army's (the first of each pair), falling off this steeply past it (the second), and never when they are as strong.
     */
    public static final double[] BAND_SURRENDERS = {0.10, 15}, BAND_BRIBES = {0.20, 15};
    /** What robbers pay for each of them to be left alone, and for how long whoever took it leaves them be. Ours: robbers carry no purse to take a share of. */
    public static final int BAND_BRIBE = 15, BRIBED = 24000;

    /** The chance that the weaker side gives in to the stronger, by {@code how}: one of the pairs above. */
    public static double gives(double own, double foes, double[] how) {
        if (own <= 0 || foes >= own) return 0;
        return 1 / (1 + Math.exp(how[1] * (foes / own - how[0])));
    }

    /** One soldier's worth, a Guard being 1. */
    public static double worth(int tier) {
        return Squad.Rank.at(tier).strength();
    }
}
