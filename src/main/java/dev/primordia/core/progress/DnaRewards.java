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
    public static final int FOSSIL_MIN = 5, FOSSIL_MAX = 12;
    /** Chance that a fossil holds a part, when the biome has parts the player hasn't unlocked yet. */
    public static final double FOSSIL_PART_CHANCE = 0.35;
    /** A Genetic Sample of a part the player already has is turned into this much DNA (pocket change since 0.18). */
    public static final int DUPLICATE_SAMPLE = 4;
    /**
     * Anti-farming for kills: this many recent kills of the same kind pay in full; after that each one pays
     * less ({@code FREE / (recent + 1)}), down to nothing for a mob farm. One recent kill is forgotten every
     * {@link #KILL_MEMORY_TICKS}.
     */
    public static final int KILL_FREE_REPEATS = 4;
    public static final int KILL_MEMORY_TICKS = 600;
    /** A meal pays this share of its nutrition in DNA (rounded up), before the repeat-meal falloff. Pocket change
     *  since 0.18: the study ladder and Daily Instincts carry the stage, not eating. */
    public static final double FOOD_DNA_SHARE = 0.2;
    /** Kills pay this share of {@link #killBase} (0.18): pocket change, so the study ladder's firsts carry the stage. */
    public static final double KILL_SHARE = 0.15;
    /** The most one kill can pay. */
    public static final int KILL_CAP = 12;

    /**
     * A creature's worth by its max health (in half-hearts), before the kill share: a zombie (20) is 8, a cow (10)
     * 3, a warden (500) the cap of 40. Hostile mobs are worth 50% more; a kill by the player while their creature
     * is nearby counts half. Impressing is priced from this too.
     */
    public static int killBase(double victimMaxHealth, boolean hostile, boolean byCreature) {
        double base = 1 + victimMaxHealth / 5.0;
        if (hostile) base *= 1.5;
        if (!byCreature) base *= 0.5;
        return (int) Math.max(1, Math.min(40, Math.round(base)));
    }

    /** DNA for a kill: {@link #KILL_SHARE} of {@link #killBase}, at least 1 and at most {@link #KILL_CAP}. A zombie pays 2. */
    public static int kill(double victimMaxHealth, boolean hostile, boolean byCreature) {
        return (int) Math.max(1, Math.min(KILL_CAP, Math.round(killBase(victimMaxHealth, hostile, byCreature) * KILL_SHARE)));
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
        return fossil(candidates, random, FOSSIL_PART_CHANCE);
    }

    /** A Fossil uncovered with a brush (second vanilla audit, finding 5): slower, and a better chance of a part. */
    public static final double BRUSHED_FOSSIL_PART_CHANCE = 0.5;

    /** As {@link #fossil(List, RandomGenerator)} with its own chance of a part. */
    public static FossilFind fossil(List<String> candidates, RandomGenerator random, double partChance) {
        if (!candidates.isEmpty() && random.nextDouble() < partChance) {
            return new FossilFind(Optional.of(candidates.get(random.nextInt(candidates.size()))), 0);
        }
        return new FossilFind(Optional.empty(), FOSSIL_MIN + random.nextInt(FOSSIL_MAX - FOSSIL_MIN + 1));
    }

    // ---- evolution level -----------------------------------------------------------------------------------

    /** Lifetime DNA needed for levels 1 to 5. */
    public static final int[] LEVEL_DNA = {0, 500, 1350, 2950, 4950};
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

    // ---- growth steps between levels 4 and 5 (0.17) -------------------------------------------------------

    /**
     * Lifetime DNA for the three growth steps that split the long climb from level 4 to level 5 into rewards
     * about 50 minutes apart: step 1 and 3 raise the complexity cap and add a heart, step 2 brings the play
     * style ability. Level 5 itself counts as all three steps done.
     */
    public static final int[] GROWTH_STEP_DNA = {3450, 3950, 4450};
    public static final int GROWTH_STEPS = GROWTH_STEP_DNA.length;
    /** The growth step that brings the play-style ability. */
    public static final int STYLE_STEP = 2;

    /** Growth steps reached, 0 to 3, from all the DNA you've ever earned. */
    public static int growthSteps(int lifetimeDna) {
        int n = 0;
        for (int at : GROWTH_STEP_DNA) if (lifetimeDna >= at) n++;
        return n;
    }

    /** Extra health (half hearts) from growth steps: one heart at step 1 and one at step 3. */
    public static int growthHealth(int lifetimeDna) {
        int steps = growthSteps(lifetimeDna);
        return (steps >= 1 ? 2 : 0) + (steps >= 3 ? 2 : 0);
    }

    /** The next growth step or level to aim at: lifetime DNA it starts and ends at, or null at the top. */
    public record Milestone(boolean step, int number, int from, int to) {}

    public static Milestone nextMilestone(int lifetimeDna) {
        int level = level(lifetimeDna);
        if (level >= MAX_LEVEL) return null;
        if (level == MAX_LEVEL - 1) {
            int steps = growthSteps(lifetimeDna);
            int from = steps == 0 ? LEVEL_DNA[level - 1] : GROWTH_STEP_DNA[steps - 1];
            return steps < GROWTH_STEPS ? new Milestone(true, steps + 1, from, GROWTH_STEP_DNA[steps])
                    : new Milestone(false, MAX_LEVEL, from, LEVEL_DNA[MAX_LEVEL - 1]);
        }
        return new Milestone(false, level + 1, LEVEL_DNA[level - 1], LEVEL_DNA[level]);
    }

    /** How far you are to the next growth step or level, 0 to 1 (1 at the top). Fills four times at level 4. */
    public static double milestoneProgress(int lifetimeDna) {
        Milestone m = nextMilestone(lifetimeDna);
        return m == null ? 1 : Math.max(0, Math.min(1, (lifetimeDna - m.from()) / (double) Math.max(1, m.to() - m.from())));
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
