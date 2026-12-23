package dev.primordia.core.wild.events;

import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.core.wild.spawn.TimeOfDay;
import dev.primordia.core.wild.spawn.Weather;

import java.util.Map;
import java.util.Set;

/**
 * One kind of wild event as a data file ({@code data/<ns>/wild_events/*.json}). The {@code time}, {@code weather} and
 * {@code where} fields mean what they mean for a habitat's niche ({@code docs/habitats.md}); {@code where} is checked
 * at the feet of a player in the area.
 *
 * @param checkMinutes  how often an area asks whether this event starts
 * @param chance        0 to 1, each check
 * @param cooldownDays  days between two of this kind in one area; at least 1, so one of each kind a day
 * @param stages        player stages ({@code creature}, {@code tribe}, ...) that count: only areas holding a player in
 *                      one of these ask
 * @param numbers       the kind's own numbers, each with a default in {@link EventCreatureRules} or
 *                      {@link StarfallRules}
 */
public record WildEvent(WildEventKind kind, double checkMinutes, double chance, int durationSeconds, int cooldownDays,
                        Set<TimeOfDay> times, Set<Weather> weather, Niche.Where where, Set<String> stages,
                        Map<String, Double> numbers) {
    public WildEvent {
        times = Set.copyOf(times);
        weather = Set.copyOf(weather);
        stages = Set.copyOf(stages);
        numbers = Map.copyOf(numbers);
        cooldownDays = Math.max(1, cooldownDays);
        chance = Math.max(0, Math.min(1, chance));
    }

    /** One of the kind's own numbers, or {@code fallback} when the file leaves it out. */
    public double number(String key, double fallback) {
        Double v = numbers.get(key);
        return v == null ? fallback : v;
    }

    /** Ticks between two checks in one area: never more often than once a second. */
    public long checkTicks() {
        return Math.max(20, Math.round(checkMinutes * 1200));
    }

    public int durationTicks() {
        return Math.max(20, durationSeconds * 20);
    }

    /** Whether a player in this stage brings the event to their area. */
    public boolean counts(String stage) {
        return stages.contains(stage);
    }
}
