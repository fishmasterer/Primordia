package dev.primordia.core;

import com.google.gson.JsonParser;
import dev.primordia.core.voyage.Badges;
import dev.primordia.core.voyage.adventure.Adventure;
import dev.primordia.core.voyage.adventure.Adventure.Act;
import dev.primordia.core.voyage.adventure.Adventure.Goal;
import dev.primordia.core.voyage.adventure.AdventureRules;
import dev.primordia.core.voyage.adventure.AdventureRules.Outcome;
import dev.primordia.core.voyage.adventure.AdventureRules.Seen;
import dev.primordia.core.voyage.adventure.AdventureRules.State;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Dependency-free checks for adventures. Run with {@code ./gradlew adventureTests}. */
public final class AdventureTests {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        files();
        refused();
        goals();
        waves();
        rewards();
        places();
        System.out.println("Adventure tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static Map<String, Adventure> all() throws Exception {
        Map<String, Adventure> out = new TreeMap<>();
        try (var s = Files.list(Path.of("src/main/resources/data/primordia/adventures"))) {
            for (Path p : s.toList()) out.put(p.getFileName().toString(), Adventure.read(JsonParser.parseString(Files.readString(p))));
        }
        return out;
    }

    static void files() throws Exception {
        Map<String, Adventure> all = all();
        check("ten to start with", all.size() == 10);
        check("two of them aboard a ship", all.values().stream().filter(Adventure::aboard).count() == 2);
        check("no two share a name", all.values().stream().map(Adventure::name).distinct().count() == all.size());
        check("some can be come upon by a relic, and none of those is a job only", all.values().stream().filter(Adventure::relic).count() >= 3);
        for (Act a : Act.values()) check("one asks to " + a.id, all.values().stream().anyMatch(x -> x.goals().stream().anyMatch(g -> g.act() == a)));
        check("the badge counts them all", Badges.get("adventure_done").orElseThrow().top() == all.size());
        check("every kind of gear is given by one", all.values().stream().flatMap(a -> a.gear().stream()).distinct().count() == dev.primordia.core.voyage.GearRules.Kind.values().length);
    }

    static void refused() {
        String reach = "{\"act\":\"reach\"}";
        check("a good one is read", read("hall", reach + ",{\"act\":\"carry\",\"who\":\"it\",\"distance\":40,\"strength\":3}"));
        check("the first goal is to get there", !read("hall", "{\"act\":\"defeat\",\"who\":\"it\"}," + reach));
        check("not at a site that does something", !read("beacon", reach + ",{\"act\":\"defeat\",\"who\":\"it\"}"));
        check("no beast in a ship's rooms", !read("derelict", reach + ",{\"act\":\"defeat\",\"who\":\"it\"}"));
        check("no goal nobody knows", !read("hall", reach + ",{\"act\":\"juggle\",\"who\":\"it\"}"));
        check("a beast has a name", !read("hall", reach + ",{\"act\":\"defeat\"}"));
        check("no endless defence", !read("hall", reach + ",{\"act\":\"defend\",\"who\":\"it\",\"seconds\":4000,\"strength\":5}"));
    }

    private static boolean read(String site, String goals) {
        try {
            Adventure.read(JsonParser.parseString("{\"name\":\"X\",\"site\":\"" + site + "\",\"goals\":[" + goals + "]}"));
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static final Seen NOBODY = new Seen(false, 0, false, false), NEAR = new Seen(true, 0, false, false);

    private static Adventure of(String goals) {
        return Adventure.read(JsonParser.parseString("{\"name\":\"X\",\"site\":\"hall\",\"goals\":[{\"act\":\"reach\"}," + goals + "]}"));
    }

    static void goals() {
        Adventure a = of("{\"act\":\"defend\",\"who\":\"it\",\"seconds\":20,\"strength\":3},{\"act\":\"defeat\",\"who\":\"it\"}");
        State s = AdventureRules.start(a);
        check("nobody there, nothing happens", AdventureRules.step(a, s, NOBODY).equals(new AdventureRules.Step(s, Outcome.GOES_ON)));
        var on = AdventureRules.step(a, s, NEAR);
        check("getting there starts the next goal whole", on.outcome() == Outcome.NEXT && on.state().equals(new State(1, 0, 3)));
        s = on.state();
        for (int i = 0; i < 19; i++) s = AdventureRules.step(a, s, NEAR).state();
        check("a defence waits while nobody is there", AdventureRules.step(a, s, NOBODY).state().count() == 19);
        check("and is over when its time is up", AdventureRules.step(a, s, NEAR).outcome() == Outcome.NEXT);
        check("what is gnawed through is lost", AdventureRules.step(a, s, new Seen(true, 3, false, false)).outcome() == Outcome.FAILED);
        s = new State(2, 0, 0);
        check("a beast has to fall", AdventureRules.step(a, s, NEAR).outcome() == Outcome.GOES_ON && AdventureRules.step(a, s, new Seen(true, 0, false, true)).outcome() == Outcome.DONE);

        a = of("{\"act\":\"escort\",\"who\":\"it\",\"distance\":40}");
        s = new State(1, 0, 0);
        check("walked home", AdventureRules.step(a, s, new Seen(true, 0, true, false)).outcome() == Outcome.DONE);
        check("not if they died, even on the doorstep", AdventureRules.step(a, s, new Seen(true, 0, true, true)).outcome() == Outcome.FAILED);

        a = of("{\"act\":\"carry\",\"who\":\"it\",\"distance\":40,\"strength\":2}");
        s = AdventureRules.step(a, new State(1, 0, 2), new Seen(true, 1, false, false)).state();
        check("a blow cracks it", s.left() == 1);
        check("a whole one is handed over", AdventureRules.step(a, s, new Seen(true, 0, true, false)).outcome() == Outcome.DONE);
        check("a second breaks it", AdventureRules.step(a, s, new Seen(true, 1, true, false)).outcome() == Outcome.FAILED);
        check("a file that got shorter keeps its last goal", AdventureRules.goal(a, new State(9, 0, 0)).act() == Act.CARRY);
    }

    static void waves() {
        Goal g = new Goal(Act.DEFEND, "it", 60, 2, 0, 9);
        List<Integer> at = new ArrayList<>();
        for (int i = 0; i < 60; i++) if (AdventureRules.wave(g, i)) at.add(i);
        check("waves come every 20 seconds", at.equals(List.of(0, 20, 40)));
        check("further out more come", AdventureRules.foes(g, 0, 0) == 2 && AdventureRules.foes(g, 4, 0) == 4);
        check("never a crowd", AdventureRules.foes(g, 9, 7) == 1 && AdventureRules.foes(g, 9, 8) == 0);
        check("none if none are asked for", AdventureRules.foes(new Goal(Act.DEFEAT, "it", 0, 0, 0, 0), 9, 0) == 0);
        check("the bar fills with a defence", AdventureRules.bar(g, new State(1, 30, 9), 0) == 0.5f);
    }

    static void rewards() {
        Adventure a = of("{\"act\":\"defeat\",\"who\":\"it\"}");
        check("the first time pays in full", AdventureRules.dna(a, 0, false) == a.dna());
        check("then a third", AdventureRules.dna(a, 3, false) == a.dna() / 3);
        check("and never twice in a day", AdventureRules.dna(a, 1, true) == 0);
        check("only days played count", AdventureRules.daysLeft(3, true) == 2 && AdventureRules.daysLeft(3, false) == 3);
    }

    static void places() {
        boolean far = true, same = true;
        for (int n = 0; n < AdventureRules.TRIES; n++) {
            int[] p = AdventureRules.place(77, n);
            far &= Math.hypot(p[0], p[1]) >= AdventureRules.NEAREST - 1;
            same &= java.util.Arrays.equals(p, AdventureRules.place(77, n));
        }
        check("a site is never on the landing", far);
        check("and the same party finds it in the same place", same);
        check("two parties' sites are apart", !AdventureRules.apart(0, 0, List.of(new int[]{100, 0}), AdventureRules.APART) && AdventureRules.apart(0, 0, List.of(new int[]{300, 0}), AdventureRules.APART));
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + what);
        }
    }
}
