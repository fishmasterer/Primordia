package dev.primordia.core.tribe;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.ToIntFunction;

/**
 * A rival that has cooled on the tribe, but isn't hostile, sends one of its own by day to steal food (Spore: annoyed
 * tribes steal, hostile ones raid). At most one a day for the whole tribe, only with the chief home, and one blow turns
 * it. Warming the rival past {@link #COLDEST_NEUTRAL} is the peaceful answer. Invented numbers, test at checkpoint; the
 * world side is {@code neoforge.tribe.FoodThieves}.
 */
public final class ThiefRules {
    private ThiefRules() {}

    /** The chance of a thief on a day that may have one ({@code wild_events/food_thief.json}). */
    public static final double CHANCE = 0.5;
    /** A wary rival at this meter or below steals; warmer than this it leaves the tribe's food alone. */
    public static final int COLDEST_NEUTRAL = -20;
    /** Times of day between which one may set out: it waits for the chief to come home until the later one. */
    public static final int FROM = 2_000, UNTIL = 9_000;
    /** Food points one takes at most. */
    public static final int STEAL_FOOD = 20;
    /** Blocks from the Totem: where it appears, how close it must get, and how far off it is gone. */
    public static final int SPAWN_DISTANCE = 26, REACH = 3, GONE = 40;
    /** The longest it runs before it is out of sight. */
    public static final int RUN_TICKS = 15 * 20;

    /** Whether a rival at this meter is of a mind to steal. */
    public static boolean steals(RivalTribe r, int meter) {
        return !r.won() && r.placed() && !r.nether() && r.members() > 0
                && RivalRules.mood(meter) == RivalRules.Mood.WARY && meter <= COLDEST_NEUTRAL;
    }

    /** Which rival sends the thief: the coldest of those of a mind to. */
    public static Optional<RivalTribe> sender(List<RivalTribe> rivals, ToIntFunction<RivalTribe> meter) {
        return rivals.stream().filter(r -> steals(r, meter.applyAsInt(r))).min(java.util.Comparator.comparingInt(meter));
    }

    /** Whether a thief may set out at this time of day for a tribe this big, with this much food, last visited on {@code lastDay}. */
    public static boolean mayCome(long dayTime, boolean chiefHome, int members, int food, long lastDay) {
        long time = Math.floorMod(dayTime, 24_000L);
        return chiefHome && time >= FROM && time < UNTIL && members >= NightRules.MIN_MEMBERS && food > 0
                && dev.primordia.core.clock.WorldCalendar.day(dayTime) != lastDay;
    }

    /** Whether today is a day for a thief: the same answer all day, so waiting or reloading rolls nothing again. */
    public static boolean rolls(UUID tribe, long day, double chance) {
        return new java.util.SplittableRandom(tribe.getMostSignificantBits() ^ tribe.getLeastSignificantBits() * 31 ^ day * 0x9E3779B97F4A7C15L)
                .nextDouble() < chance;
    }
}
