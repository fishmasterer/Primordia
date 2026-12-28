package dev.primordia.core.field;

import dev.primordia.core.civ.war.Troop;

import java.util.ArrayList;
import java.util.List;

/**
 * Who fell lately, in a few short lines at the edge of the battle's screen. What a group does to another is one line with a count, however many
 * fall, and whoever has a name has a line of their own, which the others give way to. The newest is the last. Pure.
 */
public final class FieldFeed {
    /** The most lines at once, and the milliseconds one stays after it last changed. */
    public static final int MOST = 4;
    public static final long STAYS = 6000;

    /** Somebody by their name, or one of a sort of troop when that is empty. */
    public record Who(String name, Troop.Group sort, boolean ours) {
        public boolean named() { return !name.isEmpty(); }
    }

    public static final class Line {
        /** Who did it, or null when nobody is known to have. */
        public final Who by;
        public final Who fell;
        private int count = 1;
        private long at;

        private Line(Who by, Who fell, long at) {
            this.by = by;
            this.fell = fell;
            this.at = at;
        }

        public int count() { return count; }

        /** Milliseconds since it last changed. */
        public long age(long now) { return now - at; }

        private boolean named() { return fell.named() || by != null && by.named(); }
    }

    private final List<Line> lines = new ArrayList<>();

    public void told(Who by, Who fell, long now) {
        now(now);
        for (Line l : lines) if (!fell.named() && l.fell.equals(fell) && java.util.Objects.equals(l.by, by)) {
            l.count++;
            l.at = now;
            return;
        }
        if (lines.size() >= MOST) {
            Line gives = null;
            for (Line l : lines) if (!l.named() && (gives == null || l.at < gives.at)) gives = l;
            if (gives == null) {
                if (by == null || !by.named()) if (!fell.named()) return; // a crowd doesn't push out those with names
                gives = lines.getFirst();
            }
            lines.remove(gives);
        }
        lines.add(new Line(by, fell, now));
    }

    /** What to show now, the oldest first. */
    public List<Line> now(long now) {
        lines.removeIf(l -> now - l.at > STAYS);
        return List.copyOf(lines);
    }

    public void clear() { lines.clear(); }
}
