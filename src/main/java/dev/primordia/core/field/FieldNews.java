package dev.primordia.core.field;

import dev.primordia.core.civ.war.Troop;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** The one line under the battle's bar: what changed for a group last, the gravest first. Told of every group again and again, it finds the changes itself. Pure. */
public final class FieldNews {
    /**
     * @param since how it was before
     */
    public record Line(boolean ours, Troop.Group sort, GroupMood mood, GroupMood since) {
        /** Whether it is good for the group it is about. */
        public boolean better() {
            return mood.ordinal() < since.ordinal();
        }

        int weight() {
            return better() ? 1 : mood.ordinal();
        }
    }

    /** Milliseconds a line stays, how long it can't be taken down by one as grave, and how old one that waited may be. */
    public static final long STAYS = 3500, HOLDS = 1200, WAITS = 3000;

    private final Map<Integer, GroupMood> moods = new HashMap<>();
    private Line shown, next;
    private long shownAt, nextAt;

    /** How a group is. The first time it is only remembered. */
    public void told(int id, boolean ours, Troop.Group sort, GroupMood mood, long now) {
        GroupMood was = moods.put(id, mood);
        if (was == null || was == mood || was == GroupMood.SHAKEN && mood == GroupMood.STEADY) return; // nobody needs to hear that nothing is wrong
        Line line = new Line(ours, sort, mood, was);
        if (now(now).isEmpty() || line.weight() > shown.weight()) show(line, now);
        else if (next == null || now - nextAt > WAITS || line.weight() >= next.weight()) {
            next = line;
            nextAt = now;
        }
    }

    /** What to show now. */
    public Optional<Line> now(long now) {
        if (next != null && now - nextAt > WAITS) next = null;
        if (next != null && (shown == null || now - shownAt > (next.weight() >= shown.weight() ? HOLDS : STAYS))) {
            show(next, now);
            next = null;
        }
        if (shown != null && now - shownAt > STAYS) shown = null;
        return Optional.ofNullable(shown);
    }

    /** How long the line has been up, in milliseconds. */
    public long age(long now) {
        return now - shownAt;
    }

    private void show(Line line, long now) {
        shown = line;
        shownAt = now;
    }

    public void clear() {
        moods.clear();
        shown = next = null;
    }
}
