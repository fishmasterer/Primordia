package dev.primordia.core.progress;

import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartTiers;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Your body keeps evolving after the Creature stage (Fable's gameplay review, step 1): every big win in Tribe and
 * Civilization changes the creature, because that is the reward players came for.
 *
 * <ul>
 *   <li>Each rival tribe won raises the complexity cap by {@link #PER_RIVAL}, for up to {@link #RIVALS} rivals
 *       (110 to 125).</li>
 *   <li>Each town level raises it by {@link #PER_TOWN_LEVEL} (to 140 at town level 5).</li>
 *   <li>Each rival city won gives tier IV of one part line its species wears.</li>
 * </ul>
 *
 * The wins are kept as keys on the player ({@code rival:<id>}, {@code town_level:<n>}, {@code city:<id>}), so each
 * counts once, and disbanding and re-founding can't count a level twice. Pure rules, so the core tests can check them.
 * The numbers are starting values for Sky to change.
 */
public final class BodyGrowth {
    private BodyGrowth() {}

    /** Complexity cap per rival tribe won, and how many rivals count. */
    public static final int PER_RIVAL = 5, RIVALS = 3;
    /** Complexity cap per town level, and how many levels count. */
    public static final int PER_TOWN_LEVEL = 3, TOWN_LEVELS = 5;
    /** The highest cap any body can reach: the Creature stage's 110 plus every Tribe and Civilization raise. */
    public static final int MAX_CAP = CreatureGoals.COMPLEXITY_CAP[CreatureGoals.COMPLEXITY_CAP.length - 1]
            + PER_RIVAL * RIVALS + PER_TOWN_LEVEL * TOWN_LEVELS;

    public static String rivalKey(UUID rival) { return "rival:" + rival; }

    public static String townLevelKey(int level) { return "town_level:" + level; }

    public static String cityKey(UUID city) { return "city:" + city; }

    static long count(Set<String> keys, String prefix) {
        return keys.stream().filter(k -> k.startsWith(prefix)).count();
    }

    /** Rival tribes won that count toward the cap (at most {@link #RIVALS}). */
    public static int rivalsWon(Set<String> keys) {
        return (int) Math.min(RIVALS, count(keys, "rival:"));
    }

    /** Town levels reached that count toward the cap (at most {@link #TOWN_LEVELS}). */
    public static int townLevels(Set<String> keys) {
        int n = 0;
        for (int l = 1; l <= TOWN_LEVELS; l++) if (keys.contains(townLevelKey(l))) n++;
        return n;
    }

    /** What the Tribe and Civilization wins add to the complexity cap. */
    public static int capBonus(Set<String> keys) {
        return rivalsWon(keys) * PER_RIVAL + townLevels(keys) * PER_TOWN_LEVEL;
    }

    /**
     * The part a rival city's win gives: tier IV of one part line its species wears. Lines you already own the
     * highest tier of come first (the city finishes what you built), then any line with a tier IV. Empty when every
     * line it wears is already at tier IV for you, or none of its parts has tiers.
     */
    public static Optional<String> tierFour(Collection<String> speciesParts, Collection<String> unlocked, PartLookup parts) {
        List<String> lines = speciesParts.stream().map(PartTiers::baseOf).distinct()
                .filter(base -> parts.get(PartTiers.id(base, PartTiers.MAX)).isPresent())
                .filter(base -> !unlocked.contains(PartTiers.id(base, PartTiers.MAX)))
                .sorted(Comparator.comparingInt((String base) -> -ownedTier(base, unlocked)).thenComparing(Comparator.naturalOrder()))
                .toList();
        return lines.isEmpty() ? Optional.empty() : Optional.of(PartTiers.id(lines.get(0), PartTiers.MAX));
    }

    /** The best tier of a line the player owns, 0 for none. */
    static int ownedTier(String base, Collection<String> unlocked) {
        for (int t = PartTiers.MAX; t >= 1; t--) if (unlocked.contains(PartTiers.id(base, t))) return t;
        return 0;
    }
}
