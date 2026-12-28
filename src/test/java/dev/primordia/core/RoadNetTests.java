package dev.primordia.core;

import dev.primordia.core.civ.road.RoadLine;
import dev.primordia.core.civ.road.RoadNet;
import dev.primordia.core.civ.road.RoadNet.Friend;
import dev.primordia.core.civ.road.RoadNet.Link;
import dev.primordia.core.civ.road.RoadNet.Place;
import dev.primordia.core.civ.road.RoadNet.Step;
import dev.primordia.core.civ.road.RouteLine;
import dev.primordia.core.civ.road.RouteLine.Point;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The roads of a civilization (docs/roads.md): which comes next, and where it runs. Run with the other Civilization rule tests. */
final class RoadNetTests {
    private RoadNetTests() {}

    private static void check(String name, boolean ok) {
        CivTests.check("civilization's roads: " + name, ok);
    }

    static void run() {
        order();
        lines();
    }

    private static UUID id(int n) {
        return new UUID(0, n);
    }

    private static Place place(int n, int x, int z, int people) {
        return new Place(id(n), x, z, people, null);
    }

    private static void order() {
        List<Place> cities = List.of(place(1, 0, 0, 40), place(2, 400, 0, 10), place(3, 800, 0, 30), place(4, 0, 300, 20));
        List<Place> tribes = List.of(new Place(id(11), 0, -150, 4, id(1)), new Place(id(12), 550, 0, 9, id(2)));
        Friend near = new Friend(List.of(place(21, 1300, 0, 20), place(22, 2000, 0, 90)), false, false), trader = new Friend(List.of(place(31, 0, 900, 20)), false, true),
                far = new Friend(List.of(place(41, 0, -3000, 90)), false, true), wild = new Friend(List.of(place(51, -300, 0, 6)), true, false);
        Set<String> built = new HashSet<>();
        List<Link> done = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            Optional<Link> l = RoadNet.next(id(1), cities, tribes, List.of(near, trader, far, wild), (a, b) -> built.contains(a + " " + b) || built.contains(b + " " + a), (a, b) -> false, 1);
            if (l.isEmpty()) break;
            done.add(l.get());
            built.add(l.get().from() + " " + l.get().to());
        }
        check("its own places first, then its tribes, then abroad", done.stream().map(Link::step).toList().equals(List.of(Step.OWN, Step.OWN, Step.OWN, Step.TRIBES, Step.TRIBES, Step.ABROAD, Step.ABROAD, Step.ABROAD)));
        check("the busiest first: " + done.get(0), done.get(0).to().equals(id(4)));
        check("each to the nearest that has a way to the capital", done.stream().anyMatch(l -> l.from().equals(id(2)) && l.to().equals(id(3))));
        check("only paths of dirt to tribes", done.stream().allMatch(l -> l.path() == (l.to().equals(id(11)) || l.to().equals(id(12)) || l.to().equals(id(51)))));
        check("one road to a neighbour, from where the two are nearest", done.stream().filter(l -> l.to().equals(id(21))).allMatch(l -> l.from().equals(id(3))) && done.stream().noneMatch(l -> l.to().equals(id(22))));
        check("nobody paves to the end of the world", done.stream().noneMatch(l -> l.to().equals(id(41))));
        check("a neighbour one trades with comes first", done.get(5).to().equals(id(31)));
        check("not past one of its own that lies between", done.stream().noneMatch(l -> l.from().equals(id(1)) && l.to().equals(id(3))));
        Optional<Link> other = RoadNet.next(id(1), cities.subList(0, 3), List.of(), List.of(), (a, b) -> false, (a, b) -> a.equals(id(1)) && b.equals(id(2)) || a.equals(id(2)) && b.equals(id(1)), 1);
        check("where there is no way, another place is joined", other.filter(l -> l.from().equals(id(1)) && l.to().equals(id(3))).isPresent());
        check("a crew a city, four at most", RoadNet.crews(1) == 1 && RoadNet.crews(3) == 3 && RoadNet.crews(8) == 4);
    }

    private static RoadLine.Land land(RoadSpot closed, RoadSpot sea) {
        return new RoadLine.Land() {
            @Override
            public boolean closed(int x, int z) {
                return closed.at(x, z);
            }

            @Override
            public boolean sea(int x, int z) {
                return sea.at(x, z);
            }
        };
    }

    private interface RoadSpot {
        boolean at(int x, int z);
    }

    private static void lines() {
        Point a = new Point(0, 0), b = new Point(480, 40);
        RoadSpot no = (x, z) -> false, town = (x, z) -> Math.abs(x - 240) < 60 && Math.abs(z) < 90;
        check("straight where nothing is in the way", RoadLine.find(a, b, land(no, no)).orElseThrow().equals(RouteLine.straight(a, b)));
        List<Point> round = RoadLine.find(a, b, land(town, no)).orElseThrow();
        check("round somebody's town", round.get(0).equals(a) && round.get(round.size() - 1).equals(b) && round.stream().noneMatch(p -> town.at(p.x(), p.z())));
        check("with no gaps in it", java.util.stream.IntStream.range(1, round.size()).allMatch(i -> round.get(i).dist(round.get(i - 1)) <= RouteLine.POINT_EVERY + 1));
        check("a bay is gone round", RoadLine.find(a, b, land(no, (x, z) -> Math.abs(x - 240) < 80 && z > -60)).orElseThrow().stream().filter(p -> Math.abs(p.x() - 240) < 80 && p.z() > -60).count() <= 2);
        check("no bridge over the sea", RoadLine.find(a, b, land(no, (x, z) -> Math.abs(x - 240) < 120)).isEmpty());
        check("a strait is bridged", RoadLine.find(a, b, land(no, (x, z) -> Math.abs(x - 240) < 30)).isPresent());
        check("shut in, there is no road", RoadLine.find(a, b, land((x, z) -> Math.abs(x - 240) < 40, no)).isEmpty());
        RouteLine beside = new RouteLine(RouteLine.straight(new Point(0, 20), new Point(480, 60)));
        check("it joins a road beside it, but not on closed land", RouteLine.merge(RouteLine.straight(a, b), List.of(beside), p -> p.x() < 240).stream().allMatch(p -> p.x() < 230 || p.z() <= 41));
    }
}
