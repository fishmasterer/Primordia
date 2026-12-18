package dev.primordia.core.job;

/**
 * What a member is doing and why: the one fact that drives the Jobs screen, the look card and the alerts (job system
 * redesign, "Every member can say what it is doing and why").
 *
 * @param job    the member's job id ({@link JobDef#id()}), "idle" for none
 * @param rung   the ladder rung it is acting on
 * @param task   the task id it is running, or "" on the free-time rung
 * @param reason when it fell through its job's tasks, why the first of them could not run ({@link Reason}); "" when working
 * @param since  the game tick this activity started, for "stuck for ten seconds"
 */
public record Activity(String job, Ladder.Rung rung, String task, String reason, long since) {
    public static final Activity NONE = new Activity("idle", Ladder.Rung.FREE_TIME, "", Reason.NONE, 0);

    public Activity {
        if (job == null || job.isEmpty()) job = "idle";
        if (rung == null) rung = Ladder.Rung.FREE_TIME;
        if (task == null) task = "";
        if (reason == null) reason = Reason.NONE;
    }

    /** Working: on a rung above free time with no reason held against it. */
    public boolean working() {
        return rung != Ladder.Rung.FREE_TIME && reason.isEmpty();
    }

    /** Blocked: holds a reason (its job had nothing it could do). */
    public boolean blocked() {
        return !reason.isEmpty();
    }

    /** The same activity at a later tick keeps its start; a different one starts now. */
    public Activity next(Activity now) {
        boolean same = now.job.equals(job) && now.rung == rung && now.task.equals(task) && now.reason.equals(reason);
        return same ? this : now;
    }

    /** Ticks it has been doing this. */
    public long ticks(long now) {
        return Math.max(0, now - since);
    }
}
