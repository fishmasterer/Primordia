package dev.primordia.core.clock;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

/**
 * Saved timers: "run job {@code kind} for {@code key} at game tick {@code due}". One schedule for the world
 * replaces each system keeping its own clock: raid grace periods, alliance countdowns, festivals, a Skyfall
 * timer. Jobs are plain data so they survive restarts; the mod looks the handler up by kind when one comes due.
 *
 * <p>A job is named by its kind and key, and scheduling the same pair again moves it (one alliance countdown per
 * pair of sides, one festival per town). {@code P} is the payload type ({@code CompoundTag} in the mod).
 */
public final class Schedule<P> {
    public record Job<P>(long seq, String kind, String key, long due, P payload) {
        public String name() {
            return kind + "|" + key;
        }
    }

    private final TreeSet<Job<P>> byDue = new TreeSet<>((a, b) -> a.due != b.due ? Long.compare(a.due, b.due) : Long.compare(a.seq, b.seq));
    private final Map<String, Job<P>> byName = new HashMap<>();
    private long nextSeq;

    /** Schedules (or moves) a job. Returns it. */
    public Job<P> schedule(String kind, String key, long due, P payload) {
        cancel(kind, key);
        Job<P> j = new Job<>(nextSeq++, kind, key, due, payload);
        byDue.add(j);
        byName.put(j.name(), j);
        return j;
    }

    /** Restores a saved job as it was (keeps its order among jobs due on the same tick). */
    public void restore(long seq, String kind, String key, long due, P payload) {
        cancel(kind, key);
        Job<P> j = new Job<>(seq, kind, key, due, payload);
        byDue.add(j);
        byName.put(j.name(), j);
        nextSeq = Math.max(nextSeq, seq + 1);
    }

    public boolean cancel(String kind, String key) {
        Job<P> j = byName.remove(kind + "|" + key);
        if (j == null) return false;
        byDue.remove(j);
        return true;
    }

    /** Cancels every job of a kind whose key starts with {@code prefix} (everything about one tribe). */
    public int cancelAll(String kind, String prefix) {
        List<Job<P>> gone = new ArrayList<>();
        for (Job<P> j : byDue) if (j.kind.equals(kind) && j.key.startsWith(prefix)) gone.add(j);
        for (Job<P> j : gone) cancel(j.kind, j.key);
        return gone.size();
    }

    public Optional<Job<P>> find(String kind, String key) {
        return Optional.ofNullable(byName.get(kind + "|" + key));
    }

    /** Ticks until a job is due (0 if overdue), or -1 if there is no such job. For countdowns on screen. */
    public long remaining(String kind, String key, long now) {
        Job<P> j = byName.get(kind + "|" + key);
        return j == null ? -1 : Math.max(0, j.due - now);
    }

    /** Removes and returns every job due at or before {@code now}, earliest first. */
    public List<Job<P>> takeDue(long now) {
        if (byDue.isEmpty() || byDue.first().due > now) return List.of();
        List<Job<P>> out = new ArrayList<>();
        while (!byDue.isEmpty() && byDue.first().due <= now) {
            Job<P> j = byDue.pollFirst();
            byName.remove(j.name());
            out.add(j);
        }
        return out;
    }

    /** Whether any job is due at or before {@code now}. */
    public boolean hasDue(long now) {
        return !byDue.isEmpty() && byDue.first().due <= now;
    }

    /** A copy with the same jobs (payloads are shared, so treat them as read-only). */
    public Schedule<P> copy() {
        Schedule<P> out = new Schedule<>();
        out.byDue.addAll(byDue);
        out.byName.putAll(byName);
        out.nextSeq = nextSeq;
        return out;
    }

    public Collection<Job<P>> all() {
        return Collections.unmodifiableSet(byDue);
    }

    public int size() {
        return byDue.size();
    }

    public void clear() {
        byDue.clear();
        byName.clear();
    }
}
