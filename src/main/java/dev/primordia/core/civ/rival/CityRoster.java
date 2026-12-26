package dev.primordia.core.civ.rival;

import java.util.List;

/**
 * The people of a rival city who are kept one by one: its four voices, one of each {@link Voice.Role} in order.
 */
public record CityRoster(List<Voice> voices) {
    public CityRoster {
        voices = List.copyOf(voices);
    }

    /** Whoever was saved, with anyone missing found from the city's {@code seed}: the same every time. */
    public static CityRoster of(List<Voice> voices, long seed) {
        return new CityRoster(Voice.complete(voices, seed));
    }

    public Voice voice(Voice.Role role) {
        return voices.get(role.ordinal());
    }
}
