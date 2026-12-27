package dev.primordia.core.tribe;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What makes one tribe member different from the next (playtest 0.25.10: "why do every tribe kin have the same
 * stats?"). Kin all hatch with the tribe's copy of the chief's body, and a job's skill comes from the body
 * ({@link RoleSkills}), so every kin had the same numbers. Two things now set them apart:
 *
 * <ul>
 *   <li><b>Talent</b>: each member is born better at one job ({@link #GIFT}) and worse at another ({@link #FLAW}).
 *       Both come from the member's id, so they never change and need no saving.</li>
 *   <li><b>Practice</b>: time spent holding a job raises that job's skill, up to {@link #PRACTICE_MAX} after
 *       {@link #PRACTICE_FULL_TICKS} (five days at it). A veteran is worth more than a hatchling, and losing one
 *       costs something.</li>
 * </ul>
 *
 * Skills stay inside {@link RoleSkills#MIN} and {@link RoleSkills#MAX}. Pure rules, checked by the core tests.
 */
public final class KinTalent {
    private KinTalent() {}

    public static final double GIFT = 0.15, FLAW = -0.10;
    public static final double PRACTICE_MAX = 0.20;
    public static final long PRACTICE_FULL_TICKS = 5 * 24_000L;

    /** The job this member is gifted at, out of {@code jobs}; empty if there are none. */
    public static String gift(UUID member, List<String> jobs) {
        return jobs.isEmpty() ? "" : jobs.get(Math.floorMod(mix(member), jobs.size()));
    }

    /** The job this member is poor at: never its gift; empty with fewer than two jobs. */
    public static String flaw(UUID member, List<String> jobs) {
        if (jobs.size() < 2) return "";
        int gift = Math.floorMod(mix(member), jobs.size());
        int step = 1 + Math.floorMod(mix(member) >>> 16, jobs.size() - 1);
        return jobs.get((gift + step) % jobs.size());
    }

    /** The job a member of a settled family is gifted at, {@code trade}, in place of its own gift; with "" its own. */
    public static String gift(UUID member, List<String> jobs, String trade) {
        return trade.isEmpty() ? gift(member, jobs) : trade;
    }

    /** The job such a member is poor at: never the family's trade. */
    public static String flaw(UUID member, List<String> jobs, String trade) {
        String flaw = flaw(member, jobs);
        return flaw.equals(trade) ? gift(member, jobs) : flaw;
    }

    /** Skill a job gains from this many ticks spent holding it. */
    public static double practice(long ticks) {
        return PRACTICE_MAX * Math.min(1.0, Math.max(0, ticks) / (double) PRACTICE_FULL_TICKS);
    }

    /** The marks of skill someone wears for this much practice: 1 after a day, 2 for "practised", 3 for a veteran. */
    public static int marks(long ticks) {
        double p = practice(ticks) / PRACTICE_MAX;
        return p >= 1 ? 3 : p >= 0.5 ? 2 : p >= 0.2 ? 1 : 0;
    }

    /** Whole days of work until the mark after {@code marks}, at least 1; 0 for someone who has them all. */
    public static int daysToMark(long ticks, int marks) {
        double at = marks <= 0 ? 0.2 : marks == 1 ? 0.5 : 1;
        return marks >= 3 ? 0 : (int) Math.max(1, Math.ceil((at * PRACTICE_FULL_TICKS - ticks) / 24_000.0));
    }

    /** How practised a member is in words, for the look card: "", "practised" or "veteran". */
    public static String rank(long ticks) {
        double p = practice(ticks);
        return p >= PRACTICE_MAX ? "veteran" : p >= PRACTICE_MAX / 2 ? "practised" : "";
    }

    /**
     * A member's own skills: the body's ({@code base}, job to skill), with its talent and its practice (job to ticks)
     * added, each clamped. {@code jobs} is the list talents are drawn from.
     */
    public static Map<String, Double> apply(Map<String, Double> base, UUID member, List<String> jobs, Map<String, Long> practised) {
        return apply(base, member, jobs, practised, "");
    }

    /** The same for a member of a settled family, gifted at its {@code trade}. */
    public static Map<String, Double> apply(Map<String, Double> base, UUID member, List<String> jobs, Map<String, Long> practised, String trade) {
        String gift = gift(member, jobs, trade), flaw = flaw(member, jobs, trade);
        Map<String, Double> out = new LinkedHashMap<>();
        base.forEach((job, v) -> {
            double d = (job.equals(gift) ? GIFT : 0) + (job.equals(flaw) ? FLAW : 0) + practice(practised.getOrDefault(job, 0L));
            out.put(job, Math.max(RoleSkills.MIN, Math.min(RoleSkills.MAX, v + d)));
        });
        return out;
    }

    private static int mix(UUID id) {
        long h = id.getMostSignificantBits() * 0x9E3779B97F4A7C15L ^ id.getLeastSignificantBits();
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        return (int) (h ^ (h >>> 32)) & 0x7FFFFFFF;
    }
}
