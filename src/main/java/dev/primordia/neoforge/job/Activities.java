package dev.primordia.neoforge.job;

import dev.primordia.core.job.Activity;
import dev.primordia.core.job.Ladder;
import dev.primordia.core.job.Reason;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.ServerScoped;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What each loaded member is doing and why (job system redesign, "Every member can say what it is doing and why"). The
 * task goals report here as they run or find they can't; the Jobs screen, look card, stuck bubble and alerts read it.
 */
public final class Activities {
    private Activities() {}

    /** An activity and the tick it was last reported. */
    record Entry(Activity activity, long seen) {}

    static final ServerScoped<Map<UUID, Entry>> NOW = ServerScoped.of(() -> new HashMap<>()); // memory-only: rebuilt within seconds as members think

    /** A working report this recent outweighs a blocked one: a builder with no plans that is gathering is gathering. */
    static final int FRESH_TICKS = Ladder.THINK_TICKS * 2;

    /** The member's activity, or {@link Activity#NONE} if it hasn't reported. */
    public static Activity of(UUID member) {
        Entry e = NOW.get().get(member);
        return e == null ? Activity.NONE : e.activity();
    }

    /** Running a task of its job. */
    public static void working(CreatureEntity c, String job, Ladder.Rung rung, String task) {
        report(c, new Activity(job, rung, task, Reason.NONE, now(c)));
    }

    /** Its job's task can't run, for this reason. */
    public static void blocked(CreatureEntity c, String job, String task, String reason) {
        report(c, new Activity(job, Ladder.Rung.FREE_TIME, task, reason, now(c)));
    }

    public static void clear(UUID member) {
        NOW.get().remove(member);
    }

    static void report(CreatureEntity c, Activity a) {
        if (c.getServer() == null) return;
        long now = now(c);
        Entry old = NOW.get().get(c.getUUID());
        if (old == null) {
            NOW.get().put(c.getUUID(), new Entry(a, now));
            return;
        }
        // A lower task that is running wins over a higher one that can't (the ladder takes the first ready task).
        if (a.blocked() && old.activity().working() && now - old.seen() < FRESH_TICKS) return;
        NOW.get().put(c.getUUID(), new Entry(old.activity().next(a), now));
    }

    private static long now(CreatureEntity c) {
        return c.level().getGameTime();
    }
}
