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
    /** Load at the Larder, walk to a friendly rival's camp and hand over (worked out in the background when it is far). */
    public static final String TRADE = "trade";
    /** A hunter with no prey walks the edge of the claim, watching for raiders. */
    public static final String SCOUT = "scout";
    /** Pick up dropped items around a post and put them in a chest there (and, helping out, carry drops to the stores). */
    public static final String HAUL = "haul";
    /** A builder with nothing to build, or waiting on wood or stone, fetches it: chops a tree (and replants) or works a rock face. */
    public static final String FETCH = "fetch";
    /** A guard walks the claim by day. */
    public static final String PATROL = "patrol";
    /** Heal the hurt, staying near fights. */
    public static final String HEAL = "heal";
    /** With nobody hurt, the healer tends the fire. */
    public static final String TEND = "tend";
    /** With nobody hurt, a Nest's Healer sits by an egg in its ground, which keeps warm. */
    public static final String WARM = "warm";
    /** With nothing lying about, a Reef Nest's Hauler looks over the bed for what the sea washed in. */
    public static final String COMB = "comb";
    /** With nobody hurt and no egg, a Reef Nest's Healer picks its packmates clean, as a cleaner fish does. */
    public static final String CLEAN = "clean";
    /** The Miner works a rock face near its job board (it stays whole) and fills the Town Chests with stone and some ore. */
    public static final String MINE = "mine";
    /** The Fisher works a fishing spot and carries the catch to the store. */
    public static final String FISH = "fish";
    /** The Crier plays in the town square, raising Cheer while members are near. */
    public static final String CRY = "cry";
    /** The Earthworks crew: it paves the town's roads each dawn, and its members show at the road head by day. */
    public static final String PAVE = "pave";
    /** Levels the town's ground, or lends a hand where its streets and Hall go up. */
    public static final String LEVEL = "level";
}
