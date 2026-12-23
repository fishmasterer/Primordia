package dev.primordia.core.galaxy;

import java.util.SplittableRandom;

/** Star names, put together from syllables that stay easy to say in any order. */
final class StarNames {
    private StarNames() {}

    private static final String[] FIRST = {"Al", "Bel", "Cor", "Dra", "El", "Fen", "Gal", "Hal", "Ist", "Jor", "Kel", "Lyr", "Mir", "Nor",
            "Or", "Pel", "Quil", "Ras", "Sel", "Tor", "Ul", "Ver", "Wen", "Yor", "Zan"};
    private static final String[] MIDDLE = {"a", "e", "i", "o", "u", "ae", "ia", "ora", "eli", "ume"};
    private static final String[] LAST = {"dar", "len", "mir", "nis", "phe", "ra", "ris", "ros", "sha", "th", "tis", "von", "xis", "zar"};

    static String make(SplittableRandom r) {
        return FIRST[r.nextInt(FIRST.length)] + MIDDLE[r.nextInt(MIDDLE.length)] + LAST[r.nextInt(LAST.length)];
    }

    /** A name of two words, for the Reach: over a million of them, and none is a core star's. */
    static String two(SplittableRandom r) {
        return make(r) + " " + FIRST[r.nextInt(FIRST.length)] + LAST[r.nextInt(LAST.length)];
    }
}
