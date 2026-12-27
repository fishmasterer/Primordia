package dev.primordia.core.contest;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Every chief's championship in a world, by player: the one that is open, or the day the next is announced. */
public record Contests(Map<UUID, Entry> entries) {
    public static final Contests EMPTY = new Contests(Map.of());

    /** @param next the first day another may be announced, once none is open */
    public record Entry(Optional<Contest> open, long next) {}

    public Contests { entries = Map.copyOf(entries); }

    public Optional<Contest> open(UUID player) { return Optional.ofNullable(entries.get(player)).flatMap(Entry::open); }

    /** Whether a new one is due: none is open, and the days since the last, or since the tribe was founded, are over. */
    public boolean due(UUID player, long founded, long day) {
        Entry e = entries.get(player);
        return e == null ? day >= founded + ContestRules.FIRST_DAYS : e.open.isEmpty() && day >= e.next;
    }

    public Contests announced(UUID player, Contest c) { return with(player, new Entry(Optional.of(c), 0)); }

    public Contests ended(UUID player, long day) { return with(player, new Entry(Optional.empty(), day + ContestRules.GAP_DAYS)); }

    private Contests with(UUID player, Entry e) {
        Map<UUID, Entry> all = new HashMap<>(entries);
        all.put(player, e);
        return new Contests(all);
    }
}
