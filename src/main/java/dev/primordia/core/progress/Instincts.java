package dev.primordia.core.progress;

import dev.primordia.core.dwell.Dwelling;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Daily Instincts (0.14.0): three small, varied tasks each world day that give a play session short-term aims,
 * plus night risk and reward and the species collection perks. Pure rules so the core tests can check them.
 *
 * <p>Since 0.18 instincts are real income (about a quarter of a typical hour's DNA, see DnaPerHourSim): each pays
 * {@link #INSTINCT_DNA}, finishing all three adds a Genetic Sample of a part you lack (or {@link #ALL_DONE_DNA} if
 * none is left), one instinct a day can be rerolled, and they keep running in the Tribe stage with tribe tasks.
 */
public final class Instincts {
    private Instincts() {}

    /** One kind of task. {@code text} takes the target count with %d when it is over one. */
    public enum Kind {
        HUNT("Hunt %d creatures", "Hunt a creature", 3),
        IMPRESS("Impress %d creatures", "Impress a creature", 1),
        FOSSIL("Dig up %d fossils", "Dig up a fossil", 2),
        BIOME("Explore %d new biomes", "Explore a new biome", 1),
        EAT("Eat %d meals", "Eat a meal", 4),
        FEED_NEST("Feed your Nest", "Feed your Nest", 1),
        EVOLVE("Evolve at your Nest", "Evolve at your Nest", 1),
        NIGHT_HUNT("Hunt %d creatures at night", "Hunt at night", 2),
        /** A plant-eater's own verb (0.17.2): see {@link Grazing}. */
        GRAZE("Graze with a herd", "Graze with a herd", 1),
        // ---- Tribe stage (0.18) ----
        OFFER("Bring %d food offerings to the Totem", "Bring an offering to the Totem", 5, true),
        STAKE_HUT("Stake a new hut", "Stake a new hut", 1, true),
        RIVAL_GIFT("Bring a rival tribe %d gifts", "Bring a rival tribe a gift", 2, true),
        /** In place of a new biome for one born to the sea or the caves, which have few: see {@link #homeTo}. */
        ROAM("Go %d times " + Instincts.ROAM_BLOCKS + " blocks from your Nest", "Go " + Instincts.ROAM_BLOCKS + " blocks from your Nest", 1);

        public final String many, one;
        public final int target;
        /** Only offered in the Tribe stage. */
        public final boolean tribe;

        Kind(String many, String one, int target) {
            this(many, one, target, false);
        }

        Kind(String many, String one, int target, boolean tribe) {
            this.many = many;
            this.one = one;
            this.target = target;
            this.tribe = tribe;
        }

        public String text() {
            return target > 1 ? String.format(many, target) : one;
        }

        public static Kind parse(String s) {
            for (Kind k : values()) if (k.name().equals(s)) return k;
            return null;
        }
    }

    public static final int PER_DAY = 3;
    /** How far from every Nest of yours {@link Kind#ROAM} asks you to go, across the ground. */
    public static final int ROAM_BLOCKS = 250;
    /** Rerolls a day: swap one unfinished instinct for another kind. */
    public static final int REROLLS_PER_DAY = 1;
    /** DNA for each instinct (0.18: six times the 0.14 pay); all three add a part sample, or {@link #ALL_DONE_DNA} if none is left. */
    public static final int INSTINCT_DNA = 25, ALL_DONE_DNA = 75;

    /**
     * Today's instincts: {@link #PER_DAY} different kinds, the same all day for one player. Evolving is only
     * offered once you have DNA in hand; night hunts from level 2.
     */
    /** Minecraft days per real hour of play (20-minute days). */
    public static final int DAYS_PER_HOUR = 3;

    /** The most DNA instincts can add in an hour, every instinct done every day (balance check). */
    public static int maxDnaPerHour(int bonded) {
        return DAYS_PER_HOUR * (PER_DAY * instinctDna(bonded) + ALL_DONE_DNA);
    }

    public static List<Kind> pick(long day, long playerSeed, int level) {
        return pick(day, playerSeed, level, Diet.OMNIVORE);
    }

    /**
     * Today's instincts for a creature with this diet (0.17.2): plant-eaters are never told to hunt and get
     * grazing instead, only plant-eaters graze, and a creature with no mouth isn't asked to eat.
     */
    public static List<Kind> pick(long day, long playerSeed, int level, Diet diet) {
        return pick(day, playerSeed, level, diet, Dwelling.LAND);
    }

    /** As above, for a creature born to this dwelling: each instinct is one it can do at home. */
    public static List<Kind> pick(long day, long playerSeed, int level, Diet diet, Dwelling born) {
        List<Kind> pool = homeTo(creaturePool(level, diet), born);
        Random r = new Random(day * 0x9E3779B97F4A7C15L ^ playerSeed);
        List<Kind> out = new ArrayList<>();
        while (out.size() < PER_DAY && !pool.isEmpty()) out.add(pool.remove(r.nextInt(pool.size())));
        return out;
    }

    /**
     * Today's instincts in the Tribe stage (0.18): tribe tasks (offerings, and for the chief a new hut and rival
     * gifts) mixed with exploring, digging and, for meat-eaters, hunting.
     */
    public static List<Kind> pickTribe(long day, long playerSeed, Diet diet, boolean chief) {
        return pickTribe(day, playerSeed, diet, chief, Dwelling.LAND);
    }

    /** As above, for a creature born to this dwelling. */
    public static List<Kind> pickTribe(long day, long playerSeed, Diet diet, boolean chief, Dwelling born) {
        List<Kind> pool = homeTo(tribePool(diet, chief), born);
        Random r = new Random(day * 0x9E3779B97F4A7C15L ^ playerSeed ^ 0x7121BEL);
        List<Kind> out = new ArrayList<>();
        // At least one tribe task each day, then any.
        List<Kind> tribeOnly = pool.stream().filter(k -> k.tribe).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        Kind first = tribeOnly.get(r.nextInt(tribeOnly.size()));
        out.add(first);
        pool.remove(first);
        while (out.size() < PER_DAY && !pool.isEmpty()) out.add(pool.remove(r.nextInt(pool.size())));
        return out;
    }

    /**
     * The same pool for one born to this dwelling. The seas have nine biomes in all and the caves three of their own, so
     * a new one a day soon runs out there: a journey of about the length a new biome takes stands in for it.
     */
    static List<Kind> homeTo(List<Kind> pool, Dwelling born) {
        if (born == Dwelling.WATER || born == Dwelling.UNDERGROUND) pool.replaceAll(k -> k == Kind.BIOME ? Kind.ROAM : k);
        return pool;
    }

    static List<Kind> tribePool(Diet diet, boolean chief) {
        List<Kind> pool = new ArrayList<>(List.of(Kind.OFFER, Kind.BIOME, Kind.FOSSIL));
        if (chief) {
            pool.add(Kind.STAKE_HUT);
            pool.add(Kind.RIVAL_GIFT);
        }
        if (diet.eatsMeat()) pool.add(Kind.HUNT);
        return pool;
    }

    /**
     * A reroll: a kind to replace {@code old}, different from every kind in {@code today}, from the same pool. Null
     * when the pool has nothing else.
     */
    public static Kind reroll(List<Kind> today, Kind old, long day, long playerSeed, int level, Diet diet, boolean tribe, boolean chief) {
        return reroll(today, old, day, playerSeed, level, diet, tribe, chief, Dwelling.LAND);
    }

    /** As above, for a creature born to this dwelling. */
    public static Kind reroll(List<Kind> today, Kind old, long day, long playerSeed, int level, Diet diet, boolean tribe, boolean chief, Dwelling born) {
        List<Kind> pool = homeTo(tribe ? tribePool(diet, chief) : creaturePool(level, diet), born);
        pool.removeAll(today);
        if (pool.isEmpty()) return null;
        Random r = new Random(day * 0x2545F4914F6CDD1DL ^ playerSeed ^ old.ordinal());
        return pool.get(r.nextInt(pool.size()));
    }

    static List<Kind> creaturePool(int level, Diet diet) {
        List<Kind> pool = new ArrayList<>();
        for (Kind k : Kind.values()) if (!k.tribe && k != Kind.ROAM) pool.add(k);
        if (level < 2) pool.remove(Kind.NIGHT_HUNT);
        if (!diet.eatsMeat() && diet.eatsPlants()) {
            pool.remove(Kind.HUNT);
            pool.remove(Kind.NIGHT_HUNT);
        } else {
            pool.remove(Kind.GRAZE);
        }
        if (diet == Diet.NONE) pool.remove(Kind.EAT);
        return pool;
    }

    // ---- night ----------------------------------------------------------------------------------------------

    /** Hunting and impressing pay this much more at night. */
    public static final double NIGHT_DNA = 1.15;
    /** At night, meat-eaters' attack range on wary or hostile players grows by this much, and neutral ones attack
     *  players who come within {@link #NIGHT_NEUTRAL_RANGE}. */
    public static final double NIGHT_RANGE = 1.5, NIGHT_NEUTRAL_RANGE = 4;

    public static int atNight(int dna, boolean night) {
        return night ? (int) Math.ceil(dna * NIGHT_DNA) : dna;
    }

    // ---- species collection -----------------------------------------------------------------------------------

    /** Bonded (Allied or Dominated) species counts that give lasting perks. */
    public static final int[] COLLECTION = {3, 6, 10};

    /** Extra pack slots from bonded species: one at 3, another at 10. */
    public static int bonusPackSlots(int bonded) {
        return (bonded >= COLLECTION[0] ? 1 : 0) + (bonded >= COLLECTION[2] ? 1 : 0);
    }

    /** DNA per instinct (bonded species don't change it, so the level pacing holds). */
    public static int instinctDna(int bonded) {
        return INSTINCT_DNA;
    }

    /** From 6 bonded species, neutral predators no longer get bold with you at night. */
    public static boolean feared(int bonded) {
        return bonded >= COLLECTION[1];
    }

    /** What reaching {@code bonded} species gives, or empty if it is not a milestone. */
    public static String collectionPerk(int bonded) {
        if (bonded == COLLECTION[0]) return "an extra pack slot";
        if (bonded == COLLECTION[1]) return "safe nights: neutral predators leave you alone after dark";
        if (bonded == COLLECTION[2]) return "another pack slot";
        return "";
    }

    /** The next collection milestone above {@code bonded}, or -1. */
    public static int nextCollection(int bonded) {
        for (int c : COLLECTION) if (bonded < c) return c;
        return -1;
    }
}
