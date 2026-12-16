package dev.primordia.core.progress;

import java.util.ArrayList;
import java.util.List;

/**
 * The creature-stage loop's guidance and milestones (0.12.0): what the goal tracker shows next, what each level
 * opens up, and when a species becomes Allied or Dominated. Pure numbers, so the core tests can check them.
 */
public final class CreatureGoals {
    private CreatureGoals() {}

    /** Goals shown at once on the HUD tracker. */
    public static final int SHOWN = 3;

    // ---- levels ---------------------------------------------------------------------------------------------

    /** Complexity cap by level (1 to 5): each level lets your creature grow more complex. */
    public static final int[] COMPLEXITY_CAP = {70, 80, 90, 100, 100};

    public static int complexityCap(int level) {
        return COMPLEXITY_CAP[Math.max(1, Math.min(COMPLEXITY_CAP.length, level)) - 1];
    }

    /** What reaching {@code level} opens up, one line each, for the level-up message. */
    public static List<String> perks(int level) {
        List<String> out = new ArrayList<>();
        if (complexityCap(level) > complexityCap(level - 1)) out.add("Complexity cap " + complexityCap(level));
        if (DnaRewards.packSlots(level) > DnaRewards.packSlots(level - 1)) out.add("Pack of " + DnaRewards.packSlots(level));
        if (level == StageGoals.LAIR_MAP_LEVEL) out.add("Fossils can hold the apex lair map");
        if (level >= DnaRewards.MAX_LEVEL) out.add("Your play-style ability");
        return out;
    }

    // ---- species milestones ---------------------------------------------------------------------------------

    /** A player's settled relationship with a whole species. Whichever milestone comes first sticks. */
    public enum Bond {
        NONE(""), ALLIED("Allied"), DOMINATED("Dominated");

        public final String displayName;

        Bond(String displayName) { this.displayName = displayName; }

        public static Bond parse(String s) {
            for (Bond b : values()) if (b.name().equalsIgnoreCase(s)) return b;
            return NONE;
        }
    }

    /** Befriend this many of a species to ally it, or hunt this many to dominate it. */
    public static final int ALLY_AT = 3, DOMINATE_AT = 5;
    /** DNA for reaching either milestone (plus one of the species' parts you don't have). */
    public static final int BOND_DNA = 150;
    /** Dominated species flee from you within this range, and their meat-eaters never attack you. */
    public static final float DOMINATED_FLEE = 12;
    /** An Allied species near you leaves you a gift at most once a day. */
    public static final int GIFT_DNA = 20;
    public static final double GIFT_RANGE = 12;

    /** The bond after a befriend or hunt; an existing bond never changes. */
    public static Bond bond(Bond current, int befriended, int hunted) {
        if (current != Bond.NONE) return current;
        if (befriended >= ALLY_AT) return Bond.ALLIED;
        if (hunted >= DOMINATE_AT) return Bond.DOMINATED;
        return Bond.NONE;
    }

    /** How close a species is to a milestone, 0 to 1 (the nearer of the two routes). */
    public static double bondProgress(int befriended, int hunted) {
        return Math.min(1, Math.max(befriended / (double) ALLY_AT, hunted / (double) DOMINATE_AT));
    }

    // ---- the goal tracker -----------------------------------------------------------------------------------

    /** One line on the tracker; {@code need} 0 means no progress bar. */
    public record Goal(String text, int have, int need) {}

    /** The nearest species to a milestone, or null if none is under way. */
    public record SpeciesStep(String name, int befriended, int hunted) {}

    /**
     * What the tracker needs to know about a player.
     *
     * @param affordableParts unlocked parts not on your body that your DNA could buy now
     * @param speciesMet      species you have met; {@code speciesBonded} of them Allied or Dominated
     * @param nearest         the species closest to a milestone (null if none met yet or all bonded)
     */
    public record Snapshot(int level, int lifetimeDna, int dna, int affordableParts, boolean hasNest,
                           int speciesMet, int speciesBonded, SpeciesStep nearest, int alphasDealt,
                           boolean apexDealt, boolean hasLairMap, boolean fromTidePool) {}

    public static List<Goal> goals(Snapshot s) {
        List<Goal> out = new ArrayList<>();
        if (StageGoals.complete(s.level(), s.apexDealt())) {
            out.add(new Goal("Ready for the Tribe stage", 0, 0));
            return out;
        }
        if (!s.hasNest()) out.add(new Goal("Place a Nest to call home", 0, 0));
        if (s.affordableParts() > 0) {
            out.add(new Goal("Evolve at Nest: " + s.affordableParts() + " ready", 0, 0));
        }
        int next = DnaRewards.nextLevelDna(s.level());
        if (next > 0) {
            int prev = s.level() > 1 ? DnaRewards.LEVEL_DNA[s.level() - 1] : 0;
            out.add(new Goal("Reach level " + (s.level() + 1), Math.max(0, s.lifetimeDna() - prev), next - prev));
        }
        if (s.nearest() != null) {
            SpeciesStep n = s.nearest();
            if (n.hunted() > n.befriended() * DOMINATE_AT / (double) ALLY_AT)
                out.add(new Goal("Dominate the " + n.name(), n.hunted(), DOMINATE_AT));
            else out.add(new Goal("Ally the " + n.name(), n.befriended(), ALLY_AT));
        } else if (s.speciesMet() == 0 || s.speciesBonded() == s.speciesMet()) {
            out.add(new Goal(s.speciesMet() == 0 ? "Meet a wild species" : "Find a species you haven't met", 0, 0));
        }
        if (s.level() < StageGoals.LAIR_MAP_LEVEL) {
            if (s.alphasDealt() == 0) out.add(new Goal("Befriend or defeat a herd alpha", 0, 0));
            out.add(new Goal("Dig fossils for DNA and parts", 0, 0));
        } else if (!s.apexDealt()) {
            out.add(new Goal(s.hasLairMap() ? "Face the apex at its lair" : "Dig fossils for the apex lair map", 0, 0));
        }
        return out.size() > SHOWN ? List.copyOf(out.subList(0, SHOWN)) : out;
    }
}
