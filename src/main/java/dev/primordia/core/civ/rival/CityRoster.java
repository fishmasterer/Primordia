package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * The people of a rival city who are kept one by one: its garrison, squad by squad ({@link Garrisons}), and its four
 * voices, one of each {@link Voice.Role} in order.
 *
 * @param army those of its squads that are out
 */
public record CityRoster(List<Squad> garrison, List<Voice> voices, Optional<CityArmy> army) {
    public CityRoster {
        garrison = List.copyOf(garrison);
        voices = List.copyOf(voices);
    }

    /** A city that has nobody out. */
    public CityRoster(List<Squad> garrison, List<Voice> voices) {
        this(garrison, voices, Optional.empty());
    }

    public Voice voice(Voice.Role role) {
        return voices.get(role.ordinal());
    }

    public CityRoster withGarrison(List<Squad> squads) {
        return new CityRoster(squads, voices, army);
    }

    public CityRoster withArmy(Optional<CityArmy> a) {
        return new CityRoster(garrison, voices, a);
    }

    /** With one squad changed; one with nobody left in it is no more. */
    CityRoster with(UUID squad, UnaryOperator<Squad> f) {
        return withGarrison(garrison.stream().map(s -> s.id().equals(squad) ? f.apply(s) : s).filter(s -> s.size() > 0).toList());
    }

    /** One of a squad fell on {@code today}: dead, or hurt until {@code back}. */
    public CityRoster fell(UUID squad, boolean killed, long today, long back) {
        return withGarrison(new Roster(garrison).fell(squad, killed, today, back).stacks());
    }

    /** Up to {@code n} of a squad's hurt are somebody's captives: the city has lost them. */
    public CityRoster captured(UUID squad, int n, long today) {
        return withGarrison(new Roster(garrison).captured(squad, n, today).stacks());
    }

    /** With {@code n} of those at home who can fight hurt until a day, the least trained first. */
    CityRoster hurtAtHome(int n, long until, long today) {
        CityRoster now = this;
        int left = n;
        for (Squad s : garrison.stream().sorted(java.util.Comparator.comparing(Squad::rank)).toList()) {
            int down = Math.min(left, s.fit(today));
            if (down <= 0 || out(s.id())) continue;
            List<Long> hurt = new ArrayList<>(s.hurt());
            hurt.removeIf(d -> d <= today);
            hurt.addAll(Collections.nCopies(down, until));
            now = now.with(s.id(), x -> x.withHurt(hurt));
            left -= down;
        }
        return now;
    }

    /** Those at home who are hurt on {@code today} stay so until a day: nobody mends without food. */
    CityRoster starving(long until, long today) {
        return withGarrison(garrison.stream().map(s -> out(s.id()) ? s : s.withHurt(s.hurt().stream().filter(d -> d > today).map(d -> Math.max(d, until)).toList())).toList());
    }

    /** Nobody is hurt for longer than until {@code day}: there is food again. */
    CityRoster fed(long day) {
        return withGarrison(garrison.stream().map(s -> s.hurt().stream().anyMatch(d -> d > day) ? s.withHurt(s.hurt().stream().map(d -> Math.min(d, day)).toList()) : s).toList());
    }

    /** Whoever is well again by {@code today} is no longer listed as hurt. */
    CityRoster healed(long today) {
        return withGarrison(garrison.stream().map(s -> SquadRules.healed(s, today)).toList());
    }

    /** Whether a squad is out. */
    public boolean out(UUID squad) {
        return army.filter(a -> a.squads().contains(squad)).isPresent();
    }

    /** Everyone it has, the hurt and those who are out among them. */
    public int size() {
        return garrison.stream().mapToInt(Squad::size).sum();
    }

    /** How many who can fight are at home. */
    public int home(long today) {
        return garrison.stream().filter(s -> !out(s.id())).mapToInt(s -> s.fit(today)).sum();
    }

    /** How many who can fight are out. */
    public int away(long today) {
        return army.isEmpty() ? 0 : garrison.stream().filter(s -> out(s.id())).mapToInt(s -> s.fit(today)).sum();
    }
}
