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

    /**
     * Complexity cap by level (1 to 5): each level lets your creature grow more complex. Between levels 4 and 5
     * the growth steps raise it to 105, then 110 (see {@link #complexityCapFor}).
     */
    public static final int[] COMPLEXITY_CAP = {70, 80, 90, 100, 110};
    /** The cap after growth step 1 (step 3 reaches the level 5 cap). */
    public static final int STEP_ONE_CAP = 105;

    public static int complexityCap(int level) {
        return COMPLEXITY_CAP[Math.max(1, Math.min(COMPLEXITY_CAP.length, level)) - 1];
    }

    /** The cap from all the DNA you've ever earned: the level's cap, raised by growth steps 1 and 3. */
    public static int complexityCapFor(int lifetimeDna) {
        int cap = complexityCap(DnaRewards.level(lifetimeDna));
        int steps = DnaRewards.growthSteps(lifetimeDna);
        if (steps >= 3) return Math.max(cap, COMPLEXITY_CAP[COMPLEXITY_CAP.length - 1]);
        if (steps >= 1) return Math.max(cap, STEP_ONE_CAP);
        return cap;
    }

    /**
     * As above, raised by the Tribe and Civilization wins ({@link BodyGrowth#capBonus}): your body keeps evolving
     * after the Creature stage.
     */
    public static int complexityCapFor(int lifetimeDna, java.util.Set<String> growth) {
        return Math.min(BodyGrowth.MAX_CAP, complexityCapFor(lifetimeDna) + BodyGrowth.capBonus(growth));
    }

    /** What reaching growth step {@code step} (1 to 3) opens up, one line each. */
    public static List<String> stepPerks(int step) {
        return switch (step) {
            case 1 -> List.of("Complexity cap " + STEP_ONE_CAP, "One extra heart");
            case 2 -> List.of("Your play-style ability");
            case 3 -> List.of("Complexity cap " + COMPLEXITY_CAP[COMPLEXITY_CAP.length - 1], "One extra heart");
            default -> List.of();
        };
    }

    /** What reaching {@code level} opens up, one line each, for the level-up message. */
    public static List<String> perks(int level) {
        List<String> out = new ArrayList<>();
        // Level 5's cap and ability come with the growth steps before it, so it only adds the pack slot.
        if (level < DnaRewards.MAX_LEVEL && complexityCap(level) > complexityCap(level - 1)) out.add("Complexity cap " + complexityCap(level));
        if (DnaRewards.packSlots(level) > DnaRewards.packSlots(level - 1)) out.add("Pack of " + DnaRewards.packSlots(level));
        if (level == StageGoals.LAIR_MAP_LEVEL) out.add("Your next fossil holds the apex lair map");
        if (level == DnaRewards.MAX_LEVEL - 1) out.add("Three growth steps to level " + DnaRewards.MAX_LEVEL);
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
    public static final int BOND_DNA = 30;
    /** Dominated species flee from you within this range, and their meat-eaters never attack you. */
    public static final float DOMINATED_FLEE = 12;
    /** An Allied species near you leaves you a gift at most once a day. */
    public static final int GIFT_DNA = 10;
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

    /**
     * One line on the tracker; {@code need} 0 means no progress bar. {@code where} says what place the Goal Scent
     * compass should lead to for it, with {@code subject} naming the species for {@link Where#SPECIES}.
     */
    public record Goal(String text, int have, int need, Where where, String subject) {
        public Goal(String text, int have, int need) {
            this(text, have, need, Where.NONE, "");
        }

        public Goal(String text, Where where) {
            this(text, 0, 0, where, "");
        }
    }

    /** What a goal's place is, for the Goal Scent (0.17.2). NONE goals have no place and the scent skips them. */
    public enum Where { NONE, NEST, SPECIES, NEW_SPECIES, ALPHA, FOSSIL, LAIR }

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
            out.add(new Goal("Evolve at Nest: " + s.affordableParts() + " ready", Where.NEST));
        }
        DnaRewards.Milestone m = DnaRewards.nextMilestone(s.lifetimeDna());
        if (m != null) {
            String text = m.step() ? "Growth step " + m.number() + " of " + DnaRewards.GROWTH_STEPS : "Reach level " + m.number();
            out.add(new Goal(text, Math.max(0, s.lifetimeDna() - m.from()), m.to() - m.from()));
        }
        if (s.nearest() != null) {
            SpeciesStep n = s.nearest();
            if (n.hunted() > n.befriended() * DOMINATE_AT / (double) ALLY_AT)
                out.add(new Goal("Dominate the " + n.name(), n.hunted(), DOMINATE_AT, Where.SPECIES, n.name()));
            else out.add(new Goal("Ally the " + n.name(), n.befriended(), ALLY_AT, Where.SPECIES, n.name()));
        } else if (s.speciesMet() == 0 || s.speciesBonded() == s.speciesMet()) {
            out.add(new Goal(s.speciesMet() == 0 ? "Meet a wild species" : "Find a species you haven't met", Where.NEW_SPECIES));
        }
        if (s.level() < StageGoals.LAIR_MAP_LEVEL) {
            if (s.alphasDealt() == 0) out.add(new Goal("Befriend or defeat a herd alpha", Where.ALPHA));
            out.add(new Goal("Dig fossils for DNA and parts", Where.FOSSIL));
        } else if (!s.apexDealt()) {
            out.add(s.hasLairMap() ? new Goal("Face the apex at its lair", Where.LAIR) : new Goal("Dig a fossil for the apex lair map", Where.FOSSIL));
        }
        return out.size() > SHOWN ? List.copyOf(out.subList(0, SHOWN)) : out;
    }
}
