package dev.primordia.core.journal;

import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.social.Reputation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns a {@link Journal} and the player's evolution data into the rows the journal screen shows. Pure data,
 * no layout: the screen decides how each row looks.
 */
public final class JournalPages {
    private JournalPages() {}

    /** One species the player has met. {@code bond} is "Allied", "Dominated" or empty. */
    public record SpeciesRow(String id, String name, int reputation, Reputation.Band band, int befriended, int hunted,
                             long firstMetDay, String bond) {
        public SpeciesRow {
            if (bond == null) bond = "";
        }

        public SpeciesRow(String id, String name, int reputation, Reputation.Band band, int befriended, int hunted, long firstMetDay) {
            this(id, name, reputation, band, befriended, hunted, firstMetDay, "");
        }
    }

    /**
     * One part. Found parts say how they were found; locked parts say where to look.
     *
     * @param found whether the player has it
     * @param note  for a found part, how it was found; for a locked one, the unlock hint ("Dig up fossils in badlands")
     */
    public record PartRow(String id, String slot, boolean found, String note) {}

    /** DNA from one source. {@code share} is 0 to 1 of all DNA recorded in the journal. */
    public record DnaRow(DnaSource source, int dna, double share) {}

    /**
     * Progress through the creature stage's evolution levels.
     *
     * @param levelStartDna lifetime DNA at which the current level began
     * @param nextLevelDna  lifetime DNA for the next level, or -1 at the top level
     * @param progress      0 to 1 through the current level (1 at the top level)
     */
    public record StageProgress(String stage, int level, int maxLevel, int lifetimeDna, int levelStartDna,
                                int nextLevelDna, double progress, int packSlots, int speciesMet, int befriended,
                                int hunted, int partsFound, int partsTotal) {
        public boolean atTop() { return nextLevelDna < 0; }
    }

    /** Everything the journal screen shows apart from the guide pages, built on the server and sent to the player. */
    public record Snapshot(List<SpeciesRow> species, List<PartRow> parts, List<DnaRow> dna, StageProgress progress,
                           List<LineageRow> lineage, String lean, List<NestRow> nests) {
        public Snapshot {
            species = List.copyOf(species);
            parts = List.copyOf(parts);
            dna = List.copyOf(dna);
            lineage = List.copyOf(lineage);
            nests = List.copyOf(nests);
        }

        public Snapshot(List<SpeciesRow> species, List<PartRow> parts, List<DnaRow> dna, StageProgress progress) {
            this(species, parts, dna, progress, List.of(), "", List.of());
        }

        /** The same pages with the Lineage rows and the current stage's lean (0.17). */
        public Snapshot withLineage(List<LineageRow> rows, String currentLean) {
            return new Snapshot(species, parts, dna, progress, rows, currentLean, nests);
        }

        /** The same pages with the player's Nests. */
        public Snapshot withNests(List<NestRow> rows) {
            return new Snapshot(species, parts, dna, progress, lineage, lean, rows);
        }
    }

    /**
     * One of your Nests on the Nests page: where it is (dimension id and block), whether it's your home Nest (where
     * you respawn and new friends go), and what it held when last loaded.
     */
    public record NestRow(String dimension, int x, int y, int z, boolean home, int food, int foodCapacity,
                          int waiting, int waitCapacity, List<String> residents, int residentCapacity) {
        public NestRow {
            residents = List.copyOf(residents);
        }

        /** Straight-line blocks from (px, pz) on the same level, ignoring height. */
        public int distanceFrom(double px, double pz) {
            return (int) Math.round(Math.hypot(x + 0.5 - px, z + 0.5 - pz));
        }

        /** Eight-point direction from (px, pz) toward the Nest, north being -z: "north", "south-east", ... */
        public String directionFrom(double px, double pz) {
            double dx = x + 0.5 - px, dz = z + 0.5 - pz;
            double deg = (Math.toDegrees(Math.atan2(dx, -dz)) + 360 + 22.5) % 360;
            return new String[]{"north", "north_east", "east", "south_east", "south", "south_west", "west", "north_west"}[(int) (deg / 45)];
        }
    }

    /**
     * One finished stage on the Lineage page (0.17): its mark and effect, the numbers that earned it, the in-game
     * day, the generation and the body at that moment (empty if none was kept).
     */
    public record LineageRow(String stage, String mark, String effect, String detail, long day, int generation,
                             java.util.Optional<dev.primordia.core.genome.Genome> body) {}

    public static Snapshot snapshot(Journal journal, int lifetimeDna, Map<String, Integer> reputation,
                                    Collection<PartDefinition> all, Set<String> unlocked) {
        return new Snapshot(species(journal, reputation), parts(journal, all, unlocked), dna(journal),
                progress(journal, lifetimeDna, reputation, all, unlocked));
    }

    /**
     * Species met, friendliest first, then by name. A species the player has a standing with but no journal entry
     * (met before the journal existed) is listed too, with counts of zero.
     */
    public static List<SpeciesRow> species(Journal journal, Map<String, Integer> reputation) {
        List<SpeciesRow> out = new ArrayList<>();
        journal.species().forEach((id, r) -> {
            int rep = reputation.getOrDefault(id, 0);
            out.add(new SpeciesRow(id, r.name().isEmpty() ? prettyId(id) : r.name(), rep, Reputation.band(rep),
                    r.befriended(), r.hunted(), r.firstMetDay(), r.parsedBond().displayName));
        });
        reputation.forEach((id, rep) -> {
            if (!journal.hasMet(id)) out.add(new SpeciesRow(id, prettyId(id), rep, Reputation.band(rep), 0, 0, -1));
        });
        out.sort(Comparator.comparingInt(SpeciesRow::reputation).reversed().thenComparing(SpeciesRow::name));
        return out;
    }

    /**
     * Every part that can be found, found ones first, each group by slot then id. Parts with no survival route
     * ({@link UnlockRule.Type#NONE}) are left out unless the player has them.
     */
    public static List<PartRow> parts(Journal journal, Collection<PartDefinition> all, Set<String> unlocked) {
        List<PartRow> out = new ArrayList<>();
        for (PartDefinition def : all) {
            boolean found = unlocked.contains(def.id());
            if (!found && def.unlock().type() == UnlockRule.Type.NONE) continue;
            String note;
            if (found) {
                PartFind how = journal.parts().get(def.id());
                if (how == null) how = def.unlock().type() == UnlockRule.Type.STARTER ? PartFind.STARTER : PartFind.OTHER;
                note = how.displayName;
            } else {
                note = def.unlock().hint();
            }
            out.add(new PartRow(def.id(), def.slot().name().toLowerCase(java.util.Locale.ROOT), found, note));
        }
        out.sort(Comparator.comparing((PartRow r) -> !r.found()).thenComparing(PartRow::slot).thenComparing(PartRow::id));
        return out;
    }

    /** DNA by source, biggest first. Sources with no DNA are left out. */
    public static List<DnaRow> dna(Journal journal) {
        int total = journal.dnaBySource().values().stream().mapToInt(Integer::intValue).sum();
        List<DnaRow> out = new ArrayList<>();
        for (DnaSource s : DnaSource.values()) {
            int n = journal.dnaFrom(s);
            if (n > 0) out.add(new DnaRow(s, n, total == 0 ? 0 : n / (double) total));
        }
        out.sort(Comparator.comparingInt(DnaRow::dna).reversed().thenComparing(DnaRow::source));
        return out;
    }

    /** Stage and level progress. {@code partsTotal} counts parts that can be found in survival. */
    public static StageProgress progress(Journal journal, int lifetimeDna, Map<String, Integer> reputation,
                                         Collection<PartDefinition> all, Set<String> unlocked) {
        int level = DnaRewards.level(lifetimeDna);
        int start = DnaRewards.LEVEL_DNA[level - 1];
        int next = level < DnaRewards.MAX_LEVEL ? DnaRewards.LEVEL_DNA[level] : -1;
        double progress = next < 0 ? 1 : Math.max(0, Math.min(1, (lifetimeDna - start) / (double) (next - start)));
        int total = 0, found = 0;
        for (PartDefinition def : all) {
            boolean has = unlocked.contains(def.id());
            if (def.unlock().type() == UnlockRule.Type.NONE && !has) continue;
            total++;
            if (has) found++;
        }
        return new StageProgress("Creature", level, DnaRewards.MAX_LEVEL, lifetimeDna, start, next, progress,
                DnaRewards.packSlots(level), species(journal, reputation).size(), journal.totalBefriended(), journal.totalHunted(),
                found, total);
    }

    /** "primordia:wild_grazer_3" → "Wild grazer 3", for species met before names were recorded. */
    static String prettyId(String id) {
        String s = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        s = s.replace('_', ' ').replace('/', ' ').trim();
        return s.isEmpty() ? id : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
