package dev.primordia.core.ownership;

import java.util.Optional;
import java.util.UUID;

/**
 * A place a species lives: the anchor for tribe-stage huts and members. Players lead it through its species;
 * {@code leader} is the player who founded it, kept for display and as a fallback when the species is unknown.
 */
public record Settlement(UUID id, String name, UUID species, Optional<UUID> leader,
                         String dimension, int x, int y, int z) {
    public Settlement {
        if (name == null || name.isBlank()) name = "Settlement";
    }
}
