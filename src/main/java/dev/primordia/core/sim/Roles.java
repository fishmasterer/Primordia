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

    /** The order new members fill jobs in: food first, then materials, then everything else. */
    static final String[] FILL_ORDER = {GATHERER, BUILDER, GATHERER, HUNTER, BUILDER, TRADER};
}
