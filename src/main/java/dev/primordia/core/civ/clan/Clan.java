package dev.primordia.core.civ.clan;

import java.util.Optional;
import java.util.UUID;

/**
 * The family of a lord who has no city any more (docs/clans.md). While a family has a city, its lord is known everywhere by that city's id, and
 * nothing more is kept of it; without one the lord is known by the family's own id, and lives at the capital of the side they serve.
 *
 * @param id    the family's own id, and what its lord goes by
 * @param side  the civilization it serves
 * @param lost  the city that was its last, which it wants back
 * @param level of that city: how many troops its lord leads, and what kind
 * @param since the day it lost it
 */
public record Clan(UUID id, UUID side, Optional<UUID> lost, int level, long since) {
    public Clan serving(UUID other) {
        return new Clan(id, other, lost, level, since);
    }
}
