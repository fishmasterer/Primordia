package dev.primordia.core;

import dev.primordia.core.journal.InstinctPrompts.Prompt;
import dev.primordia.core.journal.SpacePrompts;
import dev.primordia.core.journal.DnaSource;
import dev.primordia.core.journal.Journal;
import dev.primordia.core.journal.JournalPages;
import dev.primordia.core.journal.PartFind;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.Stats;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.social.Reputation;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Dependency-free checks for the creature journal's data and pages. Run with {@code ./gradlew journalTests}. */
public final class JournalTests {
    private static int passed, failed;

    public static void main(String[] args) {
        dnaSourcesAreClassified();
        speciesAreTracked();
        partsShowHowFoundAndWhereToLook();
        dnaPageAddsUp();
        stageProgressFollowsLevels();
        guidePagesCoverTheBasics();
        bookIsGivenOnce();
        guideMatchesLangFile();
        itemLessonsPointAtPages();
        stageRoadsLeadOut();
        goalPlaceSaysWhere();
        youPageKeysExist();
        catalogueShowsOnlyWhatYouKnow();
        companionsSortPackFirst();
        everyLessonHasAScene();
        redesignSnapshotFields();
        partsCompareWithTheWornOne();
        ledgerShowsWhatDnaBuys();
        everyStageHasARoad();
        guideChaptersCoverEveryLesson();
        instinctPromptsAreShortAndRetire();
        chronicleKeepsTheStory();
        searchFindsAcrossTheBook();
        speciesAreSightedAndFiltered();
        bodiesAreKept();
        extrasKeepWhatThePlayerDoes();
        recordsAddUp();
        lifeStats();
        voyageGuideLeadsToTheKiln();
        spaceHasItsOwnChapter();
        rulersStandByTheirCivilization();
        System.out.println("Journal tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void rulersStandByTheirCivilization() {
        var none = dev.primordia.core.journal.RulersPage.Wars.NONE;
        java.util.function.BiFunction<String, String[], dev.primordia.core.journal.RulersPage.Leader> leader = (id, x) -> new dev.primordia.core.journal.RulersPage.Leader(id, x[0], x[1], "City " + id, x[2],
                "", "", "", java.util.Optional.empty(), 0, 0, List.of(), List.of(), List.of(), none, dev.primordia.core.journal.RulersPage.Whereabouts.HOME, -1, false,
                new dev.primordia.core.journal.RulersPage.House(false, 0));
        var castle = new dev.primordia.core.journal.RulersPage.Place("Keep", dev.primordia.core.journal.RulersPage.Kind.CASTLE, "1");
        var capital = new dev.primordia.core.journal.RulersPage.Place("Hold", dev.primordia.core.journal.RulersPage.Kind.CAPITAL, "2");
        var gone = new dev.primordia.core.journal.RulersPage.Realm("x", "Gone", 0, true, "", List.of(), 0, List.of("Holt"), none, List.of(), List.of(), "");
        var a = new dev.primordia.core.journal.RulersPage.Realm("a", "Loreth", 0, false, "2", List.of(castle, capital), 1, List.of(), none, List.of(), List.of(), "");
        var page = new dev.primordia.core.journal.RulersPage(List.of(gone, a), List.of(leader.apply("4", new String[]{"Ada", "", ""}), leader.apply("1", new String[]{"Bruk", "", "a"}),
                leader.apply("3", new String[]{"Abel", "", "a"}), leader.apply("2", new String[]{"Zed", "Loreth", "a"})));
        check("a civilization, its ruler, its lords by name, who stands alone, and the fallen", page.shelf().stream().map(dev.primordia.core.journal.RulersPage.Entry::id).toList().equals(List.of("a", "2", "3", "1", "4", "x")));
        check("a page is found by its id", page.row("4") == 4 && page.row("") == -1 && page.row("9") == -1);
        check("the capital comes first", a.places().get(0).equals(capital));
        check("a leader is found by their city", page.of("City 3").orElseThrow().name().equals("Abel") && page.of("Hold").isEmpty());
    }

    private static java.util.Optional<Prompt> atHelm(boolean grounded, boolean space, boolean course, boolean school, boolean drive, Prompt... done) {
        return SpacePrompts.stuck(new SpacePrompts.Moment(true, grounded, !space, space, course, school, drive, false, false), java.util.List.of(done)::contains);
    }

    /** A pilot stuck on the way to space gets the prompt for the next thing, and none for what they have done. */
    static void spacePrompts() {
        check("on the ground: how to climb", atHelm(true, false, false, false, false).equals(java.util.Optional.of(Prompt.TAKE_OFF)));
        check("below space: climb on", atHelm(false, false, false, false, false).equals(java.util.Optional.of(Prompt.CLIMB)));
        check("not while the first flights keep them over the town", atHelm(false, false, false, true, false).isEmpty());
        check("adrift in space: pick a planet", atHelm(false, true, false, false, true).equals(java.util.Optional.of(Prompt.PICK)));
        check("on a course: nothing", atHelm(false, true, true, false, true, Prompt.PICK).isEmpty());
        check("a drive for the stars: warp", atHelm(false, true, false, false, true, Prompt.PICK).equals(java.util.Optional.of(Prompt.WARP)));
        check("no word of warping without the drive", atHelm(false, true, false, false, false, Prompt.PICK).isEmpty());
        check("a lens on a planet: the Waymark", SpacePrompts.stuck(new SpacePrompts.Moment(false, false, false, false, false, false, false, false, true), p -> false)
                .equals(java.util.Optional.of(Prompt.WAYMARK)));
        check("the climb's height is where space starts", Prompt.CLIMB.text.contains(" " + dev.primordia.core.galaxy.DeepRules.LEAVE + " "));
    }

    /** Onboarding step 3: every prompt is a key and at most eight words, shows one at a time and retires for good. */
    static void instinctPromptsAreShortAndRetire() {
        var ip = dev.primordia.core.journal.InstinctPrompts.class;
        for (var p : dev.primordia.core.journal.InstinctPrompts.Prompt.values()) {
            check("prompt " + p.id + " is short", dev.primordia.core.journal.InstinctPrompts.words(p.text) <= dev.primordia.core.journal.InstinctPrompts.MAX_WORDS);
            if (p.text != null) for (String k : dev.primordia.core.journal.JournalGuide.keysIn(p.text))
                check("prompt " + p.id + " key " + k + " is known", dev.primordia.core.journal.JournalGuide.KEYS.contains(k));
            check("prompt " + p.id + " mark", p.mark().equals("prompt:" + p.id));
        }
        long never = Long.MIN_VALUE / 2;
        spacePrompts();
        check("a fresh prompt may show", dev.primordia.core.journal.InstinctPrompts.mayShow(false, 100, 0, never));
        check("a retired prompt never shows", !dev.primordia.core.journal.InstinctPrompts.mayShow(true, 100, 0, never));
        check("one at a time", !dev.primordia.core.journal.InstinctPrompts.mayShow(false, 100, 150, never));
        check("no repeat within a minute", !dev.primordia.core.journal.InstinctPrompts.mayShow(false, 1000, 0, 500)
                && dev.primordia.core.journal.InstinctPrompts.mayShow(false, 500 + dev.primordia.core.journal.InstinctPrompts.REPEAT_TICKS, 0, 500));
        check("greet waits 3 seconds", !dev.primordia.core.journal.InstinctPrompts.greetStuck(2, false, false)
                && dev.primordia.core.journal.InstinctPrompts.greetStuck(3, false, false));
        check("no greet prompt in social stance or once a friend is made", !dev.primordia.core.journal.InstinctPrompts.greetStuck(9, true, false)
                && !dev.primordia.core.journal.InstinctPrompts.greetStuck(9, false, true));
        check("ashore prompt only when not sneaking", dev.primordia.core.journal.InstinctPrompts.ashoreStuck(true, 40, false)
                && !dev.primordia.core.journal.InstinctPrompts.ashoreStuck(true, 40, true) && !dev.primordia.core.journal.InstinctPrompts.ashoreStuck(false, 99, false));
        Journal j = Journal.EMPTY.learn("prompt:greet");
        check("marks are kept", j.hasLearned("prompt:greet") && j.meet("a", "A", 1).giveBook().hasLearned("prompt:greet") && j.learn("prompt:greet") == j);
        for (String id : dev.primordia.core.journal.JournalGuide.FIELD_NOTES)
            check("field note " + id + " sits in a chapter", dev.primordia.core.journal.JournalGuide.CHAPTERS.stream().anyMatch(c -> c.pages().contains(id)));
        check("a field note is for later until met", dev.primordia.core.journal.JournalGuide.unmet("stealth", Set.of())
                && !dev.primordia.core.journal.JournalGuide.unmet("stealth", Set.of("stealth")) && !dev.primordia.core.journal.JournalGuide.unmet("nest", Set.of()));
        check("studying keeps seen species", Journal.EMPTY.see("b").meet("a", "A", 1).study("a", dev.primordia.core.progress.StudyLadder.Rung.values()[0]).hasSeen("b"));
    }

    static void dnaSourcesAreClassified() {
        check("hunt", DnaSource.classify("hunt") == DnaSource.HUNTING);
        check("pack hunt", DnaSource.classify("Rex hunted") == DnaSource.HUNTING);
        check("ate", DnaSource.classify("ate") == DnaSource.EATING);
        check("fed pack", DnaSource.classify("fed Rex") == DnaSource.FEEDING);
        check("biome", DnaSource.classify("discovered plains") == DnaSource.EXPLORING);
        check("grazing is befriending", DnaSource.classify("grazed with the Plains grazer") == DnaSource.IMPRESSING);
        check("ally bond is befriending", DnaSource.classify("allied the Plains grazer") == DnaSource.IMPRESSING);
        check("dominating is hunting", DnaSource.classify("dominated the Plains grazer") == DnaSource.HUNTING);
        check("giant felled is hunting", DnaSource.classify("felled the Titan") == DnaSource.HUNTING);
        check("instinct", DnaSource.classify("instinct") == DnaSource.INSTINCTS && DnaSource.classify("all instincts") == DnaSource.INSTINCTS);
        check("defending", DnaSource.classify("defended the Nest") == DnaSource.DEFENDING && DnaSource.classify("calmed a raid") == DnaSource.DEFENDING);
        check("tribe", DnaSource.classify("built a Den") == DnaSource.TRIBE && DnaSource.classify("your tribe reached 8 members") == DnaSource.TRIBE
                && DnaSource.classify("won the Ashfolk") == DnaSource.TRIBE && DnaSource.classify("gift from the Ashfolk") == DnaSource.TRIBE);
        check("migration stays other", DnaSource.classify("migration") == DnaSource.OTHER);
        for (DnaSource src : DnaSource.values()) check("every source parses back: " + src, DnaSource.parse(src.id()).orElse(null) == src);
        check("new species", DnaSource.classify("new species: Grazer") == DnaSource.NEW_SPECIES);
        check("impressed", DnaSource.classify("impressed Grazer") == DnaSource.IMPRESSING);
        check("fossil", DnaSource.classify("fossil") == DnaSource.FOSSILS);
        check("fossil, no part", DnaSource.classify("fossil, no part this time") == DnaSource.FOSSILS);
        check("sample", DnaSource.classify("duplicate sample") == DnaSource.SAMPLES);
        check("team share keeps its source", DnaSource.classify("Sky: hunt") == DnaSource.HUNTING);
        check("team share of new species", DnaSource.classify("Sky: new species: Grazer") == DnaSource.NEW_SPECIES);
        check("unknown is other", DnaSource.classify("test") == DnaSource.OTHER && DnaSource.classify(null) == DnaSource.OTHER);
        for (DnaSource s : DnaSource.values()) check("source id round-trips " + s, DnaSource.parse(s.id()).orElse(null) == s);
    }

    static void speciesAreTracked() {
        Journal j = Journal.EMPTY.meet("a", "Grazer", 2);
        check("meeting records the species", j.hasMet("a") && j.species().get("a").firstMetDay() == 2);
        check("meeting again changes nothing", j.meet("a", "Other", 9) == j);
        j = j.befriend("a", "Grazer", 3).befriend("a", "Grazer", 4).hunt("b", "Stalker", 5);
        check("befriends count", j.species().get("a").befriended() == 2);
        check("a hunt meets the species", j.hasMet("b") && j.species().get("b").hunted() == 1 && j.species().get("b").firstMetDay() == 5);
        check("totals", j.totalBefriended() == 2 && j.totalHunted() == 1);
        check("empty species id ignored", j.meet("", "x", 0) == j && j.hunt("", "x", 0).species().size() == 2);

        Journal old = Journal.EMPTY.hunt("h", "Alpha Hobkin", 1).befriend("h", "Hobkin", 2).meet("w", "Alpha Wolf", 3).meet("p", "Hobkin", 4);
        Journal plain = old.plainName("h", "Hobkin").plainName("w", "Alpha Wolf");
        var before = old.species().get("h");
        check("a species met by its alpha gets its own name and keeps everything else", plain.species().get("h").equals(before.withName("Hobkin"))
                && before.name().equals("Alpha Hobkin") && before.hunted() == 1 && before.befriended() == 1);
        check("its chronicle lines follow", plain.chronicle().about("Alpha Hobkin").isEmpty()
                && plain.chronicle().about("Hobkin").stream().filter(e -> e.detail().equals("h")).count() == 3 && plain.chronicle().size() == old.chronicle().size());
        check("a species whose own name starts that way keeps it", plain.species().get("w").name().equals("Alpha Wolf"));
        check("a right name changes nothing", plain.plainName("h", "Hobkin") == plain && plain.plainName("none", "Hobkin") == plain);

        var rows = JournalPages.species(j, Map.of("a", 40, "b", -60, "old", 5));
        check("friendliest first", rows.get(0).id().equals("a") && rows.get(rows.size() - 1).id().equals("b"));
        check("band from reputation", rows.get(0).band() == Reputation.Band.FRIENDLY && rows.get(rows.size() - 1).band() == Reputation.Band.HOSTILE);
        check("species with standing but no entry still listed", rows.size() == 3 && rows.stream().anyMatch(r -> r.id().equals("old") && r.firstMetDay() == -1));
        check("unmet species are neutral", JournalPages.species(j, Map.of()).stream().allMatch(r -> r.band() == Reputation.Band.NEUTRAL));
    }

    static final List<PartDefinition> PARTS = List.of(
            part("primordia:leg_stout", PartSlot.LEG, UnlockRule.STARTER),
            part("primordia:mouth_crusher", PartSlot.MOUTH, new UnlockRule(UnlockRule.Type.FOSSIL, "minecraft:is_badlands", 0)),
            part("primordia:spikes_back", PartSlot.DETAIL, new UnlockRule(UnlockRule.Type.LOOT, "minecraft:chests/desert_pyramid", 0.2)),
            part("primordia:wing_membrane", PartSlot.WING, new UnlockRule(UnlockRule.Type.FOSSIL, "minecraft:is_mountain", 0)),
            part("primordia:secret", PartSlot.DETAIL, UnlockRule.NONE));

    static PartDefinition part(String id, PartSlot slot, UnlockRule rule) {
        return new PartDefinition(id, slot, 5, 10, new Stats(0, 0, 0, 0, 0, 0), Set.of(), 0.5, Diet.NONE, rule);
    }

    static void partsShowHowFoundAndWhereToLook() {
        Journal j = Journal.EMPTY.foundPart("primordia:mouth_crusher", PartFind.FOSSIL);
        check("first find kept", j.foundPart("primordia:mouth_crusher", PartFind.SAMPLE).parts().get("primordia:mouth_crusher") == PartFind.FOSSIL);
        check("starter parts not recorded", j.foundPart("primordia:leg_stout", PartFind.STARTER) == j);
        var rows = JournalPages.parts(j, PARTS, Set.of("primordia:leg_stout", "primordia:mouth_crusher"));
        check("parts with no survival route are hidden", rows.size() == 4 && rows.stream().noneMatch(r -> r.id().equals("primordia:secret")));
        check("found parts first", rows.get(0).found() && rows.get(1).found() && !rows.get(2).found() && !rows.get(3).found());
        check("starter note", row(rows, "primordia:leg_stout").note().equals("Starter part"));
        check("fossil note", row(rows, "primordia:mouth_crusher").note().equals("Dug from a fossil"));
        check("locked part says where to look", row(rows, "primordia:spikes_back").note().equals("Find a sample in desert pyramid chests"));
        check("locked fossil part says where to dig", row(rows, "primordia:wing_membrane").note().equals("Dig up fossils in mountains"));
        var given = JournalPages.parts(Journal.EMPTY, PARTS, Set.of("primordia:secret"));
        check("a command-only part you have is listed as given", row(given, "primordia:secret").found() && row(given, "primordia:secret").note().equals("Given"));
    }

    static JournalPages.PartRow row(List<JournalPages.PartRow> rows, String id) {
        return rows.stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow();
    }

    static void dnaPageAddsUp() {
        Journal j = Journal.EMPTY.earned("hunt", 30).earned("Rex hunted", 10).earned("ate", 20).earned("discovered plains", 15)
                .earned(DnaSource.FOSSILS, 0).earned(DnaSource.FOSSILS, -5);
        check("sources add up", j.dnaFrom(DnaSource.HUNTING) == 40 && j.dnaFrom(DnaSource.EATING) == 20);
        check("zero and negative ignored", j.dnaFrom(DnaSource.FOSSILS) == 0);
        var rows = JournalPages.dna(j);
        check("only sources with DNA", rows.size() == 3);
        check("biggest first", rows.get(0).source() == DnaSource.HUNTING && rows.get(2).source() == DnaSource.EXPLORING);
        near("shares sum to one", rows.stream().mapToDouble(JournalPages.DnaRow::share).sum(), 1.0);
        near("hunting share", rows.get(0).share(), 40 / 75.0);
        check("empty journal has no rows", JournalPages.dna(Journal.EMPTY).isEmpty());
    }

    static void stageProgressFollowsLevels() {
        Journal j = Journal.EMPTY.befriend("a", "Grazer", 0).hunt("b", "Stalker", 0);
        Set<String> unlocked = Set.of("primordia:leg_stout", "primordia:mouth_crusher");
        int[] lv = dev.primordia.core.progress.DnaRewards.LEVEL_DNA;
        int mid = (lv[1] + lv[2]) / 2; // halfway through level 2, whatever the thresholds are
        var p = JournalPages.progress(j, mid, Map.of("c", 10), PARTS, unlocked);
        check("level 2 halfway between its thresholds", p.level() == 2 && p.levelStartDna() == lv[1] && p.nextLevelDna() == lv[2] && !p.atTop());
        near("halfway through level 2", p.progress(), 0.5);
        check("pack slots follow level", p.packSlots() == 3);
        check("species counts", p.speciesMet() == 3 && p.befriended() == 1 && p.hunted() == 1);
        check("parts counted out of findable ones", p.partsFound() == 2 && p.partsTotal() == 4);
        check("creature stage", p.stage().equals("Creature") && p.maxLevel() == 5);
        var top = JournalPages.progress(Journal.EMPTY, 10_000, Map.of(), PARTS, Set.of());
        check("top level", top.level() == 5 && top.atTop() && top.progress() == 1.0);
        check("level 1 at zero", JournalPages.progress(Journal.EMPTY, 0, Map.of(), PARTS, Set.of()).progress() == 0.0);
    }

    static void guidePagesCoverTheBasics() {
        var ids = dev.primordia.core.journal.JournalGuide.PAGES.stream().map(dev.primordia.core.journal.JournalGuide.Page::id).toList();
        check("guide covers nest, editor, diet, abilities, social and pack",
                ids.containsAll(List.of("nest", "editor", "diet", "abilities", "social", "pack", "team")));
        check("page ids are unique", Set.copyOf(ids).size() == ids.size());
        for (var page : dev.primordia.core.journal.JournalGuide.PAGES) {
            check("page " + page.id() + " has a title and text", !page.title().isBlank() && !page.paragraphs().isEmpty());
            for (String para : page.paragraphs()) {
                for (String key : dev.primordia.core.journal.JournalGuide.keysIn(para)) {
                    check("page " + page.id() + " uses a known key: " + key, dev.primordia.core.journal.JournalGuide.KEYS.contains(key));
                }
                check("page " + page.id() + " paragraph is short", para.length() <= 240);
            }
        }
        check("every key is explained somewhere", dev.primordia.core.journal.JournalGuide.KEYS.stream().allMatch(k ->
                dev.primordia.core.journal.JournalGuide.PAGES.stream().flatMap(p -> p.paragraphs().stream())
                        .anyMatch(t -> dev.primordia.core.journal.JournalGuide.keysIn(t).contains(k))));
        String resolved = dev.primordia.core.journal.JournalGuide.resolve("Press [key:stance] then [key:ability1].",
                k -> k.equals("stance") ? "V" : "Z");
        check("keys resolve to bound names", resolved.equals("Press V then Z."));
        check("social page names the stance key", dev.primordia.core.journal.JournalGuide.page("social").paragraphs().get(0).contains("[key:stance]"));
    }

    static void bookIsGivenOnce() {
        Journal j = Journal.EMPTY.hunt("a", "x", 0);
        check("new journals have no book", !j.bookGiven());
        Journal given = j.giveBook();
        check("book given", given.bookGiven() && given.giveBook() == given);
        check("records keep the flag", given.hunt("a", "x", 0).earned(DnaSource.HUNTING, 5).foundPart("p", PartFind.FOSSIL).bookGiven());
    }

    /** The screen reads the guide from the lang file; it must hold every page and match the core text. */
    static void guideMatchesLangFile() {
        String lang;
        try {
            lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            check("lang file readable: " + e, false);
            return;
        }
        // Most messages go on one line above the hotbar, where a line break shows as a stray symbol.
        for (String line : lang.split("\n")) {
            if (line.contains("\"primordia.msg.")) check("message has no line break: " + line.strip(), !line.contains("\\n"));
        }
        for (var page : dev.primordia.core.journal.JournalGuide.PAGES) {
            check("lang has title for " + page.id(), lang.contains("\"primordia.ui.journal.guide." + page.id() + ".title\": \"" + page.title() + "\""));
            for (int i = 0; i < page.paragraphs().size(); i++) {
                String entry = "\"primordia.ui.journal.guide." + page.id() + "." + i + "\": \"" + page.paragraphs().get(i).replace("\"", "\\\"") + "\"";
                check("lang matches guide " + page.id() + "." + i, lang.contains(entry));
            }
        }
        for (DnaSource src : DnaSource.values()) check("lang names DNA source " + src.id(), lang.contains("\"primordia.ui.journal.dna." + src.id() + "\""));
        for (var band : Reputation.Band.values()) {
            String b = band.name().toLowerCase(java.util.Locale.ROOT);
            check("lang names band " + b, lang.contains("\"primordia.ui.journal.band." + b + "\"") && lang.contains("\"primordia.ui.journal.species.band." + b + "\""));
        }
    }

    /** Every item's How-to page is a real guide page, and no item is both taught and exempt. */
    static void itemLessonsPointAtPages() {
        var ids = dev.primordia.core.journal.JournalGuide.PAGES.stream().map(dev.primordia.core.journal.JournalGuide.Page::id).toList();
        for (var e : dev.primordia.core.journal.ItemLessons.PAGES.entrySet()) {
            check("item " + e.getKey() + " points at a guide page", ids.contains(e.getValue()));
            check("item " + e.getKey() + " is not also exempt", !dev.primordia.core.journal.ItemLessons.NO_PAGE.containsKey(e.getKey()));
        }
        check("pageFor finds the whistle's page", dev.primordia.core.journal.ItemLessons.pageFor("bone_whistle").orElse("").equals("pack"));
    }

    /** The chronicle: one dated line per first, kept in order, never doubled, and small lines go first when full. */
    static void chronicleKeepsTheStory() {
        var K = dev.primordia.core.journal.Chronicle.Kind.class;
        Journal j = Journal.EMPTY.meet("grazer", "Grazer", 2).meet("grazer", "Grazer", 5)
                .befriend("grazer", "Grazer", 3).befriend("grazer", "Grazer", 4)
                .hunt("wolfish", "Wolfish", 4)
                .withBond("grazer", dev.primordia.core.progress.CreatureGoals.Bond.ALLIED, 6)
                .foundPart("fangs", PartFind.FOSSIL, 6).foundPart("fangs", PartFind.SAMPLE, 9)
                .note(dev.primordia.core.journal.Chronicle.Kind.LEVEL, "2", "", 6)
                .learn("prompt:greet").giveBook().see("crab").earned("hunt", 5);
        var lines = j.chronicle().entries();
        check("chronicle has one line per first: " + lines, lines.size() == 7);
        check("chronicle starts with the first meeting", lines.get(0).kind() == dev.primordia.core.journal.Chronicle.Kind.MET && lines.get(0).day() == 2);
        check("a hunt of a stranger meets it first", lines.get(2).kind() == dev.primordia.core.journal.Chronicle.Kind.MET
                && lines.get(3).kind() == dev.primordia.core.journal.Chronicle.Kind.HUNTED);
        check("a bond is dated", lines.get(4).kind() == dev.primordia.core.journal.Chronicle.Kind.ALLIED && lines.get(4).day() == 6);
        check("a part keeps its first find", lines.get(5).detail().equals("fossil"));
        check("lines about a species", j.chronicle().about("Grazer").size() == 3);
        check("a part found without a day writes no line", Journal.EMPTY.foundPart("fangs", PartFind.FOSSIL).chronicle().size() == 0);

        // A day of edits is one line; the next day's is a new one.
        var c = dev.primordia.core.journal.Chronicle.EMPTY
                .add(dev.primordia.core.journal.Chronicle.Kind.EVOLVED, "Mossback", "2", 4)
                .add(dev.primordia.core.journal.Chronicle.Kind.EVOLVED, "Mossback", "3", 4)
                .add(dev.primordia.core.journal.Chronicle.Kind.EVOLVED, "Mossback", "4", 5);
        check("a day of new bodies is one line", c.size() == 2 && c.entries().get(0).detail().equals("3"));

        // Full: small lines go first, milestones stay.
        var full = dev.primordia.core.journal.Chronicle.EMPTY.add(dev.primordia.core.journal.Chronicle.Kind.MILESTONE, "Home Sweet Nest", "discover/nest", 0);
        for (int i = 0; i < dev.primordia.core.journal.Chronicle.KEEP + 20; i++)
            full = full.add(dev.primordia.core.journal.Chronicle.Kind.MET, "Species " + i, "s" + i, i);
        check("the chronicle is capped", full.size() == dev.primordia.core.journal.Chronicle.KEEP);
        check("a milestone outlives small lines", full.entries().get(0).kind() == dev.primordia.core.journal.Chronicle.Kind.MILESTONE);
        check("the newest line is kept", full.entries().get(full.size() - 1).subject().equals("Species " + (dev.primordia.core.journal.Chronicle.KEEP + 19)));

        // The page: newest day first, a heading per day, and no heading left alone at a page's foot.
        var page = dev.primordia.core.journal.Chronicle.byDay(lines);
        check("the page starts with the newest day's heading", page.get(0).entry() == null && page.get(0).day() == 6);
        check("a day's lines follow in the order they happened", page.get(1).entry().kind() == dev.primordia.core.journal.Chronicle.Kind.ALLIED);
        var pages = dev.primordia.core.journal.Chronicle.pages(page, 3);
        int shown = 0;
        for (var pg : pages) {
            check("a page fits", pg.size() <= 3);
            check("a page starts with a heading", pg.get(0).entry() == null);
            check("no heading at a page's foot", pg.get(pg.size() - 1).entry() != null);
            for (var l : pg) if (l.entry() != null) shown++;
        }
        check("every line is on a page", shown == lines.size());
        check("a day that runs over says so", pages.size() > 1 && pages.get(1).get(0).continued());
        String LANG;
        try {
            LANG = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            check("lang file readable: " + e, false);
            return;
        }
        // Groups: every kind is in exactly one group besides All, and a group keeps the order.
        for (var k : K.getEnumConstants()) {
            int in = 0;
            for (var grp : dev.primordia.core.journal.Chronicle.Group.values())
                if (grp != dev.primordia.core.journal.Chronicle.Group.ALL && grp.holds(k)) in++;
            check("chronicle kind " + k.id + " is in one group", in == 1);
        }
        var speciesOnly = dev.primordia.core.journal.Chronicle.only(lines, dev.primordia.core.journal.Chronicle.Group.SPECIES);
        check("a group keeps its lines in order: " + speciesOnly.size(), speciesOnly.size() == 5 && speciesOnly.get(0).day() == 2);
        check("the body group", dev.primordia.core.journal.Chronicle.only(lines, dev.primordia.core.journal.Chronicle.Group.BODY).size() == 2);
        check("all lines", dev.primordia.core.journal.Chronicle.only(lines, dev.primordia.core.journal.Chronicle.Group.ALL) == lines);
        var named = dev.primordia.core.journal.Chronicle.EMPTY
                .add(dev.primordia.core.journal.Chronicle.Kind.RIVAL, "Redfang", "trade", 9).add(dev.primordia.core.journal.Chronicle.Kind.RIVAL, "Redfang", "trade", 12)
                .add(dev.primordia.core.journal.Chronicle.Kind.BEAST, "Stonehide", "alpha", 9).add(dev.primordia.core.journal.Chronicle.Kind.BEAST, "Stonehide", "alpha", 10);
        check("a rival is won once, a beast may be faced again", named.size() == 3);
        for (var k : K.getEnumConstants()) check("lang has chronicle line " + k.id, LANG.contains("\"primordia.ui.journal.chronicle." + k.id + "\""));
        for (var grp : dev.primordia.core.journal.Chronicle.Group.values())
            check("lang names chronicle group " + grp.id, LANG.contains("\"primordia.ui.journal.chronicle.group." + grp.id + "\""));
    }

    /** Search: every word must be found, titles beat text, case and accents don't matter, and a hit shows where. */
    static void searchFindsAcrossTheBook() {
        var S = dev.primordia.core.journal.JournalSearch.Kind.class;
        var items = List.of(
                new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.SPECIES, "grazer", "Grazer", "Plains. Plant eater. Friendly"),
                new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.PART, "grazer_mouth", "Grazer Mouth", "Mouth. Eats plants."),
                new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.PART, "fangs", "Fangs", "Mouth. Eats meat. Bite harder."),
                new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.GUIDE, "social", "Social stance",
                        "Get close to a wild creature. It shows what it wants every few seconds: a display, or its favourite food. Answer well to fill its rapport and befriend it. "
                                + "Each species remembers you. A Grazer you befriended stays a friend."),
                new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.CHRONICLE, "0", "Met the Grazer", "Day 3"),
                new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.SPECIES, "eclair", "Éclair Beetle", "Desert"));
        var hits = dev.primordia.core.journal.JournalSearch.find("graz", items, 20);
        check("search finds titles and text: " + hits.size(), hits.size() == 4);
        check("a title that starts with the word comes first, species before parts",
                hits.get(0).item().id().equals("grazer") && hits.get(1).item().id().equals("grazer_mouth"));
        check("a word inside the title comes next", hits.get(2).item().kind() == dev.primordia.core.journal.JournalSearch.Kind.CHRONICLE);
        check("text comes last", hits.get(3).item().id().equals("social"));
        check("a text hit shows where: " + hits.get(3).snippet(), hits.get(3).snippet().contains("Grazer") && hits.get(3).snippet().startsWith("..."));
        check("a snippet is short", hits.get(3).snippet().length() <= dev.primordia.core.journal.JournalSearch.SNIPPET + 6);
        check("every word must be found", dev.primordia.core.journal.JournalSearch.find("mouth meat", items, 20).size() == 1);
        check("case does not matter", dev.primordia.core.journal.JournalSearch.find("FANGS", items, 20).size() == 1);
        check("accents do not matter", dev.primordia.core.journal.JournalSearch.find("eclair", items, 20).size() == 1);
        check("nothing typed finds nothing", dev.primordia.core.journal.JournalSearch.find("  ", items, 20).isEmpty());
        check("no match finds nothing", dev.primordia.core.journal.JournalSearch.find("zebra", items, 20).isEmpty());
        check("hits are capped", dev.primordia.core.journal.JournalSearch.find("a", items, 2).size() == 2);
        String LANG;
        try {
            LANG = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            check("lang file readable: " + e, false);
            return;
        }
        for (var k : S.getEnumConstants()) check("lang names search kind " + k.id, LANG.contains("\"primordia.ui.journal.search.kind." + k.id + "\""));
    }

    /** Species depth: the last sighting moves with the herd, not every tick, and the grid's filters pick and order. */
    static void speciesAreSightedAndFiltered() {
        Journal j = Journal.EMPTY.meet("grazer", "Grazer", 2);
        check("a species just met has no sighting", !j.species().get("grazer").seen().known());
        check("an unmet species is not sighted", j.sighted("wolfish", 2, 0, 0, "minecraft:overworld") == j);
        Journal a = j.sighted("grazer", 2, 100, 200, "minecraft:overworld");
        var seen = a.species().get("grazer").seen();
        check("a sighting is written", seen.known() && seen.day() == 2 && seen.x() == 100 && seen.z() == 200 && seen.days() == 1);
        check("the same herd on the same day changes nothing", a.sighted("grazer", 2, 110, 210, "minecraft:overworld") == a);
        Journal far = a.sighted("grazer", 2, 100 + dev.primordia.core.journal.SpeciesRecord.SIGHTING_STEP, 200, "minecraft:overworld");
        check("a herd further off the same day moves the place, not the days", far.species().get("grazer").seen().x() != 100
                && far.species().get("grazer").seen().days() == 1);
        check("another world is another place", a.sighted("grazer", 2, 100, 200, "minecraft:the_nether") != a);
        Journal next = a.sighted("grazer", 3, 100, 200, "minecraft:overworld");
        check("a new day counts", next.species().get("grazer").seen().days() == 2 && next.species().get("grazer").seen().day() == 3);
        check("a sighting survives a later change", next.befriend("grazer", "Grazer", 4).hunt("grazer", "Grazer", 4)
                .withBond("grazer", dev.primordia.core.progress.CreatureGoals.Bond.ALLIED, 5).species().get("grazer").seen().days() == 2);
        check("rows carry the sighting", JournalPages.species(next, Map.of()).get(0).seen().equals(next.species().get("grazer").seen()));

        var F = JournalPages.SpeciesFilter.class;
        var none = java.util.Optional.<dev.primordia.core.genome.Genome>empty();
        var cat = List.of(
                new JournalPages.CatalogueEntry("a", "Aa", "plains", JournalPages.Known.MET, none),
                new JournalPages.CatalogueEntry("b", "Bb", "plains", JournalPages.Known.MET, none),
                new JournalPages.CatalogueEntry("c", "Cc", "plains", JournalPages.Known.MET, none),
                new JournalPages.CatalogueEntry("d", "Dd", "forest", JournalPages.Known.SEEN, none),
                new JournalPages.CatalogueEntry("e", "", "forest", JournalPages.Known.UNKNOWN, none));
        int full = dev.primordia.core.progress.StudyLadder.FULL;
        var rows = List.of(
                new JournalPages.SpeciesRow("a", "Aa", 30, Reputation.band(30), 1, 0, 1, "", 1),
                new JournalPages.SpeciesRow("b", "Bb", 90, Reputation.band(90), 3, 0, 1, "", full),
                new JournalPages.SpeciesRow("c", "Cc", -80, Reputation.band(-80), 0, 4, 1, "", 3));
        java.util.function.BiFunction<JournalPages.SpeciesFilter, String, Boolean> shows = (f, ids) ->
                JournalPages.filter(cat, rows, f).stream().map(JournalPages.CatalogueEntry::id).collect(java.util.stream.Collectors.joining()).equals(ids);
        check("all species", shows.apply(JournalPages.SpeciesFilter.ALL, "abcde"));
        check("met", shows.apply(JournalPages.SpeciesFilter.MET, "abc"));
        check("not met yet", shows.apply(JournalPages.SpeciesFilter.UNMET, "de"));
        check("friends, best standing first: " + Reputation.band(30), Reputation.band(30) != Reputation.Band.FRIENDLY
                ? shows.apply(JournalPages.SpeciesFilter.FRIENDS, "b") : shows.apply(JournalPages.SpeciesFilter.FRIENDS, "ba"));
        check("foes", shows.apply(JournalPages.SpeciesFilter.FOES, "c"));
        check("study unfinished, nearest to complete first", shows.apply(JournalPages.SpeciesFilter.UNSTUDIED, "ca"));
        String LANG;
        try {
            LANG = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            check("lang file readable: " + e, false);
            return;
        }
        for (var f : F.getEnumConstants()) check("lang names filter " + f.id, LANG.contains("\"primordia.ui.journal.species.filter." + f.id + "\""));
        for (var k : List.of("met", "befriended", "hunted", "allied", "dominated"))
            check("lang names history line " + k, LANG.contains("\"primordia.ui.journal.species.history." + k + "\""));
    }

    /** Body history: each body worn is kept, a day of edits is one body, the first is never dropped, and a diff names parts. */
    static void bodiesAreKept() {
        var H = dev.primordia.core.journal.BodyHistory.class;
        var base = dev.primordia.core.tidepool.SwimParts.starter(java.util.UUID.randomUUID(), "Mossback");
        java.util.function.IntFunction<dev.primordia.core.genome.Genome> with = n -> {
            var parts = new java.util.ArrayList<>(base.parts());
            for (int i = 0; i < n; i++) parts.add(new dev.primordia.core.genome.PartPlacement("primordia:test_" + (i % 3), 0, 0,
                    new dev.primordia.core.anim.Vec3(i, 0, 0), 1, false));
            return base.withParts(parts);
        };
        Journal j = Journal.EMPTY.wore(base, 1);
        check("the first body is kept", j.bodies().size() == 1 && j.bodies().get(0).day() == 1);
        check("the same body again changes nothing", j.wore(base, 2) == j);
        Journal sameDay = j.wore(with.apply(1), 1);
        check("the first body stays when changed on its day", sameDay.bodies().size() == 2);
        check("a day of edits is one body", sameDay.wore(with.apply(2), 1).bodies().size() == 2
                && sameDay.wore(with.apply(2), 1).bodies().get(1).body().equals(with.apply(2)));
        check("the next day's body is a new one", sameDay.wore(with.apply(2), 2).bodies().size() == 3);
        check("bodies survive other changes", sameDay.meet("grazer", "Grazer", 3).learn("prompt:greet")
                .note(dev.primordia.core.journal.Chronicle.Kind.LEVEL, "2", "", 3).bodies().size() == 2);
        Journal many = j;
        for (int i = 1; i <= dev.primordia.core.journal.BodyHistory.KEEP + 10; i++) many = many.wore(with.apply(i), 1 + i);
        check("bodies are capped", many.bodies().size() == dev.primordia.core.journal.BodyHistory.KEEP);
        check("the first body is never dropped", many.bodies().get(0).body().equals(base));
        check("the newest body is last", many.bodies().get(many.bodies().size() - 1).body().equals(with.apply(dev.primordia.core.journal.BodyHistory.KEEP + 10)));
        var change = dev.primordia.core.journal.BodyHistory.diff(with.apply(1), with.apply(4));
        check("a diff names what was gained: " + change, change.gained().equals(List.of("primordia:test_0", "primordia:test_1", "primordia:test_2")) && change.lost().isEmpty());
        var back = dev.primordia.core.journal.BodyHistory.diff(with.apply(4), with.apply(1));
        check("and what was lost", back.lost().size() == 3 && back.gained().isEmpty());
        check("the same parts are no change", dev.primordia.core.journal.BodyHistory.diff(base, base).none());
        check("history is in " + H.getSimpleName(), true);
    }

    /** Extras: new-dots come with firsts and go when looked at; notes are cleaned and capped; pins toggle; counts add. */
    static void extrasKeepWhatThePlayerDoes() {
        var X = dev.primordia.core.journal.JournalExtras.class;
        String grazer = dev.primordia.core.journal.JournalExtras.speciesKey("grazer"), fangs = dev.primordia.core.journal.JournalExtras.partKey("fangs");
        Journal j = Journal.EMPTY.meet("grazer", "Grazer", 2).foundPart("fangs", PartFind.FOSSIL, 3);
        check("a species just met is new", j.extras().isUnread(grazer));
        check("a part just found is new", j.extras().isUnread(fangs));
        check("the chronicle is new", j.extras().isUnread(dev.primordia.core.journal.JournalExtras.CHRONICLE));
        check("new entries are counted by kind", j.extras().unreadOf("species:") == 1 && j.extras().unreadOf("part:") == 1);
        Journal read = j.withExtras(j.extras().read(grazer));
        check("looking at it clears the dot", !read.extras().isUnread(grazer) && read.extras().isUnread(fangs));
        check("looking again changes nothing", read.withExtras(read.extras().read(grazer)) == read);
        check("meeting it again is not new", !read.meet("grazer", "Grazer", 9).extras().isUnread(grazer));
        check("a first friend keeps the species' dot and marks the chronicle",
                j.withExtras(j.extras().read(dev.primordia.core.journal.JournalExtras.CHRONICLE)).befriend("grazer", "Grazer", 4)
                        .extras().unread().containsAll(Set.of(grazer, dev.primordia.core.journal.JournalExtras.CHRONICLE)));
        check("a hunt of a stranger marks it new", Journal.EMPTY.hunt("wolfish", "Wolfish", 1).extras().isUnread(dev.primordia.core.journal.JournalExtras.speciesKey("wolfish")));
        check("extras survive other changes", read.learn("prompt:greet").see("crab").earned("hunt", 3).wore(null, 1).extras().equals(read.extras()));

        var x = dev.primordia.core.journal.JournalExtras.EMPTY;
        var noted = x.withNote(grazer, "  Herd by the\nriver \u00a7c ");
        check("a note is cleaned: [" + noted.note(grazer) + "]", noted.note(grazer).equals("Herd by theriver c"));
        check("a note is capped", x.withNote(grazer, "x".repeat(500)).note(grazer).length() == dev.primordia.core.journal.JournalExtras.NOTE_MAX);
        check("the same note changes nothing", noted.withNote(grazer, "Herd by theriver c") == noted);
        check("an empty note removes it", noted.withNote(grazer, "  ").notes().isEmpty());
        var full = x;
        for (int i = 0; i < dev.primordia.core.journal.JournalExtras.NOTES_MAX + 5; i++) full = full.withNote("species:s" + i, "n");
        check("notes are capped", full.notes().size() == dev.primordia.core.journal.JournalExtras.NOTES_MAX);
        check("a kept note can still be changed when full", full.withNote("species:s0", "changed").note("species:s0").equals("changed"));

        var pinned = x.togglePin(grazer).togglePin(fangs);
        check("pins keep their order", pinned.pins().equals(List.of(grazer, fangs)) && pinned.pinned(fangs));
        check("pinning again unpins", pinned.togglePin(grazer).pins().equals(List.of(fangs)));
        var many = x;
        for (int i = 0; i < dev.primordia.core.journal.JournalExtras.PINS_MAX + 2; i++) many = many.togglePin("part:p" + i);
        check("a pin too many pushes the oldest out", many.pins().size() == dev.primordia.core.journal.JournalExtras.PINS_MAX && many.pins().get(0).equals("part:p2"));
        check("counts add up", x.count(dev.primordia.core.journal.JournalExtras.DEATHS, 1).count(dev.primordia.core.journal.JournalExtras.DEATHS, 2)
                .tally(dev.primordia.core.journal.JournalExtras.DEATHS) == 3 && x.tally("nothing") == 0);
        check("extras are in " + X.getSimpleName(), true);
    }

    /** The stages' numbers: in their order, none of 0, and what is only counted since an update says so. */
    static void lifeStats() {
        var S = dev.primordia.core.journal.LifeStats.Stat.class;
        var won = dev.primordia.core.journal.LifeStats.Stat.BATTLES_WON;
        var x = dev.primordia.core.journal.JournalExtras.EMPTY.count(won.tally(), 3);
        var old = new dev.primordia.core.journal.LifeStats.Builder().put(Enum.valueOf(S, "HEROES"), 2).counted(x).put(Enum.valueOf(S, "TOWN_LEVEL"), 4).put(Enum.valueOf(S, "KIN"), 0)
                .put(Enum.valueOf(S, "STARS"), 100, true, "").build(12);
        var civ = dev.primordia.core.journal.LifeStats.Group.CIVILIZATION;
        check("in order, with no empty ones: " + old.rows(), old.rows().size() == 4 && old.of(civ).stream().map(r -> r.stat().name()).toList().equals(List.of("TOWN_LEVEL", "BATTLES_WON", "HEROES")));
        check("an old player is told what is young", old.young(civ) && !old.young(dev.primordia.core.journal.LifeStats.Group.SPACE));
        check("a new player isn't", !new dev.primordia.core.journal.LifeStats(old.rows(), -1).young(civ));
        check("time", dev.primordia.core.journal.LifeStats.time(1200 * 59).equals("59m") && dev.primordia.core.journal.LifeStats.time(1200 * 725).equals("12h 5m"));
        check("way", dev.primordia.core.journal.LifeStats.way(99_999).equals("999 m") && dev.primordia.core.journal.LifeStats.way(1_249_999).equals("12.4 km"));
        check("a count never turns over", x.count("a", Integer.MAX_VALUE).count("a", 5).tally("a") == Integer.MAX_VALUE);
    }

    /** Records: totals always, standouts only when there is one; deaths repeat in the Chronicle and are counted. */
    static void recordsAddUp() {
        var empty = JournalPages.snapshot(Journal.EMPTY, 0, Map.of(), List.of(), Set.of());
        var none = JournalPages.records(empty);
        check("an empty journal still shows its totals: " + none, none.size() == 6 && none.get(0).key().equals("dna"));
        Journal j = Journal.EMPTY.meet("grazer", "Grazer", 2).befriend("grazer", "Grazer", 3).befriend("grazer", "Grazer", 4)
                .hunt("wolfish", "Wolfish", 5).withBond("grazer", dev.primordia.core.progress.CreatureGoals.Bond.ALLIED, 6)
                .note(dev.primordia.core.journal.Chronicle.Kind.FELL, "Wolfish", "", 7).note(dev.primordia.core.journal.Chronicle.Kind.FELL, "Wolfish", "", 7)
                .note(dev.primordia.core.journal.Chronicle.Kind.LOST, "Pip", "Grazer", 8);
        check("a death is written every time", j.chronicle().entries().stream().filter(e -> e.kind() == dev.primordia.core.journal.Chronicle.Kind.FELL).count() == 2);
        j = j.withExtras(j.extras().count(dev.primordia.core.journal.JournalExtras.DEATHS, 2).count(dev.primordia.core.journal.JournalExtras.COMPANIONS_LOST, 1));
        var snap = JournalPages.snapshot(j, 120, Map.of("grazer", 80, "wolfish", -40), List.of(), Set.of())
                .withChronicle(j.chronicle().entries()).withExtras(j.extras());
        Map<String, String> r = new java.util.HashMap<>();
        for (var row : JournalPages.records(snap)) r.put(row.key(), row.value());
        check("records: " + r, r.get("dna").equals("120") && r.get("species_met").equals("2") && r.get("befriended").equals("2") && r.get("hunted").equals("1"));
        check("the first species met", "Grazer".equals(r.get("first_met")));
        check("the most befriended", "Grazer (2)".equals(r.get("closest_friend")));
        check("the most hunted", "Wolfish (1)".equals(r.get("most_hunted")));
        check("standings", "Grazer (+80)".equals(r.get("best_standing")) && "Wolfish (-40)".equals(r.get("worst_standing")));
        check("bonds", "1".equals(r.get("allied")) && !r.containsKey("dominated"));
        check("the sad counts", "2".equals(r.get("deaths")) && "1".equals(r.get("companions_lost")));
        check("days with a line", "6".equals(r.get("story_days")));
        check("every record has a known key", JournalPages.RECORD_KEYS.containsAll(r.keySet()));
        String LANG;
        try {
            LANG = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            check("lang file readable: " + e, false);
            return;
        }
        for (var s : dev.primordia.core.journal.LifeStats.Stat.values()) check("lang names stat " + s.id(), LANG.contains("\"primordia.ui.journal.records." + s.id() + "\""));
        for (var s : dev.primordia.core.journal.LifeStats.Stat.values()) check("stat " + s.id() + " has a key of its own", !JournalPages.RECORD_KEYS.contains(s.id()));
        for (String k : JournalPages.RECORD_KEYS) check("lang names record " + k, LANG.contains("\"primordia.ui.journal.records." + k + "\""));
        for (String c : List.of("fall", "drown", "lava", "inFire", "onFire", "starve", "freeze", "lightningBolt", "cactus", "other"))
            check("lang names death by " + c, LANG.contains("\"primordia.ui.journal.chronicle.fell." + c + "\""));
    }

    static void check(String name, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL: " + name); }
    }

    static void stageRoadsLeadOut() {
        var c = JournalPages.StageRoad.creature(3, 5, false);
        check("creature road leads to tribe", c.next().equals("tribe") && c.steps().size() == 2);
        check("creature road not ready at level 3", !c.ready());
        check("level step counts levels", c.steps().get(0).have() == 3 && c.steps().get(0).need() == 5);
        check("creature road ready at top with apex", JournalPages.StageRoad.creature(5, 5, true).ready());
        check("level past the top is capped", JournalPages.StageRoad.creature(7, 5, false).steps().get(0).have() == 5);
        var t = JournalPages.StageRoad.tribe("Mossback", 9, 1, 2, 11, 14);
        check("tribe road leads to civilization", t.next().equals("civilization") && t.tribe().equals("Mossback") && t.members() == 9);
        check("tribe road not ready", !t.ready());
        check("peak counts toward members", t.steps().get(1).have() == 11);
        check("tribe road ready", JournalPages.StageRoad.tribe("M", 12, 2, 2, 14, 14).ready());
        check("no rivals yet is not ready", !JournalPages.StageRoad.tribe("M", 14, 0, 0, 14, 14).ready());
        check("empty road", JournalPages.StageRoad.NONE.isEmpty() && !JournalPages.StageRoad.NONE.ready());
    }

    static void goalPlaceSaysWhere() {
        check("north", JournalPages.GoalPlace.heading(0, -10).equals("north"));
        check("south-east", JournalPages.GoalPlace.heading(10, 10).equals("south-east"));
        check("west", JournalPages.GoalPlace.heading(-10, 1).equals("west"));
        check("north-west", JournalPages.GoalPlace.heading(-7, -7).equals("north-west"));
        check("here", JournalPages.GoalPlace.heading(0, 0).equals("here"));
        check("species goal teaches social", JournalPages.GoalPlace.lessonFor("NEW_SPECIES").equals("social"));
        check("fossil teaches evolving", JournalPages.GoalPlace.lessonFor("FOSSIL").equals("editor"));
        check("no place, no lesson", JournalPages.GoalPlace.lessonFor("NONE").isEmpty());
        for (String w : List.of("NEST", "SPECIES", "NEW_SPECIES", "ALPHA", "FOSSIL", "LAIR")) {
            String id = JournalPages.GoalPlace.lessonFor(w);
            check("lesson " + id + " is a guide page", dev.primordia.core.journal.JournalGuide.PAGES.stream().anyMatch(p -> p.id().equals(id)));
        }
        var snap = new JournalPages.Snapshot(List.of(), List.of(), List.of(),
                JournalPages.progress(Journal.EMPTY, 0, Map.of(), List.of(), Set.of()));
        check("snapshot defaults to no goal and no road", snap.goal() == JournalPages.GoalPlace.NONE && snap.road().isEmpty());
        var g = new JournalPages.GoalPlace(true, 1, 2, 3, "your Nest", "nest");
        check("withGoal keeps the road", snap.withRoad(JournalPages.StageRoad.creature(1, 5, false)).withGoal(g).road().steps().size() == 2);
    }

    /** Every road step and compass word the You page asks for has an English line. */
    static void youPageKeysExist() {
        String lang;
        try {
            lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            check("lang file readable", false);
            return;
        }
        List<String> keys = new java.util.ArrayList<>();
        for (var r : List.of(JournalPages.StageRoad.creature(1, 5, false), JournalPages.StageRoad.tribe("T", 1, 0, 1, 1, 14))) {
            for (var st : r.steps()) keys.add("journal.road." + st.key());
            keys.add("journal.road.ready." + r.next());
        }
        for (String d : List.of("north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west", "here"))
            keys.add("journal.dir." + d.replace('-', '_'));
        for (String k : List.of("word.you", "goal.where", "goal.how", "road.title", "road.tribe_line", "today.title"))
            keys.add("journal." + k);
        for (String k : keys) check("lang has " + k, lang.contains("\"primordia.ui." + k + "\""));
    }

    static void companionsSortPackFirst() {
        java.util.function.BiFunction<String, String, JournalPages.CompanionRow> row = (name, order) -> new JournalPages.CompanionRow(name, name,
                java.util.Optional.empty(), order, "idle", -1, -1, false, name.length() * 10, "", 0, "", "minecraft:overworld", 0, 0, 0, false);
        var rows = new java.util.ArrayList<>(List.of(row.apply("Nester", "nest"), row.apply("Al", "follow"), row.apply("Bobby", "stay")));
        rows.sort(JournalPages.CompanionRow.ORDER);
        check("pack before Nest residents, closest bond first",
                rows.get(0).name().equals("Bobby") && rows.get(1).name().equals("Al") && rows.get(2).name().equals("Nester"));
        check("bond tiers", row.apply("Al", "follow").tier() == dev.primordia.core.companion.Bond.Tier.FAMILIAR);
        check("directions", JournalPages.direction(0, -5).equals("north") && JournalPages.direction(5, 5).equals("south_east"));
    }

    static void catalogueShowsOnlyWhatYouKnow() {
        Journal j = Journal.EMPTY.see("b").meet("a", "Plains grazer", 3);
        check("seeing a met species changes nothing", j.see("a") == j);
        check("seen", j.hasSeen("b") && !j.hasSeen("a"));
        check("meeting clears seen", !j.meet("b", "Reed skitter", 4).hasSeen("b"));
        var natives = List.of(
                new JournalPages.CatalogueEntry("a", "Wild a", "plains", JournalPages.Known.UNKNOWN, java.util.Optional.empty()),
                new JournalPages.CatalogueEntry("b", "Secret b", "swamp", JournalPages.Known.UNKNOWN, java.util.Optional.empty()),
                new JournalPages.CatalogueEntry("c", "Secret c", "badlands", JournalPages.Known.UNKNOWN, java.util.Optional.empty()));
        var elsewhere = Map.of("a", new JournalPages.CatalogueEntry("a", "dup", "", JournalPages.Known.UNKNOWN, java.util.Optional.empty()),
                "d", new JournalPages.CatalogueEntry("d", "Player line", "", JournalPages.Known.UNKNOWN, java.util.Optional.empty()));
        var cat = JournalPages.catalogue(natives, elsewhere, j);
        check("no duplicates", cat.size() == 4);
        check("met first, with the journal's name", cat.get(0).id().equals("a") && cat.get(0).known() == JournalPages.Known.MET
                && cat.get(0).name().equals("Plains grazer") && cat.get(0).biome().equals("plains"));
        check("seen next", cat.get(1).id().equals("b") && cat.get(1).known() == JournalPages.Known.SEEN);
        var unknown = cat.stream().filter(e -> e.id().equals("c")).findFirst().orElseThrow();
        check("unknown hides its name", unknown.known() == JournalPages.Known.UNKNOWN && unknown.name().isEmpty() && unknown.body().isEmpty());
        check("unknown keeps its biome", unknown.biome().equals("badlands"));
        check("species in the met list", new JournalPages.Snapshot(List.of(new JournalPages.SpeciesRow("a", "Plains grazer", 10,
                Reputation.band(10), 1, 0, 3)), List.of(), List.of(), JournalPages.progress(Journal.EMPTY, 0, Map.of(), List.of(), Set.of()))
                .met("a").isPresent());
    }

    static void everyLessonHasAScene() {
        String lang;
        try {
            lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            check("lang file readable", false);
            return;
        }
        var scenes = dev.primordia.core.journal.JournalScenes.SCENES;
        for (var page : dev.primordia.core.journal.JournalGuide.PAGES)
            check("page " + page.id() + " has a scene", dev.primordia.core.journal.JournalScenes.forPage(page.id()).isPresent());
        check("tribe lessons are in the guide", List.of("tribe", "kin", "huts", "rivals").stream().allMatch(id ->
                dev.primordia.core.journal.JournalGuide.PAGES.stream().anyMatch(p -> p.id().equals(id))));
        java.util.Set<String> keys = new java.util.HashSet<>(dev.primordia.core.journal.JournalGuide.KEYS);
        keys.add("sneak");
        for (var sc : scenes) {
            check("scene " + sc.page() + " has 3 or 4 steps", sc.steps().size() >= 3 && sc.steps().size() <= 4);
            for (int i = 0; i < sc.steps().size(); i++) {
                var st = sc.steps().get(i);
                check("scene " + sc.page() + "." + i + " has props", !st.props().isEmpty());
                for (String part : List.of("caption", "sub")) {
                    String text = part.equals("caption") ? st.caption() : st.sub();
                    String entry = "\"primordia.ui.journal.scene." + sc.page() + "." + i + "." + part + "\": \"" + text.replace("\"", "\\\"") + "\"";
                    check("lang matches scene " + sc.page() + "." + i + "." + part, lang.contains(entry));
                    for (String k : dev.primordia.core.journal.JournalGuide.keysIn(text)) check("scene key " + k, keys.contains(k));
                }
                for (var p : st.props()) {
                    if (p.kind() == dev.primordia.core.journal.JournalScenes.Kind.KEY) check("scene key prop " + p.id(), keys.contains(p.id()));
                    if (p.kind() == dev.primordia.core.journal.JournalScenes.Kind.GLYPH) check("glyph sprite " + p.id(), java.nio.file.Files.exists(
                            java.nio.file.Path.of("src/main/resources/assets/primordia/textures/gui/sprites/tidepool/" + p.id() + ".png")));
                    if (p.kind() == dev.primordia.core.journal.JournalScenes.Kind.BAR) check("bar fill " + p.id(), Double.parseDouble(p.id()) <= 1);
                }
            }
        }
    }

    // ---- journal redesign ------------------------------------------------------------------------------------------

    static void redesignSnapshotFields() {
        var snap = new JournalPages.Snapshot(List.of(), List.of(), List.of(), JournalPages.progress(Journal.EMPTY, 0, Map.of(), List.of(), Set.of()));
        check("snapshot defaults to the creature stage, no card, no ledger", snap.stage().equals("creature") && snap.you().isEmpty()
                && snap.ledger() == JournalPages.Ledger.NONE && snap.lessonsDone().isEmpty());
        var card = new JournalPages.YouCard("Reedfolk", "chief", List.of(new JournalPages.Chip("food", "food", "12")), "Food for one more day", false);
        var ledger = new JournalPages.Ledger(128, 25, List.of(new JournalPages.Buy("primordia:claws", 60, true)), new JournalPages.Buy("found_tribe", 300, false));
        var s2 = snap.withStage("tribe", card).withLedger(ledger).withLessonsDone(Set.of("tribe"))
                .withRoad(JournalPages.StageRoad.creature(2, 5, false)).withGoal(new JournalPages.GoalPlace(true, 1, 2, 3, "x", "nest"));
        check("withers keep the redesign fields", s2.stage().equals("tribe") && s2.you().name().equals("Reedfolk")
                && s2.ledger().spendable() == 128 && s2.lessonsDone().contains("tribe") && s2.goal().known());
        check("redesign fields survive the older withers", s2.withCompanions(List.of()).withNests(List.of()).withCatalogue(List.of())
                .withLineage(List.of(), "").you().chips().size() == 1);
    }

    static void partsCompareWithTheWornOne() {
        var basic = new PartDefinition("primordia:mouth_basic", PartSlot.MOUTH, 5, 0, new Stats(0, 0, 1, 0, 0, 0), Set.of(), 0.5, Diet.OMNIVORE, UnlockRule.STARTER);
        var crusher = new PartDefinition("primordia:mouth_crusher", PartSlot.MOUTH, 8, 40, new Stats(2, -0.011, 2, 0, 0, 0), Set.of(), 0.5, Diet.CARNIVORE, UnlockRule.NONE);
        var legs = new PartDefinition("primordia:leg_stout", PartSlot.LEG, 4, 0, new Stats(0, 0.02, 0, 0, 0, 0), Set.of(), 0.5, Diet.NONE, UnlockRule.STARTER);
        var worn = JournalPages.worn(crusher, List.of(legs, basic));
        check("the worn part is the one of the same kind", worn.isPresent() && worn.get() == basic);
        check("a part is not compared with itself", JournalPages.worn(basic, List.of(basic)).isEmpty());
        var d = JournalPages.compare(crusher, worn);
        check("differences only, in the journal's order", d.size() == 3 && d.get(0).stat().equals("health") && d.get(1).stat().equals("speed")
                && d.get(2).stat().equals("attack"));
        check("better and worse", d.get(0).better() && d.get(1).worse() && Math.abs(d.get(2).delta() - 1) < 1e-9);
        check("an empty slot shows what it adds", JournalPages.compare(crusher, java.util.Optional.empty()).get(2).delta() == 2);
        String blurb = JournalPages.blurb(crusher);
        check("blurb names the slot and diet: " + blurb, blurb.startsWith("A mouth for meat eaters") && blurb.endsWith("."));
        check("blurb for a part with nothing", JournalPages.blurb(new PartDefinition("x:eye", PartSlot.EYES, 1, 0, Stats.ZERO, Set.of(), 0.5,
                Diet.NONE, UnlockRule.NONE)).equals("A pair of eyes for looks."));
    }

    static void ledgerShowsWhatDnaBuys() {
        var cheap = new PartDefinition("a:cheap", PartSlot.DETAIL, 1, 25, Stats.ZERO, Set.of(), 0.5, Diet.NONE, UnlockRule.NONE);
        var mid = new PartDefinition("a:mid", PartSlot.DETAIL, 1, 60, Stats.ZERO, Set.of(), 0.5, Diet.NONE, UnlockRule.NONE);
        var dear = new PartDefinition("a:dear", PartSlot.DETAIL, 1, 500, Stats.ZERO, Set.of(), 0.5, Diet.NONE, UnlockRule.NONE);
        var locked = new PartDefinition("a:locked", PartSlot.DETAIL, 1, 5, Stats.ZERO, Set.of(), 0.5, Diet.NONE, UnlockRule.NONE);
        var worn = new PartDefinition("a:worn", PartSlot.DETAIL, 1, 10, Stats.ZERO, Set.of(), 0.5, Diet.NONE, UnlockRule.NONE);
        var l = JournalPages.ledger(100, List.of(cheap, mid, dear, locked, worn), Set.of("a:cheap", "a:mid", "a:dear", "a:worn"), Set.of("a:worn"), null);
        check("cheapest found part not worn", l.cheapest() == 25);
        check("affordable found parts, cheapest first", l.affordable().size() == 2 && l.affordable().get(0).what().equals("a:cheap")
                && l.affordable().get(1).what().equals("a:mid"));
        check("negative DNA shows as none", JournalPages.ledger(-5, List.of(), Set.of(), Set.of(), null).spendable() == 0);
        Journal j = Journal.EMPTY.earned("hunt", 30).earned("fossil", 20);
        var untried = JournalPages.untried(JournalPages.dna(j));
        check("sources not tried yet", !untried.contains(DnaSource.HUNTING) && !untried.contains(DnaSource.FOSSILS)
                && untried.contains(DnaSource.EATING) && !untried.contains(DnaSource.OTHER));
        var row = new JournalPages.SpeciesRow("a", "A", 0, Reputation.band(0), 0, 0, 3, "",
                1 << dev.primordia.core.progress.StudyLadder.Rung.MEET.ordinal());
        var left = JournalPages.firstsLeft(List.of(row, new JournalPages.SpeciesRow("b", "B", 0, Reputation.band(0), 0, 0, -1)));
        check("firsts left on met species only", left.count() == dev.primordia.core.progress.StudyLadder.RUNGS - 1 && left.dna() > 0);
    }

    static void everyStageHasARoad() {
        var pool = JournalPages.StageRoad.tidePool(2, 5);
        check("tide pool road: grow, then crawl ashore", pool.stage().equals("tide_pool") && pool.next().equals("creature")
                && pool.steps().size() == 2 && !pool.ready());
        var rivals = List.of(new JournalPages.Rival("Ashfolk", "won", "trade", 5, 5), new JournalPages.Rival("Mirekin", "wary", "trials", 2, 3));
        var tribe = JournalPages.StageRoad.tribe("Reedfolk", 9, 1, 3, 9, 14, rivals);
        check("tribe road carries its rivals", tribe.rivals().size() == 2 && tribe.rivals().get(0).won() && !tribe.rivals().get(1).won());
        var civ = JournalPages.StageRoad.civilization("Riverbend", 16, 0, 2, 7, List.of(new JournalPages.Rival("Saltmarsh", "partner", "", 100, 100)));
        check("civilization road: cities and growth", civ.stage().equals("civilization") && civ.steps().size() == 2 && civ.rivals().get(0).won());
        String lang;
        try {
            lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            check("lang file readable", false);
            return;
        }
        for (var r : List.of(pool, tribe, civ)) {
            for (var st : r.steps()) check("lang has road step " + st.key(), lang.contains("\"primordia.ui.journal.road." + st.key() + "\""));
            check("lang has ready line for " + r.next(), lang.contains("\"primordia.ui.journal.road.ready." + r.next() + "\""));
        }
        for (String state : List.of("won", "friendly", "wary", "hostile"))
            check("lang has rival state " + state, lang.contains("\"primordia.ui.journal.road.rival." + state + "\""));
        for (String route : List.of("raid", "trade", "trials"))
            check("lang has rival route " + route, lang.contains("\"primordia.ui.journal.road.rival.route." + route + "\""));
        for (DnaSource src : JournalPages.untried(List.of()))
            check("lang says how to start " + src.id(), lang.contains("\"primordia.ui.journal.ledger.how." + src.id() + "\""));
        for (String b : List.of("found_tribe")) check("lang names buy " + b, lang.contains("\"primordia.ui.journal.ledger.buy." + b + "\""));
        for (String c : List.of("health", "size", "plants", "meat", "damp", "parts", "kin", "food", "gather", "build", "hunt", "guard",
                "citizens", "materials", "money", "districts", "guards"))
            check("lang has chip " + c, lang.contains("\"primordia.ui.journal.chip." + c + "\""));
    }

    static void guideChaptersCoverEveryLesson() {
        String lang;
        try {
            lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        var chapters = dev.primordia.core.journal.JournalGuide.CHAPTERS;
        java.util.Set<String> inChapters = new java.util.HashSet<>();
        for (var c : chapters) for (String p : c.pages()) check("lesson " + p + " is in one chapter only", inChapters.add(p));
        for (var p : dev.primordia.core.journal.JournalGuide.PAGES) check("lesson " + p.id() + " has a chapter", inChapters.contains(p.id()));
        for (String id : inChapters) check("chapter lesson " + id + " is a guide page", dev.primordia.core.journal.JournalGuide.PAGES.stream().anyMatch(p -> p.id().equals(id)));
        for (var c : chapters) check("chapter " + c.id() + " is a stage, the journal or for looking things up",
                c.id().equals("journal") || dev.primordia.core.journal.JournalGuide.LOOK_UP.contains(c.id()) || dev.primordia.core.stage.Stage.byId(c.id()).isPresent());
        check("the start and the questions come first, then the stages in order", chapters.stream().map(dev.primordia.core.journal.JournalGuide.Chapter::id).toList()
                .equals(List.of("start", "questions", "tide_pool", "creature", "tribe", "civilization", "voyage", "journal")));
        int most = dev.primordia.core.journal.JournalGuide.MOST_IN_GROUP;
        for (var c : chapters) {
            var ids = c.groups().stream().map(dev.primordia.core.journal.JournalGuide.Group::id).toList();
            check("chapter " + c.id() + " names each group once", new java.util.HashSet<>(ids).size() == ids.size());
            for (var g : c.groups()) {
                check("group " + c.id() + "/" + g.id() + " has 1 to " + most + " pages; a chapter past that is sorted into groups", !g.pages().isEmpty() && g.pages().size() <= most);
                check("group " + c.id() + "/" + g.id() + " has an id only in a chapter with groups", g.id().isEmpty() == !c.grouped());
                if (c.grouped()) check("lang names group " + c.id() + "/" + g.id(), lang.contains("\"primordia.ui.journal.guide.group." + c.id() + "." + g.id() + "\""));
            }
        }
        check("groupOf", dev.primordia.core.journal.JournalGuide.groupOf("rival_music").equals("rivals") && dev.primordia.core.journal.JournalGuide.groupOf("tidepool_grow").isEmpty());
        check("chapterOf", dev.primordia.core.journal.JournalGuide.chapterOf("nest").equals("creature")
                && dev.primordia.core.journal.JournalGuide.chapterOf("tidepool_ashore").equals("tide_pool"));
    }

    /** Space lessons sit in their own chapter, so a pilot's Guide opens on them and doesn't tick them off as the town's. */
    static void spaceHasItsOwnChapter() {
        for (String id : List.of("voyage", "flight", "galaxy", "deep", "planets", "shipyard", "hailing", "empire_jobs", "diplomacy", "raiders",
                "ranks", "planet_tools", "money", "deeds", "kiln"))
            check("space lesson " + id + " is in the voyage chapter", dev.primordia.core.journal.JournalGuide.chapterOf(id).equals("voyage"));
        check("bosses and siege vehicles have pages", dev.primordia.core.journal.JournalGuide.chapterOf("bosses").equals("creature")
                && dev.primordia.core.journal.JournalGuide.chapterOf("siege_vehicles").equals("civilization"));
        for (var p : dev.primordia.core.journal.JournalGuide.PAGES) {
            check("page " + p.id() + " has 1 to 6 paragraphs", !p.paragraphs().isEmpty() && p.paragraphs().size() <= 6);
            for (String para : p.paragraphs()) check("page " + p.id() + " has no em dash", !para.contains("\u2014"));
        }
    }

    private static dev.primordia.core.voyage.VoyageGuide.State pilot(int drive, int landed, int outposts, int met, int charted, dev.primordia.core.voyage.VoyageGuide.Rift rift,
                                                                     dev.primordia.core.voyage.Beats.Beat beat, dev.primordia.core.voyage.Beats.Now now) {
        return new dev.primordia.core.voyage.VoyageGuide.State(true, true, false, drive, landed, 0, outposts, met, 0, 0, charted, charted, rift, 0, 1, beat, now, false);
    }

    /** The Voyage road: the goal of the town's beat is pinned, the steps under it are for that goal, and it ends with the Gloam's worlds woken. */
    static void voyageGuideLeadsToTheKiln() {
        var far = dev.primordia.core.voyage.VoyageGuide.Rift.FAR;
        var fitted = dev.primordia.core.voyage.VoyageGuide.Rift.FITTED;
        var nothing = dev.primordia.core.voyage.Beats.Now.NOTHING;
        var colony = dev.primordia.core.voyage.Beats.Beat.COLONY;
        var neighbours = dev.primordia.core.voyage.Beats.Beat.NEIGHBOURS;
        var empire = dev.primordia.core.voyage.Beats.Beat.EMPIRE;
        var crossing = dev.primordia.core.voyage.Beats.Beat.CROSSING;
        var none = new dev.primordia.core.voyage.VoyageGuide.State(false, false, false, 1, 0, 0, 0, 0, 0, 0, 0, 0, far, 0, 1, colony, nothing, false);
        check("no pad: one step, no pinned line", dev.primordia.core.voyage.VoyageGuide.steps(none).size() == 1
                && dev.primordia.core.voyage.VoyageGuide.steps(none).get(0).text().contains("Launch Pad")
                && dev.primordia.core.voyage.VoyageGuide.stageGoal(none).isEmpty());
        var pad = new dev.primordia.core.voyage.VoyageGuide.State(true, false, false, 1, 0, 0, 0, 0, 0, 0, 0, 0, far, 0, 1, colony, nothing, false);
        check("pad: make the ship, alone", dev.primordia.core.voyage.VoyageGuide.steps(pad).size() == 1
                && dev.primordia.core.voyage.VoyageGuide.steps(pad).get(0).text().startsWith("Make your ship"));
        check("pinned line: the first goal", dev.primordia.core.voyage.VoyageGuide.stageGoal(pad).orElseThrow().text().startsWith("Goal 1 of 5: sell"));

        var fresh = dev.primordia.core.voyage.VoyageGuide.steps(pilot(1, 0, 0, 0, 0, far, colony, nothing));
        check("a new pilot: land first", fresh.get(0).text().startsWith("Land on a planet"));
        check("no outpost step before landing", fresh.stream().noneMatch(g -> g.text().contains("Outpost Kit")));
        check("a first drive is sent to the envoy on Hush, never to a star", fresh.get(1).text().contains("Trade Post on Hush") && !fresh.get(1).text().contains("map"));
        check("landed: the outpost is next", dev.primordia.core.voyage.VoyageGuide.steps(pilot(1, 1, 0, 0, 0, far, colony, nothing)).get(0).text().contains("Outpost Kit"));
        check("a colony and an empire: sell the spice, alone", dev.primordia.core.voyage.VoyageGuide.steps(pilot(1, 1, 1, 1, 0, far, colony, nothing)).size() == 1);

        var some = new dev.primordia.core.voyage.Beats.Now(true, false, 7, dev.primordia.core.voyage.TerraRules.Stage.SHELTERED, 1, java.util.Set.of(), "", "", false, 0, false);
        var second = dev.primordia.core.voyage.VoyageGuide.steps(pilot(1, 1, 1, 1, 0, far, neighbours, some));
        check("second goal: a friend, a Settled world, and the drive to go further", second.get(0).text().startsWith("Get an empire to Friendly") && second.get(0).have() == 7
                && second.get(1).text().contains("Settled") && second.get(1).have() == 1 && second.get(1).need() == 2 && second.get(2).text().startsWith("Fit a Far drive"));
        check("then the warp", dev.primordia.core.voyage.VoyageGuide.steps(pilot(2, 1, 1, 1, 0, far, neighbours, some)).get(2).text().startsWith("Warp to a dim star"));

        var third = new dev.primordia.core.voyage.Beats.Now(true, true, 40, dev.primordia.core.voyage.TerraRules.Stage.SETTLED, 2, java.util.Set.of(), "Scald", "the Vashti", false, 0, false);
        var stars = pilot(2, 3, 2, 2, 5, far, empire, third);
        check("third goal: how many stars, and the nearest ones first", dev.primordia.core.voyage.VoyageGuide.stageGoal(stars).orElseThrow().have() == 2
                && dev.primordia.core.voyage.VoyageGuide.steps(stars).get(0).text().startsWith("Raise Scald to Sheltered") && dev.primordia.core.voyage.VoyageGuide.steps(stars).get(1).text().contains("the Vashti"));
        var early = dev.primordia.core.voyage.VoyageGuide.steps(pilot(4, 3, 2, 2, 0, fitted, empire, third));
        check("the drive is the only lock: with it fitted, the Kiln is a step in any beat", early.size() == dev.primordia.core.voyage.VoyageGuide.MAX_STEPS && early.get(2).text().startsWith("Rekindle the Kiln"));

        var drive = dev.primordia.core.voyage.VoyageGuide.steps(pilot(2, 3, 2, 2, 5, far, crossing, third));
        check("last goal: the drive for the Kiln", drive.size() == 1 && drive.get(0).text().startsWith("Earn a Rift drive") && drive.get(0).need() == 25);
        var shunned = dev.primordia.core.voyage.VoyageGuide.steps(pilot(2, 3, 2, 2, 30, dev.primordia.core.voyage.VoyageGuide.Rift.AT_WAR, crossing, third)).get(0);
        check("at war with every empire: peace, or the stars", shunned.text().contains("make peace") && shunned.have() == 30 && shunned.need() == 100);
        var ready = pilot(4, 3, 2, 2, 30, fitted, crossing, third);
        check("the Rift drive fitted: the Kiln", dev.primordia.core.voyage.VoyageGuide.steps(ready).get(0).text().contains("Kiln")
                && dev.primordia.core.voyage.VoyageGuide.stageGoal(ready).orElseThrow().text().contains("rekindle it"));
        var waking = dev.primordia.core.voyage.Beats.Beat.WAKING;
        var short5 = new dev.primordia.core.voyage.Beats.Now(true, true, 40, dev.primordia.core.voyage.TerraRules.Stage.SETTLED, 2, java.util.Set.of(), "", "", true, 3, true);
        var last = dev.primordia.core.voyage.VoyageGuide.steps(pilot(4, 3, 2, 2, 30, fitted, waking, nothing));
        check("the Kiln lit: use the Kindling, and no way back to the Kiln", last.size() == 1 && last.get(0).text().contains("use the Kindling"));
        check("no charges: raise one there, since those count", dev.primordia.core.voyage.VoyageGuide.steps(pilot(4, 3, 2, 2, 30, fitted, waking, short5)).get(0).text().contains("to Living"));
        for (var beat : dev.primordia.core.voyage.Beats.Beat.values())
            for (var now : java.util.List.of(nothing, some, third)) {
                if (dev.primordia.core.voyage.Beats.reached(now, beat) != beat) continue;
                for (int charted : new int[]{0, 5}) {
                    var s = pilot(1, 1, 1, 1, charted, far, beat, now);
                    var lines = dev.primordia.core.voyage.VoyageGuide.steps(s);
                    check("beat " + beat + " has one to three steps", !lines.isEmpty() && lines.size() <= dev.primordia.core.voyage.VoyageGuide.MAX_STEPS);
                    check("no side activity on the tracker", lines.stream().noneMatch(g -> g.text().contains("Survey") || g.text().contains("Waymark") || g.text().contains("relic")));
                    check("they fit the tracker", lines.stream().allMatch(g -> g.text().length() <= 100) && dev.primordia.core.voyage.VoyageGuide.stageGoal(s).orElseThrow().text().length() <= 80);
                }
            }

        var done = new dev.primordia.core.voyage.VoyageGuide.State(true, true, false, 1, 3, 9, 1, 2, 4, 1, 3, 3, fitted, 0, 1, crossing, third, true);
        var sick = dev.primordia.core.voyage.VoyageGuide.sickStep(new dev.primordia.core.voyage.VoyageGuide.Sick("Hush", 2, 6, 1));
        check("a sick planet says what, how far and how long", sick.text().startsWith("Cure Hush") && sick.text().contains("1 day left")
                && sick.have() == 2 && sick.need() == 6);
        check("the stage finished: no goal, but the galaxy stays open", dev.primordia.core.voyage.VoyageGuide.stageGoal(done).isEmpty()
                && dev.primordia.core.voyage.VoyageGuide.steps(done).stream().anyMatch(g -> g.text().contains("pilot rank 2")));
        var gifted = new dev.primordia.core.voyage.VoyageGuide.State(true, true, false, 5, 3, 9, 1, 2, 4, 1, 3, 3, fitted, 40, 10, crossing, third, true);
        var after = dev.primordia.core.voyage.VoyageGuide.steps(gifted);
        check("with the Kindling: worlds to wake, and nothing already had", after.size() == 1 && after.get(0).text().contains("Kindling") && after.get(0).have() == 2 && after.get(0).need() == 42);
    }

    static void near(String name, double actual, double expected) {
        check(name + " (" + actual + " vs " + expected + ")", Math.abs(actual - expected) < 1e-9);
    }
}
