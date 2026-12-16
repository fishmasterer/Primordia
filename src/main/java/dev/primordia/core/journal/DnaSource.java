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
    IMPRESSING("Befriending"),
    FOSSILS("Fossils"),
    SAMPLES("Genetic Samples"),
    /** Daily instincts and the bonus for finishing them all (0.17.5). */
    INSTINCTS("Instincts"),
    /** Defending your Nest or tribe, and calming a raid (0.17.5). */
    DEFENDING("Defending"),
    /** Tribe-stage rewards: huts built, members reached, rivals won, gifts (0.17.5). */
    TRIBE("Your tribe"),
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
     * plains", "new species: Grazer", "impressed Grazer", "grazed with the Grazer", "allied the Grazer", "fossil",
     * "duplicate sample", "instinct", "defended the Nest", "built a Den", "won the Ashfolk"). A shared team reward
     * arrives as "Name: reason" and is sorted by the reason after the colon. Before 0.17.5 instincts, grazing,
     * defending and tribe rewards were all "Other"; totals saved then stay there.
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
        if (r.startsWith("impressed ") || r.startsWith("grazed with ") || r.startsWith("allied ")) return IMPRESSING;
        if (r.startsWith("dominated ") || r.startsWith("felled ")) return HUNTING;
        if (r.startsWith("fossil")) return FOSSILS;
        if (r.contains("sample")) return SAMPLES;
        if (r.equals("instinct") || r.equals("all instincts")) return INSTINCTS;
        if (r.startsWith("defended ") || r.startsWith("calmed ")) return DEFENDING;
        if (r.startsWith("built ") || r.startsWith("your tribe ") || r.startsWith("won the ") || r.equals("rival tribes won")
                || r.startsWith("gift from ")) return TRIBE;
        return OTHER;
    }
}
