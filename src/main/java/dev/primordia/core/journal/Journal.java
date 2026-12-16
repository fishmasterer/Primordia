package dev.primordia.core.journal;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * A player's creature journal: species met, befriended and hunted, how each part was found and DNA earned by
 * source. Immutable: every change returns a new journal. Reputation, levels and unlocks are not copied here;
 * they stay in the player's evolution data and are combined with this by {@link JournalPages}.
 *
 * @param species     by species id
 * @param parts       how each found part was found, by part id (starter parts are not recorded)
 * @param dnaBySource lifetime DNA earned from each source
 * @param bookGiven   whether the player has been given the journal book on first hatch
 * @param seen        species ids spotted nearby but not met yet (0.17.5): the catalogue shows their silhouette
 */
public record Journal(Map<String, SpeciesRecord> species, Map<String, PartFind> parts, Map<DnaSource, Integer> dnaBySource,
                      boolean bookGiven, Set<String> seen) {
    public static final Journal EMPTY = new Journal(Map.of(), Map.of(), Map.of(), false, Set.of());

    public Journal {
        species = Map.copyOf(species);
        parts = Map.copyOf(parts);
        dnaBySource = dnaBySource.isEmpty() ? Map.of() : Map.copyOf(new EnumMap<>(dnaBySource));
        seen = seen == null ? Set.of() : Set.copyOf(seen);
    }

    public Journal(Map<String, SpeciesRecord> species, Map<String, PartFind> parts, Map<DnaSource, Integer> dnaBySource,
                   boolean bookGiven) {
        this(species, parts, dnaBySource, bookGiven, Set.of());
    }

    public Journal(Map<String, SpeciesRecord> species, Map<String, PartFind> parts, Map<DnaSource, Integer> dnaBySource) {
        this(species, parts, dnaBySource, false, Set.of());
    }

    /** Whether a species has been spotted (and not met yet). */
    public boolean hasSeen(String speciesId) {
        return seen.contains(speciesId);
    }

    /** Records a species spotted nearby. A species already met or seen changes nothing. */
    public Journal see(String speciesId) {
        if (speciesId == null || speciesId.isEmpty() || species.containsKey(speciesId) || seen.contains(speciesId)) return this;
        Set<String> s = new HashSet<>(seen);
        s.add(speciesId);
        return new Journal(species, parts, dnaBySource, bookGiven, s);
    }

    /** Marks the book as given. Returns this journal if it already was. */
    public Journal giveBook() {
        return bookGiven ? this : new Journal(species, parts, dnaBySource, true, seen);
    }

    public boolean hasMet(String speciesId) {
        return species.containsKey(speciesId);
    }

    /** Records a first meeting. Meeting a species again changes nothing. */
    public Journal meet(String speciesId, String name, long day) {
        if (speciesId == null || speciesId.isEmpty() || species.containsKey(speciesId)) return this;
        Map<String, SpeciesRecord> m = new HashMap<>(species);
        m.put(speciesId, new SpeciesRecord(name, day, 0, 0));
        Set<String> s = new HashSet<>(seen);
        s.remove(speciesId);
        return new Journal(m, parts, dnaBySource, bookGiven, s);
    }

    public Journal befriend(String speciesId, String name, long day) {
        Journal j = meet(speciesId, name, day);
        if (speciesId == null || speciesId.isEmpty()) return j;
        SpeciesRecord r = j.species.get(speciesId);
        Map<String, SpeciesRecord> m = new HashMap<>(j.species);
        m.put(speciesId, r.withBefriended(r.befriended() + 1));
        return new Journal(m, parts, dnaBySource, bookGiven, j.seen);
    }

    public Journal hunt(String speciesId, String name, long day) {
        Journal j = meet(speciesId, name, day);
        if (speciesId == null || speciesId.isEmpty()) return j;
        SpeciesRecord r = j.species.get(speciesId);
        Map<String, SpeciesRecord> m = new HashMap<>(j.species);
        m.put(speciesId, r.withHunted(r.hunted() + 1));
        return new Journal(m, parts, dnaBySource, bookGiven, j.seen);
    }

    /** Settles a species' bond (Allied or Dominated). A species met before keeps its counts. */
    public Journal withBond(String speciesId, dev.primordia.core.progress.CreatureGoals.Bond bond) {
        SpeciesRecord r = species.get(speciesId);
        if (r == null) return this;
        Map<String, SpeciesRecord> m = new HashMap<>(species);
        m.put(speciesId, r.withBond(bond));
        return new Journal(m, parts, dnaBySource, bookGiven, seen);
    }

    /**
     * Marks a study-ladder rung of a species reached (0.18). Returns this journal if the species is unknown or the
     * rung was already reached; {@link dev.primordia.core.progress.StudyLadder#pay} says what it is worth.
     */
    public Journal study(String speciesId, dev.primordia.core.progress.StudyLadder.Rung rung) {
        SpeciesRecord r = species.get(speciesId);
        if (r == null || r.studied(rung)) return this;
        Map<String, SpeciesRecord> m = new HashMap<>(species);
        m.put(speciesId, r.withStudied(rung));
        return new Journal(m, parts, dnaBySource, bookGiven);
    }

    /** Records how a part was found. The first find is kept. */
    public Journal foundPart(String partId, PartFind how) {
        if (partId == null || partId.isEmpty() || parts.containsKey(partId) || how == PartFind.STARTER) return this;
        Map<String, PartFind> m = new HashMap<>(parts);
        m.put(partId, how);
        return new Journal(species, m, dnaBySource, bookGiven, seen);
    }

    public Journal earned(DnaSource source, int amount) {
        if (amount <= 0) return this;
        Map<DnaSource, Integer> m = new EnumMap<>(DnaSource.class);
        m.putAll(dnaBySource);
        m.merge(source, amount, Integer::sum);
        return new Journal(species, parts, m, bookGiven, seen);
    }

    public Journal earned(String reason, int amount) {
        return earned(DnaSource.classify(reason), amount);
    }

    public int dnaFrom(DnaSource source) {
        return dnaBySource.getOrDefault(source, 0);
    }

    public int totalBefriended() {
        return species.values().stream().mapToInt(SpeciesRecord::befriended).sum();
    }

    public int totalHunted() {
        return species.values().stream().mapToInt(SpeciesRecord::hunted).sum();
    }
}
