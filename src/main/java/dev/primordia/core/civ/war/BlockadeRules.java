package dev.primordia.core.civ.war;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.sim.Resource;

/**
 * What a siege camp does to a city while it stands (docs/sieges.md): its catapults wear down the walls and the nearest gate, nothing
 * comes in, so its food runs out, and by night its garrison may come out. Pure; the numbers are {@link SiegeTuning}'s.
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
        double now = lost + SiegeTuning.now().catapultBlow() / (stone ? SiegeTuning.now().wallStone() : SiegeTuning.now().wallPalisade());
        return now > 1 - 1e-9 ? 1 : now;
    }

    /** How many of those who would stand on a wall still can: the rest wait in the square. */
    public static int onWall(int guards, double lost) {
        return (int) Math.round(guards * (1 - Math.max(0, Math.min(1, lost))));
    }

    // ---- hunger ----------------------------------------------------------------------------------------------------

    /** Whether a camp kept a city shut in: somebody was there for half of the time or more. */
    public static boolean shutIn(int manned, int stood) {
        return stood > 0 && manned * 2 >= stood;
    }

    /** Every city has food for this many days behind its walls as a siege begins, and for a day more with each level if its store is full. */
    public static final int HOLDS = 4;
    /** Dawns with an empty store after which a city opens its gates. */
    public static final int EMPTY = 2;
    /** The share of a garrison that is too weak to fight at each dawn with an empty store, and at least one. */
    static final double FALLS_OUT = 0.1;

    /** For how many days a city has food as a siege begins: 4 with an empty store, and up to 4 for a village and 8 for a great city with a full one. */
    public static int store(RivalCity c) {
        int more = Math.max(0, Math.min(4, c.level() - 1));
        double full = Math.min(1, c.amount(Resource.FOOD) / Math.max(1.0, Math.min(c.stock().cap(), (double) (HOLDS + more) * RivalCityRules.upkeep(c))));
        return HOLDS + (int) Math.round(more * full);
    }

    /** Dawns until a city that is shut in gives up, with food for so many days, and after {@code empty} dawns without any. */
    public static int days(int food, int empty) {
        return Math.max(1, food + EMPTY - empty);
    }

    /** How many of a garrison fall out at a dawn with an empty store. */
    public static int fallOut(int guards) {
        return guards <= 0 ? 0 : Math.max(1, (int) Math.floor(guards * FALLS_OUT));
    }

    /** Whether a city gives up: its store has been empty for long enough, or nobody in it can fight. */
    public static boolean givesUp(int empty, int guards) {
        return empty >= EMPTY || empty > 0 && guards <= 0;
    }

    // ---- a sally ---------------------------------------------------------------------------------------------------

    /** Fewer than this at home stay behind their walls, and this many stay behind when the others go. */
    public static final int SALLY_LEAST = 4, STAY = 2;
    /** How many times the besiegers' strength is enough while friends are fighting them, and how much less a Martial city needs. */
    static final double RELIEF = 1.2, MARTIAL = 0.25;
    /** The chance of a last try on the last day of food, whatever the camp's strength. */
    static final double LAST_TRY = 0.5;

    /**
     * How surely a garrison comes out now: 1 or 0, for it is a judgement and no throw of the dice, as in Bannerlord. It comes out when it
     * and its friends near the camp are clearly stronger than the besiegers who are there at this moment. Only on its last day of
     * food does it try its luck.
     *
     * @param theirs    what those at home and their friends near the camp are worth
     * @param besiegers what everybody in the camp is worth now
     * @param relief    whether some of those friends are fighting the besiegers
     */
    public static double sally(int home, double theirs, double besiegers, int days, RivalTrait trait, boolean relief) {
        if (home < SALLY_LEAST || theirs <= 0) return 0;
        double needs = (relief ? RELIEF : SiegeTuning.now().sally()) - (trait == RivalTrait.MARTIAL ? MARTIAL : 0);
        return theirs >= needs * Math.max(1, besiegers) ? 1 : days <= 1 ? LAST_TRY : 0;
    }

    /** A number from 0 to 1 that is the same all day for a city and unlike the next day's: whether it makes a last try. */
    public static double tries(long city, long day) {
        return new java.util.SplittableRandom(city + day * 0x9E3779B97F4A7C15L).nextDouble();
    }

    /** How many of those at home go. */
    public static int goes(int home) {
        return Math.max(0, home - STAY);
    }

    /** How a storm looks for the besiegers, by what each side is worth: 0 for hopeless to 4 for easy. */
    public static int outlook(double besiegers, double inside) {
        double r = besiegers / Math.max(1, inside);
        return r < 0.4 ? 0 : r < 0.75 ? 1 : r < 1.35 ? 2 : r < 2.5 ? 3 : 4;
    }
}
