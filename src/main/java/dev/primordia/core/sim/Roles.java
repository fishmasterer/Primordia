package dev.primordia.core.sim;

/** The jobs a simulated member can have. Plain strings, so add-ons and later stages can add their own. */
public final class Roles {
    private Roles() {}

    public static final String IDLE = "idle";
    public static final String GATHERER = "gatherer";
    public static final String HUNTER = "hunter";
    public static final String BUILDER = "builder";
    public static final String TRADER = "trader";
    /** Defends the camp; earns nothing. Matches the jobs system's id. */
    public static final String GUARD = "guard";
    /** Paves the town's roads (roads design): a job-board job with the shovel, never on the Totem screen. */
    public static final String EARTHWORKS = "earthworks";

    /** What a member in this job does, for the chief's chat when one takes it up. */
    public static String describe(String role) {
        return switch (role) {
            case GATHERER -> "gathers berries, crops and fish for the Totem";
            case HUNTER -> "hunts animals and brings the meat to the Totem";
            case BUILDER -> "raises the huts you stake, using blocks from the Totem's stores";
            case TRADER -> "comes along when you trade, with crates on its back";
            case GUARD -> "stands guard at the Totem and fights raiders";
            case "healer" -> "mends the hurt and tends the fire";
            case "hauler" -> "carries what lies about to the stores";
            case "scout" -> "walks the edge of your land, finds places to visit and sees raids sooner";
            case EARTHWORKS -> "paves the town's roads out along its trade routes";
            default -> "rests by the Totem";
        };
    }

    /** The order new members fill jobs in: food first, then materials, then everything else. */
    static final String[] FILL_ORDER = {GATHERER, BUILDER, GATHERER, HUNTER, BUILDER, TRADER};
}
