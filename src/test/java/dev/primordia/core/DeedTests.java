package dev.primordia.core;

import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.lineage.LineageRules;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.lineage.LineageRules;
import dev.primordia.core.lineage.LineageRules.Mark;
import dev.primordia.core.lineage.Path;
import dev.primordia.core.lineage.YourPast;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals.Style;
import dev.primordia.core.progress.StageBadges;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.voyage.Badges;
import dev.primordia.core.voyage.Badges.Badge;
import dev.primordia.core.voyage.Philosophy;
import dev.primordia.core.voyage.Ranks;

import java.nio.file.Files;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Dependency-free checks for philosophies, badges and ranks (Galaxy phase 8). Run with {@code ./gradlew deedTests}. */
public final class DeedTests {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        everyLineage();
        lineageMarks();
        yourPast();
        powers();
        badges();
        early();
        ranks();
        names();
        System.out.println("Deed tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** All 256 ways through the four stages, missing marks included, against the design's own words. */
    static void everyLineage() {
        int[] seen = new int[Philosophy.values().length];
        Path[] all = Path.values();
        for (Path a : all) for (Path b : all) for (Path c : all) for (Path d : all) {
            List<Path> four = List.of(a, b, c, d);
            int pe = Collections.frequency(four, Path.PEACEFUL), mi = Collections.frequency(four, Path.MIDDLE), ag = Collections.frequency(four, Path.AGGRESSIVE);
            Philosophy got = Philosophy.of(four);
            seen[got.ordinal()]++;
            if (pe + mi + ag < 4) continue; // missing cards have their own checks below
            Philosophy want = pe >= 3 ? Philosophy.WARDEN : mi >= 3 ? Philosophy.MERCHANT : ag >= 3 ? Philosophy.CONQUEROR
                    : pe == 2 && ag == 2 ? Philosophy.ZEALOT : pe == 2 && mi == 2 ? Philosophy.DIPLOMAT : mi == 2 && ag == 2 ? Philosophy.SCHOLAR
                    : pe == 2 ? Philosophy.SHEPHERD : mi == 2 ? Philosophy.BARD : Philosophy.KNIGHT;
            check(four + " makes a " + want + ", not a " + got, got == want);
        }
        check("every philosophy can be reached", java.util.Arrays.stream(seen).allMatch(n -> n > 0));
        check("no marks at all is a Wanderer", Philosophy.of(List.of()) == Philosophy.WANDERER);
        check("ten philosophies", Philosophy.values().length == 10);
        Path n = Path.NONE, g = Path.PEACEFUL, b = Path.MIDDLE, r = Path.AGGRESSIVE;
        check("only one who began in Space is a Wanderer", seen[Philosophy.WANDERER.ordinal()] == 1);
        check("two red from Tribe on is a Warrior", Philosophy.of(List.of(n, n, r, r)) == Philosophy.CONQUEROR);
        check("so is one red from Civilization", Philosophy.of(List.of(n, n, n, r)) == Philosophy.CONQUEROR);
        check("two against one goes by the two", Philosophy.of(List.of(g, b, g, n)) == Philosophy.WARDEN && Philosophy.of(List.of(n, b, g, b)) == Philosophy.MERCHANT);
        check("one each of two is the pair's", Philosophy.of(List.of(n, n, g, r)) == Philosophy.ZEALOT);
        check("one each of all three goes by the latest", Philosophy.of(List.of(n, g, b, r)) == Philosophy.KNIGHT && Philosophy.of(List.of(r, b, g, n)) == Philosophy.SHEPHERD);
        VoyageTests.loadTemperaments();
        Set<Philosophy> taught = new java.util.HashSet<>();
        for (String t : dev.primordia.core.voyage.Temperament.REGISTRY.all().keySet()) Philosophy.taughtBy(t).ifPresent(taught::add);
        check("empires teach every way but the Knight's and the Wanderer's", taught.size() == 8 && !taught.contains(Philosophy.KNIGHT) && !taught.contains(Philosophy.WANDERER));
        check("every way that is taught has a lesson that is offered", taught.stream().allMatch(f -> !f.lessons().isEmpty() && f.lessons().stream().allMatch(k -> k.live && !k.hunt())));
        check("every one but the Wanderer is one of Spore's archetypes", java.util.Arrays.stream(Philosophy.values()).allMatch(f -> f.archetype().isEmpty() == (f == Philosophy.WANDERER))
                && java.util.Arrays.stream(Philosophy.values()).map(Philosophy::archetype).distinct().count() == 10);
        check("powers that strike never touch another town", !Philosophy.mayStrike(true, false) && !Philosophy.mayStrike(false, true) && Philosophy.mayStrike(false, false));
    }

    static void lineageMarks() {
        List<Path> none = Philosophy.paths(List.of(), List.of());
        check("a pilot with no marks has four missing paths", none.equals(List.of(Path.NONE, Path.NONE, Path.NONE, Path.NONE)));
        check("a town that won no city leaves no path", Philosophy.civilization(List.of(HeldKind.JOINED)) == Path.NONE);
        check("befriended cities are the peaceful path", Philosophy.civilization(List.of(HeldKind.KINDRED, HeldKind.KINDRED, HeldKind.OCCUPIED)) == Path.PEACEFUL);
        check("as many of each is no path", Philosophy.civilization(List.of(HeldKind.KINDRED, HeldKind.OCCUPIED)) == Path.NONE);
        check("occupied cities are the aggressive path", Philosophy.civilization(List.of(HeldKind.OCCUPIED)) == Path.AGGRESSIVE);
        for (Path p : Path.values()) {
            Mark m = LineageRules.civilization(p);
            check("Civilization's mark for " + p + " keeps its path", m.stage.equals(Stage.CIVILIZATION) && Path.of(m) == p);
            check("and is the path from then on, whatever the cities do after", Philosophy.paths(List.of(new LineageRules.Row(Stage.CIVILIZATION, m, "", 1, 1)),
                    List.of(p == Path.PEACEFUL ? HeldKind.OCCUPIED : HeldKind.KINDRED)).get(3) == p);
        }
        check("its row says how the cities were won", LineageRules.civilizationDetail(9, Path.MIDDLE).equals("9 cities, most won by trade")
                && LineageRules.civilizationDetail(1, Path.AGGRESSIVE).equals("1 city, won by force") && LineageRules.civilizationDetail(0, Path.NONE).equals("No other city won"));
        check("the four stages are the ones before Voyage", Philosophy.STAGES.equals(List.of(Stage.TIDE_POOL, Stage.CREATURE, Stage.TRIBE, Stage.CIVILIZATION)));
    }

    /** What the Your past page lists for each finished stage. */
    static void yourPast() {
        var tribe = new YourPast.Now(Stage.TRIBE, Style.HUNTER, Optional.empty(), Diet.OMNIVORE, true, false);
        var space = new YourPast.Now(Stage.VOYAGE, Style.HUNTER, Optional.of(TownStyle.MARTIAL), Diet.OMNIVORE, false, true);
        check("a chief's Creature stage: roar and points to keep, its mark and the pots at work, a ship power to come", said(Stage.CREATURE, Mark.HUNTER, tribe)
                .equals(List.of("ABILITY HUNTER KEPT", "POINTS strength KEPT", "MARK HUNTER NOW", "CHIEF_POWER ember_pots NOW", "STAGE_POWER prime_specimen LATER")));
        check("the same from Space", said(Stage.CREATURE, Mark.HUNTER, space)
                .equals(List.of("ABILITY HUNTER KEPT", "POINTS strength KEPT", "MARK HUNTER OVER", "CHIEF_POWER ember_pots OVER", "STAGE_POWER prime_specimen KEPT")));
        check("Tribe left the town its style", said(Stage.TRIBE, Mark.AGGRESSIVE, space).contains("TOWN_STYLE MARTIAL KEPT"));
        check("one who hatched on land places the points and has no stage power", said(Stage.TIDE_POOL, Mark.LANDBORN, space)
                .equals(List.of("POINTS  KEPT", "MARK LANDBORN OVER", "CHIEF_POWER seas_bounty OVER")));
        check("Civilization's mark isn't told twice", said(Stage.CIVILIZATION, Mark.BROKER, space).equals(List.of("POINTS charm KEPT", "STAGE_POWER spice_savant KEPT")));
        check("the Kindler keeps the Starseed", said(Stage.VOYAGE, Mark.KINDLER, space).equals(List.of("MARK KINDLER KEPT")));
    }

    private static List<String> said(String stage, Mark mark, YourPast.Now now) {
        return YourPast.gifts(stage, mark, dev.primordia.core.skill.Skill.CLAWS, now).stream().map(g -> g.kind() + " " + g.id() + " " + g.when()).toList();
    }

    static void powers() {
        check("a power never used is ready", Philosophy.ready(-1, 0));
        check("not twice in a day", !Philosophy.ready(4, 4));
        check("ready the next day", Philosophy.ready(4, 5));
        check("ready if the day was set back", Philosophy.ready(9, 5));
        VoyageTests.loadTemperaments();
        Set<String> traits = dev.primordia.core.voyage.Temperament.REGISTRY.all().keySet();
        for (Philosophy p : Philosophy.values()) {
            check(p + " reads back", Philosophy.byId(p.id()).orElse(null) == p);
            check(p + " likes and dislikes real temperaments", traits.containsAll(p.likes) && traits.containsAll(p.dislikes));
            check(p + " doesn't like what it dislikes", Collections.disjoint(p.likes, p.dislikes));
            for (String t : p.likes) check(p + " starts liked by the " + t, p.standing(t) == 10);
            for (String t : p.dislikes) check(p + " starts disliked by the " + t, p.standing(t) == -5);
        }
        check("a Wanderer has no head start", traits.stream().allMatch(t -> Philosophy.WANDERER.standing(t) == 0));
    }

    static void badges() throws Exception {
        check("35 badges", Badges.ALL.size() == 35);
        Set<String> ids = new HashSet<>();
        for (Badge b : Badges.ALL) {
            check(b.id() + " is there once", ids.add(b.id()) && Badges.get(b.id()).orElse(null) == b);
            check(b.id() + " has three tiers that climb", b.tiers().size() == Badges.TIERS && b.tiers().get(0) > 0
                    && b.tiers().get(0) < b.tiers().get(1) && b.tiers().get(1) < b.tiers().get(2));
            check(b.id() + " starts with no tier", b.tier(0) == 0 && b.next(0) == b.tiers().get(0));
            for (int t = 1; t <= Badges.TIERS; t++) {
                int need = b.tiers().get(t - 1);
                check(b.id() + " tier " + t + " at " + need, b.tier(need) == t && b.tier(need - 1) == t - 1);
            }
            check(b.id() + " stops at the top", b.next(b.top()) == b.top() && b.tier(Integer.MAX_VALUE) == 3);
        }
        check("the all-round badge is counted last", Badges.ALL.get(Badges.ALL.size() - 1).id().equals(Badges.ALL_ROUND));
        check("and can be topped with the others", Badges.get(Badges.ALL_ROUND).orElseThrow().top() < Badges.ALL.size());
        // Every badge but the all-round one is a deed the game can post.
        Set<String> deeds = new HashSet<>();
        var m = java.util.regex.Pattern.compile("String [A-Z_ ,=\"a-z]+;").matcher(Files.readString(java.nio.file.Path.of("src/main/java/dev/primordia/api/event/DeedEvent.java")));
        while (m.find()) {
            var q = java.util.regex.Pattern.compile("\"([a-z_]+)\"").matcher(m.group());
            while (q.find()) deeds.add(q.group(1));
        }
        ids.remove(Badges.ALL_ROUND);
        check("each deed has its badge: " + deeds, deeds.equals(ids));
        check("tiers pay 20, 40 and 80", Badges.dna(1) == 20 && Badges.dna(2) == 40 && Badges.dna(3) == 80 && Badges.dna(0) == 0 && Badges.dna(4) == 0);
        check("a tier is worth its number", Badges.points(0) == 0 && Badges.points(1) == 1 && Badges.points(2) == 3 && Badges.points(3) == 6);
    }

    /** The badges and feats of the stages before Voyage. */
    static void early() throws Exception {
        Set<String> ids = new HashSet<>();
        String lang = Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        int order = -1;
        for (StageBadges.Of o : StageBadges.ALL) {
            Badge b = o.badge();
            check(b.id() + " is there once, and is none of Voyage's", ids.add(b.id()) && StageBadges.get(b.id()).orElse(null) == b && Badges.get(b.id()).isEmpty());
            check(b.id() + " has three tiers that climb", b.tiers().size() == Badges.TIERS && 0 < b.tiers().get(0) && b.tiers().get(0) < b.tiers().get(1) && b.tiers().get(1) < b.tiers().get(2));
            check(b.id() + " has its words", lang.contains("\"primordia.ui.badge." + b.id() + "\"") && lang.contains("\"primordia.ui.badge." + b.id() + ".how\""));
            check(b.id() + " stands with its stage, in order", Stage.order(o.stage()) >= order && Stage.order(o.stage()) < Stage.order(Stage.VOYAGE));
            order = Stage.order(o.stage());
        }
        for (String stage : java.util.List.of(Stage.TIDE_POOL, Stage.CREATURE, Stage.TRIBE, Stage.CIVILIZATION))
            check(stage + " has three badges or more", StageBadges.ALL.stream().filter(o -> o.stage().equals(stage)).count() >= 3);
        check("a family of fourteen and all five rivals are the most there are", StageBadges.get(StageBadges.TRIBE_SIZE).orElseThrow().top() <= dev.primordia.core.tribe.TribeRules.MAX_MEMBERS
                && StageBadges.get(StageBadges.RIVALS_FRIENDS).orElseThrow().top() == 5 && StageBadges.get(StageBadges.TOWN_LEVEL).orElseThrow().top() == dev.primordia.core.civ.TownLevel.MAX
                && StageBadges.get(StageBadges.CROWN_LANDS).orElseThrow().top() == dev.primordia.core.crown.Crown.Land.values().length);
        int all = StageBadges.ALL.size() * (StageBadges.dna(1) + StageBadges.dna(2) + StageBadges.dna(3));
        check("they pay less than a tenth of a grown creature's DNA: " + all, all * 10 < 14_000);
        for (StageBadges.Feat f : StageBadges.Feat.values()) check(f + " has its advancement", Files.exists(java.nio.file.Path.of("src/main/resources/data/primordia/advancement/" + f.path() + ".json")));
        check("never fell and never hunted", StageBadges.creature(0, 0).size() == 2 && StageBadges.creature(1, 0).equals(java.util.List.of(StageBadges.Feat.NO_KILLS)) && StageBadges.creature(2, 3).isEmpty());
        check("all rivals one way, or no feat", StageBadges.tribe(5, 0, 5).orElseThrow() == StageBadges.Feat.NO_RAIDS && StageBadges.tribe(0, 5, 5).orElseThrow() == StageBadges.Feat.ALL_RAIDS
                && StageBadges.tribe(4, 1, 5).isEmpty() && StageBadges.tribe(4, 0, 5).isEmpty() && StageBadges.tribe(0, 0, 0).isEmpty());
    }

    static void ranks() {
        check("everyone starts at rank 1", Ranks.rank(0) == 1);
        int last = 1;
        for (int p = 0; p <= 200; p++) {
            int r = Ranks.rank(p);
            check("rank never falls with points: " + p, r >= last && r <= last + 1 && r <= Ranks.MAX);
            last = r;
        }
        for (int r = 2; r <= Ranks.MAX; r++)
            check("rank " + r + " at " + Ranks.needs(r), Ranks.rank(Ranks.needs(r)) == r && Ranks.rank(Ranks.needs(r) - 1) == r - 1);
        int all = Badges.ALL.size() * Badges.points(Badges.TIERS);
        check("the top rank can be reached without every badge", Ranks.needs(Ranks.MAX) < all * 3 / 4);
        check("the first tool tier is everyone's", Ranks.allowsTool(1, "plating") && Ranks.allowsTool(1, "not_a_tool"));
        check("the Beam and the Seeker open at rank 3", !Ranks.allowsTool(2, "beam") && Ranks.allowsTool(3, "beam") && Ranks.allowsTool(3, "seeker"));
        check("the Ground Bomb opens at rank 6", !Ranks.allowsTool(5, "ground_bomb") && Ranks.allowsTool(6, "ground_bomb"));
        check("a fleet has one place, then one for every two master badges, and five at most", Ranks.fleet(0) == 1 && Ranks.fleet(3) == 1 && Ranks.fleet(4) == 2 && Ranks.fleet(10) == 5 && Ranks.fleet(34) == 5);
    }

    static void names() throws Exception {
        String lang = Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        for (Philosophy p : Philosophy.values()) for (String s : List.of("", ".why", ".short", ".power")) named(lang, "philosophy." + p.id() + s);
        for (Badge b : Badges.ALL) for (String s : List.of("", ".how")) named(lang, "badge." + b.id() + s);
        for (int r = 1; r <= Ranks.MAX; r++) named(lang, "rank." + r);
        for (String s : Philosophy.STAGES) named(lang, "journal.deeds.stage." + s);
    }

    private static void named(String lang, String key) {
        check("lang has " + key, lang.contains("\"primordia.ui." + key + "\""));
    }

    static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            return;
        }
        failed++;
        System.out.println("FAIL: " + name);
    }
}
