package dev.primordia.core.wild;

import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.PlanetCharacter.Ecology;
import dev.primordia.core.galaxy.PlanetCharacter.Grade;
import dev.primordia.core.galaxy.PlanetGarden;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.PlanetTraits;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.terrain.Dressing;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.core.wild.PlanetNatives.Native;
import dev.primordia.core.wild.PlanetNatives.Role;
import dev.primordia.core.wild.PlanetNatives.Size;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.core.wild.spawn.SpawnerRules;
import dev.primordia.core.wild.spawn.TimeOfDay;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Life in grades, the odd ecologies and the roaming giant (docs/generated-planets.md, "Life in grades"). Run with
 * {@code ./gradlew planetLifeTests}.
 */
public final class PlanetLifeTests {
    private static int passed, failed;

    public static void main(String[] args) {
        List<PlanetRecipe> living = new ArrayList<>();
        for (Star s : Galaxy.generate(42, 300).stars().stream().filter(s -> s.role() == Star.Role.NONE && s.turn() >= 0).sorted(Comparator.comparingInt(Star::turn)).limit(60).toList())
            for (PlanetRecipe r : StarPlanets.roll(s)) if (!r.life().isNone()) living.add(r);
        grades(living);
        ecologies(living);
        gardens(living);
        spawner();
        loop(living);
        System.out.println("Planet life: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static PlanetRecipe with(PlanetRecipe r, Grade g, Ecology e) {
        return r.withCharacter(r.character().withLife(g, r.character().giant(), e));
    }

    private static long count(List<Native> all, int home, Role role) {
        return all.stream().filter(n -> n.home() == home && n.role() == role).count();
    }

    private static void grades(List<PlanetRecipe> living) {
        boolean poor = true, rich = true, kept = true, perched = true, herds = true, told = true;
        int hunted = 0, perchers = 0;
        for (PlanetRecipe r : living) {
            List<Native> p = PlanetNatives.of(with(r, Grade.POOR, Ecology.PLAIN)), f = PlanetNatives.of(with(r, Grade.FAIR, Ecology.PLAIN)),
                    t = PlanetNatives.of(with(r, Grade.RICH, Ecology.PLAIN));
            for (int home : r.life().homes()) {
                if (home == PlanetNatives.SEA) continue;
                poor &= count(p, home, Role.PREY) == 1;
                rich &= count(t, home, Role.PREY) == 2 && count(t, home, Role.HUNTER) == 1 && count(t, home, Role.SCAVENGER) == 1;
                Set<Size> sizes = new HashSet<>();
                for (Native n : t) if (n.home() == home && n.role() == Role.PREY) sizes.add(n.size());
                rich &= sizes.equals(Set.of(Size.SMALL, Size.LARGE));
            }
            long hunters = p.stream().filter(n -> n.role() == Role.HUNTER).count();
            poor &= hunters <= 1 && p.stream().allMatch(n -> n.role() != Role.PREY || n.size() == Size.SMALL);
            hunted += (int) hunters;
            // What a fair planet has, a rich one has too, under the same names.
            for (Native n : f)
                kept &= t.stream().anyMatch(m -> m.id().equals(n.id()) && m.plan().equals(n.plan()) && m.home() == n.home() && m.role() == n.role());
            kept &= t.stream().map(Native::id).distinct().count() == t.size();
            boolean percher = t.stream().anyMatch(n -> n.role() == Role.PERCHER);
            perched &= percher == PlanetNatives.cliffs(r);
            if (percher) perchers++;
            for (Niche n : PlanetNatives.niches(with(r, Grade.POOR, Ecology.PLAIN), 0)) herds &= n.context() != Niche.Context.LAND || n.herdMax() <= 3;
            told &= r.life().species() == PlanetNatives.of(r).size();
        }
        check("a poor planet has one small plant eater a region and one hunter at most", poor);
        check("about half of them have the hunter: " + hunted + " of " + living.size(), hunted > living.size() * 0.35 && hunted < living.size() * 0.65);
        check("poor herds are twos and threes", herds);
        check("a rich region has a small and a large plant eater, a hunter and a scavenger", rich);
        check("a rich planet's species include a fair one's, unchanged", kept);
        check("something perches where there are cliffs, and only there: " + perchers, perched && perchers > 0);
        check("the recipe says how many species there really are", told);
        check("a longer survey pays more", SurveyRules.allSpeciesDna(3) == SurveyRules.ALL_SPECIES_DNA && SurveyRules.allSpeciesDna(12) == 120);
    }

    private static void ecologies(List<PlanetRecipe> living) {
        boolean swarm = true, garden = true, night = true, sea = true, falls = true, lines = true;
        Set<String> words = Set.of("life.poor", "life.rich", "life.swarm", "life.garden", "life.night", "life.sea", "life.giant");
        Set<Ecology> dealt = new HashSet<>();
        for (PlanetRecipe r : living) {
            dealt.add(PlanetNatives.ecology(r));
            List<Native> s = PlanetNatives.of(with(r, Grade.RICH, Ecology.SWARM));
            swarm &= s.size() == 1 && s.get(0).size() == Size.TINY;
            for (int region = 0; region <= r.script().regions().size(); region++) {
                List<Niche> n = PlanetNatives.niches(with(r, Grade.FAIR, Ecology.SWARM), region);
                swarm &= n.size() == 1 && n.get(0).herdMin() >= 20 && n.get(0).herdMax() <= 40;
                garden &= PlanetNatives.niches(with(r, Grade.FAIR, Ecology.GARDEN), region).isEmpty();
                for (Niche x : PlanetNatives.niches(with(r, Grade.FAIR, Ecology.NIGHT), region))
                    night &= x.times().equals(Set.of(TimeOfDay.DUSK, TimeOfDay.NIGHT)) && x.rhythm() == Niche.Rhythm.NOCTURNAL;
            }
            PlanetRecipe wet = with(r, Grade.FAIR, Ecology.SEA);
            if (r.life().homes().contains(PlanetNatives.SEA)) {
                List<Native> all = PlanetNatives.of(wet);
                sea &= all.size() == 4 && all.stream().allMatch(n -> n.role() == Role.SWIMMER) && all.stream().filter(n -> n.size() == Size.LARGE).count() == 1;
                sea &= PlanetNatives.on(wet, 0).isEmpty();
            } else falls &= PlanetNatives.ecology(wet) == Ecology.PLAIN && !PlanetNatives.of(wet).isEmpty();
            for (String part : String.join(",", PlanetTraits.lines(r)).split(",")) if (part.startsWith("life.")) lines &= words.contains(part);
        }
        check("a swarm is one tiny species in crowds, everywhere", swarm);
        check("a garden has no animals", garden);
        check("night creatures come out at dusk", night);
        check("a sea world has three swimmers and a large one, and bare land", sea);
        check("a sea world with no sea is a plain one", falls);
        check("every ecology is dealt: " + dealt, dealt.equals(Set.of(Ecology.values())));
        check("the orbit read only says what it has words for", lines);
    }

    private static void gardens(List<PlanetRecipe> living) {
        boolean grown = true, alone = true;
        int gardens = 0;
        for (PlanetRecipe r : living) {
            if (r.script().dressing() == null) continue;
            Set<String> plants = new HashSet<>();
            for (Dressing.Thing t : r.script().dressing().things()) plants.add(t.body());
            if (r.character().ecology() == Ecology.GARDEN) {
                gardens++;
                grown &= plants.contains(PlanetGarden.FLOWER) && plants.contains(PlanetGarden.BUSH) && r.life().species() == 0;
            } else alone &= !plants.contains(PlanetGarden.FLOWER) && !plants.contains(PlanetGarden.BUSH);
        }
        check("garden worlds grow the two plants, " + gardens, grown && gardens > 0);
        check("and nowhere else does", alone);
    }

    private static void spawner() {
        SpawnerRules.Config usual = SpawnerRules.Config.DEFAULT;
        boolean capped = true;
        for (Grade g : Grade.values()) for (Ecology e : Ecology.values()) {
            SpawnerRules.Config c = usual.on(g, e);
            int first = SpawnerRules.planetRoom(0, 0, c, usual);
            capped &= first <= usual.hardLimit() && first + SpawnerRules.planetRoom(first, 0, c, usual) <= usual.hardLimit() * SpawnerRules.PLANET_LIMIT;
        }
        check("two teams apart on a planet have half as many again as one, whatever its grade", capped);
        check("a full planet has no room", SpawnerRules.planetRoom(36, 0, usual.on(Grade.RICH, Ecology.PLAIN), usual) == 0);
        check("rich land holds more herds than fair, and fair more than poor", usual.on(Grade.RICH, Ecology.PLAIN).land() > usual.land()
                && usual.on(Grade.POOR, Ecology.PLAIN).land() < usual.land());
        check("a swarm fits in one area", PlanetNatives.SWARM_MOST <= usual.on(Grade.FAIR, Ecology.SWARM).hardLimit());
    }

    private static void loop(List<PlanetRecipe> living) {
        List<PlanetRecipe> giants = living.stream().filter(r -> PlanetNatives.giant(r).isPresent()).toList();
        check("some planets have a giant, " + giants.size() + " of " + living.size(), giants.size() > 3);
        boolean same = true, far = true, day = true, clear = true, round = true, inside = true, moves = true, eats = true, tracked = true;
        double shortest = 1e9, longest = 0;
        for (PlanetRecipe r : giants) {
            GiantLoop a = GiantLoop.of(r), b = GiantLoop.of(r);
            Native who = PlanetNatives.giant(r).orElseThrow();
            eats &= who.role() == Role.PREY && PlanetNatives.of(r).contains(who);
            for (long t = 0; t < GiantLoop.LAP; t += 997) {
                same &= a.at(a.along(t)).equals(b.at(b.along(t)));
                day &= Math.abs(a.along(t) - a.along(t + GiantLoop.LAP)) < 1e-6;
            }
            GiantLoop.Spot now = a.at(a.along(500)), next = a.at(a.along(501));
            moves &= Math.hypot(now.x() - next.x(), now.z() - next.z()) < 0.3 && a.ahead(a.along(500), a.along(600)) > 0;
            shortest = Math.min(shortest, a.length());
            longest = Math.max(longest, a.length());
            far &= a.length() >= GiantLoop.SHORTEST * 0.9 && a.length() <= GiantLoop.LONGEST * 1.5;
            for (double s = 0; s < a.length(); s += 3) {
                GiantLoop.Spot p = a.at(s);
                clear &= !a.held(p.x(), p.z(), 2);
                inside &= Math.max(Math.abs(p.x()), Math.abs(p.z())) < PlanetRecipe.EDGE;
            }
            GiantLoop.Spot first = a.at(0);
            int cx = (int) Math.floor(first.x()) >> 4, cz = (int) Math.floor(first.z()) >> 4;
            boolean print = false;
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) print |= !GiantLoop.tracks(r, cx + i, cz + j).isEmpty();
            tracked &= print;
            // Claims and a colony right on its way: it goes round, wherever they lie.
            List<GiantLoop.Held> put = new ArrayList<>();
            for (int k = 0; k < 6; k++) {
                GiantLoop.Spot p = a.at(a.length() * k / 6);
                put.add(new GiantLoop.Held((int) p.x(), (int) p.z(), k == 0 ? 48 : 12));
                put.add(new GiantLoop.Held((int) p.x() + 16, (int) p.z(), 12));
            }
            GiantLoop bent = GiantLoop.of(r, put);
            for (double s = 0; s < bent.length(); s++) {
                GiantLoop.Spot p = bent.at(s);
                round &= !bent.held(p.x(), p.z(), 2);
            }
        }
        check("the giant is one of the planet's own plant eaters", eats);
        check("everybody finds it in the same place", same);
        check("a lap is a day", day);
        check("it walks steadily on", moves);
        check("its way is " + (int) shortest + " to " + (int) longest + " blocks", far);
        check("its way keeps clear of pads, finds and people", clear);
        check("it goes round claims and colonies put on its way", round);
        check("and stays inside the planet's edge", inside);
        check("its tracks lie along its way", tracked);
        check("killed, it is back after ten dawns", GiantLoop.walks(-1, 5) && !GiantLoop.walks(5, 5) && !GiantLoop.walks(5, 14) && GiantLoop.walks(5, 15));
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
