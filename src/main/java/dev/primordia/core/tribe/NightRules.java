package dev.primordia.core.tribe;

/**
 * Night at the camp: wild prowlers come for the Totem's food after dark, and lit campfires round the Totem keep them
 * off (Tribe vs Civilization split: Tribe is day-and-night survival, Civilization is long-term growth). Members and
 * guards fight the ones that come; one that reaches the Totem makes off with food.
 */
public final class NightRules {
    private NightRules() {}

    /** How close to the Totem a lit campfire counts. */
    public static final int FIRE_RANGE = 10;
    /** How far out prowlers appear, and how close to the Totem one must get to steal. */
    public static final int SPAWN_DISTANCE = 26, STEAL_REACH = 3;
    /** Food points one prowler carries off. */
    public static final int STEAL_FOOD = 15;
    /** Tribes smaller than this aren't worth a prowler's while (the first kin are still hatching). */
    public static final int MIN_MEMBERS = 3;
    /** In 100: how often a night brings prowlers. */
    public static final int CHANCE = 60;
    /** At most this many prowlers in a night. */
    public static final int MAX_PROWLERS = 4;

    /**
     * Prowlers tonight: none for a small tribe or an unlucky roll ({@code roll} 0..99), otherwise one plus one per five
     * members, less one for each lit campfire by the Totem.
     */
    public static int prowlers(int population, int fires, int roll) {
        return prowlers(population, fires, roll, CHANCE);
    }

    /** As above, with the chance in 100 from the wild events director's {@code night_prowlers} file. */
    public static int prowlers(int population, int fires, int roll, int chance) {
        if (population < MIN_MEMBERS || roll >= chance) return 0;
        int pack = Math.min(MAX_PROWLERS, 1 + population / 5);
        return Math.max(0, pack - Math.max(0, fires));
    }

    /** Whether the fires alone would have kept tonight's pack off. */
    public static boolean firesHeld(int population, int fires, int roll) {
        return firesHeld(population, fires, roll, CHANCE);
    }

    public static boolean firesHeld(int population, int fires, int roll, int chance) {
        return prowlers(population, 0, roll, chance) > 0 && prowlers(population, fires, roll, chance) == 0;
    }

    /** Campfires the tracker asks for: enough to keep off the biggest pack this tribe draws. */
    public static int firesWanted(int population) {
        return population < MIN_MEMBERS ? 0 : Math.min(MAX_PROWLERS, 1 + population / 5);
    }

    /** The tracker's campfire goal, or {@code null} when the Totem has fires enough. */
    public static String fireGoal(int population, int fires) {
        int want = firesWanted(population);
        return fires >= want ? null : "Light " + (want == 1 ? "a campfire" : want + " campfires") + " by the Totem: prowlers come at night";
    }
}
