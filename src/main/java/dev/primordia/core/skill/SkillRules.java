package dev.primordia.core.skill;

/** What each point of a skill gives, and what learning takes (docs/skills.md). Pure. Bannerlord's numbers, but for those said to be ours, and none is playtested. */
public final class SkillRules {
    private SkillRules() {}

    // ---- what a point gives -----------------------------------------------------------------------------------------

    /** The share of damage that a point of each way of fighting adds. */
    public static double damage(Skill fighting, double value) {
        return value * switch (fighting) {
            case CLAWS -> 0.0015;
            case TAIL -> 0.0016;
            case SHOOTING -> 0.0011;
            default -> 0;
        };
    }

    /** The most that all of it adds against another player or anything of theirs, in peace and in a declared war. Ours. */
    public static final double MOST_AT_PLAYERS = 0.20, MOST_AT_WAR = 0.40;

    /** How much faster plain blows come. */
    public static double blows(double claws) { return 0.0007 * claws; }

    /** How long a Heavy move takes and recharges, as a share of what it did. */
    public static double heavy(double tail) { return 1 / (1 + 0.0006 * tail); }

    /** How far shots stray, as a share of what they did. */
    public static double spread(double shooting) { return 1 - 0.0009 * shooting; }

    /** How much faster somebody walks and runs: half of Bannerlord's, to stay under Minecraft's Speed I. */
    public static double pace(double running) { return 0.0005 * running; }

    /** How much of a push they stand up to. Ours. */
    public static double footing(double running) { return 0.0005 * running; }

    /** What the Evade key costs, as a share of what it did: 0.1% less a point. Ours. */
    public static double evade(double evading) { return 1 - 0.001 * evading; }

    // ---- learning ---------------------------------------------------------------------------------------------------

    /** The experience one more point takes: 30 for the first, and each after it 10 and its number more than the last. */
    static double cost(int point) {
        return 30 + (point - 1) * 10.0 + (point - 1) * (double) point / 2;
    }

    private static final double[] AT = new double[Skill.TOP + 1];
    static {
        for (int i = 1; i <= Skill.TOP; i++) AT[i] = AT[i - 1] + cost(i);
    }

    /** The experience it takes in all to come this far. */
    public static double experience(double value) {
        int at = (int) Math.max(0, Math.min(Skill.TOP, value));
        return at == Skill.TOP ? AT[at] : AT[at] + (value - at) * (AT[at + 1] - AT[at]);
    }

    /** How far that much experience comes. */
    public static double value(double experience) {
        if (experience >= AT[Skill.TOP]) return Skill.TOP;
        int at = java.util.Arrays.binarySearch(AT, Math.max(0, experience));
        if (at >= 0) return at;
        at = -at - 2;
        return at + (experience - AT[at]) / (AT[at + 1] - AT[at]);
    }

    /** What everything done is worth, until attributes and focus say so for each: what 3 in the attribute and 2 of focus come to. */
    public static final double SPEED = 1.25 * (1 + 0.4 * 3 + 2);

    /** The most a day teaches of a skill before {@link #SPEED}, and the most of that which Minecraft's own ways fill. Ours. */
    public static final int DAY = 3_000, DAY_MINECRAFT = DAY / 2;

    /** How much of what was done still teaches: {@code all} and {@code minecraft} are what today did already. */
    public static int learns(int experience, int all, int minecraft, boolean isMinecraft) {
        int room = isMinecraft ? Math.min(DAY - all, DAY_MINECRAFT - minecraft) : DAY - all;
        return Math.max(0, Math.min(experience, room));
    }

    /** A sheet after something taught it, as far as the day lets it. */
    public static Sheet learnt(Sheet was, Skill s, int experience, boolean minecraft, long day) {
        double had = was.value(s);
        int n = learns(experience, was.today().of(s, day), was.today().minecraft(s, day), minecraft);
        return n == 0 || had >= Skill.TOP ? was : was.learnt(s, value(experience(had) + n * SPEED), n, minecraft ? n : 0, day);
    }

    // ---- what teaches -----------------------------------------------------------------------------------------------

    /** A blow or a shot that took so much health, from {@code far} blocks off. */
    public static double blow(double damage, double far) { return 4 * Math.max(0, damage) * (1 + Math.min(far, 64) / 64); }

    /** So many blocks run, swum, climbed or glided: more with something after them. */
    public static double ran(double blocks, boolean chased) { return blocks * (chased ? 2 : 0.5); }

    /** One blow that a sidestep, a brace or a parry met. */
    public static final int SIDESTEPPED = 40, BRACED = 25, PARRIED = 60;
}
