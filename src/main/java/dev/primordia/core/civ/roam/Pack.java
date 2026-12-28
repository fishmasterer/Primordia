package dev.primordia.core.civ.roam;

import dev.primordia.core.civ.war.Roster;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * What a lord's party has with it besides its troops and their food (docs/roaming-parties.md, "A stop"). Immutable; its rules are {@link StopRules}.
 *
 * @param money    what it can spend, on the money scale
 * @param crates   goods it took, by item, to be sold at its next stop
 * @param captives beaten troops of another civilization, to be sold there too
 * @param stops    the day it was last at each place; only today's count
 */
public record Pack(int money, Map<String, Integer> crates, Roster captives, Map<UUID, Long> stops) {
    public static final Pack NONE = new Pack(0, Map.of(), Roster.NONE, Map.of());

    public Pack {
        money = Math.max(0, money);
        crates = Map.copyOf(crates);
        stops = Map.copyOf(stops);
    }

    public Pack withMoney(int m) {
        return new Pack(m, crates, captives, stops);
    }

    public Pack with(Roster held) {
        return new Pack(money, crates, held, stops);
    }

    /** With so many crates of a good more, or below 0 fewer. */
    public Pack with(String item, int by) {
        Map<String, Integer> next = new TreeMap<>(crates);
        next.merge(item, by, Integer::sum);
        next.values().removeIf(n -> n <= 0);
        return new Pack(money, next, captives, stops);
    }

    /** With all the goods and money of another. Its captives go free. */
    public Pack with(Pack won) {
        Pack p = withMoney((int) Math.min(Integer.MAX_VALUE, (long) money + won.money));
        for (var e : won.crates.entrySet()) p = p.with(e.getKey(), e.getValue());
        return p;
    }

    /** It has been at a place today. */
    public Pack stopped(UUID place, long today) {
        Map<UUID, Long> next = new HashMap<>(stops);
        next.values().removeIf(d -> d != today);
        next.put(place, today);
        return new Pack(money, crates, captives, next);
    }

    public boolean stoppedAt(UUID place, long today) {
        return stops.getOrDefault(place, -1L) == today;
    }

    /** Whether it has something to sell. */
    public boolean laden() {
        return !crates.isEmpty() || !captives.isEmpty();
    }
}
