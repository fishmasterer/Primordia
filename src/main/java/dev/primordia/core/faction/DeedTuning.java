package dev.primordia.core.faction;

/**
 * One row of tuning: how one kind of deed ({@link EmpireDeeds}) moves the standing of one temperament of empire with a
 * town. Spore keeps exactly these six numbers for each personality and event; the rows are in {@link DeedKind}.
 *
 * @param base   what one event is worth (an event's size multiplies it)
 * @param repeat each further event of the kind the same day is worth this share of the one before
 * @param min    the furthest down this kind can ever move standing (0 or less)
 * @param max    the furthest up this kind can ever move standing (0 or more)
 * @param decay  points a day the memory of it moves back toward 0; 0 for one that never fades (it still goes at peace)
 * @param size   a multiplier of the event's own size (a gift's worth, a job's standing, a tool's number)
 */
public record DeedTuning(double base, double repeat, double min, double max, double decay, double size) {
    /** A row that moves nothing. */
    public static final DeedTuning NONE = new DeedTuning(0, 0, 0, 0, 0, 1);

    public DeedTuning {
        repeat = Math.max(0, Math.min(1, repeat));
        min = Math.min(0, min);
        max = Math.max(0, max);
        decay = Math.max(0, decay);
    }

    /** What an event of this size is worth before the repeat and the caps. */
    public double worth(double eventSize) {
        return base * eventSize * size;
    }

    /** Problems with a row's numbers, for the loader. */
    public void problems(String where, java.util.function.Consumer<String> problem) {
        if (base > 0 && base > max) problem.accept(where + ": base " + base + " is past max " + max);
        if (base < 0 && base < min) problem.accept(where + ": base " + base + " is past min " + min);
        if (size <= 0) problem.accept(where + ": size must be above 0");
    }
}
