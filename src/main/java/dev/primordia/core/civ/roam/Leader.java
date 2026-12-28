package dev.primordia.core.civ.roam;

import dev.primordia.core.civ.rival.RivalTrait;

import java.util.UUID;

/**
 * Whoever leads a rival city's troops: its lord, or its ruler if the city is a capital (docs/leaders.md). One for each city, saved,
 * so that when one falls in battle somebody else follows with their own name and look.
 *
 * @param id         theirs alone: an heir has a new one
 * @param city       the city they lead, or the id of their family if it has none ({@code Clan})
 * @param lookSeed   what their look varies by, set once and never changed
 * @param parentSeed the look seed of the leader before them if they are of that one's family, else 0
 * @param trait      their temperament, which is their city's while they lead it
 * @param since      the day they took over, 0 for a city's first
 * @param hiding     beaten and gone to ground: their city sends no lord until they are back
 */
public record Leader(UUID id, UUID city, String name, long lookSeed, long parentSeed, RivalTrait trait, long since, boolean hiding) {
    public Leader hiding(boolean now) {
        return new Leader(id, city, name, lookSeed, parentSeed, trait, since, now);
    }

    /** The same, known by another id: of a city they have now, or of their own family. */
    public Leader leading(UUID now) {
        return new Leader(id, now, name, lookSeed, parentSeed, trait, since, hiding);
    }

    public boolean family() {
        return parentSeed != 0;
    }
}
