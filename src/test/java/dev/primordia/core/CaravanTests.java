package dev.primordia.core;

import dev.primordia.core.civ.roam.CaravanRules;
import dev.primordia.core.civ.roam.CaravanRules.Cargo;
import dev.primordia.core.civ.roam.CaravanRules.Norm;
import dev.primordia.core.civ.roam.CaravanRules.Shelf;
import dev.primordia.core.civ.roam.CaravanRules.Stop;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Caravans that choose their road (docs/roaming-parties.md). Run with the other Civilization rule tests. */
final class CaravanTests {
    private CaravanTests() {}

    private static final UUID NEAR = new UUID(0, 1), RICH = new UUID(0, 2), FAR = new UUID(0, 3), HOME = new UUID(0, 4);
    private static final Map<String, Norm> NORMS = Map.of("tools", new Norm(1, 0.5), "wool", new Norm(1, 0.3), "salt", new Norm(1, 0.3));

    private static void check(String name, boolean ok) {
        CivTests.check("caravans: " + name, ok);
    }

    static void run() {
        example();
        choices();
        trade();
    }

    private static Shelf at(double price) {
        return new Shelf(price, 100, 1000, 300);
    }

    private static Stop stop(UUID id, double gaps, double tools, double... cheap) {
        Map<String, Shelf> s = new HashMap<>();
        s.put("tools", at(tools));
        for (int i = 0; i < cheap.length; i++) s.put(i == 0 ? "wool" : "salt", at(cheap[i]));
        return new Stop(id, gaps * CaravanRules.GAP, id == HOME, 0, false, s);
    }

    private static void scores(String when, Cargo c, List<Stop> stops, double away, UUID first, double... want) {
        for (int i = 0; i < want.length; i++) {
            double got = CaravanRules.worth(c, stops.get(i), NORMS, away);
            check(when + ", town " + i + " is worth " + want[i] + ": " + got, Math.abs(got - want[i]) <= 1.5);
        }
        check(when + ", it goes to the best", CaravanRules.next(c, stops, NORMS, away).orElseThrow().id().equals(first));
    }

    /** Bannerlord's own sums, worked out by hand from its rules (bannerlord-rules/1b-caravans-exact.md in the project's files). */
    private static void example() {
        Cargo half = new Cargo(Map.of("tools", 20), 5_000, 10_000, 40);
        List<Stop> stops = List.of(stop(NEAR, 1, 1.2, 0.5), stop(RICH, 2, 1.6), stop(FAR, 4, 2.5), stop(HOME, 2.5, 1, 0.5, 0.5));
        scores("two days out", half, stops, 2, FAR, 627, 749, 770, 46);
        scores("ten days out", half, stops, 10, RICH, 627, 697);
        check("ten days out, home is worth 81", Math.abs(CaravanRules.worth(half, stops.get(3), NORMS, 10) - 81) <= 1.5);
        check("ten days out, the far town is too far", CaravanRules.counts(4 * CaravanRules.GAP, 10) > CaravanRules.VERY_FAR);
        Cargo empty = new Cargo(Map.of(), 5_000, 10_000, 40);
        scores("empty", empty, List.of(stops.get(0), stops.get(1), stop(FAR, 4, 1, 0.3, 0.3), stops.get(3)), 2, FAR, 145, 0, 201, 112);
        double[] gaps = {1, 2, 3, 4, 4.5}, count = {1, 2.1, 3.4, 5, 5.9};
        for (int i = 0; i < gaps.length; i++)
            check(gaps[i] + " gaps count as " + count[i], Math.abs(CaravanRules.counts(gaps[i] * CaravanRules.GAP, 0) / CaravanRules.GAP - count[i]) < 0.06);
    }

    private static void choices() {
        Cargo c = new Cargo(Map.of("tools", 6), 1_000, CaravanRules.START, CaravanRules.ROOM);
        Cargo little = new Cargo(Map.of("tools", 1), 1_000, CaravanRules.START, CaravanRules.ROOM);
        check("nothing pays anywhere, so it goes home", CaravanRules.next(little, List.of(stop(NEAR, 1, 1), stop(HOME, 3, 1)), NORMS, 1).orElseThrow().id().equals(HOME));
        check("nowhere to go, so it stays", CaravanRules.next(c, List.of(), NORMS, 1).isEmpty());
        check("the only market is very far off, and it goes", CaravanRules.next(little, List.of(stop(NEAR, 1, 1), stop(FAR, 9, 3)), NORMS, 1).orElseThrow().id().equals(FAR));
        Stop plain = stop(NEAR, 1, 2), pact = new Stop(RICH, plain.days(), false, 100, true, plain.shelves());
        check("a trade agreement doubles a city's worth, and safety adds a twentieth", Math.abs(CaravanRules.worth(c, pact, NORMS, 1) / CaravanRules.worth(c, plain, NORMS, 1) - 2.1) < 1e-6);
        check("home pulls harder every day", CaravanRules.worth(c, stop(HOME, 2, 1.5), NORMS, 20) > 2 * CaravanRules.worth(c, stop(HOME, 2, 1.5), NORMS, 2));
        Map<String, Norm> n = CaravanRules.norms(List.of(Map.of("tools", at(1)), Map.of("tools", at(3), "wool", at(2))));
        check("the average is over the cities that deal in it", n.get("tools").equals(new Norm(2, 1)) && n.get("wool").equals(new Norm(2, 2)));
    }

    private static void trade() {
        check("a player's caravan costs what it sets out with, and has more guards than a city's", CaravanRules.price(false) == 3_000 && CaravanRules.price(true) == 4_500
                && CaravanRules.guards(2, false) == 9 && CaravanRules.guards(2, true) == 15 && CaravanRules.room(true) == 20 && CaravanRules.room(false) == CaravanRules.ROOM);
        check("its owner gets a tenth of what it has over 2,000, and its guards are paid", CaravanRules.morning(3_000, 12, true).equals(new CaravanRules.Morning(100, 0, 2_888)));
        check("under 1,000 its owner fills it up", CaravanRules.morning(1_000, 12, true).equals(new CaravanRules.Morning(0, 12, 988)) && CaravanRules.morning(5, 12, true).equals(new CaravanRules.Morning(0, 1_000, 0)));
        check("but not while they are away", CaravanRules.morning(5, 12, false).asks() == 0 && CaravanRules.morning(3_000, 12, false).pays() == 100);
        check("their own money coming back isn't earned", CaravanRules.earned(4_500, 4_500, 250) == 0 && CaravanRules.earned(3_060, 3_000, 106) == 60 && CaravanRules.earned(4_000, 3_000, 200) == 200);
        check("a village's caravan has 5 guards, a great city's 9", CaravanRules.guards(1) == 5 && CaravanRules.guards(5) == 9);
        check("its owner takes a fifth of what it made each day", CaravanRules.pays(3_000) == 200 && CaravanRules.pays(1_500) == 0);
        double hours = 0;
        for (int i = 0; i < 1000; i++) hours += CaravanRules.stay((i + 0.5) / 1000) / 1000.0 / 1000;
        check("it stays about 3 hours in a city, never less than one: " + hours, Math.abs(hours - 3) < 0.1 && CaravanRules.stay(0) == 1000 && CaravanRules.stay(1) == 12000);
        Norm n = new Norm(1, 0.5);
        Cargo one = new Cargo(Map.of("tools", 1), 1_000, CaravanRules.START, CaravanRules.ROOM), many = new Cargo(Map.of("tools", 10), 1_000, CaravanRules.START, CaravanRules.ROOM);
        check("a crate or two isn't sold at the usual price, a full load is", CaravanRules.sells(one, "tools", at(0.95), n) == 0 && CaravanRules.sells(many, "tools", at(0.95), n) > 0);
        check("nobody sells where it is cheap", CaravanRules.sells(many, "tools", at(0.6), n) == 0);
        check("the dearer, the more it sells", CaravanRules.sells(many, "tools", at(2), n) > CaravanRules.sells(many, "tools", at(1.5), n));
        check("it buys what is cheap, never what is dear", CaravanRules.spends(one, "wool", at(0.5), n) > 0 && CaravanRules.spends(one, "wool", at(1.2), n) == 0);
        check("and less of what it has a lot of", CaravanRules.wish(many, "tools", at(0.5), n) < CaravanRules.wish(many, "wool", at(0.5), n));
        Norm usual = new Norm(1, 0.5);
        check("food appeals a tenth more", Math.abs(CaravanRules.wish(one, "minecraft:wheat", at(0.5), usual) / CaravanRules.wish(one, "minecraft:sand", at(0.5), usual) - 1.1) < 1e-9);
        Cargo empty = new Cargo(Map.of(), 1_000, CaravanRules.START, CaravanRules.ROOM);
        check("a city with little of a bargain is worth 0.3 of that at the usual price", Math.abs(CaravanRules.purchase(empty, Map.of("wool", new Shelf(0.2, 100, 1, 300)), NORMS, 0) - 30) < 1e-9);
        check("at most 15% of what it set out with on one good", CaravanRules.spends(one, "wool", at(0.3), n) <= 0.15 * CaravanRules.START + 1e-6);
        check("a full caravan buys nothing", CaravanRules.spends(new Cargo(Map.of("tools", 11), 1_000, CaravanRules.START, CaravanRules.ROOM), "wool", at(0.3), n) == 0);
        Map<String, Shelf> here = Map.of("wool", at(0.4), "salt", at(0.7), "tools", at(1.4));
        check("the best bargain first", CaravanRules.picks(one, here, NORMS).equals(List.of("wool", "salt")));
    }
}
