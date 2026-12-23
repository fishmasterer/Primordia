package dev.primordia.core;

import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.lineage.LineageRules;
import dev.primordia.core.lineage.Path;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.voyage.Badges;
import dev.primordia.core.voyage.Badges.Badge;
import dev.primordia.core.voyage.Philosophy;
import dev.primordia.core.voyage.Ranks;

import java.nio.file.Files;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Dependency-free checks for philosophies, badges and ranks (Galaxy phase 8). Run with {@code ./gradlew deedTests}. */
public final class DeedTests {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        everyLineage();
        lineageMarks();
        powers();
        badges();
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
            Philosophy want = Philosophy.WANDERER;
            for (Path p : List.of(Path.PEACEFUL, Path.MIDDLE, Path.AGGRESSIVE)) {
                int n = Collections.frequency(four, p);
                boolean most = true;
                for (Path o : all) if (o != p && o != Path.NONE && Collections.frequency(four, o) >= n) most = false;
                if (n == 4) want = p == Path.PEACEFUL ? Philosophy.SHEPHERD : p == Path.MIDDLE ? Philosophy.MERCHANT : Philosophy.CONQUEROR;
                else if (n >= 2 && most) want = p == Path.PEACEFUL ? Philosophy.WARDEN : p == Path.MIDDLE ? Philosophy.SCHOLAR : Philosophy.ZEALOT;
            }
            // Two paths two each: one of the pairings (Spore parity D1).
            int pe = Collections.frequency(four, Path.PEACEFUL), mi = Collections.frequency(four, Path.MIDDLE), ag = Collections.frequency(four, Path.AGGRESSIVE);
            if (pe == 2 && mi == 2) want = Philosophy.BARD;
            if (pe == 2 && ag == 2) want = Philosophy.KNIGHT;
            if (mi == 2 && ag == 2) want = Philosophy.DIPLOMAT;
            Philosophy got = Philosophy.of(four);
            seen[got.ordinal()]++;
            check(four + " makes a " + want + ", not a " + got, got == want);
        }
        check("each pure philosophy has one way to it", seen[Philosophy.SHEPHERD.ordinal()] == 1 && seen[Philosophy.MERCHANT.ordinal()] == 1 && seen[Philosophy.CONQUEROR.ordinal()] == 1);
        check("every philosophy can be reached", java.util.Arrays.stream(seen).allMatch(n -> n > 0));
        check("no marks at all is a Wanderer", Philosophy.of(List.of()) == Philosophy.WANDERER);
        check("ten philosophies", Philosophy.values().length == 10);
        check("each pairing has six ways to it", seen[Philosophy.BARD.ordinal()] == 6 && seen[Philosophy.KNIGHT.ordinal()] == 6 && seen[Philosophy.DIPLOMAT.ordinal()] == 6);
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
        check("the four stages are the ones before Voyage", Philosophy.STAGES.equals(List.of(Stage.TIDE_POOL, Stage.CREATURE, Stage.TRIBE, Stage.CIVILIZATION)));
    }

    static void powers() {
        check("a power never used is ready", Philosophy.ready(-1, 0));
        check("not twice in a day", !Philosophy.ready(4, 4));
        check("ready the next day", Philosophy.ready(4, 5));
        check("ready if the day was set back", Philosophy.ready(9, 5));
        check("the Merchant is paid by the post", Philosophy.merchantPays(0) == 0 && Philosophy.merchantPays(3) == 3 * Philosophy.POST_PAYS);
        check("up to a limit", Philosophy.merchantPays(1000) == Philosophy.MOST_PAID);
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
        check("33 badges", Badges.ALL.size() == 33);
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
        check("a fleet grows from one to four", Ranks.fleet(1) == 1 && Ranks.fleet(4) == 2 && Ranks.fleet(7) == 3 && Ranks.fleet(9) == 4 && Ranks.fleet(10) == 4);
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
