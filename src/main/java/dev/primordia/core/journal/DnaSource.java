package dev.primordia.core.journal;

import java.util.Locale;
import java.util.Optional;

/** Where a player's DNA came from, for the journal's DNA page. */
public enum DnaSource {
    HUNTING("Hunting"),
    EATING("Eating"),
    FEEDING("Feeding your pack"),
    EXPLORING("New biomes"),
    NEW_SPECIES("New species"),
    IMPRESSING("Impressing"),
    FOSSILS("Fossils"),
    SAMPLES("Genetic Samples"),
    OTHER("Other");

    public final String displayName;

    DnaSource(String displayName) { this.displayName = displayName; }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static Optional<DnaSource> parse(String id) {
        for (DnaSource s : values()) if (s.id().equals(id)) return Optional.of(s);
        return Optional.empty();
    }

    /**
     * Sorts a DNA reward by the reason shown to the player ("hunt", "Rex hunted", "ate", "fed Rex", "discovered
     * plains", "new species: Grazer", "impressed Grazer", "fossil", "duplicate sample"). A shared team reward
     * arrives as "Name: reason" and is sorted by the reason after the colon.
     */
    public static DnaSource classify(String reason) {
        if (reason == null) return OTHER;
        String r = reason.toLowerCase(Locale.ROOT).trim();
        if (r.startsWith("new species")) return NEW_SPECIES;
        int colon = r.indexOf(':');
        if (colon >= 0) r = r.substring(colon + 1).trim();
        if (r.equals("hunt") || r.endsWith(" hunted")) return HUNTING;
        if (r.equals("ate")) return EATING;
        if (r.startsWith("fed ")) return FEEDING;
        if (r.startsWith("discovered ")) return EXPLORING;
        if (r.startsWith("new species")) return NEW_SPECIES;
        if (r.startsWith("impressed ")) return IMPRESSING;
        if (r.startsWith("fossil")) return FOSSILS;
        if (r.contains("sample")) return SAMPLES;
        return OTHER;
    }
}
