package dev.primordia.core.contest;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Every chief's championship in a world, by player: the one that is open, or the day the last was over. None is announced any more: cities hold them now ({@link Championship}), and one that was open can still be fought. */
public record Contests(Map<UUID, Entry> entries) {
    public static final Contests EMPTY = new Contests(Map.of());

    /** @param next the day it was over, once none is open */
    public record Entry(Optional<Contest> open, long next) {}

    public Contests { entries = Map.copyOf(entries); }

    public Optional<Contest> open(UUID player) { return Optional.ofNullable(entries.get(player)).flatMap(Entry::open); }

    public Contests announced(UUID player, Contest c) { return with(player, new Entry(Optional.of(c), 0)); }

    public Contests ended(UUID player, long day) { return with(player, new Entry(Optional.empty(), day)); }

    private Contests with(UUID player, Entry e) {
        Map<UUID, Entry> all = new HashMap<>(entries);
        all.put(player, e);
        return new Contests(all);
    }
}
