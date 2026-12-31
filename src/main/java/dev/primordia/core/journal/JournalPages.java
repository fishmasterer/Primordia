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
                             long firstMetDay, String bond, int study, Map<String, String> pieces, SpeciesRecord.Sighting seen) {
        public SpeciesRow {
            if (seen == null) seen = SpeciesRecord.Sighting.NONE;
            if (bond == null) bond = "";
            study &= dev.primordia.core.progress.StudyLadder.FULL | dev.primordia.core.progress.StudyLadder.ABOARD;
            pieces = pieces == null ? Map.of() : Map.copyOf(pieces);
        }

        public SpeciesRow(String id, String name, int reputation, Reputation.Band band, int befriended, int hunted,
                          long firstMetDay, String bond, int study, Map<String, String> pieces) {
            this(id, name, reputation, band, befriended, hunted, firstMetDay, bond, study, pieces, SpeciesRecord.Sighting.NONE);
        }

        public SpeciesRow(String id, String name, int reputation, Reputation.Band band, int befriended, int hunted,
                          long firstMetDay, String bond, int study) {
            this(id, name, reputation, band, befriended, hunted, firstMetDay, bond, study, Map.of());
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

    /**
     * Everything the journal screen shows apart from the guide pages, built on the server and sent to the player.
     *
     * @param stage       the player's current stage id ({@code dev.primordia.core.stage.Stage}); the book's skin follows it
     * @param you         the You page's card for stages other than Creature (a Spawnling, a tribe, a town), or {@link YouCard#NONE}
     * @param ledger      what the DNA ledger page shows: DNA to spend and what it buys
     * @param lessonsDone guide page ids the player has already done, for the ticks in the Guide
     * @param chronicle   the player's story, oldest line first ({@link Chronicle})
     * @param bodies      the bodies the player has worn, oldest first ({@link BodyHistory})
     * @param extras      what is new to the player, their notes, pins and counts ({@link JournalExtras})
     */
    public record Snapshot(List<SpeciesRow> species, List<PartRow> parts, List<DnaRow> dna, StageProgress progress,
                           List<LineageRow> lineage, String lean, GoalPlace goal, StageRoad road, List<NestRow> nests,
                           List<CatalogueEntry> catalogue, List<CompanionRow> companions, String stage, YouCard you,
                           Ledger ledger, Set<String> lessonsDone, List<Chronicle.Entry> chronicle,
                           List<BodyHistory.Entry> bodies, JournalExtras extras) {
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
            if (stage == null || stage.isEmpty()) stage = "creature";
            if (you == null) you = YouCard.NONE;
            if (ledger == null) ledger = Ledger.NONE;
            lessonsDone = lessonsDone == null ? Set.of() : Set.copyOf(lessonsDone);
            chronicle = chronicle == null ? List.of() : List.copyOf(chronicle);
            bodies = bodies == null ? List.of() : List.copyOf(bodies);
            if (extras == null) extras = JournalExtras.EMPTY;
        }

        public Snapshot(List<SpeciesRow> species, List<PartRow> parts, List<DnaRow> dna, StageProgress progress,
                        List<LineageRow> lineage, String lean, GoalPlace goal, StageRoad road, List<NestRow> nests,
                        List<CatalogueEntry> catalogue, List<CompanionRow> companions) {
            this(species, parts, dna, progress, lineage, lean, goal, road, nests, catalogue, companions, "", YouCard.NONE, Ledger.NONE, Set.of(), List.of(), List.of(), JournalExtras.EMPTY);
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
            return new Snapshot(species, parts, dna, progress, rows, currentLean, goal, road, nests, catalogue, companions, stage, you, ledger, lessonsDone, chronicle, bodies, extras);
        }

        /** The same pages with the place of the current goal, for the You page's compass. */
        public Snapshot withGoal(GoalPlace place) {
            return new Snapshot(species, parts, dna, progress, lineage, lean, place, road, nests, catalogue, companions, stage, you, ledger, lessonsDone, chronicle, bodies, extras);
        }

        /** The same pages with the road out of the current stage. */
        public Snapshot withRoad(StageRoad stageRoad) {
            return new Snapshot(species, parts, dna, progress, lineage, lean, goal, stageRoad, nests, catalogue, companions, stage, you, ledger, lessonsDone, chronicle, bodies, extras);
        }

        /** The same pages with the player's Nests. */
        public Snapshot withNests(List<NestRow> rows) {
            return new Snapshot(species, parts, dna, progress, lineage, lean, goal, road, rows, catalogue, companions, stage, you, ledger, lessonsDone, chronicle, bodies, extras);
        }

        /** The same pages with the species catalogue. */
        public Snapshot withCatalogue(List<CatalogueEntry> entries) {
            return new Snapshot(species, parts, dna, progress, lineage, lean, goal, road, nests, entries, companions, stage, you, ledger, lessonsDone, chronicle, bodies, extras);
        }

        /** The same pages with the player's companions. */
        public Snapshot withCompanions(List<CompanionRow> rows) {
            return new Snapshot(species, parts, dna, progress, lineage, lean, goal, road, nests, catalogue, rows, stage, you, ledger, lessonsDone, chronicle, bodies, extras);
        }

        /** The same pages for a player in this stage, with the You page's card for it. */
        public Snapshot withStage(String stageId, YouCard card) {
            return new Snapshot(species, parts, dna, progress, lineage, lean, goal, road, nests, catalogue, companions, stageId, card, ledger, lessonsDone, chronicle, bodies, extras);
        }

        /** The same pages with the DNA ledger. */
        public Snapshot withLedger(Ledger l) {
            return new Snapshot(species, parts, dna, progress, lineage, lean, goal, road, nests, catalogue, companions, stage, you, l, lessonsDone, chronicle, bodies, extras);
        }

        /** The same pages with the lessons already done. */
        public Snapshot withLessonsDone(Set<String> done) {
            return new Snapshot(species, parts, dna, progress, lineage, lean, goal, road, nests, catalogue, companions, stage, you, ledger, done, chronicle, bodies, extras);
        }

        /** The same pages with the chronicle, oldest line first. */
        public Snapshot withChronicle(List<Chronicle.Entry> lines) {
            return new Snapshot(species, parts, dna, progress, lineage, lean, goal, road, nests, catalogue, companions, stage, you, ledger, lessonsDone, lines, bodies, extras);
        }

        /** The same pages with the bodies worn, oldest first. */
        public Snapshot withBodies(List<BodyHistory.Entry> worn) {
            return new Snapshot(species, parts, dna, progress, lineage, lean, goal, road, nests, catalogue, companions, stage, you, ledger, lessonsDone, chronicle, worn, extras);
        }

        /** The same pages with the player's unread marks, notes, pins and counts. */
        public Snapshot withExtras(JournalExtras e) {
            return new Snapshot(species, parts, dna, progress, lineage, lean, goal, road, nests, catalogue, companions, stage, you, ledger, lessonsDone, chronicle, bodies, e);
        }

        /** The met-species row for a catalogue entry, if the player has met it. */
        public java.util.Optional<SpeciesRow> met(String speciesId) {
            for (SpeciesRow r : species) if (r.id().equals(speciesId)) return java.util.Optional.of(r);
            return java.util.Optional.empty();
        }
    }

    // ---- the You page and the DNA ledger (journal redesign) --------------------------------------------------------

    /**
     * One stat chip on the You page: a 9x9 icon name ({@code Tidepool.icon}), a lang key under
     * {@code primordia.ui.journal.chip.} and the value as shown ("9/12", "10s").
     */
    public record Chip(String icon, String label, String value) {}

    /**
     * The You page's card when "you" are more than a body (0.22): the name on the card (the Spawnling's, the tribe's,
     * the town's), the line on the right of the name ("Dev, chief", "Village"), six chips, and today's line with
     * whether it is an alarm (a raid on or due draws it as an ember card).
     */
    public record YouCard(String name, String sub, List<Chip> chips, String today, boolean alarm) {
        public static final YouCard NONE = new YouCard("", "", List.of(), "", false);

        public YouCard {
            if (name == null) name = "";
            if (sub == null) sub = "";
            chips = chips == null ? List.of() : List.copyOf(chips);
            if (today == null) today = "";
        }

        public boolean isEmpty() { return name.isEmpty() && chips.isEmpty(); }
    }

    /**
     * One thing DNA buys on the ledger: a part id, or a lang key under {@code primordia.ui.journal.ledger.buy.}
     * ("found_tribe"), its cost, and whether it can be bought now.
     */
    public record Buy(String what, int cost, boolean open) {}

    /**
     * The DNA ledger: DNA to spend, the cheapest found part not worn ({@code cheapest}, 0 for none), the found parts
     * you can afford now (cheapest first, at most {@link #SHOWN}) and the next big cost ({@code next}, or null).
     */
    public record Ledger(int spendable, int cheapest, List<Buy> affordable, Buy next) {
        public static final int SHOWN = 3;
        public static final Ledger NONE = new Ledger(0, 0, List.of(), null);

        public Ledger {
            affordable = affordable == null ? List.of() : List.copyOf(affordable);
        }
    }

    /**
     * Builds the ledger. A part counts when it is found, not worn, and costs DNA; {@code next} is the stage's next big
     * cost (founding a tribe), or null.
     */
    public static Ledger ledger(int spendable, Collection<PartDefinition> all, Set<String> unlocked, Set<String> worn, Buy next) {
        List<Buy> buys = new ArrayList<>();
        int cheapest = 0;
        for (PartDefinition def : all) {
            if (!unlocked.contains(def.id()) || worn.contains(def.id()) || def.cost() <= 0) continue;
            if (cheapest == 0 || def.cost() < cheapest) cheapest = def.cost();
            if (def.cost() <= spendable) buys.add(new Buy(def.id(), def.cost(), true));
        }
        buys.sort(Comparator.comparingInt(Buy::cost).reversed().thenComparing(Buy::what));
        if (buys.size() > Ledger.SHOWN) buys = buys.subList(0, Ledger.SHOWN);
        buys = new ArrayList<>(buys);
        buys.sort(Comparator.comparingInt(Buy::cost).thenComparing(Buy::what));
        return new Ledger(Math.max(0, spendable), cheapest, buys, next);
    }

    /**
     * DNA sources the player has never earned from, given the DNA page's rows, in the order the ledger lists them.
     * "Other" and the tribe's own rewards (which come with the Tribe stage) are left out.
     */
    public static List<DnaSource> untried(List<DnaRow> earned) {
        java.util.Set<DnaSource> have = java.util.EnumSet.noneOf(DnaSource.class);
        for (DnaRow r : earned) if (r.dna() > 0) have.add(r.source());
        List<DnaSource> out = new ArrayList<>();
        for (DnaSource s : DnaSource.values()) if (s != DnaSource.OTHER && s != DnaSource.TRIBE && !have.contains(s)) out.add(s);
        return out;
    }

    /** How many species "firsts" are left on the study ladders of the species met, and about how much DNA they pay. */
    public record FirstsLeft(int count, int dna) {}

    public static FirstsLeft firstsLeft(List<SpeciesRow> species) {
        int n = 0, dna = 0;
        for (SpeciesRow r : species) {
            if (r.firstMetDay() < 0) continue;
            for (var rung : dev.primordia.core.progress.StudyLadder.Rung.values()) {
                if (dev.primordia.core.progress.StudyLadder.has(r.study(), rung)) continue;
                n++;
                dna += rung == dev.primordia.core.progress.StudyLadder.Rung.BOND ? dev.primordia.core.progress.CreatureGoals.BOND_DNA : rung.dna;
            }
        }
        return new FirstsLeft(n, dna);
    }

    // ---- parts against the one you wear (journal redesign) ---------------------------------------------------------

    /** One stat of a part against the worn part: the stat's name ("health"), and the difference. */
    public record StatDelta(String stat, double delta) {
        public boolean better() { return delta > 1e-6; }

        public boolean worse() { return delta < -1e-6; }
    }

    /** The six stats in the order the journal shows them, as the Status screen's icon names. */
    public static final List<String> STATS = List.of("health", "speed", "attack", "armour", "senses", "jump");

    private static double[] statValues(dev.primordia.core.part.Stats s) {
        return new double[]{s.health(), s.speed(), s.attack(), s.defence(), s.perception(), s.jump()};
    }

    /**
     * A part's stats as differences from {@code worn} (the part you wear in that slot now), or as what it adds when
     * the slot is empty. Stats that are the same on both are left out.
     */
    public static List<StatDelta> compare(PartDefinition part, java.util.Optional<PartDefinition> worn) {
        double[] a = statValues(part.stats());
        double[] b = worn.map(w -> statValues(w.stats())).orElse(new double[6]);
        List<StatDelta> out = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            double d = a[i] - b[i];
            if (Math.abs(d) > 1e-6) out.add(new StatDelta(STATS.get(i), d));
        }
        return out;
    }

    /** The part of the same kind you wear now (another mouth for a mouth), if any. The part itself doesn't count. */
    public static java.util.Optional<PartDefinition> worn(PartDefinition part, Collection<PartDefinition> wearing) {
        for (PartDefinition w : wearing)
            if (!w.id().equals(part.id()) && w.slot().kind() == part.slot().kind()) return java.util.Optional.of(w);
        return java.util.Optional.empty();
    }

    /**
     * One plain sentence on what a part is for, built from its biggest stat, its diet and its first ability, so every
     * part has one without hand writing ("A mouth for meat eaters that hits harder and gives you Bite."). A lang key
     * {@code primordia.ui.journal.parts.blurb.<id>} can replace it.
     */
    public static String blurb(PartDefinition def) {
        String kind = def.slot().displayName().toLowerCase(java.util.Locale.ROOT);
        if (def.slot().kind() == dev.primordia.core.part.PartSlot.Kind.EYES) kind = "pair of eyes";
        StringBuilder s = new StringBuilder("aeiou".indexOf(kind.isEmpty() ? 'x' : kind.charAt(0)) >= 0 ? "An " : "A ").append(kind);
        switch (def.diet()) {
            case HERBIVORE -> s.append(" for plant eaters");
            case CARNIVORE -> s.append(" for meat eaters");
            case OMNIVORE -> s.append(" for eating anything");
            default -> { }
        }
        double[] v = statValues(def.stats());
        // Scale each stat to roughly comparable steps before picking the biggest.
        double[] scale = {1 / 4.0, 1 / 0.02, 1 / 0.5, 1 / 1.0, 1 / 2.0, 1 / 0.05};
        int best = -1;
        double bestScore = 0;
        for (int i = 0; i < 6; i++) {
            double sc = Math.abs(v[i] * scale[i]);
            if (sc > bestScore + 1e-9) { bestScore = sc; best = i; }
        }
        if (best >= 0) {
            boolean up = v[best] > 0;
            String[][] words = {{"adds health", "costs health"}, {"makes you faster", "slows you down"},
                    {"hits harder", "hits softer"}, {"adds armour", "thins your armour"},
                    {"sharpens your senses", "dulls your senses"}, {"jumps higher", "jumps lower"}};
            s.append(" that ").append(words[best][up ? 0 : 1]);
        }
        List<String> abilities = new ArrayList<>(def.abilities());
        java.util.Collections.sort(abilities);
        if (!abilities.isEmpty()) {
            String a = abilities.get(0);
            String name = dev.primordia.core.companion.Abilities.REGISTRY.get(a).map(dev.primordia.core.companion.AbilityDef::name)
                    .orElse(a.substring(a.indexOf(':') + 1).replace('_', ' '));
            s.append(best >= 0 ? " and gives you " : " that gives you ").append(name);
        }
        if (best < 0 && abilities.isEmpty() && def.diet() == dev.primordia.core.progress.Diet.NONE) s.append(" for looks");
        return s.append('.').toString();
    }

    // ---- the Records page -------------------------------------------------------------------------------------

    /** One line of the Records page: what it counts ({@code key}, named by the lang file) and its value. */
    public record RecordRow(String key, String value) {}

    /**
     * The player's records, from what the journal already holds: totals first, then the species that stand out.
     * A record with nothing to say (no friend yet, no death yet) is left out, apart from the totals.
     */
    public static List<RecordRow> records(Snapshot s) {
        List<RecordRow> out = new ArrayList<>();
        StageProgress p = s.progress();
        out.add(new RecordRow("dna", String.valueOf(p.lifetimeDna())));
        out.add(new RecordRow("level", String.valueOf(p.level())));
        out.add(new RecordRow("species_met", String.valueOf(p.speciesMet())));
        out.add(new RecordRow("befriended", String.valueOf(p.befriended())));
        out.add(new RecordRow("hunted", String.valueOf(p.hunted())));
        out.add(new RecordRow("parts", p.partsFound() + " / " + p.partsTotal()));
        int allied = 0, dominated = 0, studied = 0;
        SpeciesRow friend = null, prey = null, best = null, worst = null, first = null;
        for (SpeciesRow r : s.species()) {
            if (r.bond().equalsIgnoreCase("Allied")) allied++;
            if (r.bond().equalsIgnoreCase("Dominated")) dominated++;
            if (dev.primordia.core.progress.StudyLadder.count(r.study()) == dev.primordia.core.progress.StudyLadder.RUNGS) studied++;
            if (r.befriended() > 0 && (friend == null || r.befriended() > friend.befriended())) friend = r;
            if (r.hunted() > 0 && (prey == null || r.hunted() > prey.hunted())) prey = r;
            if (r.reputation() > 0 && (best == null || r.reputation() > best.reputation())) best = r;
            if (r.reputation() < 0 && (worst == null || r.reputation() < worst.reputation())) worst = r;
            if (r.firstMetDay() >= 0 && (first == null || r.firstMetDay() < first.firstMetDay())) first = r;
        }
        if (allied > 0) out.add(new RecordRow("allied", String.valueOf(allied)));
        if (dominated > 0) out.add(new RecordRow("dominated", String.valueOf(dominated)));
        if (studied > 0) out.add(new RecordRow("studied", String.valueOf(studied)));
        if (!s.bodies().isEmpty()) {
            out.add(new RecordRow("generation", String.valueOf(s.bodies().get(s.bodies().size() - 1).body().generation())));
            out.add(new RecordRow("bodies", String.valueOf(s.bodies().size())));
        }
        if (!s.lineage().isEmpty()) out.add(new RecordRow("stages", String.valueOf(s.lineage().size())));
        if (first != null) out.add(new RecordRow("first_met", first.name()));
        if (friend != null) out.add(new RecordRow("closest_friend", friend.name() + " (" + friend.befriended() + ")"));
        if (prey != null) out.add(new RecordRow("most_hunted", prey.name() + " (" + prey.hunted() + ")"));
        if (best != null) out.add(new RecordRow("best_standing", best.name() + " (+" + best.reputation() + ")"));
        if (worst != null) out.add(new RecordRow("worst_standing", worst.name() + " (" + worst.reputation() + ")"));
        java.util.Set<Long> days = new java.util.HashSet<>();
        for (Chronicle.Entry e : s.chronicle()) days.add(e.day());
        if (!days.isEmpty()) out.add(new RecordRow("story_days", String.valueOf(days.size())));
        int deaths = s.extras().tally(JournalExtras.DEATHS), lost = s.extras().tally(JournalExtras.COMPANIONS_LOST);
        if (deaths > 0) out.add(new RecordRow("deaths", String.valueOf(deaths)));
        if (lost > 0) out.add(new RecordRow("companions_lost", String.valueOf(lost)));
        return out;
    }

    /** Which part of the page a record stands in. */
    public enum RecordPlace { LIFE, CREATURE, MOST }

    public static RecordPlace recordPlace(String key) {
        return switch (key) {
            case "dna", "level", "generation", "bodies", "stages", "story_days", "deaths" -> RecordPlace.LIFE;
            case "first_met", "closest_friend", "most_hunted", "best_standing", "worst_standing" -> RecordPlace.MOST;
            default -> RecordPlace.CREATURE;
        };
    }

    /** Every key {@link #records} can give, for the lang check. */
    public static final List<String> RECORD_KEYS = List.of("dna", "level", "species_met", "befriended", "hunted", "parts", "allied", "dominated",
            "studied", "generation", "bodies", "stages", "first_met", "closest_friend", "most_hunted", "best_standing", "worst_standing",
            "story_days", "deaths", "companions_lost");

    // ---- the catalogue's filter ---------------------------------------------------------------------------------

    /** What the Species grid shows. Each filter but ALL, MET and UNMET also puts the species in a useful order. */
    public enum SpeciesFilter {
        /** Everything, in catalogue order. */
        ALL("all"),
        /** Species you have met. */
        MET("met"),
        /** Species seen or still unknown: what is left to meet. */
        UNMET("unmet"),
        /** Friendly or Allied, the best standing first. */
        FRIENDS("friends"),
        /** Wary or Hostile, the worst standing first. */
        FOES("foes"),
        /** Met, with study firsts still unpaid: the nearest to complete first. */
        UNSTUDIED("unstudied");

        public final String id;

        SpeciesFilter(String id) { this.id = id; }
    }

    /** The catalogue entries a filter shows, in its order. */
    public static List<CatalogueEntry> filter(List<CatalogueEntry> all, List<SpeciesRow> met, SpeciesFilter f) {
        if (f == null || f == SpeciesFilter.ALL) return all;
        Map<String, SpeciesRow> rows = new java.util.HashMap<>();
        for (SpeciesRow r : met) rows.put(r.id(), r);
        List<CatalogueEntry> out = new ArrayList<>();
        for (CatalogueEntry e : all) {
            SpeciesRow r = e.known() == Known.MET ? rows.get(e.id()) : null;
            boolean keep = switch (f) {
                case ALL -> true;
                case MET -> e.known() == Known.MET;
                case UNMET -> e.known() != Known.MET;
                case FRIENDS -> r != null && (r.band() == Reputation.Band.FRIENDLY || r.band() == Reputation.Band.ALLIED);
                case FOES -> r != null && (r.band() == Reputation.Band.WARY || r.band() == Reputation.Band.HOSTILE);
                case UNSTUDIED -> r != null && dev.primordia.core.progress.StudyLadder.count(r.study()) < dev.primordia.core.progress.StudyLadder.RUNGS;
            };
            if (keep) out.add(e);
        }
        Comparator<CatalogueEntry> byName = Comparator.comparing(CatalogueEntry::name);
        switch (f) {
            case FRIENDS -> out.sort(Comparator.comparingInt((CatalogueEntry e) -> -rows.get(e.id()).reputation()).thenComparing(byName));
            case FOES -> out.sort(Comparator.comparingInt((CatalogueEntry e) -> rows.get(e.id()).reputation()).thenComparing(byName));
            case UNSTUDIED -> out.sort(Comparator.comparingInt((CatalogueEntry e) -> -dev.primordia.core.progress.StudyLadder.count(rows.get(e.id()).study()))
                    .thenComparing(byName));
            default -> { }
        }
        return out;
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
                                 java.util.Optional<dev.primordia.core.genome.Genome> body, String habit) {
        public CatalogueEntry {
            if (name == null) name = "";
            if (biome == null) biome = "";
            if (body == null) body = java.util.Optional.empty();
            if (habit == null) habit = "";
        }

        public CatalogueEntry(String id, String name, String biome, Known known, java.util.Optional<dev.primordia.core.genome.Genome> body) {
            this(id, name, biome, known, body, "");
        }

        /** This entry with when and how often it is met, as {@link #habit(String, java.util.List, int, int, String)} encodes it. */
        public CatalogueEntry withHabit(String h) {
            return new CatalogueEntry(id, name, biome, known, body, h);
        }
    }

    /**
     * A species' habits from its niche, packed for the journal: rarity bucket, the times it appears (empty for any
     * time), its herd size and where it is at home, as {@code "uncommon;dusk,night;2;3;water"}. The client turns it into words.
     */
    public static String habit(String bucket, java.util.List<String> times, int herdMin, int herdMax, String dwelling) {
        return bucket + ";" + String.join(",", times) + ";" + herdMin + ";" + herdMax + ";" + dwelling;
    }

    /** Unpacks {@link #habit}: bucket, times, herd min, herd max, dwelling; empty if there is none. */
    public static java.util.Optional<Object[]> parseHabit(String h) {
        if (h == null || h.isEmpty()) return java.util.Optional.empty();
        String[] p = h.split(";", -1);
        if (p.length != 5) return java.util.Optional.empty();
        try {
            return java.util.Optional.of(new Object[]{p[0], p[1].isEmpty() ? java.util.List.<String>of() : java.util.List.of(p[1].split(",")),
                    Integer.parseInt(p[2]), Integer.parseInt(p[3]), p[4]});
        } catch (NumberFormatException e) {
            return java.util.Optional.empty();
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
            out.add(k == Known.UNKNOWN ? new CatalogueEntry(e.id(), "", e.biome(), k, java.util.Optional.empty(), "")
                    : new CatalogueEntry(e.id(), name, e.biome(), k, e.body(), e.habit()));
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
     * One rival on the road: a rival tribe, or a rival city in the Civilization stage. {@code state} is "won",
     * "friendly", "wary" or "hostile" for a tribe; for a city "partner", "kindred", "occupied", "joined", "met" or
     * "unknown". {@code route} is the route won by or furthest along ("raid", "trade", "trials"), or empty.
     */
    public record Rival(String name, String state, String route, int have, int need) {
        public Rival {
            if (name == null) name = "";
            if (state == null) state = "";
            if (route == null) route = "";
        }

        public boolean won() {
            return switch (state) {
                case "won", "partner", "kindred", "occupied", "joined" -> true;
                default -> false;
            };
        }
    }

    /**
     * The road out of the current stage for the You page: the stage, the stage it leads to, the steps that open it,
     * the tribe's or town's name and size, and the rivals on the way. {@link #NONE} when the stage has no road (not
     * hatched yet).
     */
    public record StageRoad(String stage, String next, String tribe, int members, List<RoadStep> steps, List<Rival> rivals) {
        public static final StageRoad NONE = new StageRoad("", "", "", 0, List.of());

        public StageRoad {
            if (tribe == null) tribe = "";
            steps = List.copyOf(steps);
            rivals = rivals == null ? List.of() : List.copyOf(rivals);
        }

        public StageRoad(String stage, String next, String tribe, int members, List<RoadStep> steps) {
            this(stage, next, tribe, members, steps, List.of());
        }

        public boolean isEmpty() { return steps.isEmpty(); }

        public boolean ready() { return !steps.isEmpty() && steps.stream().allMatch(RoadStep::done); }

        /** Tide Pool to Creature: the five growth steps, then crawling ashore at full size. */
        public static StageRoad tidePool(int step, int steps) {
            return new StageRoad("tide_pool", "creature", "", 0, List.of(
                    new RoadStep("tide_pool.grow", Math.min(step, steps), steps),
                    new RoadStep("tide_pool.ashore", 0, 1)));
        }

        /** Creature to Tribe: the top evolution level, and the badlands apex befriended or defeated. */
        public static StageRoad creature(int level, int maxLevel, boolean apexDealt) {
            return new StageRoad("creature", "tribe", "", 0, List.of(
                    new RoadStep("creature.level", Math.min(level, maxLevel), maxLevel),
                    new RoadStep("creature.apex", apexDealt ? 1 : 0, 1)));
        }

        /** Tribe to Civilization: every rival tribe won, and the tribe grown to {@code townMembers} at least once. */
        public static StageRoad tribe(String name, int members, int rivalsWon, int rivalsTotal, int peak, int townMembers) {
            return tribe(name, members, rivalsWon, rivalsTotal, peak, townMembers, List.of());
        }

        public static StageRoad tribe(String name, int members, int rivalsWon, int rivalsTotal, int peak, int townMembers, List<Rival> rivals) {
            return new StageRoad("tribe", "civilization", name, members, List.of(
                    new RoadStep("tribe.rivals", Math.min(rivalsWon, Math.max(rivalsTotal, 1)), Math.max(rivalsTotal, 1)),
                    new RoadStep("tribe.members", Math.min(peak, townMembers), townMembers)), rivals);
        }

        /**
         * The Civilization stage: the rival cities won, and the town grown from village ({@code size} 0) to city (2).
         * The Voyage beyond is not built yet, so this road shows the way without opening anything.
         */
        public static StageRoad civilization(String town, int citizens, int size, int citiesWon, int citiesTotal, List<Rival> cities) {
            return new StageRoad("civilization", "voyage", town, citizens, List.of(
                    new RoadStep("civilization.cities", Math.min(citiesWon, Math.max(citiesTotal, 1)), Math.max(citiesTotal, 1)),
                    new RoadStep("civilization.size", Math.min(size, 2), 2)), cities);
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
     * you choose it, and the others are outposts), its level and roaming radius, and what it held when last loaded.
     */
    public record NestRow(String dimension, int x, int y, int z, boolean home, int food, int foodCapacity,
                          int level, int radius, List<String> residents, int residentCapacity) {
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
     * One finished stage on the Your past page: its id and title, its mark and effect, the numbers that earned it, the in-game
     * day (-1 if it isn't known), the generation and the body at that moment (empty if none was kept), and all that it gave.
     */
    public record LineageRow(String id, String stage, String mark, String effect, String detail, long day, int generation,
                             java.util.Optional<dev.primordia.core.genome.Genome> body, List<dev.primordia.core.lineage.YourPast.Gift> gifts) {
        public LineageRow {
            gifts = List.copyOf(gifts);
        }
    }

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
                    r.befriended(), r.hunted(), r.firstMetDay(), r.parsedBond().displayName, r.study(), r.pieces(), r.seen()));
        });
        reputation.forEach((id, rep) -> {
            if (!journal.hasMet(id)) out.add(new SpeciesRow(id, prettyId(id), rep, Reputation.band(rep), 0, 0, -1));
        });
        out.sort(Comparator.comparingInt(SpeciesRow::reputation).reversed().thenComparing(SpeciesRow::name));
        return out;
    }

    /**
     * Every part that can be found, found ones first, each group by slot then id. Secret parts
     * ({@link UnlockRule#secret}) are left out unless the player has them.
     */
    public static List<PartRow> parts(Journal journal, Collection<PartDefinition> all, Set<String> unlocked) {
        List<PartRow> out = new ArrayList<>();
        for (PartDefinition def : all) {
            boolean found = unlocked.contains(def.id());
            if (!found && def.unlock().secret()) continue;
            String note;
            if (found) {
                PartFind how = journal.parts().get(def.id());
                if (how == null) how = def.unlock().type() == UnlockRule.Type.STARTER ? PartFind.STARTER : PartFind.OTHER;
                note = how.displayName;
            } else {
                note = dev.primordia.core.progress.MobParts.hint(def);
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
            if (def.unlock().secret() && !has) continue;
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
