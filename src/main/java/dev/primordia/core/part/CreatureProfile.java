package dev.primordia.core.part;

import java.util.Map;
import java.util.Set;

/**
 * Everything derived from a genome's parts: final stats, abilities, total complexity, and each ability's level
 * (1 to {@link PartTiers#MAX}, from the best tier of part that grants it).
 */
public record CreatureProfile(Stats stats, Set<String> abilities, int complexity, boolean canMove,
                              Map<String, Integer> abilityLevels) {
    public CreatureProfile {
        abilities = Set.copyOf(abilities);
        abilityLevels = abilityLevels == null ? Map.of() : Map.copyOf(abilityLevels);
    }

    public CreatureProfile(Stats stats, Set<String> abilities, int complexity, boolean canMove) {
        this(stats, abilities, complexity, canMove, Map.of());
    }

    /** An ability's level: 0 if the body lacks it, else 1 to {@link PartTiers#MAX}. */
    public int level(String ability) {
        if (!abilities.contains(ability)) return 0;
        return abilityLevels.getOrDefault(ability, 1);
    }
}
