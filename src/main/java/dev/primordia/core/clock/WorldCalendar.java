package dev.primordia.core.clock;

/**
 * Minecraft's day as the mod reads it. Every system that asks "what day is it" or "is it night" uses these, so
 * raids, the journal and daily counters agree. {@code dayTime} is the level's day time (it jumps when players
 * sleep); {@code gameTime} only ever counts up and is what timers and cooldowns use.
 */
public final class WorldCalendar {
    private WorldCalendar() {}

    public static final int DAY_TICKS = 24000;
    /** Night as raids see it: from when monsters can spawn until dawn. */
    public static final int NIGHT_START = 13000, NIGHT_END = 23000;

    public static long day(long dayTime) {
        return Math.floorDiv(dayTime, DAY_TICKS);
    }

    public static int timeOfDay(long dayTime) {
        return (int) Math.floorMod(dayTime, DAY_TICKS);
    }

    public static boolean isNight(long dayTime) {
        int t = timeOfDay(dayTime);
        return t >= NIGHT_START && t < NIGHT_END;
    }

    public enum Change { NONE, NIGHT_FELL, DAY_BROKE }

    /**
     * What happened between two readings of the day time, for the night and day events. Sleeping through the night
     * counts as day breaking.
     */
    public static Change between(long before, long after) {
        boolean wasNight = isNight(before), night = isNight(after);
        if (wasNight == night) return Change.NONE;
        return night ? Change.NIGHT_FELL : Change.DAY_BROKE;
    }

    /** True if the day number went up between two readings (midnight in the day count, or a sleep past it). */
    public static boolean newDay(long before, long after) {
        return day(after) > day(before);
    }
}
