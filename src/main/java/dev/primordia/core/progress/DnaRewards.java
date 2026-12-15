package dev.primordia.core.progress;

import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * How much DNA each survival action is worth. Kept here, free of Minecraft, so the balance is testable and
 * easy to tune in one place.
 */
public final class DnaRewards {
    private DnaRewards() {}

    /** DNA for discovering a biome the player hasn't been to before. */
    public static final int NEW_BIOME = 15;
    /** Fossil DNA range when no part is unlocked. */
    public static final int FOSSIL_MIN = 8, FOSSIL_MAX = 20;
    /** Chance that a fossil holds a part, when the biome has parts the player hasn't unlocked yet. */
    public static final double FOSSIL_PART_CHANCE = 0.35;
    /** A Genetic Sample of a part the player already has is turned into this much DNA. */
    public static final int DUPLICATE_SAMPLE = 25;

    /**
     * DNA for a kill, by the victim's max health (in half-hearts). A zombie (20) is worth 5, a cow (10) 3,
     * a warden (500) the cap of 40. Hostile mobs are worth 50% more. A kill by the player while their
     * creature is nearby counts half.
     */
    public static int kill(double victimMaxHealth, boolean hostile, boolean byCreature) {
        double base = 1 + victimMaxHealth / 5.0;
        if (hostile) base *= 1.5;
        if (!byCreature) base *= 0.5;
        return (int) Math.max(1, Math.min(40, Math.round(base)));
    }

    /**
     * DNA for feeding a creature. Worth the food's nutrition, then less for each recent meal so feeding
     * can't be spammed: full value for the first meal, half for the second, a third for the third...
     *
     * @param recentMeals meals this creature had in the last few minutes, before this one
     */
    public static int food(int nutrition, int recentMeals) {
        if (nutrition <= 0) return 0;
        return (int) Math.floor(nutrition / (1.0 + Math.max(0, recentMeals)));
    }

    /** What a fossil gives: either a part to unlock, or some DNA. */
    public record FossilFind(Optional<String> part, int dna) {}

    /**
     * Opens a fossil.
     *
     * @param candidates parts this fossil's biome can hold that the player hasn't unlocked
     */
    public static FossilFind fossil(List<String> candidates, RandomGenerator random) {
        if (!candidates.isEmpty() && random.nextDouble() < FOSSIL_PART_CHANCE) {
            return new FossilFind(Optional.of(candidates.get(random.nextInt(candidates.size()))), 0);
        }
        return new FossilFind(Optional.empty(), FOSSIL_MIN + random.nextInt(FOSSIL_MAX - FOSSIL_MIN + 1));
    }

    // ---- evolution level -----------------------------------------------------------------------------------

    /** Lifetime DNA needed for levels 1 to 5. */
    public static final int[] LEVEL_DNA = {0, 300, 900, 2000, 4000};
    public static final int MAX_LEVEL = LEVEL_DNA.length;

    /** Evolution level from all the DNA you've ever earned (spending never lowers it). */
    public static int level(int lifetimeDna) {
        int level = 1;
        for (int i = 1; i < LEVEL_DNA.length; i++) if (lifetimeDna >= LEVEL_DNA[i]) level = i + 1;
        return level;
    }

    /** Lifetime DNA for the next level, or -1 at the top. */
    public static int nextLevelDna(int level) {
        return level >= MAX_LEVEL ? -1 : LEVEL_DNA[level];
    }

    /** How many befriended creatures can follow you at each level. */
    public static int packSlots(int level) {
        return switch (Math.max(1, Math.min(MAX_LEVEL, level))) {
            case 1 -> 2;
            case 2, 3 -> 3;
            case 4 -> 4;
            default -> 5;
        };
    }
}
