package dev.primordia.core.galaxy.people;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetCharacter.Place;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.StarPlanets;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Runs without Minecraft: a planet's cities, their nations, trade, wars, and the way to space. */
public final class PlanetCityTests {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }

    private static final boolean[] NONE = new boolean[5];

    private static Cities nations(long seed, int cities, int nations) {
        List<Place> at = new ArrayList<>();
        for (int i = 0; i < cities; i++) at.add(new Place(i * 320 - 600, (i % 2) * 90, i, 42, i * nations / cities));
        return CityRules.found("primordia:galaxy/s1/0", seed, at);
    }

    private static List<CitySim.Event> of(List<CitySim.Event> all, CitySim.Event.Kind k) {
        return all.stream().filter(e -> e.kind() == k).toList();
    }

    public static void main(String[] args) {
        founding();
        memories();
        vents();
        trade();
        assaults();
        wars();
        unwatched();
        space();
        catchUp();
        mended();
        roads();
        looks();
        monoliths();
        youngEmpires();
        System.out.println("Planet city tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void founding() {
        for (long seed = 0; seed < 60; seed++) {
            Cities three = nations(seed, 5, 3), two = nations(seed, 3, 2), one = nations(seed, 1, 1);
            Set<Cities.State> ties = new HashSet<>();
            three.pacts().forEach(p -> ties.add(p.state()));
            check("three nations have a war and a trade " + seed, three.pacts().size() == 3 && ties.contains(Cities.State.WAR) && ties.contains(Cities.State.TRADE));
            check("two nations are at war " + seed, two.pacts().size() == 1 && two.atWar());
            check("one city is at peace and has won nothing " + seed, one.pacts().isEmpty() && one.victor().isEmpty() && !one.atWar());
            check("the same planet is the same " + seed, three.equals(nations(seed, 5, 3)));
            check("names differ " + seed, three.cities().stream().map(City::name).distinct().count() == 5);
            check("colours and traits differ " + seed, three.nations().stream().map(Cities.Nation::colour).distinct().count() == 3
                    && three.nations().stream().map(Cities.Nation::trait).distinct().count() == 3);
            for (int n = 0; n < 3; n++) {
                int nation = n;
                check("each nation has one capital " + seed, three.cities().stream().filter(c -> c.nation() == nation && c.size() == CitySize.CITY).count() == 1);
            }
        }
        Cities gap = CityRules.found("p", 4, List.of(new Place(0, 0, 0, 42, 0), new Place(400, 0, 0, 42, 2)));
        check("a nation with no place left is not counted", gap.nations().size() == 2 && gap.cities().get(1).nation() == 1);
    }

    private static void memories() {
        City c = nations(1, 1, 1).cities().get(0);
        City met = c.remember("a", PeopleMemory.FROM_SKY, 5);
        check("mood is a team's", met.mood("a") == 10 && met.mood("b") == 0);
        check("one of a kind a day", met.remember("a", PeopleMemory.FROM_SKY, 5).mood("a") == 10);
        City many = c;
        for (int d = 0; d < 100; d++) many = many.remember("a", PeopleMemory.PANICKED, d);
        check("frights add up only so far", many.mood("a") == -30);
        check("a stranger draws a crowd", CityRules.welcome(c, RivalTrait.MERCHANT, "a", 5) == CityRules.Welcome.CROWD);
        check("but not of hermits", CityRules.welcome(c, RivalTrait.HERMIT, "a", 5) == CityRules.Welcome.INDOORS);
        check("until they know it", CityRules.welcome(met, RivalTrait.HERMIT, "a", 5) == CityRules.Welcome.CROWD);
        City hurt = met.remember("a", PeopleMemory.CITY_HARMED, 7);
        check("harm is answered by guns", CityRules.welcome(hurt, RivalTrait.MERCHANT, "a", 9) == CityRules.Welcome.GUNS);
        check("for three dawns, then they hide", CityRules.welcome(hurt, RivalTrait.MERCHANT, "a", 10) == CityRules.Welcome.INDOORS);
        check("and only that team", CityRules.welcome(hurt, RivalTrait.MERCHANT, "b", 9) == CityRules.Welcome.CROWD);
        PlanetPeople p = new PlanetPeople("p", 5, 7, List.of(), List.of()).withCities(nations(1, 1, 1).withCities(List.of(hurt)));
        City later = PeopleMood.fade(p, Set.of("a"), 8).cities().orElseThrow().cities().get(0);
        check("what it remembers fades", later.mood("a") == hurt.mood("a") + 1);
        City joined = PeopleMood.rekey(p, "a", "town").cities().orElseThrow().cities().get(0);
        check("and follows a player into a town", joined.mood("town") == hurt.mood("a") && joined.memories().size() == 1);
        City scared = c.remember("a", PeopleMemory.PANICKED, 7);
        check("a fright is not harm", CityRules.welcome(scared, RivalTrait.MERCHANT, "a", 7) == CityRules.Welcome.INDOORS);
        check("held ground is its plan and a ring", CityRules.held(c, c.x() + 60, c.z() - 60) && !CityRules.held(c, c.x() + 90, c.z()));
    }

    private static void vents() {
        Cities all = nations(3, 3, 2);
        City a = all.cities().get(0), b = all.cities().get(1);
        int[] got = CityRules.vents(all, List.of(new int[]{a.x() + 150, a.z()}, new int[]{b.x() - 100, b.z()}, new int[]{5000, 0}));
        check("each vent is one city's, the nearest first: " + java.util.Arrays.toString(got), got[1] == 1 && got[0] == 0 && got[2] == -1);
    }

    private static void trade() {
        Cities all = nations(2, 5, 3).withPacts(List.of(new Cities.Pact(0, 1, Cities.State.TRADE), new Cities.Pact(0, 2, Cities.State.PEACE), new Cities.Pact(1, 2, Cities.State.PEACE)));
        List<int[]> carts = CitySim.carts(all);
        check("one cart line for a trade", carts.size() == 1 && all.cities().get(carts.get(0)[0]).nation() == 0 && all.cities().get(carts.get(0)[1]).nation() == 1);
        CitySim.Result r = CitySim.dawn(all, 9, 1, new boolean[]{false, false, false, false, true}, true, true);
        int from = carts.get(0)[0];
        check("work and trade pay", r.cities().cities().get(from).wealth() == all.cities().get(from).wealth() + CitySim.WORK + CitySim.TRADE);
        check("a vent pays", r.cities().cities().get(4).wealth() == all.cities().get(4).wealth() + CitySim.WORK + CitySim.SPICE);
        check("a dawn is the same twice", r.equals(CitySim.dawn(all, 9, 1, new boolean[]{false, false, false, false, true}, true, true)));
        City worn = all.cities().get(0).with(50, 2, 1, 10);
        City mended = CitySim.dawn(all.city(0, c -> worn), 9, 1, NONE, false, true).cities().cities().get(0);
        check("a city mends, watched or not", mended.garrison() == 3 && mended.engines() == 2 && mended.wall() == 20);
    }

    private static void assaults() {
        Cities all = nations(5, 3, 2);
        City from = all.cities().get(0), to = all.cities().stream().filter(c -> c.nation() == 1).findFirst().orElseThrow();
        Cities.March m = new Cities.March(from.index(), to.index(), 0, 4, 1);
        CitySim.Result held = CitySim.settle(all.withMarches(List.of(m)), m, false);
        City after = held.cities().cities().get(to.index());
        check("beaten off, it is worn down", after.nation() == 1 && after.garrison() < to.garrison() && after.wall() < to.wall() && held.cities().marches().isEmpty());
        CitySim.Result fell = CitySim.settle(all.withMarches(List.of(m)), m, true);
        City taken = fell.cities().cities().get(to.index());
        check("a city that falls changes nation and stays", taken.nation() == 0 && taken.name().equals(to.name()) && taken.size() == to.size() && taken.garrison() == 4);
        check("one march can end it", fell.cities().standing().size() == 1 && fell.cities().united() == 0 && fell.cities().victor().orElseThrow().index() == 0
                && of(fell.events(), CitySim.Event.Kind.UNITED).size() == 1);
        Cities peace = all.withState(0, 1, Cities.State.PEACE);
        check("a party goes home when peace comes", CitySim.settle(peace, m, new java.util.SplittableRandom(1)).cities().equals(peace));
    }

    private static void wars() {
        int united = 0;
        List<Long> took = new ArrayList<>();
        for (long seed = 0; seed < 40; seed++) {
            Cities all = nations(seed, 5, 3);
            int n = all.cities().size();
            long day = 0;
            for (; day < 400 && all.united() < 0; day++) {
                CitySim.Result r = CitySim.dawn(all, seed, day, NONE, true, true);
                all = r.cities();
                if (all.cities().size() != n || !all.cities().stream().map(City::name).toList().equals(nations(seed, 5, 3).cities().stream().map(City::name).toList())) {
                    check("no city is ever destroyed " + seed, false);
                    break;
                }
                for (Cities.March m : all.marches()) check("a party is three to five, against an enemy", m.vehicles() >= 3 && m.vehicles() <= 5
                        && all.state(m.nation(), all.cities().get(m.to()).nation()) == Cities.State.WAR);
            }
            if (all.united() >= 0) united++;
            took.add(day);
        }
        check("nearly every planet comes to one nation in time: " + united + " of 40", united >= 36);
        took.sort(null);
        check("not in a day or two, nor never: " + took, took.get(4) >= 12 && took.get(20) <= 90);
    }

    private static void unwatched() {
        for (long seed = 0; seed < 20; seed++) {
            Cities all = nations(seed, 4, 2);
            for (long day = 0; day < 30; day++) {
                CitySim.Result r = CitySim.dawn(all, seed, day, NONE, false, true);
                check("nothing falls or marches with nobody there", r.cities().marches().isEmpty() && r.cities().calm() == all.calm()
                        && of(r.events(), CitySim.Event.Kind.FELL).isEmpty() && r.cities().cities().stream().allMatch(c -> c.nation() == nations(0, 4, 2).cities().get(c.index()).nation()));
                all = r.cities();
            }
        }
        // A party on the road when everyone left arrives only once somebody is back.
        Cities all = nations(5, 3, 2);
        Cities.March m = new Cities.March(0, 2, 0, 5, 1);
        check("a party waits", CitySim.dawn(all.withMarches(List.of(m)), 1, 2, NONE, false, true).cities().marches().equals(List.of(m)));
    }

    private static void space() {
        Cities one = nations(6, 3, 2);
        for (City c : one.cities()) if (c.nation() != 0) one = CitySim.settle(one, new Cities.March(0, c.index(), 0, 5, 0), true).cities();
        check("one nation", one.united() == 0);
        Cities quiet = one;
        int program = -1, space = -1;
        for (int d = 1; d <= 60; d++) {
            CitySim.Result r = CitySim.dawn(one, 6, d, NONE, true, true);
            one = r.cities();
            if (!of(r.events(), CitySim.Event.Kind.PROGRAM).isEmpty()) program = d;
            if (!of(r.events(), CitySim.Event.Kind.SPACE).isEmpty()) { check("space comes once", space < 0); space = d; }
            quiet = CitySim.dawn(quiet, 6, d, NONE, d % 2 == 0, true).cities();
        }
        check("a tower after 20 dawns, an empire 20 later: " + program + ", " + space, program == 20 && space == 40);
        check("only dawns somebody was there count: " + quiet.program(), quiet.program().stage() == Cities.Stage.BUILDING && quiet.program().dawns() == 10);
        Cities off = nations(6, 3, 2);
        for (City c : off.cities()) if (c.nation() != 0) off = CitySim.settle(off, new Cities.March(0, c.index(), 0, 5, 0), true).cities();
        for (int d = 1; d <= 60; d++) off = CitySim.dawn(off, 6, d, NONE, true, false).cities();
        check("a server can keep them home", off.program().equals(Cities.Program.NONE));
        Cities city = nations(6, 1, 1);
        for (int d = 1; d <= 60; d++) city = CitySim.dawn(city, 6, d, NONE, true, true).cities();
        check("a lone city stays as it is", city.program().equals(Cities.Program.NONE));
        city = city.withProgram(new Cities.Program(Cities.Stage.BUILDING, 0));
        for (int d = 1; d <= 20; d++) city = CitySim.dawn(city, 6, d, NONE, true, false).cities();
        check("until something starts it", city.program().stage() == Cities.Stage.SPACE);
        check("with no wealth past the most", city.cities().get(0).wealth() == CityRules.MOST_WEALTH);
    }

    private static void catchUp() {
        PlanetPeople p = new PlanetPeople("p", 5, -1, List.of(), List.of()).withCities(nations(5, 4, 2));
        PlanetPeople first = CitySim.catchUp(p, 100, NONE, true, Set.of()).people();
        check("a planet's first day is only noted", first.day() == 100 && first.cities().equals(p.cities()));
        check("the same day passes once", CitySim.catchUp(first, 100, NONE, true, Set.of()).people().equals(first));
        int before = first.cities().orElseThrow().cities().get(0).wealth();
        PlanetPeople late = CitySim.catchUp(first, 500, NONE, true, Set.of()).people();
        int earned = late.cities().orElseThrow().cities().get(0).wealth() - before;
        check("a long time away is a few dawns: " + earned, late.day() == 500 && earned <= PeopleRules.CATCH_UP * (CitySim.WORK + CitySim.TRADE));
        check("and only today's was watched", late.cities().orElseThrow().calm() <= first.cities().orElseThrow().calm() + 1);
    }

    private static void mended() {
        Cities all = nations(5, 5, 3);
        check("a whole save is left alone", all.mended() == all);
        List<City> four = new ArrayList<>(all.cities());
        City lost = four.remove(1), next = four.get(1);
        Cities back = all.withCities(four).mended();
        check("one city lost, the rest stand", back.cities().size() == 4 && back.cities().get(1).name().equals(next.name()) && back.cities().get(1).index() == 1
                && back.cities().get(1).nation() == next.nation() && back.cities().stream().noneMatch(c -> c.name().equals(lost.name())));
        List<Cities.Nation> two = all.nations().subList(1, 3);
        Cities fewer = new Cities(all.cities(), two, all.pacts(), all.marches(), 0, -1, Cities.Program.NONE).mended();
        check("a nation lost takes its cities and ties", fewer.nations().size() == 2 && fewer.pacts().size() == 1 && fewer.cities().size() == all.cities().stream().filter(c -> c.nation() != 0).count()
                && fewer.cities().stream().allMatch(c -> c.nation() < 2) && fewer.mended() == fewer);
    }

    private static void roads() {
        for (long seed = 0; seed < 20; seed++) {
            Cities all = nations(seed, 4, 2);
            City a = all.cities().get(0), b = all.cities().get(1);
            check("no cart by night", CityRoads.cart(a, b, 500) == null && CityRoads.cart(a, b, 12_000) == null && CityRoads.cart(a, b, 24_500) == null);
            CityRoads.Spot last = null;
            for (int t = CityRoads.LEAVES; t < CityRoads.ARRIVES; t += 100) {
                CityRoads.Spot s = CityRoads.cart(a, b, t);
                check("a cart is outside both walls", outside(a, s) >= 5 && outside(b, s) >= 5);
                check("and never jumps", last == null || Math.hypot(s.x() - last.x(), s.z() - last.z()) < 5);
                last = s;
            }
            check("it gets there", outside(b, last) < 12);
            CityRoads.Spot camp = CityRoads.march(a, b, 18_000);
            check("a party camps out of bowshot", outside(b, camp) > 50 && outside(b, camp) < 60 && CityRoads.assaults(18_000) && !CityRoads.assaults(6_000));
            check("and is gone by dawn", CityRoads.march(a, b, 23_500) == null && !CityRoads.assaults(23_500));
            int[] gate = CityRoads.gate(a, b);
            check("its gate faces where it came from", gate[0] == -1 && gate[1] == 0);
        }
    }

    private static double outside(City c, CityRoads.Spot s) {
        return Math.max(Math.abs(s.x() - c.x() - 0.5), Math.abs(s.z() - c.z() - 0.5)) - dev.primordia.core.civ.CityGrid.WALL;
    }

    /** Cities of real planets, as the game would lay them. */
    private static void looks() {
        int lone = 0, many = 0;
        for (var s : dev.primordia.core.galaxy.Galaxy.generate(42, 300).stars().stream().filter(x -> x.turn() >= 0).toList()) {
            if (lone >= 4 && many >= 4) break;
            for (PlanetRecipe r : StarPlanets.roll(s)) {
                boolean one = r.character().tech() == PlanetCharacter.Tech.CITY, more = r.character().tech() == PlanetCharacter.Tech.NATIONS;
                if (!(one && lone < 4 || more && many < 4)) continue;
                Cities all = CityRules.found(r).orElseThrow();
                check("one city, or several of two or three nations", one ? all.cities().size() == 1 : all.cities().size() >= 2 && all.nations().size() >= 2 && all.nations().size() <= 3);
                for (City a : all.cities()) for (City b : all.cities())
                    check("cities don't touch", a == b || Math.max(Math.abs(a.x() - b.x()), Math.abs(a.z() - b.z())) > CityRules.held(a) + CityRules.held(b));
                City c = all.cities().get(0);
                var plan = CityLook.plan(all, c, r, 7);
                int[] n = new int[2];
                plan.forEach((x, y, z, b) -> {
                    n[0]++;
                    if (b.startsWith("grass_block")) n[1]++;
                });
                check("a whole city, on the planet's own ground: " + n[0] + ", " + n[1], n[0] > 5_000 && (n[1] == 0 || CampKit.ground(r, c.x(), c.z()).endsWith("grass_block")));
                if (one) lone++;
                else many++;
            }
        }
        check("seen both kinds: " + lone + ", " + many, lone == 4 && many == 4);
        int last = 0;
        for (int d = 0; d < CityRules.TO_SPACE; d++) {
            int now = CityLook.tower(d, false, "red").size();
            check("the tower only grows", now >= last);
            last = now;
        }
        check("and is done with its ship", CityLook.tower(CityRules.TO_SPACE, true, "red").size() > last);
    }

    private static final String US = "town:us", THEM = "town:them";

    private static PlanetPeople tribe() {
        List<Camp> camps = List.of(PlanetPeopleTests.camp(0, 8, 12, 20), PlanetPeopleTests.camp(1, 8, 12, 20));
        return new PlanetPeople("primordia:galaxy/7/1", 99, 0, camps, List.of(new PlanetPeople.Bond(0, 1, PlanetPeople.Tie.FEUD)));
    }

    /** Dawns until something happened, or -1. */
    private static int until(PlanetPeople[] p, java.util.function.Predicate<PlanetPeople> done, boolean teamHere, boolean space) {
        for (int d = 1; d <= 60; d++) {
            PlanetPeople now = teamHere ? UpliftRules.dawn(p[0]).people() : p[0];
            // Only a Monolith's own work is under test, so the camps' days are left out.
            now = now.cities().isPresent() ? CitySim.catchUp(now, now.day() + 1, NONE, space, Set.of(US), teamHere ? UpliftRules.HASTE : 0).people() : now.withDay(now.day() + 1);
            p[0] = now;
            if (done.test(now)) return d;
        }
        return -1;
    }

    private static boolean inSpace(PlanetPeople p) {
        return p.cities().filter(c -> c.program().stage() == Cities.Stage.SPACE).isPresent();
    }

    private static void monoliths() {
        PlanetPeople t = tribe();
        Camp c = t.camps().get(0);
        check("no people near", refused(t, c.x() + 5000, c.z(), false).equals(java.util.Optional.of(UpliftRules.No.NOBODY)));
        check("one each", refused(t, c.x() + 5, c.z(), true).equals(java.util.Optional.of(UpliftRules.No.ONE_EACH)));
        check("by a camp", refused(t, c.x() + UpliftRules.REACH, c.z(), false).isEmpty() && refused(t, c.x() - UpliftRules.REACH - 1, c.z(), false).isPresent());
        PlanetPeople on = UpliftRules.start(t, US, c.x() + 5, 70, c.z(), 3);
        check("it is at work, and they remember who", on.uplift().rising() && on.uplift().camp() == 0 && on.camps().stream().allMatch(x -> x.memories().getOrDefault(US, java.util.Map.of()).containsKey(PeopleMemory.UPLIFTED)));
        check("one to a planet", refused(on, c.x() + 5, c.z(), false).equals(java.util.Optional.of(UpliftRules.No.TAKEN)));

        PlanetPeople[] p = {on};
        check("nothing moves while its team is away", until(p, x -> x.cities().isPresent(), false, true) == -1);
        p[0] = on;
        check("a village after two dawns", until(p, x -> x.cities().isPresent(), true, true) == UpliftRules.STEP);
        City v = p[0].cities().orElseThrow().cities().get(0);
        check("where the camp was, in its name, with its memories", v.x() == c.x() && v.z() == c.z() && v.name().equals(c.name()) && v.size() == CitySize.VILLAGE && v.remembers(US, PeopleMemory.UPLIFTED));
        check("and the camp is no camp now, nor in a feud", p[0].grown(0) && !p[0].grown(1) && p[0].tie(0, 1) != PlanetPeople.Tie.FEUD);
        PlanetPeople village = p[0];
        check("a town two later", until(p, x -> x.cities().orElseThrow().cities().get(0).size() == CitySize.TOWN, true, true) == UpliftRules.STEP);
        check("a city two later, its tower begun", until(p, x -> x.cities().orElseThrow().cities().get(0).size() == CitySize.CITY, true, true) == UpliftRules.STEP
                && p[0].cities().orElseThrow().program().stage() == Cities.Stage.BUILDING);
        p[0] = on;
        int all = until(p, PlanetCityTests::inSpace, true, false);
        check("a camp reaches space in the days the Journal says, whatever the server's option: " + all, all == UpliftRules.dawns(true) || all == UpliftRules.dawns(true) - 1);

        // Taken up again: they stay what they are, and another may begin where it left off.
        PlanetPeople left = UpliftRules.stop(village);
        check("taken up, the village stays", !left.uplift().rising() && left.cities().equals(village.cities()) && left.grown(0));
        check("and another may go on from there", refused(left, v.x() + 30, v.z(), false).isEmpty());
        p[0] = UpliftRules.start(left, THEM, v.x() + 30, 70, v.z(), 9);
        check("as far as space", p[0].uplift().team().equals(THEM) && until(p, PlanetCityTests::inSpace, true, true) > 0);

        // A town that never comes back doesn't hold the planet still for good.
        PlanetPeople alone = UpliftRules.start(world(), US, 0, 70, 0, 0);
        for (int d = 1; d < UpliftRules.LAPSE; d++) alone = lived(alone, d, false);
        check("at work still after nine dawns with only others there", alone.uplift().rising() && alone.uplift().away() == UpliftRules.LAPSE - 1);
        PlanetPeople back = lived(alone, UpliftRules.LAPSE, true);
        check("one with its town there starts the count again", back.uplift().rising() && back.uplift().away() == 0 && lived(back, UpliftRules.LAPSE + 1, false).uplift().rising());
        UpliftRules.Lived last = UpliftRules.live(alone, UpliftRules.LAPSE, new PeopleSim.World(List.of(), Set.of(THEM), List.of()), NONE, true, false);
        PlanetPeople gone = last.people();
        check("the tenth ends it, and its town is to be told", last.raised().equals(List.of(UpliftRules.Event.LAPSED)) && !gone.uplift().rising() && gone.uplift().none() && gone.uplift().lapsed().equals(US));
        check("the block stands until somebody takes it", gone.uplift().stands(0, 70, 0) && !UpliftRules.taken(gone).uplift().stands(0, 70, 0));
        check("another town may begin", refused(gone, 0, 0, false).isEmpty() && UpliftRules.start(gone, THEM, 0, 70, 0, 20).uplift().lapsed().equals(US));
        int stage = gone.cities().orElseThrow().program().dawns();
        check("and the planet moves again", lived(gone, UpliftRules.LAPSE + 1, false).cities().orElseThrow().program().dawns() == stage + 1);

        // A camp another team is Liked at.
        PlanetPeople liked = t.camp(0, x -> x);
        for (int d = 1; d <= 3; d++) liked = PeopleMood.remember(liked, 0, THEM, PeopleMemory.NEED_MET, 1, d).people();
        check("not a camp another town is Liked at", refused(liked, c.x() + 5, c.z(), false).equals(java.util.Optional.of(UpliftRules.No.BEFRIENDED)));
        check("unless the two are at war", UpliftRules.refusal(liked, c.x() + 5, c.z(), false, US, (x, y) -> true).isEmpty());
        check("its own friends may", UpliftRules.refusal(liked, c.x() + 5, c.z(), false, THEM, (x, y) -> false).isEmpty());

        // By a city: the wars stop and the tower begins at once.
        PlanetPeople world = new PlanetPeople("primordia:galaxy/9/0", 5, 0, List.of(), List.of()).withCities(nations(5, 3, 2));
        City small = world.cities().orElseThrow().cities().stream().filter(x -> x.size() == CitySize.TOWN).findFirst().orElse(world.cities().orElseThrow().cities().get(0));
        p[0] = UpliftRules.start(world, US, small.x() + 50, 70, small.z(), 1);
        Cities up = p[0].cities().orElseThrow();
        check("wars stop", world.cities().orElseThrow().atWar() && !up.atWar() && up.program().stage() == Cities.Stage.BUILDING);
        check("the city it stands by is the one that goes", UpliftRules.launches(p[0]).index() == small.index());
        int days = until(p, PlanetCityTests::inSpace, true, true);
        check("seven dawns from a city: " + days, days == UpliftRules.dawns(false));
        check("and the wars never came back", !p[0].cities().orElseThrow().atWar());
        check("the days the Journal gives", UpliftRules.dawns(true) == 13 && UpliftRules.dawns(false) == 7);
    }

    private static PlanetPeople world() {
        return new PlanetPeople("primordia:galaxy/9/0", 5, 0, List.of(), List.of()).withCities(CityRules.found("primordia:galaxy/9/0", 5, List.of(new Place(0, 0, 0, 42, 0))));
    }

    private static PlanetPeople lived(PlanetPeople p, long day, boolean teamHere) {
        return UpliftRules.live(p, day, new PeopleSim.World(List.of(), Set.of(teamHere ? US : THEM), List.of()), NONE, true, teamHere).people();
    }

    private static java.util.Optional<UpliftRules.No> refused(PlanetPeople p, int x, int z, boolean elsewhere) {
        return UpliftRules.refusal(p, x, z, elsewhere, US, (a, b) -> false);
    }

    private static void youngEmpires() {
        var g = dev.primordia.core.galaxy.Galaxy.generate(42, 300);
        var star = g.stars().stream().filter(s -> dev.primordia.core.galaxy.EmpireGen.holdable(g, s) && !s.planets().isEmpty()).findFirst().orElseThrow();
        int at = star.address();
        check("home is their own star", dev.primordia.core.galaxy.YoungEmpire.home(g, at, Set.of()).equals(java.util.Optional.of(at)));
        int next = dev.primordia.core.galaxy.YoungEmpire.home(g, at, Set.of(at)).orElseThrow();
        check("or the nearest free one", next != at && dev.primordia.core.galaxy.EmpireGen.holdable(g, g.stars().get(next)));
        Set<Integer> every = new HashSet<>();
        g.stars().forEach(s -> every.add(s.address()));
        check("or none", dev.primordia.core.galaxy.YoungEmpire.home(g, at, every).isEmpty());
        int near = dev.primordia.core.galaxy.YoungEmpire.home(g, g.home().address(), Set.of()).orElseThrow();
        check("never the home star", near != g.home().address());
        var a = dev.primordia.core.galaxy.YoungEmpire.of("primordia:galaxy/9/0", 5, "Oruvi", RivalTrait.BUILDER, 0xFF0000, at, US, 4, Set.of());
        check("its id is a side's", dev.primordia.core.voyage.Empire.idOf(dev.primordia.core.voyage.Empire.side(a.id())).equals(a.id()) && dev.primordia.core.galaxy.YoungEmpire.is(a.id()));
        check("named after its city", a.name().startsWith("the Oruvi "));
        check("never by a name that is taken", !dev.primordia.core.galaxy.YoungEmpire.of("primordia:galaxy/9/0", 5, "Oruvi", RivalTrait.BUILDER, 0, at, US, 4, Set.of(a.name())).name().equals(a.name()));
        check("one star to begin with", a.realm().stars().equals(List.of(at)) && a.realm().home() == at);
    }
}
