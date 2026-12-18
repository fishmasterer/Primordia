package dev.primordia.core.job;

/**
 * Why a task can't run right now: short, stable codes a task returns, that the Jobs screen, the look card, the stuck
 * bubble and the grouped alerts all read (job system redesign, "Jobs and tasks"). A code may carry one detail after a
 * colon, such as the missing block: {@code no_materials:minecraft:oak_planks}.
 */
public final class Reason {
    private Reason() {}

    /** Nothing in the way: the task can run. */
    public static final String NONE = "";
    public static final String NOTHING_RIPE = "nothing_ripe";
    public static final String NO_PREY = "no_prey";
    public static final String NO_PLANS = "no_plans";
    public static final String NO_MATERIALS = "no_materials";
    public static final String STORE_FULL = "store_full";
    public static final String CANT_REACH = "cant_reach";
    public static final String NO_THREAT = "no_threat";
    public static final String NO_ROUTE = "no_route";
    public static final String NOBODY_HURT = "nobody_hurt";
    public static final String NOTHING_TO_CARRY = "nothing_to_carry";
    public static final String NO_JOB = "no_job";
    public static final String ORDERED = "ordered";
    public static final String NIGHT = "night";
    public static final String BREAK = "break";

    /** A code with a detail: {@code with(NO_MATERIALS, "minecraft:oak_planks")}. */
    public static String with(String code, String detail) {
        return detail == null || detail.isEmpty() ? code : code + ":" + detail;
    }

    /** The code without its detail. */
    public static String code(String reason) {
        if (reason == null) return NONE;
        int i = reason.indexOf(':');
        return i < 0 ? reason : reason.substring(0, i);
    }

    /** The detail after the code, or "". */
    public static String detail(String reason) {
        if (reason == null) return "";
        int i = reason.indexOf(':');
        return i < 0 ? "" : reason.substring(i + 1);
    }

    /** The lang key that names this reason on screen: {@code job.reason.<code>}. */
    public static String langKey(String reason) {
        return "job.reason." + code(reason);
    }
}
