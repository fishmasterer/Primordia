package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.war.Squad;

import java.util.List;

/**
 * The people of a rival city who are kept one by one: its garrison, squad by squad ({@link Garrisons}), and its four
 * voices, one of each {@link Voice.Role} in order.
 */
public record CityRoster(List<Squad> garrison, List<Voice> voices) {
    public CityRoster {
        garrison = List.copyOf(garrison);
        voices = List.copyOf(voices);
    }

    public Voice voice(Voice.Role role) {
        return voices.get(role.ordinal());
    }

    public CityRoster withGarrison(List<Squad> squads) {
        return new CityRoster(squads, voices);
    }
}
