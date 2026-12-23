package dev.primordia.core.galaxy.people;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.galaxy.PlanetCharacter.Place;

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
        City met = c.remember("a", new Memory(Memory.FROM_SKY, CityRules.FROM_SKY, 5));
        check("mood is a team's", met.mood("a") == 10 && met.mood("b") == 0);
        check("one of a kind a day", met.remember("a", new Memory(Memory.FROM_SKY, 10, 5)).mood("a") == 10);
        City many = c;
        for (int d = 0; d < 100; d++) many = many.remember("a", new Memory(CityRules.PANIC, CityRules.PANICKED, d));
        check("it remembers so many", many.memories().get("a").size() == CityRules.REMEMBERED);
        check("a stranger draws a crowd", CityRules.welcome(c, RivalTrait.MERCHANT, "a", 5) == CityRules.Welcome.CROWD);
        check("but not of hermits", CityRules.welcome(c, RivalTrait.HERMIT, "a", 5) == CityRules.Welcome.INDOORS);
        check("until they know it", CityRules.welcome(met, RivalTrait.HERMIT, "a", 5) == CityRules.Welcome.CROWD);
        City hurt = met.remember("a", new Memory(CityRules.HARM, CityRules.HARMED, 7));
        check("harm is answered by guns", CityRules.welcome(hurt, RivalTrait.MERCHANT, "a", 9) == CityRules.Welcome.GUNS);
        check("for three dawns, then they hide", CityRules.welcome(hurt, RivalTrait.MERCHANT, "a", 10) == CityRules.Welcome.INDOORS);
        check("and only that team", CityRules.welcome(hurt, RivalTrait.MERCHANT, "b", 9) == CityRules.Welcome.CROWD);
        City scared = c.remember("a", new Memory(CityRules.PANIC, CityRules.PANICKED, 7));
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
}
