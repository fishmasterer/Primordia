package dev.primordia.core.job;

import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.TribeLifeRules;

/**
 * The tribe's day (job system redesign, "The day"; ladder rung 5). Times are Minecraft day ticks, 0 = sunrise; the dusk
 * fire and the night are {@link TribeLifeRules}' own times.
 * <ul>
 *   <li>Dawn, 23200 to 0: wake, walk to the stores, eat.</li>
 *   <li>Morning, 0 to 5500: work.</li>
 *   <li>Midday, 5500 to 6500: a short break near where they work, in two halves so the camp never fully stops.</li>
 *   <li>Afternoon, 6500 to 11500: work.</li>
 *   <li>Dusk, 11500 to 13800: the fire, for everyone now, not only the idle.</li>
 *   <li>Night, 13800 to 23200: sleep, in a Den's bed if there is one, else by the fire.</li>
 * </ul>
 * Guards keep two watches that swap at midnight, and hunters stay up on watch when a raid is expected. Work late, an
 * order for one night, skips the fire and works until midnight, then sleeps in until mid-morning. Anything urgent (the
 * alarm, or the food need for those it pulls in) beats the routine. Members work fewer hours than before, so tribe
 * work goes faster by {@link #WORK_SPEED} and a day's output stays the same. No tiredness or mood stat.
 * Rival-city townsfolk keep their own day ({@code core.civ.rival.CityRoutine}); the two never share a creature.
 */
public final class DayRoutine {
    private DayRoutine() {}

    public static final int DAY = 24_000;
    /** Dawn starts when the night ends; the dusk fire and the night are the camp-life times. */
    public static final int DAWN_FROM = TribeLifeRules.NIGHT_TO, MIDDAY_FROM = 5_500, MIDDAY_TO = 6_500,
            DUSK_FROM = TribeLifeRules.GATHER_FROM, NIGHT_FROM = TribeLifeRules.GATHER_TO, MIDNIGHT = 18_000;
    /** Work late: sleep from midnight until mid-morning. */
    public static final int SLEEP_IN_TO = 3_000;

    public enum Part { DAWN, MORNING, MIDDAY, AFTERNOON, DUSK, NIGHT }

    /** What the routine asks of a member now. {@code WORK} hands it to its job (or free time, with no job). */
    public enum Doing {
        WORK(""), MEAL("meal"), BREAK("break"), FIRE("fire"), SLEEP("sleep"),
        /** Standing in the town's square, unhappy, or at a street party there. The town's mood asks for these, not the hour. */
        PROTEST("protest"), PARTY("party"),
        /** Acting out a scene with others ({@code core.civ.Scene}). */
        SCENE("scene");

        /** The task code shown on screen ({@code primordia.ui.jobs.task.<task>}). */
        public final String task;

        Doing(String task) { this.task = task; }
    }

    /**
     * One member as the routine sees it. {@code half} is which half of the midday break (0 or 1), {@code watch} which
     * guard watch (0 holds dusk to midnight, 1 midnight to dawn). {@code late}: tonight is a Work late night.
     * {@code raidExpected}: a raid is on its way. {@code urgent}: the alarm or an urgent need has this member.
     */
    public record Who(boolean baby, String job, int half, int watch, boolean late, boolean raidExpected, boolean urgent) {
        public static Who worker(String job) {
            return new Who(false, job, 0, 0, false, false, false);
        }
    }

    public static int time(long dayTime) {
        return (int) Math.floorMod(dayTime, (long) DAY);
    }

    public static Part part(long dayTime) {
        int t = time(dayTime);
        if (t >= DAWN_FROM) return Part.DAWN;
        if (t < MIDDAY_FROM) return Part.MORNING;
        if (t < MIDDAY_TO) return Part.MIDDAY;
        if (t < DUSK_FROM) return Part.AFTERNOON;
        if (t < NIGHT_FROM) return Part.DUSK;
        return Part.NIGHT;
    }

    /**
     * Which night a moment belongs to, for Work late: a night runs from mid-morning ({@link #SLEEP_IN_TO}) to the next
     * mid-morning, so the order given any time in the day counts for the coming night and its sleep-in.
     */
    public static long nightOf(long dayTime) {
        return Math.floorDiv(dayTime - SLEEP_IN_TO, (long) DAY);
    }

    /**
     * The night a Work late order given now is for: the coming one. Before mid-morning the night just gone is still
     * sleeping in, so the order counts for the next.
     */
    public static long nightAhead(long dayTime) {
        return time(dayTime) < SLEEP_IN_TO ? nightOf(dayTime) + 1 : nightOf(dayTime);
    }

    /** Whether it is between midnight and dawn (the second watch). */
    static boolean afterMidnight(int t) {
        return t >= MIDNIGHT && t < DAWN_FROM;
    }

    public static Doing doing(long dayTime, Who w) {
        if (w.urgent()) return Doing.WORK;
        int t = time(dayTime);
        Part p = part(dayTime);
        if (w.baby()) return p == Part.NIGHT ? Doing.SLEEP : p == Part.DUSK ? Doing.FIRE : Doing.WORK;
        if (w.job().equals(Roles.GUARD)) return guard(p, t, w);
        if (w.raidExpected() && w.job().equals(Roles.HUNTER) && (p == Part.DUSK || p == Part.NIGHT)) return Doing.WORK;
        if (w.late()) {
            if (p == Part.DUSK || (p == Part.NIGHT && t < MIDNIGHT)) return Doing.WORK;
            if (p == Part.NIGHT || p == Part.DAWN || t < SLEEP_IN_TO) return Doing.SLEEP;
        }
        return plain(p, t, w.half());
    }

    private static Doing plain(Part p, int t, int half) {
        return switch (p) {
            case DAWN -> Doing.MEAL;
            case MIDDAY -> breakHalf(t) == Math.floorMod(half, 2) ? Doing.BREAK : Doing.WORK;
            case DUSK -> Doing.FIRE;
            case NIGHT -> Doing.SLEEP;
            default -> Doing.WORK;
        };
    }

    /** The first watch holds from dusk to midnight and sleeps after; the second sleeps first and holds until dawn. */
    private static Doing guard(Part p, int t, Who w) {
        boolean first = Math.floorMod(w.watch(), 2) == 0;
        if (p == Part.DUSK) return first ? Doing.WORK : Doing.FIRE;
        if (p == Part.NIGHT) return first == !afterMidnight(t) ? Doing.WORK : Doing.SLEEP;
        return plain(p, t, w.half());
    }

    /** Which half of the midday break is now: 0 for its first half, 1 for its second. */
    static int breakHalf(int t) {
        return t < (MIDDAY_FROM + MIDDAY_TO) / 2 ? 0 : 1;
    }

    // ---- the speed rebalance ----------------------------------------------------------------------------------

    /** Before the day: a working member worked all day and night except the dusk fire. */
    public static final int OLD_WORK_TICKS = DAY - (TribeLifeRules.GATHER_TO - TribeLifeRules.GATHER_FROM);

    /** Ticks in a day a plain worker now spends on its job. */
    public static int workTicks() {
        int n = 0;
        Who w = Who.worker(Roles.GATHERER);
        for (int t = 0; t < DAY; t += 50) if (doing(t, w) == Doing.WORK) n += 50;
        return n;
    }

    /** How much faster tribe work goes, so a day's output stays what it was: old hours over new hours. */
    public static final double WORK_SPEED = (double) OLD_WORK_TICKS / workTicks();

    /** Ticks between two actions, sped up by {@link #WORK_SPEED}; never under one. */
    public static int faster(int ticks) {
        return Math.max(1, (int) Math.round(ticks / WORK_SPEED));
    }

    /** An amount (food from a kill) raised by {@link #WORK_SPEED}, for work bounded by finding things, not by time. */
    public static int more(int amount) {
        return (int) Math.round(amount * WORK_SPEED);
    }
}
