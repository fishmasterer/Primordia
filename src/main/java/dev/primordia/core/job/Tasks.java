package dev.primordia.core.job;

/** Task ids the shipped jobs list (job system redesign, "The jobs"). Plain strings, so data files can name them. */
public final class Tasks {
    private Tasks() {}

    /** Harvest ripe crops and replant, pick berries. */
    public static final String HARVEST = "harvest";
    /** Fish at open water, forage roots and seeds. */
    public static final String FORAGE = "forage";
    /** Hunt above the breeding floor and carry the meat home. */
    public static final String HUNT = "hunt";
    /** Build the tribe's open hut plans, or an owner's work orders. */
    public static final String BUILD = "build";
    /** Hold a post and fight what comes close. */
    public static final String GUARD_POST = "guard_post";
    /** Carry trade to a friendly rival (worked out in the background for now). */
    public static final String TRADE = "trade";
    /** A hunter with no prey walks the edge of the claim, watching for raiders. */
    public static final String SCOUT = "scout";
    /** Pick up dropped items around a post and put them in a chest there (and, helping out, carry drops to the stores). */
    public static final String HAUL = "haul";
}
