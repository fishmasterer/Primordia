package dev.primordia.core.civ.war;

/**
 * How an assault on a rival city ends (docs/sieges.md, "How it ends"), as in Bannerlord: it is won once every defender is down or has run,
 * and if enough of them ran, those are fought again in the lord's hall. Nothing else ends it but the besiegers being beaten, calling it off
 * or going away. Times are in ticks. Pure.
 */
public final class AssaultEnd {
    private AssaultEnd() {}

    /** Bodies in the world at once, both sides together, and the most of them that one side has: 3 of 4. */
    public static final int PLACES = 100;
    private static final double MOST = 0.75;

    /** So many of those who defended have to run for a fight in the hall: a tenth, within these. */
    static final int HALL_LEAST = 4, HALL_ENOUGH = 20;
    /** The most who defend a hall, those of them who shoot, and the most who go in after them, players and heroes counted: 27, 19 and 19 in Bannerlord, whose bodies are half as wide. */
    public static final int HALL_DEFEND = 16, HALL_SHOOT = 12, HALL_ATTACK = 11;
    private static final double HALL_SHARE = 0.7;

    /** One who runs is away after this at the latest. */
    public static final int RUNS = 15 * SiegeRules.SECOND;
    /** No player of the town there for so long, or nobody fallen on either side for so long, and it is called off. */
    public static final int LEFT = 120 * SiegeRules.SECOND, QUIET = 5 * SiegeRules.MINUTE;
    /** Without troops, and with no player there, it is lost after this. */
    public static final int LOST = 30 * SiegeRules.SECOND;
    /** Between the walls and the hall, and how long the hall may go without a blow. */
    public static final int BEFORE_HALL = 10 * SiegeRules.SECOND, HALL_QUIET = 60 * SiegeRules.SECOND;
    /** A defender who has struck nobody and been struck by nobody for so long goes to look for them, and gives up his place after so much more. */
    public static final int IDLE = 60 * SiegeRules.SECOND, IDLE_OUT = 30 * SiegeRules.SECOND;
    /** The camp gathers again for so long after an assault that failed. */
    public static final int GATHERS = 120 * SiegeRules.SECOND;

    public enum End { NONE, HALL, TAKEN, LOST, CALLED_OFF }

    /** How many places each side has, attackers first: by the size of the two, and what one can't fill the other gets. */
    public static int[] places(int attackers, int defenders) {
        int a = Math.max(0, attackers), d = Math.max(0, defenders), all = a + d;
        if (all <= PLACES) return new int[]{a, d};
        double share = Math.max(1 - MOST, Math.min(MOST, a / (double) all));
        int first = Math.min(a, (int) Math.round(PLACES * share)), second = Math.min(d, PLACES - first);
        return new int[]{Math.min(a, PLACES - second), second};
    }

    /** How many of those who wait step in at once: a sixth of them, at least one, and never more than there is room for. */
    public static int stepIn(int waiting, int room) {
        return Math.max(0, Math.min(Math.min(waiting, room), (int) Math.ceil(waiting / 6.0)));
    }

    /** How many have to have run for a fight in the hall, of so many who defended. */
    public static int hallNeeds(int defended) {
        return Math.max(HALL_LEAST, Math.min(HALL_ENOUGH, (int) Math.ceil(defended / 10.0)));
    }

    public static int hallDefends(int ran) {
        return Math.min(HALL_DEFEND, Math.max(0, ran));
    }

    /** How many go into the hall against so many, players and heroes among them. */
    public static int hallAttacks(int defenders) {
        return Math.max(1, Math.min(HALL_ATTACK, (int) Math.round(defenders * HALL_SHARE)));
    }

    /**
     * What becomes of the fight at the walls.
     *
     * @param standing defenders on their feet, {@code waiting} those who can still step in, and {@code running} those on their way to the hall
     * @param ran      who got there, of {@code defended} in all, the militia in neither
     * @param troops   the besiegers' troops who fight or can step in, and {@code players} how many of the town's players are there
     * @param away     ticks none of those players has been there, and {@code quiet} ticks nobody has fallen
     */
    public static End walls(int standing, int waiting, int running, int ran, int defended, int troops, int players, int away, int quiet) {
        if (standing + waiting + running == 0) return ran >= hallNeeds(defended) ? End.HALL : End.TAKEN;
        if (troops == 0 && players == 0 && away >= LOST) return End.LOST;
        return away >= LEFT || quiet >= QUIET ? End.CALLED_OFF : End.NONE;
    }

    /** What becomes of the fight in the hall: {@code fighting} are those of the besiegers in it who are up, players among them. */
    public static End hall(int standing, int fighting, int quiet) {
        if (standing == 0) return End.TAKEN;
        return fighting == 0 || quiet >= HALL_QUIET ? End.LOST : End.NONE;
    }

    /** What the city's troops come to an assault with: a garrison's morale, less for each day it has gone without food. */
    public static double morale(int daysEmpty) {
        return Math.max(0, 50 - 10.0 * Math.max(0, daysEmpty));
    }
}
