package dev.primordia.core.work;

import java.util.Locale;

/**
 * A creature's standing job, the behaviour a creature runs (job system redesign: the jobs' data is
 * {@link dev.primordia.core.job.JobDef}; tribe roles map onto these through {@link #forRole}). A job runs while the
 * creature isn't told to stay (the Bone Whistle's Stay pauses it).
 */
public enum Job {
    /** No job: follows its orders as before. */
    NONE("idle"),
    /** Builds its owner's work orders block by block from the materials at the site. */
    BUILDER("builder"),
    /**
     * Picks up dropped items around its post and puts them in the nearest chest there. Saved as "gatherer" before the
     * job system redesign; {@link #parse} still reads that, and the creature save upgrade renames it.
     */
    HAULER(dev.primordia.core.job.JobCatalogue.HAULER),
    /** Stays near its post and fights hostile mobs that come close. */
    GUARD("guard");

    private final String id;

    Job(String id) { this.id = id; }

    public String id() { return id; }

    /** The job after this one, for cycling with the Bone Whistle. */
    public Job next() { return values()[(ordinal() + 1) % values().length]; }

    /** Builders, gatherers and guards work around a spot rather than following the owner. */
    public boolean hasPost() { return this == HAULER || this == GUARD; }

    public String title() {
        return this == NONE ? "No job" : name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);
    }

    /** The creature-stage job's id before the redesign (now {@link #HAULER}). */
    public static final String LEGACY_GATHERER = "gatherer";

    /** The creature job a tribe role runs: builders build plans, guards hold a post, the rest run tribe goals. */
    public static Job forRole(String role) {
        return switch (role == null ? "" : role) {
            case "builder" -> BUILDER;
            case "guard" -> GUARD;
            default -> NONE;
        };
    }

    /** The creature job a Nest role runs ("gatherer" is a Nest role of its own here, never the hauler's old name). */
    public static Job forNest(String role) {
        return HAULER.id.equals(role) ? HAULER : forRole(role);
    }

    public static Job parse(String s) {
        if (s == null) return NONE;
        if (s.equals(LEGACY_GATHERER)) return HAULER;
        for (Job j : values()) if (j.id.equals(s) || j.name().equalsIgnoreCase(s)) return j;
        return NONE;
    }
}
