package dev.primordia.core.remains;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.remains.RemainsRules.Rank;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * Keepsakes (creature loot, step 2): the one non-vanilla loot item. A named piece of one creature that remembers its
 * part, its species, the day and how you came by it. They are rare: a take gives one only on a clean kill or from an
 * alpha or bigger, and befriended creatures give them by shedding, moulting and nest gifts. A Keepsake carries no
 * DNA; it fills the species' body outline in the journal, whose sixth study rung is "Know its body".
 */
public final class Keepsakes {
    private Keepsakes() {}

    /** How you came by a piece. Warlike buyers want Taken, friendly ones Given, builders Found. */
    public enum Stamp {
        TAKEN("Taken"), GIVEN("Given"), FOUND("Found");

        public final String title;

        Stamp(String title) { this.title = title; }

        public String id() { return name().toLowerCase(Locale.ROOT); }

        public static Optional<Stamp> parse(String s) {
            for (Stamp st : values()) if (st.id().equalsIgnoreCase(s)) return Optional.of(st);
            return Optional.empty();
        }
    }

    /**
     * Chance an impressed creature sheds a piece for you on the spot. 0.5, not the design's 0.3, so the friendly route
     * keeps up with hunting (balance pass, see LootPerHourSim in the tests).
     */
    public static final double IMPRESS_SHED_CHANCE = 0.5;
    /**
     * A Given piece (shed, moult or nest gift) comes with the vanilla items of this many takes of its part, so
     * befriending yields bone, leather and feathers too and does not fall behind hunting (balance pass).
     */
    public static final int GIVEN_ITEM_ROLLS = 2;
    /** A fed pack member moults a piece this many days after its last one. */
    public static final int MOULT_DAYS = 3;
    /** An allied herd leaves a gift at its nest this many days after its last one for you. */
    public static final int GIFT_DAYS = 3;

    /**
     * The stamp a take from Remains gives, if any. Your own kill gives a Taken piece when it was clean or the body was
     * an alpha or bigger; someone else's alpha or bigger gives a Found one. Ordinary rough kills give vanilla items only.
     */
    public static Optional<Stamp> fromTake(boolean maker, Rank rank, boolean clean, boolean partBurned) {
        if (partBurned) return Optional.empty();
        if (maker) return clean || rank != Rank.ORDINARY ? Optional.of(Stamp.TAKEN) : Optional.empty();
        return rank != Rank.ORDINARY ? Optional.of(Stamp.FOUND) : Optional.empty();
    }

    /**
     * Whether a new piece is handed over as an item. Playtest: Keepsakes filled the inventory too fast, so an
     * ordinary creature's piece you already hold in your journal is not given again; pieces from alphas and bigger
     * always are, as spares for tips, racks and trade.
     */
    public static boolean givesItem(boolean alreadyHeld, Rank rank) {
        return !alreadyHeld || rank != Rank.ORDINARY;
    }

    /** Keepsakes of the same piece, species, stamp and rank stack this high (they no longer carry a day). */
    public static final int STACK = 16;

    /** The vanilla items that come with a Given piece of this part: {@link #GIVEN_ITEM_ROLLS} takes' worth, merged by item. */
    public static List<RemainsRules.Drop> givenDrops(dev.primordia.core.part.PartDefinition def, RandomGenerator rng) {
        Map<String, Integer> n = new java.util.LinkedHashMap<>();
        for (int i = 0; i < GIVEN_ITEM_ROLLS; i++)
            for (RemainsRules.Drop d : RemainsRules.drops(def, false, rng)) n.merge(d.item(), d.count(), Integer::sum);
        List<RemainsRules.Drop> out = new ArrayList<>();
        n.forEach((item, c) -> out.add(new RemainsRules.Drop(item, c)));
        return out;
    }

    /** The parts that make up a species' body outline: each base part once, in body order. */
    public static List<String> outline(Genome g) {
        Set<String> out = new LinkedHashSet<>();
        for (PartPlacement p : g.parts()) out.add(PartTiers.baseOf(p.partId()));
        return new ArrayList<>(out);
    }

    /** True once every part of the outline has a piece. */
    public static boolean complete(List<String> outline, Map<String, String> pieces) {
        if (outline.isEmpty()) return false;
        for (String part : outline) if (!pieces.containsKey(part)) return false;
        return true;
    }

    /** How many outline parts have a piece. */
    public static int held(List<String> outline, Map<String, String> pieces) {
        int n = 0;
        for (String part : outline) if (pieces.containsKey(part)) n++;
        return n;
    }

    /**
     * The part a befriended creature sheds or gifts: one you don't have a piece of yet if there is one, so the outline
     * fills, else any part of its body.
     */
    public static Optional<String> pickShed(Genome g, Map<String, String> pieces, RandomGenerator rng) {
        List<String> all = outline(g);
        if (all.isEmpty()) return Optional.empty();
        List<String> missing = new ArrayList<>();
        for (String p : all) if (!pieces.containsKey(p)) missing.add(p);
        List<String> from = missing.isEmpty() ? all : missing;
        return Optional.of(from.get(rng.nextInt(from.size())));
    }

    /** Whether a pack member moults today: it was fed since its last moult and {@link #MOULT_DAYS} have passed. */
    public static boolean moults(long today, long lastMoultDay, boolean fedSince) {
        return fedSince && today - lastMoultDay >= MOULT_DAYS;
    }

    /** Whether an allied herd's nest has a gift for you today. {@code lastGiftDay} is -1 before the first. */
    public static boolean giftReady(long today, long lastGiftDay) {
        return lastGiftDay < 0 || today - lastGiftDay >= GIFT_DAYS;
    }

    /** The name a Keepsake shows: "Tail club of a Thornback". */
    public static String title(String partName, String speciesName) {
        return speciesName == null || speciesName.isEmpty() ? partName : partName + " of a " + speciesName;
    }
}
