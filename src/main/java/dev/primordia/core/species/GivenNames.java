package dev.primordia.core.species;

import java.util.Collection;
import java.util.Random;

/**
 * A creature's own name (playtest 0.25.10: "they should all have names ... it makes it more personal since this is a
 * first person game"). Built from syllables the way species names are, so the pool doesn't run out: a start sound,
 * a vowel, sometimes a second pair, and an ending. Each species draws on its own few sounds
 * ({@link #SPECIES_STARTS} starts, {@link #SPECIES_VOWELS} vowels, {@link #SPECIES_ENDS} endings, picked by the
 * species' name), so a tribe's names sound alike and another species' names sound different. That gives
 * up to {@link #perSpecies()} names for one species, and about 925,000 over all of them, less the few that
 * {@link #blocked} throws away.
 */
public final class GivenNames {
    private GivenNames() {}

    private static final String[] STARTS = {"B", "D", "F", "G", "H", "J", "K", "L", "M", "N", "P", "R", "S", "T", "V", "W",
            "Y", "Z", "Br", "Dr", "Kr", "Sh", "Th", "Ch"};
    private static final String[] VOWELS = {"a", "e", "i", "o", "u", "ai", "ee", "oo", "ia", "ou"};
    private static final String[] ENDS = {"k", "n", "r", "sh", "m", "l", "x", "t", "th", "s", "p", "g", "nd", "rr", "z", ""};
    static final int SPECIES_STARTS = 6, SPECIES_VOWELS = 4, SPECIES_ENDS = 5;
    /** Chance of a second syllable ("Miko" becomes "Mikoral"). */
    private static final double LONG_CHANCE = 0.55;
    private static final int TRIES = 40;
    /**
     * Sounds a name may not contain, compared in lower case: syllables can fall together into a rude or hurtful
     * word, and a name on a creature is in the player's face. A try that contains one is thrown away.
     */
    private static final String[] BLOCKED = {"shit", "shat", "fuk", "fuc", "fook", "dik", "dick", "kok", "cock", "kum", "cum", "tit",
            "ass", "arse", "piss", "poo", "pee", "wank", "slut", "hor", "whor", "rape", "rap", "nig", "neg", "nag", "fag", "gai", "gay",
            "kik", "kyk", "jew", "jap", "chink", "gook", "spic", "koon", "coon", "paki", "tard", "nazi", "hitl", "kil", "die", "dead",
            "sex", "anal", "anus", "boob", "bum", "but", "twat", "cunt", "kunt", "dam", "hel", "sukk", "suk", "homo", "lez", "pedo",
            "porn", "puss", "nob", "knob", "git", "bich", "bitch", "bast", "prik", "prick", "tos", "jiz", "jis", "meth", "wop", "dago"};

    /** Whether a name holds a blocked sound. */
    public static boolean blocked(String name) {
        String n = name.toLowerCase(java.util.Locale.ROOT);
        for (String b : BLOCKED) if (n.contains(b)) return true;
        return false;
    }


    /** How many different names one species can give. */
    public static int perSpecies() {
        int pair = SPECIES_STARTS * SPECIES_VOWELS;
        return pair * SPECIES_ENDS + pair * pair * SPECIES_ENDS;
    }

    /**
     * A name in {@code species}' sounds that none of {@code taken} carries (compared without case), so no two living
     * members of a tribe, town or pack share one. {@code seed} picks it; the same inputs give the same name.
     */
    public static String pick(String species, long seed, Collection<String> taken) {
        Random flavour = new Random(species.toLowerCase(java.util.Locale.ROOT).hashCode() * 0x9E3779B97F4A7C15L);
        String[] starts = some(STARTS, SPECIES_STARTS, flavour), vowels = some(VOWELS, SPECIES_VOWELS, flavour), ends = some(ENDS, SPECIES_ENDS, flavour);
        Random rng = new Random(seed);
        String name = "";
        for (int i = 0; i < TRIES; i++) {
            String tried = build(starts, vowels, ends, rng);
            if (blocked(tried)) continue;
            name = tried;
            if (free(name, taken)) return name;
        }
        if (name.isEmpty()) name = "Kin"; // every try was blocked: a plain word, numbered below if taken
        else if (free(name, taken)) return name;
        // A very full tribe: number the last try rather than repeat a name.
        for (int n = 2; ; n++) if (free(name + " " + n, taken)) return name + " " + n;
    }

    private static String build(String[] starts, String[] vowels, String[] ends, Random rng) {
        StringBuilder b = new StringBuilder(starts[rng.nextInt(starts.length)]).append(vowels[rng.nextInt(vowels.length)]);
        if (rng.nextDouble() < LONG_CHANCE)
            b.append(starts[rng.nextInt(starts.length)].toLowerCase(java.util.Locale.ROOT)).append(vowels[rng.nextInt(vowels.length)]);
        return b.append(ends[rng.nextInt(ends.length)]).toString();
    }

    private static boolean free(String name, Collection<String> taken) {
        for (String t : taken) if (t.equalsIgnoreCase(name)) return false;
        return true;
    }

    /** {@code n} different entries of {@code from}, chosen by {@code rng}. */
    private static String[] some(String[] from, int n, Random rng) {
        String[] pool = from.clone();
        for (int i = 0; i < n; i++) {
            int j = i + rng.nextInt(pool.length - i);
            String t = pool[i];
            pool[i] = pool[j];
            pool[j] = t;
        }
        return java.util.Arrays.copyOf(pool, n);
    }
}
