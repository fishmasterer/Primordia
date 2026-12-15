package dev.primordia.core.work;

import java.util.Locale;

/**
 * A creature's standing role. A job runs while the creature isn't told to stay (the Bone Whistle's Stay pauses it).
 * The ids match the role strings the off-screen simulation uses for members that aren't loaded.
 */
public enum Job {
    /** No job: follows its orders as before. */
    NONE("idle"),
    /** Builds its owner's work orders block by block from the materials at the site. */
    BUILDER("builder"),
    /** Picks up dropped items around its post and puts them in the nearest chest there. */
    GATHERER("gatherer"),
    /** Stays near its post and fights hostile mobs that come close. */
    GUARD("guard");

    private final String id;

    Job(String id) { this.id = id; }

    public String id() { return id; }

    /** The job after this one, for cycling with the Bone Whistle. */
    public Job next() { return values()[(ordinal() + 1) % values().length]; }

    /** Builders, gatherers and guards work around a spot rather than following the owner. */
    public boolean hasPost() { return this == GATHERER || this == GUARD; }

    public String title() {
        return this == NONE ? "No job" : name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);
    }

    public static Job parse(String s) {
        if (s == null) return NONE;
        for (Job j : values()) if (j.id.equals(s) || j.name().equalsIgnoreCase(s)) return j;
        return NONE;
    }
}
