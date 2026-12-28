package dev.primordia.core.civ.clan;

import java.util.Collection;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Families of lords (docs/clans.md): who keeps riding for their side once their city is gone, and who is given one. As in Bannerlord a lord
 * outlives the loss of their city. How many of them a side feeds is ours. Pure.
 */
public final class ClanRules {
    private ClanRules() {}

    /** The most families without a city that one side feeds: in the Civilization stage, and in the conquest of the world. */
    public static final int STAGE = 2, CONQUEST = 3;

    /**
     * Whether a lord whose city was taken goes on for their side. If not they bend the knee and lead the city for the victors.
     *
     * @param left    how many cities their side has without this one
     * @param without the families of their side that have none already
     */
    public static boolean goesOn(int left, int without, boolean conquest) {
        return left > 0 && without < (conquest ? CONQUEST : STAGE);
    }

    /** Which of a side's families without a city gets this one: the one it was taken from, else the greatest, and of two the one that has waited longer. */
    public static Optional<Clan> gets(Collection<Clan> waiting, UUID city) {
        return waiting.stream().min(Comparator.comparing((Clan c) -> c.lost().filter(city::equals).isEmpty()).thenComparing(Comparator.comparingInt(Clan::level).reversed())
                .thenComparingLong(Clan::since).thenComparing(Clan::id));
    }

    /** The side that takes in a family whose own is gone: the one with the fewest cities. */
    public static Optional<UUID> takesIn(Map<UUID, Integer> cities) {
        return cities.entrySet().stream().filter(e -> e.getValue() > 0).min(Map.Entry.<UUID, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey())).map(Map.Entry::getKey);
    }

    // ---- families that had none from the start ----------------------------------------------------------------------

    /** Of those {@link #STAGE} and {@link #CONQUEST}, how many a side has though nothing was taken from it: one, or this many in the whole conquest, shared by its cities. */
    public static final int ALL = 20;
    /** The level their lord leads troops as, and the chance each dawn that a side short of a family finds one: ten days on average. */
    public static final int NEW_LEVEL = 2;
    public static final double FOUND = 0.1;

    /** How many families without a city a side should have. One that is a single city has none. */
    public static int due(int cities, int allCities, boolean conquest) {
        if (cities < 2) return 0;
        return conquest ? Math.min(CONQUEST, (int) Math.round((double) ALL * cities / Math.max(1, allCities))) : 1;
    }

    // ---- renown and sway --------------------------------------------------------------------------------------------

    /** What makes a battle worth more renown: an assault on a wall, a fight at a tribe's camp, or one in the open. */
    public enum Fight {
        ASSAULT(0.7), CAMP(0.6), FIELD(0.5);

        final double worth;

        Fight(double worth) {
            this.worth = worth;
        }
    }

    private static final int[] TIERS = {50, 150, 350, 900, 2350, 6150};
    /** Sway for taking a city or a castle, for each of its tribes, and for a day of ruling. */
    public static final int CITY = 30, CASTLE = 10, TRIBE = 10, RULES = 3;
    /** A lord gathers no army with less sway than this. */
    public static final int NEEDS = 100;
    /** Under this cohesion its leader may pay for an army to hold. */
    public static final double HALF = 50;

    /** A family's tier, 0 to 6. */
    public static int tier(double renown) {
        int t = 0;
        while (t < TIERS.length && renown >= TIERS[t]) t++;
        return t;
    }

    /** The renown of a family nobody has written anything of yet: just that of a lord of a city of this level. */
    public static double begins(int level) {
        return TIERS[Math.max(1, Math.min(5, level)) - 1];
    }

    /** The sway it has then, by its own luck from 0 to 1. Ours: enough for one army. */
    public static double begins(double luck) {
        return NEEDS + 100 * luck;
    }

    private static double odds(double foes, double own) {
        return Math.min(10, foes / Math.max(1, own));
    }

    /** Renown for a battle won, for all who won it together. */
    public static double renown(Fight kind, double foes, double own) {
        return foes <= 0 ? 0 : 0.75 * kind.worth * Math.pow(foes, 0.75) * Math.pow(odds(foes, own), 0.45);
    }

    /** Sway for the same battle. */
    public static double sway(double foes, double own) {
        return foes <= 0 ? 0 : 0.6 * Math.pow(foes, 0.75) * Math.pow(odds(foes, own), 0.15);
    }

    /** Sway for a day in an army another leads. */
    public static double marches(double strength) {
        return (strength + 20) / 200;
    }

    /**
     * What calling one lord to an army costs. Lords of ours don't like or dislike each other yet, which would make it half or twice as much.
     *
     * @param full the share of their troops they have
     * @param far  how far off they are, as a share of the map
     * @param luck 0 to 1, always the same for one lord
     */
    public static int calls(double strength, double full, double far, double luck) {
        double size = 0.5 + Math.min(1000, Math.max(0, strength)) / 100, fullness = 1.5 - Math.max(0, Math.min(1, (full - 0.6) / 0.4));
        return (int) (13 * size * fullness * (1 + Math.pow(Math.max(0, Math.min(1, far)), 0.67)) * (0.75 + 0.5 * luck));
    }

    /** What it costs to have an army's cohesion whole again: a quarter of what calling them all would, for all of it. */
    public static double holds(double callsAll, double cohesion) {
        return callsAll / 4 * (100 - cohesion) / 100;
    }

    /** The chance, each hour under half cohesion, that its leader pays for that. */
    public static double pays(double sway, double cost, boolean besieging) {
        return sway <= cost ? 0 : Math.min(1, 0.25 * (besieging ? 2 : 1) * Math.min(9, Math.sqrt(sway / Math.max(1, cost))));
    }
}
