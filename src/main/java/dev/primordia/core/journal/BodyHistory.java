package dev.primordia.core.journal;

import dev.primordia.core.genome.Genome;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The bodies a player has worn, oldest first: the journal keeps each one as it is replaced, so the Lineage tab can
 * show how the creature changed. Pure functions over a list; the list itself lives in the {@link Journal}.
 *
 * <p>At most {@link #KEEP} are kept. When full, the oldest goes, but never the very first body. A day of edits is
 * one body: the day's last.
 */
public final class BodyHistory {
    private BodyHistory() {}

    public static final int KEEP = 24;

    /** One body and the world day it was made. */
    public record Entry(Genome body, long day) {
        public Entry {
            day = Math.max(0, day);
        }
    }

    /** The history with a new body. A body equal to the latest changes nothing. */
    public static List<Entry> add(List<Entry> history, Genome body, long day) {
        if (body == null) return history;
        List<Entry> out = new ArrayList<>(history);
        if (!out.isEmpty()) {
            Entry last = out.get(out.size() - 1);
            if (last.body().equals(body)) return history;
            // The first body stays even when it is changed the day it was made.
            if (last.day() == day && out.size() > 1) out.remove(out.size() - 1);
        }
        out.add(new Entry(body, day));
        while (out.size() > KEEP) out.remove(1);
        return List.copyOf(out);
    }

    /** Part ids a body gained and lost against the one before, each id once per piece, in id order. */
    public record Change(List<String> gained, List<String> lost) {
        public boolean none() { return gained.isEmpty() && lost.isEmpty(); }
    }

    public static Change diff(Genome before, Genome after) {
        Map<String, Integer> count = new TreeMap<>();
        if (after != null) after.parts().forEach(p -> count.merge(p.partId(), 1, Integer::sum));
        if (before != null) before.parts().forEach(p -> count.merge(p.partId(), -1, Integer::sum));
        List<String> gained = new ArrayList<>(), lost = new ArrayList<>();
        count.forEach((id, n) -> {
            for (int i = 0; i < n; i++) gained.add(id);
            for (int i = 0; i < -n; i++) lost.add(id);
        });
        return new Change(List.copyOf(gained), List.copyOf(lost));
    }
}
