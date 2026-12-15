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
    public static final int DUPLICATE_SAMPLE = 10;
    /**
     * Anti-farming for kills: this many recent kills of the same kind pay in full; after that each one pays
     * less ({@code FREE / (recent + 1)}), down to nothing for a mob farm. One recent kill is forgotten every
     * {@link #KILL_MEMORY_TICKS}.
     */
    public static final int KILL_FREE_REPEATS = 4;
    public static final int KILL_MEMORY_TICKS = 600;
    /** A meal pays this share of its nutrition in DNA (rounded up), before the repeat-meal falloff. */
    public static final double FOOD_DNA_SHARE = 0.5;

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
     * {@link #kill(double, boolean, boolean)} with farm falloff.
     *
     * @param recentSameKind kills of this mob type by the same player (or their creatures) still remembered,
     *                       before this one
     */
    public static int kill(double victimMaxHealth, boolean hostile, boolean byCreature, int recentSameKind) {
        int full = kill(victimMaxHealth, hostile, byCreature);
        if (recentSameKind < KILL_FREE_REPEATS) return full;
        return (int) Math.floor(full * KILL_FREE_REPEATS / (recentSameKind + 1.0));
    }

    /**
     * DNA for feeding a creature. Worth half the food's nutrition (rounded up), then less for each recent meal so feeding
     * can't be spammed: full value for the first meal, half for the second, a third for the third...
     *
     * @param recentMeals meals this creature had in the last few minutes, before this one
     */
    public static int food(int nutrition, int recentMeals) {
        if (nutrition <= 0) return 0;
        return (int) Math.floor(Math.ceil(nutrition * FOOD_DNA_SHARE) / (1.0 + Math.max(0, recentMeals)));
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
}
