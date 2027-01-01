package dev.primordia.core.civ.war;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.sim.Resource;

/**
 * What a siege camp does to a city while it stands (docs/sieges.md): its catapults wear down the walls until they break open, and the
 * nearest gate; nothing comes in, so its food runs out; and its garrison comes out when the camp is weak. Pure; the numbers are {@link SiegeTuning}'s.
 */
public final class BlockadeRules {
    private BlockadeRules() {}

    // ---- the camp's catapults --------------------------------------------------------------------------------------

    /** How many stones each catapult throws as the camp's work goes from {@code before} to {@code after} ticks. */
    public static int stones(int before, int after) {
        int every = SiegeTuning.now().bombardSeconds() * SiegeRules.SECOND;
        return after / every - before / every;
    }

    /** Walls after a stone, as the share of them that is lost. */
    public static double struckWalls(double lost, boolean stone) {
        return struckWalls(lost, stone, 1);
    }

    /** The same after one that hits so many times as hard. */
    public static double struckWalls(double lost, boolean stone, double hard) {
        double now = lost + hard * SiegeTuning.now().catapultBlow() / (stone ? SiegeTuning.now().wallStone() : SiegeTuning.now().wallPalisade());
        return now > 1 - 1e-9 ? 1 : now;
    }

    /** Walls that are down break open a second time, on the gate's other side, once they have taken this much of their whole strength again. */
    public static final double AGAIN = 0.5;

    /** The share of its whole strength that a worn wall gets back each day when nobody besieges it. */
    static final double MENDS = 0.04;

    /** What a wall still lacks some days after a siege was lifted. */
    public static double mended(double lost, long days) {
        return Math.max(0, lost - MENDS * Math.max(0, days));
    }

    // ---- hunger ----------------------------------------------------------------------------------------------------

    /** Whether a camp kept a city shut in: somebody was there for half of the time or more. */
    public static boolean shutIn(int manned, int stood) {
        return stood > 0 && manned * 2 >= stood;
    }

    /** Every city has food for this many days behind its walls as a siege begins, and for a day more with each level if its store is full. */
    public static final int HOLDS = 4;
    /** The share of a garrison that is too weak to fight at each dawn with an empty store, and at least one. */
    static final double FALLS_OUT = 0.1;
    /** Whoever hunger has laid low doesn't get up while it lasts: for so many days at the most, which no siege reaches. */
    public static final int LAID_LOW = 30;

    /** For how many days a city has food as a siege begins: 4 with an empty store, and up to 4 for a village and 8 for a great city with a full one. */
    public static int store(RivalCity c) {
        int more = Math.max(0, Math.min(4, c.level() - 1));
        double full = Math.min(1, c.amount(Resource.FOOD) / Math.max(1.0, Math.min(c.stock().cap(), (double) (HOLDS + more) * RivalCityRules.upkeep(c))));
        return HOLDS + (int) Math.round(more * full);
    }

    /** How many of a garrison fall out at a dawn with an empty store: a tenth of everybody, the hurt too, so it is empty in about ten. */
    public static int fallOut(int garrison) {
        return garrison <= 0 ? 0 : Math.max(1, (int) Math.floor(garrison * FALLS_OUT));
    }

    // ---- a sally ---------------------------------------------------------------------------------------------------

    /** How many times the besiegers' strength is enough while friends are fighting them. */
    static final double RELIEF = 1.5;

    /**
     * Whether a garrison comes out now. It is a judgement and no throw of the dice, as in Bannerlord: all of it comes out when it and its
     * friends near the camp are so many times as strong as the besiegers who are there at this moment, and otherwise nobody does.
     *
     * @param theirs    what those at home and their friends near the camp are worth
     * @param besiegers what everybody in the camp is worth now
     * @param relief    whether some of those friends are fighting the besiegers
     */
    public static boolean sally(int home, double theirs, double besiegers, boolean relief) {
        return sally(home, theirs, besiegers, relief, 1);
    }

    /** The same for a people that wants to be {@code dares} times as strong as others would at this hour ({@link Larder#dares}). */
    public static boolean sally(int home, double theirs, double besiegers, boolean relief, double dares) {
        double needs = SiegeTuning.now().sally();
        return home > 0 && theirs > dares * (relief ? Math.min(RELIEF, needs) : needs) * Math.max(1, besiegers);
    }

    /** How a storm looks for the besiegers, by what each side is worth: 0 for hopeless to 4 for easy. */
    public static int outlook(double besiegers, double inside) {
        double r = besiegers / Math.max(1, inside);
        return r < 0.4 ? 0 : r < 0.75 ? 1 : r < 1.35 ? 2 : r < 2.5 ? 3 : 4;
    }
}
