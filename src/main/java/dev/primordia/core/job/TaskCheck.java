package dev.primordia.core.job;

/**
 * A task's answer to "can I run now, and if not, why not" (job system redesign, "Jobs and tasks"). Where it runs is
 * the game side's business (a block or an entity), so the core answer is only ready or a {@link Reason} code.
 */
public record TaskCheck(boolean ready, String reason) {
    public static final TaskCheck READY = new TaskCheck(true, Reason.NONE);

    public TaskCheck {
        if (reason == null) reason = Reason.NONE;
        if (ready) reason = Reason.NONE;
    }

    public static TaskCheck blocked(String reason) {
        return new TaskCheck(false, reason == null || reason.isEmpty() ? Reason.CANT_REACH : reason);
    }

    public static TaskCheck of(boolean ready, String reasonIfNot) {
        return ready ? READY : blocked(reasonIfNot);
    }
}
