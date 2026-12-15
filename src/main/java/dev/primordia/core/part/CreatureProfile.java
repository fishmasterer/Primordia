package dev.primordia.core.part;

import java.util.Set;

/** Everything derived from a genome's parts: final stats, abilities, total complexity. */
public record CreatureProfile(Stats stats, Set<String> abilities, int complexity, boolean canMove) {
    public CreatureProfile {
        abilities = Set.copyOf(abilities);
    }
}
