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
                             long firstMetDay, String bond, int study) {
        public SpeciesRow {
            if (bond == null) bond = "";
            study &= dev.primordia.core.progress.StudyLadder.FULL;
        }

        public SpeciesRow(String id, String name, int reputation, Reputation.Band band, int befriended, int hunted,
                          long firstMetDay, String bond) {
            this(id, name, reputation, band, befriended, hunted, firstMetDay, bond, 0);
        }

        public SpeciesRow(String id, String name, int reputation, Reputation.Band band, int befriended, int hunted, long firstMetDay) {
            this(id, name, reputation, band, befriended, hunted, firstMetDay, "", 0);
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
                           List<LineageRow> lineage, String lean, GoalPlace goal, StageRoad road, List<NestRow> nests,
                           List<CatalogueEntry> catalogue, List<CompanionRow> companions) {
        public Snapshot {
            species = List.copyOf(species);
            parts = List.copyOf(parts);
            dna = List.copyOf(dna);
            lineage = List.copyOf(lineage);
            if (goal == null) goal = GoalPlace.NONE;
            if (road == null) road = StageRoad.NONE;
            nests = nests == null ? List.of() : List.copyOf(nests);
            catalogue = catalogue == null ? List.of() : List.copyOf(catalogue);
            companions = companions == null ? List.of() : List.copyOf(companions);
        }

        public Snapshot(List<SpeciesRow> species, List<PartRow> parts, List<DnaRow> dna, StageProgress progress) {
            this(species, parts, dna, progress, List.of(), "", GoalPlace.NONE, StageRoad.NONE, List.of(), List.of(), List.of());
        }

        public Snapshot(List<SpeciesRow> species, List<PartRow> parts, List<DnaRow> dna, StageProgress progress,
                        List<LineageRow> lineage, String lean) {
            this(species, parts, dna, progress, lineage, lean, GoalPlace.NONE, StageRoad.NONE, List.of(), List.of(), List.of());
        }

        /** The same pages with the Lineage rows and the current stage's lean (0.17). */
        public Snapshot withLineage(List<LineageRow> rows, String currentLean) {
            return new Snapshot(species, parts, dna, progress, rows, currentLean, goal, road, nests, catalogue, companions);
        }

        /** The same pages with the place of the current goal, for the You page's compass. */
        public Snapshot withGoal(GoalPlace place) {
            return new Snapshot(species, parts, dna, progress, lineage, lean, place, road, nests, catalogue, companions);
        }

        /** The same pages with the road out of the current stage. */
        public Snapshot withRoad(StageRoad stageRoad) {
            return new Snapshot(species, parts, dna, progress, lineage, lean, goal, stageRoad, nests, catalogue, companions);
        }

        /** The same pages with the player's Nests. */
        public Snapshot withNests(List<NestRow> rows) {
            return new Snapshot(species, parts, dna, progress, lineage, lean, goal, road, rows, catalogue, companions);
        }

        /** The same pages with the species catalogue. */
        public Snapshot withCatalogue(List<CatalogueEntry> entries) {
            return new Snapshot(species, parts, dna, progress, lineage, lean, goal, road, nests, entries, companions);
        }

        /** The same pages with the player's companions. */
        public Snapshot withCompanions(List<CompanionRow> rows) {
            return new Snapshot(species, parts, dna, progress, lineage, lean, goal, road, nests, catalogue, rows);
        }

        /** The met-species row for a catalogue entry, if the player has met it. */
        public java.util.Optional<SpeciesRow> met(String speciesId) {
            for (SpeciesRow r : species) if (r.id().equals(speciesId)) return java.util.Optional.of(r);
            return java.util.Optional.empty();
        }
    }

    /** How much the player knows of a species in the catalogue. */
    public enum Known { UNKNOWN, SEEN, MET }

    /**
     * One species in the catalogue (0.17.5): every native species of the biomes you have visited, plus any species
     * you have met or seen elsewhere. Unknown species carry no name or body (the page shows "?" and the biome);
     * seen ones carry the body for a silhouette; met ones the body for the live model.
     *
     * @param biome the biome's readable name ("dark forest"), or empty when not from a visited biome
     */
    public record CatalogueEntry(String id, String name, String biome, Known known,
                                 java.util.Optional<dev.primordia.core.genome.Genome> body) {
        public CatalogueEntry {
            if (name == null) name = "";
            if (biome == null) biome = "";
            if (body == null) body = java.util.Optional.empty();
        }
    }

    /**
     * Builds the catalogue in a stable order: met first, then seen, then unknown; within each, by biome then name.
     * Unknown entries lose their name and body here so the client never learns more than the player has.
     */
    public static List<CatalogueEntry> catalogue(List<CatalogueEntry> natives, Map<String, CatalogueEntry> elsewhere,
                                                 Journal journal) {
        java.util.LinkedHashMap<String, CatalogueEntry> all = new java.util.LinkedHashMap<>();
        for (CatalogueEntry e : natives) all.putIfAbsent(e.id(), e);
        for (var e : elsewhere.entrySet()) all.putIfAbsent(e.getKey(), e.getValue());
        List<CatalogueEntry> out = new ArrayList<>();
        for (CatalogueEntry e : all.values()) {
            Known k = journal.hasMet(e.id()) ? Known.MET : journal.hasSeen(e.id()) ? Known.SEEN : Known.UNKNOWN;
            String name = k == Known.MET && journal.species().get(e.id()) != null && !journal.species().get(e.id()).name().isEmpty()
                    ? journal.species().get(e.id()).name() : e.name();
            out.add(k == Known.UNKNOWN ? new CatalogueEntry(e.id(), "", e.biome(), k, java.util.Optional.empty())
                    : new CatalogueEntry(e.id(), name, e.biome(), k, e.body()));
        }
        out.sort(Comparator.comparing((CatalogueEntry e) -> -e.known().ordinal()).thenComparing(CatalogueEntry::biome)
                .thenComparing(CatalogueEntry::name));
        return out;
    }

    /**
     * One step of the way out of a stage: a lang key under {@code primordia.ui.journal.road.} ("creature.level") and
     * how far along it is.
     */
    public record RoadStep(String key, int have, int need) {
        public boolean done() { return have >= need; }
    }

    /**
     * The road out of the current stage for the You page: the stage, the stage it leads to, the steps that open it
     * and, in the Tribe stage, the tribe's name and size. {@link #NONE} when the stage has no road (the last stage,
     * or not hatched yet).
     */
    public record StageRoad(String stage, String next, String tribe, int members, List<RoadStep> steps) {
        public static final StageRoad NONE = new StageRoad("", "", "", 0, List.of());

        public StageRoad {
            if (tribe == null) tribe = "";
            steps = List.copyOf(steps);
        }

        public boolean isEmpty() { return steps.isEmpty(); }

        public boolean ready() { return !steps.isEmpty() && steps.stream().allMatch(RoadStep::done); }

        /** Creature to Tribe: the top evolution level, and the badlands apex befriended or defeated. */
        public static StageRoad creature(int level, int maxLevel, boolean apexDealt) {
            return new StageRoad("creature", "tribe", "", 0, List.of(
                    new RoadStep("creature.level", Math.min(level, maxLevel), maxLevel),
                    new RoadStep("creature.apex", apexDealt ? 1 : 0, 1)));
        }

        /** Tribe to Civilization: every rival tribe won, and the tribe grown to {@code townMembers} at least once. */
        public static StageRoad tribe(String name, int members, int rivalsWon, int rivalsTotal, int peak, int townMembers) {
            return new StageRoad("tribe", "civilization", name, members, List.of(
                    new RoadStep("tribe.rivals", Math.min(rivalsWon, Math.max(rivalsTotal, 1)), Math.max(rivalsTotal, 1)),
                    new RoadStep("tribe.members", Math.min(peak, townMembers), townMembers)));
        }
    }

    /**
     * Where the current goal is, as the Goal Scent sees it: block coordinates in the player's dimension, what is
     * there ("the Reed skitter"), the guide page that teaches it ("social") or empty, and the species id the player
     * tracks from the catalogue (empty for none). {@link #NONE} when the goal has no place that can be found now.
     */
    public record GoalPlace(boolean known, int x, int y, int z, String what, String lesson, String tracking) {
        public static final GoalPlace NONE = new GoalPlace(false, 0, 0, 0, "", "", "");

        public GoalPlace {
            if (what == null) what = "";
            if (lesson == null) lesson = "";
            if (tracking == null) tracking = "";
        }

        public GoalPlace(boolean known, int x, int y, int z, String what, String lesson) {
            this(known, x, y, z, what, lesson, "");
        }

        /** The same place, noting the species the player chose to track (empty for none). */
        public GoalPlace withTracking(String speciesId) {
            return new GoalPlace(known, x, y, z, what, lesson, speciesId);
        }

        /** The guide page for a kind of goal place ({@code CreatureGoals.Where} name), or empty. */
        public static String lessonFor(String where) {
            return switch (where) {
                case "NEST" -> "nest";
                case "SPECIES", "NEW_SPECIES", "ALPHA" -> "social";
                case "FOSSIL" -> "editor";
                case "LAIR" -> "abilities";
                default -> "";
            };
        }

        /**
         * Compass words for an offset ({@code dx} east, {@code dz} south): "north", "south-east" and so on, in eight
         * directions.
         */
        public static String heading(double dx, double dz) {
            if (dx == 0 && dz == 0) return "here";
            double deg = Math.toDegrees(Math.atan2(dx, -dz)); // 0 = north, 90 = east
            int i = (int) Math.floorMod(Math.round(deg / 45.0), 8);
            return new String[]{"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"}[i];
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
            return direction(x + 0.5 - px, z + 0.5 - pz);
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
                    r.befriended(), r.hunted(), r.firstMetDay(), r.parsedBond().displayName, r.study()));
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

    /**
     * One of the player's companions (pack members and Nest residents), for the Companions page. {@code health} and
     * {@code maxHealth} are -1 when the creature is far away and not loaded. {@code wantSecs} is how long its care
     * request still waits.
     */
    public record CompanionRow(String id, String name, java.util.Optional<dev.primordia.core.genome.Genome> body, String order, String job,
                               float health, float maxHealth, boolean downed, int bond, String want, int wantSecs, String favourite,
                               String dimension, int x, int y, int z, boolean loaded) {
        public dev.primordia.core.companion.Bond.Tier tier() { return dev.primordia.core.companion.Bond.Tier.of(bond); }

        public boolean inPack() { return dev.primordia.core.companion.Order.parse(order).inPack(); }

        /** Pack first, then Nest residents; within each, closest bond first, then by name. */
        public static final Comparator<CompanionRow> ORDER = Comparator.comparing((CompanionRow r) -> !r.inPack())
                .thenComparing(Comparator.comparingInt(CompanionRow::bond).reversed())
                .thenComparing(CompanionRow::name);
    }

    /** Eight-point direction of an offset, north being -z: "north", "south_east", ... */
    public static String direction(double dx, double dz) {
        double deg = (Math.toDegrees(Math.atan2(dx, -dz)) + 360 + 22.5) % 360;
        return new String[]{"north", "north_east", "east", "south_east", "south", "south_west", "west", "north_west"}[(int) (deg / 45) % 8];
    }
}
