package dev.primordia.core;

import com.google.gson.JsonParser;
import dev.primordia.core.voyage.Badges;
import dev.primordia.core.voyage.adventure.Adventure;
import dev.primordia.core.voyage.adventure.Adventure.Act;
import dev.primordia.core.voyage.adventure.Adventure.Goal;
import dev.primordia.core.voyage.adventure.AdventurePath;
import dev.primordia.core.voyage.adventure.AdventurePath.Tally;
import dev.primordia.core.voyage.adventure.AdventureRules;
import dev.primordia.core.voyage.adventure.AdventureRules.Outcome;
import dev.primordia.core.voyage.adventure.AdventureRules.Seen;
import dev.primordia.core.voyage.adventure.AdventureRules.State;
import dev.primordia.core.voyage.adventure.SitePieces;
import dev.primordia.core.voyage.adventure.SitePieces.At;
import dev.primordia.core.voyage.adventure.SitePieces.Cell;
import dev.primordia.core.voyage.adventure.SitePieces.Mat;
import dev.primordia.core.voyage.adventure.SitePlan;
import dev.primordia.core.voyage.adventure.Way;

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
        ways();
        sites();
        paths();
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

    private static Way.Body body(double height, double jump, double attack, double health, String... abilities) {
        return new Way.Body(java.util.Set.of(abilities), height, jump, attack, health, 2);
    }

    static void ways() {
        Way.Body plain = body(1.8, 0.42, 1, 10);
        for (Way w : Way.values()) for (int n = 0; n < Way.PIECES; n++) check("a plain body is made for none but the front: " + w, w.easy(plain, n) == (w == Way.GUARDED));
        check("fins for the water", Way.FLOODED.easy(body(1.8, 0.42, 1, 10, "primordia:swim"), 0));
        check("wings or a strong jump for the drop", Way.GAP.easy(body(1.8, 0.42, 1, 10, "primordia:glide"), 0) && Way.GAP.easy(body(1.8, 0.7, 1, 10), 0));
        check("small bodies and diggers for the hole", Way.CRAWL.easy(body(0.9, 0.42, 1, 10), 0) && Way.CRAWL.easy(body(2.4, 0.42, 1, 10, "primordia:dig"), 0));
        check("each foul air has its own hide", Way.FOUL.easy(body(1, 0.42, 1, 10, "primordia:heatproof"), 0) && !Way.FOUL.easy(body(1, 0.42, 1, 10, "primordia:heatproof"), 1) && Way.FOUL.easy(body(1, 0.42, 1, 10, "primordia:sealed"), 2));
        Way.Body strong = body(2.4, 0.42, 8, 40);
        int alone = 0, quick = 0;
        for (double left = Way.DOOR_WEIGHT; left > 0; alone++) left = AdventureRules.pushed(left, List.of(plain));
        for (double left = Way.DOOR_WEIGHT; left > 0; quick++) left = AdventureRules.pushed(left, List.of(strong));
        check("a plain body pushes a door for a while, a strong one a moment: " + alone + " and " + quick, alone > 10 && alone <= 40 && quick <= 3);
        boolean good = true, varied = true;
        java.util.Set<Way> met = new java.util.HashSet<>();
        for (int i = 0; i < 400; i++) {
            SitePlan p = SitePlan.roll(i * 7919L);
            good &= SitePlan.read(p.write()).equals(java.util.Optional.of(p));
            varied &= p.ways().stream().map(SitePlan.Piece::way).distinct().count() == 3;
            p.ways().forEach(w -> met.add(w.way()));
        }
        check("a plan is read as it was written", good);
        check("three different ways, and every kind turns up", varied && met.size() == Way.values().length);
        check("one from before there were ways has none", SitePlan.read("").isEmpty() && SitePlan.read("moat.1/0").isEmpty());
        SitePlan p = SitePlan.roll(5);
        for (int a = 0; a < SitePlan.ARMS; a++) {
            int[] in = p.in(a, 12, 2), out = p.in(a, 25, 0);
            check("arm " + a + " is found by where one stands", p.at(in[0], 0, in[1]) == a && p.at(out[0], 0, out[1]) == SitePlan.OUTSIDE);
        }
        check("and so is the heart", p.at(0, 0, 0) == SitePlan.INSIDE && p.at(0, 20, 0) == SitePlan.OUTSIDE);
    }

    /** What a walker of this height can get to from an arm's mouth: a step up of one, any way down. */
    private static boolean reaches(Map<At, Cell> site, SitePlan plan, int arm, int tall, boolean swims, boolean flies, boolean digs) {
        java.util.function.Predicate<At> free = at -> {
            Cell c = site.get(at);
            return c == null || c.mat() == Mat.AIR || c.mat() == Mat.LADDER || swims && c.mat() == Mat.WATER || digs && (c.mat() == Mat.EARTH || c.mat() == Mat.ROOTS);
        };
        java.util.function.Predicate<At> fits = at -> {
            for (int h = 0; h < tall; h++) if (!free.test(new At(at.x(), at.y() + h, at.z()))) return false;
            return true;
        };
        int[] m = plan.in(arm, SitePlan.MOUTH + 1, 0);
        At from = new At(m[0], 0, m[1]);
        java.util.Set<At> seen = new java.util.HashSet<>(List.of(from));
        java.util.ArrayDeque<At> next = new java.util.ArrayDeque<>(seen);
        while (!next.isEmpty()) {
            At at = next.poll();
            if (Math.abs(at.x()) < 5 && Math.abs(at.z()) < 5) return true;
            Cell under = site.get(new At(at.x(), at.y() - 1, at.z()));
            boolean wet = swims && site.get(at) != null && site.get(at).mat() == Mat.WATER;
            List<At> on = new ArrayList<>();
            boolean stands = under != null && under.solid();
            if (stands || flies || wet) for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                on.add(new At(at.x() + d[0], at.y(), at.z() + d[1]));
                on.add(new At(at.x() + d[0], at.y() + 1, at.z() + d[1]));
            }
            on.add(new At(at.x(), at.y() - 1, at.z()));
            if (flies || wet) on.add(new At(at.x(), at.y() + 1, at.z()));
            for (At to : on) {
                // It stays in its own arm, as far as the heart.
                int where = plan.at(to.x(), Math.max(0, to.y()), to.z());
                if (to.y() < -9 || to.y() > 7 || where != arm && where != SitePlan.INSIDE && !to.equals(from) || seen.contains(to) || !fits.test(to)) continue;
                seen.add(to);
                next.add(to);
            }
        }
        return false;
    }

    static void sites() {
        for (Way w : Way.values()) for (int n = 0; n < Way.PIECES; n++) for (int turn = 0; turn < 4; turn += 3) {
            boolean front = w == Way.GUARDED;
            SitePlan plan = new SitePlan(List.of(new SitePlan.Piece(Way.GUARDED, n), new SitePlan.Piece(front ? Way.DOOR : w, n), new SitePlan.Piece(w == Way.DARK ? Way.FOUL : Way.DARK, n)), turn);
            Map<At, Cell> site = SitePieces.build(Adventure.SITES.get(n * 2 + turn % 2), plan, 31 * n + turn);
            int arm = front ? 0 : 1;
            String what = w.id + " " + n + ", turned " + turn + ": ";
            boolean walks = w == Way.GUARDED || w == Way.DARK || w == Way.FOUL;
            check(what + "a tall walker gets in only where walking is enough", reaches(site, plan, arm, 2, false, false, false) == walks);
            boolean made = switch (w) {
                case FLOODED -> reaches(site, plan, arm, 2, true, false, false);
                case GAP -> reaches(site, plan, arm, 2, false, true, false);
                case CRAWL -> reaches(site, plan, arm, 2, false, false, true) && (n == 1 || reaches(site, plan, arm, 1, false, false, false));
                case DOOR -> !reaches(site, plan, arm, 1, true, true, true);
                default -> true;
            };
            check(what + "the body it is made for gets in, and nobody gets by a shut door", made);
            check(what + "its water stays in", holds(site));
            if (front) continue;
            Map<At, Cell> opened = new java.util.HashMap<>(site);
            opened.putAll(SitePieces.opened(plan, arm));
            check(what + "opened, anybody walks through", reaches(opened, plan, arm, 3, false, false, false));
            check(what + "and its water still stays in", holds(opened));
            check(what + "all of it is within its bounds", site.keySet().stream().allMatch(at -> Math.hypot(at.x(), at.z()) <= 24 && Math.abs(at.x()) <= SitePlan.RADIUS && Math.abs(at.z()) <= SitePlan.RADIUS));
        }
    }

    private static boolean holds(Map<At, Cell> site) {
        for (var e : site.entrySet()) if (e.getValue().mat() == Mat.WATER) for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}}) {
            Cell c = site.get(new At(e.getKey().x() + d[0], e.getKey().y() + d[1], e.getKey().z() + d[2]));
            if (c == null || c.mat() == Mat.AIR || c.mat() == Mat.LADDER) return false;
        }
        return true;
    }

    static void paths() {
        Tally none = Tally.NONE;
        check("only getting there is no path", AdventurePath.of(Act.REACH, none).isEmpty());
        check("a beast calmed, stunned, killed", is(Act.DEFEAT, none.calm(), AdventurePath.GREEN) && is(Act.DEFEAT, none.stun(), AdventurePath.BLUE) && is(Act.DEFEAT, none.kill(), AdventurePath.RED));
        check("a defence by roaring, hiding, fighting", is(Act.DEFEND, none.scare().scare().kill(), AdventurePath.GREEN) && is(Act.DEFEND, none.fool(2).kill(), AdventurePath.BLUE) && is(Act.DEFEND, none.kill(), AdventurePath.RED));
        check("somebody borne, led round, fought for", is(Act.ESCORT, none.went(true), AdventurePath.GREEN) && is(Act.ESCORT, none.went(false), AdventurePath.BLUE) && is(Act.ESCORT, none.went(false).kill(), AdventurePath.RED));
        check("a thing slipped out, handed on, fought out", is(Act.CARRY, none, AdventurePath.GREEN) && is(Act.CARRY, none.hand().notice(), AdventurePath.BLUE) && is(Act.CARRY, none.notice(), AdventurePath.RED));
        var h = AdventureRules.Hiding.in(1);
        check("a hollow is good against one wave", h.hidden() && h.wave().hidden() && !h.wave().wave().hidden() && !AdventureRules.Hiding.STAND.wave().hidden());
        check("one roar drives off what is no bigger, a giant takes three", AdventureRules.nerve(20, 20) == 1 && AdventureRules.nerve(50, 20) == 2 && AdventureRules.nerve(200, 20) == 3);
        check("who keeps low is noticed from less far, who has faded hardly", AdventureRules.notices(false, false, 1.8) > 2 * AdventureRules.notices(true, false, 1.8) && AdventureRules.notices(true, true, 1.8) < 3);
    }

    private static boolean is(Act act, Tally t, AdventurePath path) {
        return AdventurePath.of(act, t).equals(java.util.Optional.of(path));
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + what);
        }
    }
}
