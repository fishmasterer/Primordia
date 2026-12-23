package dev.primordia.core.faction;

/**
 * One thing an empire remembers of a town: a kind of deed ({@link dev.primordia.core.voyage.EmpireDeeds}) and how far
 * all the events of that kind move its standing now. There is one entry per kind for each town and empire; a new
 * event of the same kind adds to it ({@link Memories}).
 *
 * @param value how far it moves standing now
 * @param day   the day of the latest event
 * @param times how many events there have been on that day, for {@code repeat}
 * @param by    who of the town did the latest one, by name; "" for the town as a whole
 */
public record Memory(String kind, double value, long day, int times, String by) {
    public Memory {
        by = by == null ? "" : by;
    }

    public Memory(String kind, double value, long day) {
        this(kind, value, day, 1, "");
    }

    Memory withValue(double v) {
        return new Memory(kind, v, day, times, by);
    }
}
