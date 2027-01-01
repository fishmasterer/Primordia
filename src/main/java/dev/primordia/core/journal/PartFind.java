package dev.primordia.core.journal;

import java.util.Locale;
import java.util.Optional;

/** How the player came to own a part, for the journal's parts page. */
public enum PartFind {
    STARTER("Starter part"),
    FOSSIL("Dug from a fossil"),
    SAMPLE("From a Genetic Sample"),
    /** Taken from a Tide Pool swimmer that wore it. */
    SWIMMER("Taken from a swimmer"),
    /** A repeat find that raised a part to its next tier. */
    REFINED("Refined by finding it again"),
    /** Tier IV, from winning a rival city whose species wears it (BodyGrowth). */
    CITY("Won with a rival city"),
    /** Known from the start, for what they did most while still human ({@link dev.primordia.core.start.Habit}). */
    HUMAN("Known since you were human"),
    OTHER("Given");

    public final String displayName;

    PartFind(String displayName) { this.displayName = displayName; }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static Optional<PartFind> parse(String id) {
        for (PartFind f : values()) if (f.id().equals(id)) return Optional.of(f);
        return Optional.empty();
    }
}
