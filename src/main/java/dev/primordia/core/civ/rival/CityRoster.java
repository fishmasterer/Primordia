package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.war.Squad;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The people of a rival city who are kept one by one: its garrison, squad by squad ({@link Garrisons}), and its four
 * voices, one of each {@link Voice.Role} in order.
 *
 * @param wounds for each squad that lost some in the field, the server day each of those places is filled again: by the hurt
 *               one, or by a new one in place of the dead
 * @param army   those of its squads that are out
 */
public record CityRoster(List<Squad> garrison, List<Voice> voices, Map<UUID, List<Long>> wounds, Optional<CityArmy> army) {
    public CityRoster {
        garrison = List.copyOf(garrison);
        voices = List.copyOf(voices);
        wounds = Map.copyOf(wounds);
    }

    /** A city that has nobody out and lost nobody. */
    public CityRoster(List<Squad> garrison, List<Voice> voices) {
        this(garrison, voices, Map.of(), Optional.empty());
    }

    public Voice voice(Voice.Role role) {
        return voices.get(role.ordinal());
    }

    public CityRoster withGarrison(List<Squad> squads) {
        return new CityRoster(squads, voices, wounds, army);
    }

    public CityRoster withArmy(Optional<CityArmy> a) {
        return new CityRoster(garrison, voices, wounds, a);
    }

    /** One more place of a squad is empty until a day. */
    CityRoster withWound(UUID squad, long until) {
        Map<UUID, List<Long>> all = new LinkedHashMap<>(wounds);
        List<Long> of = new ArrayList<>(all.getOrDefault(squad, List.of()));
        of.add(until);
        all.put(squad, List.copyOf(of));
        return new CityRoster(garrison, voices, all, army);
    }

    /** So many of a squad's hurt, those who would be back first, are somebody's captives: their places stay empty until a day. */
    CityRoster withCaptured(UUID squad, int n, long until, long today) {
        List<Long> of = new ArrayList<>(wounds.getOrDefault(squad, List.of()));
        java.util.Collections.sort(of);
        for (int i = 0, left = n; i < of.size() && left > 0; i++) if (of.get(i) > today && of.get(i) < until) {
            of.set(i, until);
            left--;
        }
        Map<UUID, List<Long>> all = new LinkedHashMap<>(wounds);
        all.put(squad, List.copyOf(of));
        return new CityRoster(garrison, voices, all, army);
    }

    /** Without the wounds that are healed by {@code today}, and those of squads that are no more. */
    CityRoster healed(long today) {
        if (wounds.isEmpty()) return this;
        Map<UUID, List<Long>> left = new LinkedHashMap<>();
        for (Squad s : garrison) {
            List<Long> still = wounds.getOrDefault(s.id(), List.of()).stream().filter(d -> d > today).toList();
            if (!still.isEmpty()) left.put(s.id(), still);
        }
        return left.equals(wounds) ? this : new CityRoster(garrison, voices, left, army);
    }

    /** Whether a squad is out. */
    public boolean out(UUID squad) {
        return army.filter(a -> a.squads().contains(squad)).isPresent();
    }

    /** How many places are empty on a day for what happened in the field. */
    int lost(long today) {
        return (int) garrison.stream().flatMap(s -> wounds.getOrDefault(s.id(), List.of()).stream().limit(s.size())).filter(d -> d > today).count();
    }

    /** How many who can fight are out. */
    public int away(long today) {
        return army.isEmpty() ? 0 : garrison.stream().filter(s -> out(s.id())).mapToInt(s -> s.fit(today)).sum();
    }
}
