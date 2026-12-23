package dev.primordia.core.wild.events;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What the director keeps between restarts (world data {@code primordia_wild_events}): the day each kind last ran in
 * each area, the events running now, and the shards Starfall left on the ground. Immutable: every change returns a
 * new ledger.
 *
 * @param lastDay "ax,az|kind" to the world day it last started there
 * @param running by area
 * @param taken the creatures the Visitors lifted, newest last, at most {@link #TAKEN_KEPT}: brief F's zoo catalogue
 *              shows them as "taken by Visitors"
 */
public record EventLedger(Map<String, Long> lastDay, Map<Long, Running> running, List<Shard> shards, List<Taken> taken) {
    public static final EventLedger EMPTY = new EventLedger(Map.of(), Map.of(), List.of(), List.of());
    /** The Visitors' catch kept for the zoo catalogue: the oldest go first. */
    public static final int TAKEN_KEPT = 64;

    public EventLedger(Map<String, Long> lastDay, Map<Long, Running> running, List<Shard> shards) {
        this(lastDay, running, shards, List.of());
    }

    /** A creature the Visitors lifted: its species, its body, the world day and where. */
    public record Taken(String species, String name, dev.primordia.core.genome.Genome body, long day, String dim, int x, int z) {}

    /**
     * An event in progress. {@code creatures} are the entities it brought (its hunter, its ship), so a restart can
     * send them off instead of leaving them behind.
     */
    public record Running(long area, WildEventKind kind, String dim, int x, int y, int z, long startedAt, long endsAt,
                          List<UUID> creatures) {
        public Running {
            creatures = List.copyOf(creatures);
        }

        public Running withCreatures(List<UUID> c) {
            return new Running(area, kind, dim, x, y, z, startedAt, endsAt, c);
        }
    }

    /** A Starfall Shard sitting on the ground, and the game time it landed. */
    public record Shard(String dim, int x, int y, int z, long placedAt) {
        public boolean at(String d, int bx, int by, int bz) {
            return dim.equals(d) && x == bx && y == by && z == bz;
        }
    }

    public EventLedger {
        lastDay = Map.copyOf(lastDay);
        running = Map.copyOf(running);
        shards = List.copyOf(shards);
        taken = List.copyOf(taken);
    }

    /** The Visitors lifted {@code t}: kept for the zoo catalogue, dropping the oldest past {@link #TAKEN_KEPT}. */
    public EventLedger withTaken(Taken t) {
        List<Taken> l = new ArrayList<>(taken);
        l.add(t);
        while (l.size() > TAKEN_KEPT) l.remove(0);
        return new EventLedger(lastDay, running, shards, l);
    }

    public static String dayKey(long area, WildEventKind kind) {
        return WildEvents.key(area) + "|" + kind.id();
    }

    public boolean busy(long area) {
        return running.containsKey(area);
    }

    public Optional<Running> runningIn(long area) {
        return Optional.ofNullable(running.get(area));
    }

    /**
     * Why {@code e} may not start in {@code area} on world day {@code day}, or null if the ledger allows it: one event
     * at a time in an area, one of each kind a day, and the kind's cooldown.
     */
    public String refusal(long area, WildEvent e, long day) {
        if (busy(area)) return "another event is on here";
        Long last = lastDay.get(dayKey(area, e.kind()));
        if (last != null && day - last < e.cooldownDays()) return last == day ? "already today" : "cooling down";
        return null;
    }

    /** {@code r} has started on world day {@code day}. */
    public EventLedger started(Running r, long day) {
        Map<Long, Running> run = new HashMap<>(running);
        run.put(r.area(), r);
        Map<String, Long> days = new LinkedHashMap<>(lastDay);
        days.put(dayKey(r.area(), r.kind()), day);
        return new EventLedger(days, run, shards, taken);
    }

    /** A moment's event (summoned help) happened for {@code key} on {@code day}: only its cooldown is kept. */
    public EventLedger happened(long key, WildEventKind kind, long day) {
        Map<String, Long> days = new LinkedHashMap<>(lastDay);
        days.put(dayKey(key, kind), day);
        return new EventLedger(days, running, shards, taken);
    }

    public EventLedger updated(Running r) {
        if (!running.containsKey(r.area())) return this;
        Map<Long, Running> run = new HashMap<>(running);
        run.put(r.area(), r);
        return new EventLedger(lastDay, run, shards, taken);
    }

    public EventLedger ended(long area) {
        if (!running.containsKey(area)) return this;
        Map<Long, Running> run = new HashMap<>(running);
        run.remove(area);
        return new EventLedger(lastDay, run, shards, taken);
    }

    /**
     * After a restart: nothing is running any more (its creatures are listed by {@link #leftovers} first). Cooldowns
     * stand, so a restart is no way to bring an event back sooner.
     */
    public EventLedger restarted() {
        return running.isEmpty() ? this : new EventLedger(lastDay, Map.of(), shards, taken);
    }

    /** Every creature an event in progress brought. */
    public List<UUID> leftovers() {
        List<UUID> out = new ArrayList<>();
        for (Running r : running.values()) out.addAll(r.creatures());
        return out;
    }

    public EventLedger withShard(Shard s) {
        List<Shard> l = new ArrayList<>(shards);
        l.add(s);
        return new EventLedger(lastDay, running, l, taken);
    }

    public EventLedger withoutShard(String dim, int x, int y, int z) {
        List<Shard> l = new ArrayList<>(shards);
        if (!l.removeIf(s -> s.at(dim, x, y, z))) return this;
        return new EventLedger(lastDay, running, l, taken);
    }

    public Optional<Shard> shardAt(String dim, int x, int y, int z) {
        for (Shard s : shards) if (s.at(dim, x, y, z)) return Optional.of(s);
        return Optional.empty();
    }

    /** Shards that have lain untouched for {@code lifeTicks} by game time {@code now}. */
    public List<Shard> expired(long now, long lifeTicks) {
        List<Shard> out = new ArrayList<>();
        for (Shard s : shards) if (now - s.placedAt() >= lifeTicks || now < s.placedAt()) out.add(s);
        return out;
    }

    /** Drops cooldowns too old to refuse anything, so the file doesn't grow for ever. */
    public EventLedger pruned(long day, int longestCooldown) {
        Map<String, Long> days = new LinkedHashMap<>();
        lastDay.forEach((k, v) -> { if (day - v < longestCooldown) days.put(k, v); });
        return days.size() == lastDay.size() ? this : new EventLedger(days, running, shards, taken);
    }
}
