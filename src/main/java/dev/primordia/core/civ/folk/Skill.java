package dev.primordia.core.civ.folk;

import dev.primordia.core.sim.Roles;

/**
 * What a citizen's work has taught them: after {@link #DAYS} days in a row at one job they are gifted at it, until they have
 * learnt another.
 *
 * @param job  what they do now, and {@code days} for how many of the town's days
 * @param good the job they are gifted at, or ""
 */
public record Skill(String job, int days, String good) {
    public static final int DAYS = 5;
    public static final Skill NONE = new Skill("", 0, "");

    /** After a day at {@code now}. A day with no job teaches nothing and costs nothing. */
    public Skill day(String now) {
        if (now.isEmpty() || now.equals(Roles.IDLE) || now.equals(job) && job.equals(good)) return this;
        int n = now.equals(job) ? days + 1 : 1;
        return new Skill(now, Math.min(n, DAYS), n >= DAYS ? now : good);
    }
}
