package dev.primordia.neoforge.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.journal.DnaSource;
import dev.primordia.core.journal.Journal;
import dev.primordia.core.journal.PartFind;
import dev.primordia.core.journal.SpeciesRecord;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/** Save format for the creature journal (a player data attachment). Unknown sources and finds are skipped. */
public final class JournalCodecs {
    private JournalCodecs() {}

    /** A species' last sighting. Journals from before it have none. */
    private static final Codec<SpeciesRecord.Sighting> SIGHTING = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.optionalFieldOf("day", -1L).forGetter(SpeciesRecord.Sighting::day),
            Codec.INT.optionalFieldOf("x", 0).forGetter(SpeciesRecord.Sighting::x),
            Codec.INT.optionalFieldOf("z", 0).forGetter(SpeciesRecord.Sighting::z),
            Codec.STRING.optionalFieldOf("dimension", "").forGetter(SpeciesRecord.Sighting::dimension),
            Codec.INT.optionalFieldOf("days", 0).forGetter(SpeciesRecord.Sighting::days)
    ).apply(i, SpeciesRecord.Sighting::new));

    public static final Codec<SpeciesRecord> SPECIES = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("name", "").forGetter(SpeciesRecord::name),
            Codec.LONG.optionalFieldOf("first_met_day", 0L).forGetter(SpeciesRecord::firstMetDay),
            Codec.INT.optionalFieldOf("befriended", 0).forGetter(SpeciesRecord::befriended),
            Codec.INT.optionalFieldOf("hunted", 0).forGetter(SpeciesRecord::hunted),
            Codec.STRING.optionalFieldOf("bond", "").forGetter(SpeciesRecord::bond),
            // Saves from before the study ladder (0.18) have no "study": -1 counts the rungs they had reached as paid.
            Codec.INT.optionalFieldOf("study", -1).forGetter(SpeciesRecord::study),
            Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("pieces", Map.of()).forGetter(SpeciesRecord::pieces),
            SIGHTING.optionalFieldOf("last_seen", SpeciesRecord.Sighting.NONE).forGetter(SpeciesRecord::seen)
    ).apply(i, SpeciesRecord::new));

    private static final Codec<Map<String, PartFind>> PARTS = Codec.unboundedMap(Codec.STRING, Codec.STRING).xmap(
            m -> {
                Map<String, PartFind> out = new HashMap<>();
                m.forEach((k, v) -> PartFind.parse(v).ifPresent(f -> out.put(k, f)));
                return out;
            },
            m -> {
                Map<String, String> out = new HashMap<>();
                m.forEach((k, v) -> out.put(k, v.id()));
                return out;
            });

    private static final Codec<Map<DnaSource, Integer>> DNA = Codec.unboundedMap(Codec.STRING, Codec.INT).xmap(
            m -> {
                Map<DnaSource, Integer> out = new EnumMap<>(DnaSource.class);
                m.forEach((k, v) -> DnaSource.parse(k).ifPresent(s -> out.merge(s, v, Integer::sum)));
                return out;
            },
            m -> {
                Map<String, Integer> out = new HashMap<>();
                m.forEach((k, v) -> out.put(k.id(), v));
                return out;
            });

    /** One chronicle line. A line of a kind this version doesn't know is skipped. */
    private static final Codec<java.util.Optional<dev.primordia.core.journal.Chronicle.Entry>> CHRONICLE_ENTRY = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("kind").forGetter(e -> e.map(x -> x.kind().id).orElse("")),
            Codec.STRING.optionalFieldOf("subject", "").forGetter(e -> e.map(dev.primordia.core.journal.Chronicle.Entry::subject).orElse("")),
            Codec.STRING.optionalFieldOf("detail", "").forGetter(e -> e.map(dev.primordia.core.journal.Chronicle.Entry::detail).orElse("")),
            Codec.LONG.optionalFieldOf("day", 0L).forGetter(e -> e.map(dev.primordia.core.journal.Chronicle.Entry::day).orElse(0L))
    ).apply(i, (kind, subject, detail, day) -> dev.primordia.core.journal.Chronicle.Kind.parse(kind)
            .map(k -> new dev.primordia.core.journal.Chronicle.Entry(k, subject, detail, day))));

    public static final Codec<dev.primordia.core.journal.Chronicle> CHRONICLE = CHRONICLE_ENTRY.listOf().xmap(
            l -> new dev.primordia.core.journal.Chronicle(l.stream().flatMap(java.util.Optional::stream).toList()),
            c -> c.entries().stream().map(java.util.Optional::of).toList());

    private static final Codec<dev.primordia.core.journal.BodyHistory.Entry> BODY = RecordCodecBuilder.create(i -> i.group(
            GenomeCodecs.GENOME.fieldOf("body").forGetter(dev.primordia.core.journal.BodyHistory.Entry::body),
            Codec.LONG.optionalFieldOf("day", 0L).forGetter(dev.primordia.core.journal.BodyHistory.Entry::day)
    ).apply(i, dev.primordia.core.journal.BodyHistory.Entry::new));

    private static final Codec<dev.primordia.core.journal.JournalExtras> EXTRAS = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().<java.util.Set<String>>xmap(java.util.Set::copyOf, java.util.List::copyOf)
                    .optionalFieldOf("unread", java.util.Set.of()).forGetter(dev.primordia.core.journal.JournalExtras::unread),
            Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("notes", Map.of()).forGetter(dev.primordia.core.journal.JournalExtras::notes),
            Codec.STRING.listOf().optionalFieldOf("pins", java.util.List.of()).forGetter(dev.primordia.core.journal.JournalExtras::pins),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("tallies", Map.of()).forGetter(dev.primordia.core.journal.JournalExtras::tallies)
    ).apply(i, dev.primordia.core.journal.JournalExtras::new));

    private static final Codec<Journal> CURRENT_JOURNAL = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codec.STRING, SPECIES).optionalFieldOf("species", Map.of()).forGetter(Journal::species),
            PARTS.optionalFieldOf("parts", Map.of()).forGetter(Journal::parts),
            DNA.optionalFieldOf("dna_by_source", Map.of()).forGetter(Journal::dnaBySource),
            Codec.BOOL.optionalFieldOf("book_given", false).forGetter(Journal::bookGiven),
            Codec.STRING.listOf().<java.util.Set<String>>xmap(java.util.Set::copyOf, java.util.List::copyOf)
                    .optionalFieldOf("seen", java.util.Set.of()).forGetter(Journal::seen),
            Codec.STRING.listOf().<java.util.Set<String>>xmap(java.util.Set::copyOf, java.util.List::copyOf)
                    .optionalFieldOf("learned", java.util.Set.of()).forGetter(Journal::learned),
            CHRONICLE.optionalFieldOf("chronicle", dev.primordia.core.journal.Chronicle.EMPTY).forGetter(Journal::chronicle),
            BODY.listOf().optionalFieldOf("bodies", java.util.List.of()).forGetter(Journal::bodies),
            EXTRAS.optionalFieldOf("extras", dev.primordia.core.journal.JournalExtras.EMPTY).forGetter(Journal::extras)
    ).apply(i, Journal::new));

    /** The saved journal, with its save version (see {@link dev.primordia.neoforge.save.SaveFormats#JOURNAL}). */
    public static final Codec<Journal> JOURNAL = dev.primordia.neoforge.save.Versioned.codec(CURRENT_JOURNAL, dev.primordia.neoforge.save.SaveFormats.JOURNAL);
}
