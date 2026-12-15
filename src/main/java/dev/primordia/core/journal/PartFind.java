package dev.primordia.core.journal;

import java.util.Locale;
import java.util.Optional;

/** How the player came to own a part, for the journal's parts page. */
public enum PartFind {
    STARTER("Starter part"),
    FOSSIL("Dug from a fossil"),
    SAMPLE("From a Genetic Sample"),
    OTHER("Given");

    public final String displayName;

    PartFind(String displayName) { this.displayName = displayName; }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static Optional<PartFind> parse(String id) {
        for (PartFind f : values()) if (f.id().equals(id)) return Optional.of(f);
        return Optional.empty();
    }
}
