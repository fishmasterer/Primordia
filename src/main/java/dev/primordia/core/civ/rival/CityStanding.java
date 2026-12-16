package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * One town's dealings with one rival city (rival-cities foundation design). Keyed by the town's id, which survives a
 * team forming or dissolving. The relation meter itself is the relations ledger's; this holds loyalty, whether the
 * town holds the city and how, each route's own progress, and the event log the Atlas card shows.
 *
 * @param met            a member has come within {@link RivalCityRules#MEET_RANGE} (or a flyer has seen it)
 * @param lastGainDay    the town's online day of its last route gain, for decay
 * @param lastVisitDay   the town's online day a member last stood in the city
 * @param lastDecayDay   the town's online day decay and held upkeep were last applied
 * @param noVisitorsUntil the town's online day visitors from this city start again (win-routes 4.6)
 * @param attacked       the town has raided or sieged it (blocks the mop-up join)
 * @param treaty         a treaty stands: no raids either way
 * @param cutSince       the online day a Partner's route was cut, or -1
 */
public record CityStanding(UUID city, UUID town, boolean met, int loyalty, Optional<Held> held, long lastGainDay,
                           long lastVisitDay, long lastDecayDay, long noVisitorsUntil, boolean attacked, boolean treaty,
                           long cutSince, List<Event> events, Map<String, Map<String, Integer>> progress) {
    /** The town holds the city: how, since which online day, whether it has the seat, and whether its own team won it. */
    public record Held(HeldKind kind, long since, boolean seat, boolean ownWin) {}

    /** One line of the card's log. */
    public record Event(long day, int amount, String what, boolean relation) {}

    public static final int LOG = 8;

    public CityStanding {
        loyalty = Math.max(0, Math.min(100, loyalty));
        events = List.copyOf(events);
        Map<String, Map<String, Integer>> p = new HashMap<>();
        progress.forEach((k, v) -> p.put(k, Map.copyOf(v)));
        progress = Map.copyOf(p);
        held = held == null ? Optional.empty() : held;
    }

    public static CityStanding fresh(UUID city, UUID town, long today) {
        return new CityStanding(city, town, false, 0, Optional.empty(), today, -1, today, -1, false, false, -1, List.of(), Map.of());
    }

    public boolean holds() {
        return held.isPresent();
    }

    public int progress(String route, String key) {
        return progress.getOrDefault(route, Map.of()).getOrDefault(key, 0);
    }

    public CityStanding withProgress(String route, String key, int value) {
        Map<String, Map<String, Integer>> p = new HashMap<>(progress);
        Map<String, Integer> r = new HashMap<>(p.getOrDefault(route, Map.of()));
        r.put(key, value);
        p.put(route, r);
        return new CityStanding(city, town, met, loyalty, held, lastGainDay, lastVisitDay, lastDecayDay, noVisitorsUntil, attacked, treaty, cutSince, events, p);
    }

    public CityStanding logged(long day, int amount, String what, boolean relation) {
        List<Event> e = new ArrayList<>(events);
        e.add(0, new Event(day, amount, what, relation));
        while (e.size() > LOG) e.remove(e.size() - 1);
        return new CityStanding(city, town, met, loyalty, held, lastGainDay, lastVisitDay, lastDecayDay, noVisitorsUntil, attacked, treaty, cutSince, e, progress);
    }

    public CityStanding withLoyalty(int l) {
        return new CityStanding(city, town, met, l, held, lastGainDay, lastVisitDay, lastDecayDay, noVisitorsUntil, attacked, treaty, cutSince, events, progress);
    }

    public CityStanding gainedOn(long day) {
        return new CityStanding(city, town, met, loyalty, held, day, lastVisitDay, lastDecayDay, noVisitorsUntil, attacked, treaty, cutSince, events, progress);
    }

    public CityStanding withHeld(Optional<Held> h) {
        return new CityStanding(city, town, met, loyalty, h, lastGainDay, lastVisitDay, lastDecayDay, noVisitorsUntil, attacked, treaty, cutSince, events, progress);
    }

    public CityStanding metNow() {
        return met ? this : new CityStanding(city, town, true, loyalty, held, lastGainDay, lastVisitDay, lastDecayDay, noVisitorsUntil, attacked, treaty, cutSince, events, progress);
    }

    public CityStanding visited(long day) {
        return new CityStanding(city, town, met, loyalty, held, lastGainDay, Math.max(lastVisitDay, day), lastDecayDay, noVisitorsUntil, attacked, treaty, cutSince, events, progress);
    }

    public CityStanding decayedTo(long day) {
        return new CityStanding(city, town, met, loyalty, held, lastGainDay, lastVisitDay, day, noVisitorsUntil, attacked, treaty, cutSince, events, progress);
    }

    public CityStanding withNoVisitorsUntil(long day) {
        return new CityStanding(city, town, met, loyalty, held, lastGainDay, lastVisitDay, lastDecayDay, day, attacked, treaty, cutSince, events, progress);
    }

    public CityStanding attackedNow() {
        return new CityStanding(city, town, met, loyalty, held, lastGainDay, lastVisitDay, lastDecayDay, noVisitorsUntil, true, treaty, cutSince, events, progress);
    }

    public CityStanding withTreaty(boolean t) {
        return new CityStanding(city, town, met, loyalty, held, lastGainDay, lastVisitDay, lastDecayDay, noVisitorsUntil, attacked, t, cutSince, events, progress);
    }

    public CityStanding withCutSince(long day) {
        return new CityStanding(city, town, met, loyalty, held, lastGainDay, lastVisitDay, lastDecayDay, noVisitorsUntil, attacked, treaty, day, events, progress);
    }
}
