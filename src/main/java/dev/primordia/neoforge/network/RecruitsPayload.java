package dev.primordia.neoforge.network;

import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.genome.Genome;

import java.util.List;
import java.util.UUID;

/**
 * Server to client: who offers troops in a city, village or tribe, and what they ask for them (docs/squads.md).
 *
 * @param place   what the place is called, and {@code land} the troops of which land are offered there
 * @param voices  those who offer them
 * @param bodies  the bodies of the species that are here
 * @param party   the player's own troops, which whoever is hired joins at once
 * @param town    the player's town, whose fund pays
 * @param numbers see {@link Numbers}
 * @param stop    why the player can't hire anyone here at all, a key under {@code recruits.stop}, or ""
 */
public record RecruitsPayload(boolean open, String place, String land, List<Voice> voices, List<Genome> bodies, Roster party, String town, Numbers numbers, String stop) {
    public static final RecruitsPayload NONE = new RecruitsPayload(false, "", "", List.of(), List.of(), Roster.NONE, "", new Numbers(16, 0, 0, 0), "");

    /** The most troops of the party, the day wounds are told by, what the town's fund holds, and its colour. */
    public record Numbers(int most, long day, int fund, int colour) {}

    /** Somebody with a name who offers troops, and how well they think of the player. */
    public record Voice(String id, String name, String role, Genome body, int standing, List<Slot> slots) {}

    /**
     * One place for a recruit.
     *
     * @param troop who waits there, or "" for nobody until dawn
     * @param needs the standing that opens it, or 0 if it is open
     */
    public record Slot(String troop, UUID species, int price, int needs) {}
}
