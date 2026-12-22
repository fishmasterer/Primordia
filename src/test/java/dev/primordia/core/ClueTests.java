package dev.primordia.core;

import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.Clues;
import dev.primordia.core.galaxy.Clues.Clue;
import dev.primordia.core.galaxy.Clues.Light;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.EmpireJob;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Dependency-free checks for clue hunts ({@link Clues}). Run with {@code ./gradlew clueTests}. */
public final class ClueTests {
    private static int passed, failed;

    public static void main(String[] args) {
        landmarksAreRareAndSteady();
        everyClueIsTrueAndSetsAreFair();
        sameSeedSameHunt();
        dimmingUsesOnlyWhatIsKnown();
        cluesRoundTrip();
        jobsCarryClues();
        System.out.println("Clue tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** What a team that charted these stars, with a level two drive, has lit on its map. */
    private static Map<Integer, Charting.State> known(Galaxy g, Set<Integer> charted) {
        return Charting.known(g, charted, Charting.sight(2));
    }

    /** A team that has been out a little way: the home star and the stars nearest it. */
    private static Set<Integer> travelled(Galaxy g, int n) {
        List<Star> by = new ArrayList<>(g.stars());
        by.sort(java.util.Comparator.comparingDouble(g.home()::distance));
        Set<Integer> out = new HashSet<>();
        for (int i = 0; i < n && i < by.size(); i++) out.add(by.get(i).address());
        return out;
    }

    private static void landmarksAreRareAndSteady() {
        for (long seed : new long[]{1, 42, 9001}) {
            Galaxy g = Galaxy.generate(seed, 300);
            long marks = g.stars().stream().filter(s -> Clues.landmark(s, seed).isPresent()).count();
            check("landmarks are a few in a galaxy of 300 (" + marks + ")", marks >= 12 && marks <= 40);
            check("the core is always one", Clues.landmark(g.centre(), seed).orElseThrow() == Clues.Mark.CORE);
            check("the home star never is", Clues.landmark(g.home(), seed).isEmpty());
            boolean same = g.stars().stream().allMatch(s -> Clues.landmark(s, seed).equals(Clues.landmark(s, seed)));
            check("the same seed gives the same landmarks", same);
        }
    }

    private static void everyClueIsTrueAndSetsAreFair() {
        int made = 0, tried = 0;
        boolean allTrue = true, fair = true, onePlanet = true, sizes = true;
        for (long seed = 1; seed <= 6; seed++) {
            Galaxy g = Galaxy.generate(seed, 300);
            for (int out = 6; out <= 30; out += 8) {
                Set<Integer> charted = travelled(g, out);
                Map<Integer, Charting.State> known = known(g, charted);
                Set<Integer> pool = known.keySet();
                for (int a : pool) {
                    Star target = g.star(a).orElseThrow();
                    if (target.planets().isEmpty() || target.role() != Star.Role.NONE) continue;
                    tried++;
                    int planet = (int) Math.floorMod(seed + a, target.planets().size());
                    Optional<List<Clue>> clues = Clues.make(g, seed, target, planet, g.home(), pool, pool);
                    if (clues.isEmpty()) continue;
                    made++;
                    List<Clue> star = clues.get().stream().filter(c -> !c.type().planet()).toList();
                    sizes &= star.size() >= 2 && star.size() <= 3 && clues.get().size() == star.size() + 1;
                    Light t = Light.of(target, true);
                    for (Clue c : clues.get()) allTrue &= Clues.holds(c, t, x -> g.star(x).map(s -> Light.of(s, true)).orElse(null)) == Clues.Truth.TRUE;
                    List<Integer> left = Clues.candidates(g, clues.get(), pool);
                    fair &= left.contains(a) && left.size() >= Clues.FEWEST && left.size() <= Clues.MOST;
                    long planets = target.planets().stream().filter(p -> clues.get().stream().allMatch(c -> Clues.holds(c, target.kind(), p))).count();
                    onePlanet &= planets == 1 && clues.get().stream().allMatch(c -> Clues.holds(c, target.kind(), target.planets().get(planet)));
                    for (Clue c : clues.get()) for (int s : c.stars()) fair &= pool.contains(s);
                }
            }
        }
        check("every generated clue is true of the target", allTrue);
        check("two or three star clues and one planet clue", sizes);
        check("each set leaves " + Clues.FEWEST + " to " + Clues.MOST + " candidates, the target among them, and names only stars on the map", fair);
        check("the planet clue leaves exactly the one planet", onePlanet);
        check("most targets can be hunted (" + made + " of " + tried + ")", tried > 50 && made > tried * 0.6);
    }

    private static void sameSeedSameHunt() {
        Galaxy g = Galaxy.generate(77, 300);
        Set<Integer> pool = known(g, travelled(g, 20)).keySet();
        Star target = pool.stream().map(a -> g.star(a).orElseThrow()).filter(s -> !s.planets().isEmpty() && s.role() == Star.Role.NONE).findFirst().orElseThrow();
        var a = Clues.make(g, 5, target, 0, g.home(), pool, pool);
        var b = Clues.make(g, 5, target, 0, g.home(), pool, pool);
        check("the same seed gives the same hunt", a.equals(b) && a.isPresent());
        boolean differs = false;
        for (long s = 6; s < 20 && !differs; s++) differs = !Clues.make(g, s, target, 0, g.home(), pool, pool).equals(a);
        check("another seed gives another hunt", differs);
    }

    private static void dimmingUsesOnlyWhatIsKnown() {
        Galaxy g = Galaxy.generate(3, 300);
        Set<Integer> charted = travelled(g, 12);
        Map<Integer, Charting.State> known = known(g, charted);
        Map<Integer, Light> lights = new HashMap<>();
        known.forEach((a, st) -> lights.put(a, Light.of(g.star(a).orElseThrow(), st == Charting.State.CHARTED)));
        Star seen = known.entrySet().stream().filter(e -> e.getValue() == Charting.State.SEEN).map(e -> g.star(e.getKey()).orElseThrow())
                .filter(s -> s.kind() != Star.Kind.RED && s.role() == Star.Role.NONE).findFirst().orElseThrow();
        Set<Integer> dim = Clues.dimmed(List.of(Clue.kind(Star.Kind.RED)), lights);
        check("a seen star is never dimmed for its kind", !dim.contains(seen.address()));
        boolean chartedDim = charted.stream().filter(a -> g.star(a).orElseThrow().kind() != Star.Kind.RED).allMatch(dim::contains);
        check("a charted star of another kind is dimmed", chartedDim);
        check("only stars on the map can be dimmed", lights.keySet().containsAll(dim));
        int unknown = g.stars().stream().filter(s -> !known.containsKey(s.address())).findFirst().orElseThrow().address();
        check("a clue about a star off the map dims nothing", Clues.dimmed(List.of(Clue.range(unknown, 0, 5)), lights).isEmpty());
        // A place clue dims a seen star that is too far, since its place is on the map.
        Star home = g.home();
        Set<Integer> far = Clues.dimmed(List.of(Clue.range(home.address(), 0, 1)), lights);
        check("a distance clue dims seen stars by their place", far.contains(seen.address()) && !far.contains(home.address()));
    }

    private static void cluesRoundTrip() {
        List<Clue> all = List.of(Clue.range(4, 10, 20), Clue.about(1, 35), Clue.between(7, 9), Clue.core(1, true), Clue.kind(Star.Kind.BLUE),
                Clue.orbit(3), Clue.climate(dev.primordia.core.planetgen.RolledPlanet.Climate.COLD));
        check("every clue reads back as it was written", all.stream().allMatch(c -> Clue.decode(c.encode()).equals(Optional.of(c))));
        check("nonsense reads as nothing", Clue.decode("nope").isEmpty() && Clue.decode("range:x:1:2:3:").isEmpty());
    }

    private static void jobsCarryClues() {
        EmpireJob j = new EmpireJob(EmpireJob.Kind.FETCH, "primordia:galaxy/12/0", 1, 30, 6).withClues(List.of(Clue.orbit(1)));
        check("a job keeps its clues through a count", j.counted(1).clues().equals(j.clues()) && j.withBase(2).clues().equals(j.clues()));
        check("FETCH and SEEK are offered now", EmpireJob.Kind.FETCH.live && EmpireJob.Kind.SEEK.live);
        check("kinds are saved by id, and the new one has its own", EmpireJob.Kind.byId("seek").orElseThrow() == EmpireJob.Kind.SEEK);
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
