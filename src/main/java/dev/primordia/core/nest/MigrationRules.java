package dev.primordia.core.nest;

import dev.primordia.core.progress.Diet;

import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Nest migration (0.11.0). On reaching levels 2, 3 and 4 you get a Migration Scent pointing 300 to 600 blocks away
 * to a biome that fits your diet. Arrive with half your pack and place a Nest there within three days for DNA and
 * more herd room at the new Nest. Ignoring it costs nothing, and the old Nest stays.
 */
public final class MigrationRules {
    private MigrationRules() {}

    /** Levels that give a Migration Scent. */
    public static final int[] SCENT_LEVELS = {2, 3, 4};
    public static final int MIN_DISTANCE = 300, MAX_DISTANCE = 600;
    /** How close to the site the new Nest must be placed. */
    public static final int ARRIVE_RADIUS = 32;
    /** Pack creatures count as "arrived with you" within this range of the new Nest. */
    public static final int PACK_RANGE = 24;
    /** Three Minecraft days, in ticks. */
    public static final long WINDOW_TICKS = 3 * 24000L;
    /** Extra herd room the new Nest gets. */
    public static final int HERD_BONUS = 2;
    /** Tries at finding a site in a biome that fits the diet before settling for any land biome. */
    public static final int SITE_TRIES = 24;

    /** Biome tags that suit no one: water. */
    public static final List<String> AVOID_TAGS = List.of("minecraft:is_ocean", "minecraft:is_deep_ocean", "minecraft:is_river");

    /**
     * The highest scent level newly reached, going from having been given scents up to {@code givenUpTo} to being
     * at {@code level}; 0 if none. A player who skips a level by earning lots of DNA at once gets one scent, not two.
     */
    public static int newScentLevel(int givenUpTo, int level) {
        int best = 0;
        for (int l : SCENT_LEVELS) if (l > givenUpTo && l <= level) best = l;
        return best;
    }

    /** DNA for finishing the migration that a scent at {@code scentLevel} started. */
    public static int rewardDna(int scentLevel) {
        return 100 + 50 * Math.max(0, scentLevel - 2);
    }

    /** "Arrive with half your pack": half the pack you had when the scent came, rounded up. A lone player needs none. */
    public static int requiredPack(int packWhenScented) {
        return (Math.max(0, packWhenScented) + 1) / 2;
    }

    /** Biome tags that fit a diet. Omnivores (and bodies with no mouth yet) are happy anywhere on land. */
    public static List<String> fittingTags(Diet diet) {
        return switch (diet) {
            case HERBIVORE -> List.of("minecraft:is_forest", "c:is_plains", "minecraft:is_savanna", "c:is_meadow", "c:is_jungle");
            case CARNIVORE -> List.of("minecraft:is_taiga", "minecraft:is_savanna", "minecraft:is_badlands", "c:is_snowy", "minecraft:is_mountain");
            default -> List.of();
        };
    }

    /** A site offset {dx, dz} between {@link #MIN_DISTANCE} and {@link #MAX_DISTANCE} blocks away. */
    public static int[] siteOffset(RandomGenerator rng) {
        double angle = rng.nextDouble() * Math.PI * 2;
        double dist = MIN_DISTANCE + rng.nextDouble() * (MAX_DISTANCE - MIN_DISTANCE);
        return new int[]{(int) Math.round(Math.cos(angle) * dist), (int) Math.round(Math.sin(angle) * dist)};
    }

    public static boolean arrived(long dx, long dz) {
        return dx * dx + dz * dz <= (long) ARRIVE_RADIUS * ARRIVE_RADIUS;
    }

    public static boolean expired(long issuedAt, long now) {
        return now - issuedAt > WINDOW_TICKS;
    }

    /** Expected DNA an hour over an 8-hour creature stage if every migration is done, for the DNA model. */
    public static double dnaPerHour(double stageHours) {
        int total = 0;
        for (int l : SCENT_LEVELS) total += rewardDna(l);
        return total / stageHours;
    }
}
