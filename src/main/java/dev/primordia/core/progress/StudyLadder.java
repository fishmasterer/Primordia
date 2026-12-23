package dev.primordia.core.progress;

import java.util.ArrayList;
import java.util.List;

/**
 * The study ladder (0.18): each wild species has five firsts to reach, and each pays DNA once. This is where most
 * creature-stage DNA comes from, so variety pays and repeating the same hunt or meal does not (kills, meals and
 * repeat impresses are pocket change, see {@link DnaRewards}).
 *
 * <p>Rungs are kept as a bit mask in the journal's species record. Bonding pays its own milestone reward
 * ({@link CreatureGoals#BOND_DNA}), so its rung shows on the ladder but adds nothing on top.
 */
public final class StudyLadder {
    private StudyLadder() {}

    public enum Rung {
        MEET("Meet", "met", 5),
        IMPRESS("Impress", "impressed", 20),
        DEFEAT("Defeat", "defeated", 20),
        BOND("Bond", "bonded with", 0),
        ALPHA("Beat its alpha", "beat the alpha of", 40),
        /** A Keepsake of every part of its body (creature loot, step 2). */
        KNOW_BODY("Know its body", "learned the whole body of", 30);

        public final String title, verb;
        /** DNA paid the first time this rung is reached for a species. */
        public final int dna;

        Rung(String title, String verb, int dna) {
            this.title = title;
            this.verb = verb;
            this.dna = dna;
        }

        public int bit() { return 1 << ordinal(); }
    }

    public static final int RUNGS = Rung.values().length;
    /** All five rungs. */
    public static final int FULL = (1 << RUNGS) - 1;
    /** DNA for finishing a species' whole ladder. */
    public static final int COMPLETE_DNA = 40;

    /**
     * Not a rung: the species was studied at a ship's Lab bench (docs/ship-interiors.md). It opens the field notes a first
     * befriending opens, pays nothing, and lies outside {@link #FULL}, so the ladder neither counts nor pays it.
     */
    public static final int ABOARD = 1 << 15;

    public static boolean aboard(int mask) {
        return (mask & ABOARD) != 0;
    }

    public static boolean has(int mask, Rung r) {
        return (mask & r.bit()) != 0;
    }

    public static int count(int mask) {
        return Integer.bitCount(mask & FULL);
    }

    /**
     * The rungs a species record had already reached when it was saved before the ladder existed: these count as
     * studied without paying again.
     */
    public static int fromOldRecord(int befriended, int hunted, boolean bonded) {
        int m = Rung.MEET.bit();
        if (befriended > 0) m |= Rung.IMPRESS.bit();
        if (hunted > 0) m |= Rung.DEFEAT.bit();
        if (bonded) m |= Rung.BOND.bit();
        return m;
    }

    /** What reaching a rung pays: its own DNA, plus {@link #COMPLETE_DNA} if it finishes the ladder. 0 if already had. */
    public static int pay(int mask, Rung r) {
        if (has(mask, r)) return 0;
        return r.dna + (count(mask | r.bit()) == RUNGS ? COMPLETE_DNA : 0);
    }

    /** The rungs not yet reached, in ladder order. */
    public static List<Rung> missing(int mask) {
        List<Rung> out = new ArrayList<>();
        for (Rung r : Rung.values()) if (!has(mask, r)) out.add(r);
        return out;
    }

    /** All the DNA one species' ladder can pay (bond's own milestone reward not included). */
    public static int perSpecies() {
        int sum = COMPLETE_DNA;
        for (Rung r : Rung.values()) sum += r.dna;
        return sum;
    }
}
