package dev.primordia.core.galaxy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A chain of hops to a star past a ship's reach (parts-and-flight.md 2.7): through stars the team knows, each leg in
 * reach, costing the least energy and then the fewest hops. Pure, the same on the map and on the server.
 */
public final class Routes {
    private Routes() {}

    /** The most hops a plotted route may take. */
    public static final int MOST_HOPS = 12;

    /**
     * A plotted route.
     *
     * @param stars the stars it stops at, in order, the last being where it goes; never the one it starts from
     * @param costs what each hop costs, in whole units ({@link DriveRange#cost})
     */
    public record Route(List<Integer> stars, List<Integer> costs) {
        public Route {
            stars = List.copyOf(stars);
            costs = List.copyOf(costs);
        }

        public int total() {
            return costs.stream().mapToInt(Integer::intValue).sum();
        }

        /** How many of the first hops this much energy pays for, one after another, with nothing coming back on the way. */
        public int paidFor(int units) {
            int n = 0;
            for (int c : costs) {
                if (units < c) break;
                units -= c;
                n++;
            }
            return n;
        }

        public int hops() {
            return stars.size();
        }
    }

    /**
     * The cheapest route from one star to another, or empty if none can be plotted.
     *
     * @param known what the team knows of each star; only charted and seen stars are stopped at
     * @param level the drive's
     */
    public static Optional<Route> plot(Galaxy g, Star from, Star to, Map<Integer, Charting.State> known, double reach, int level) {
        return plot(g.stars(), from, to, known, reach, level, g.coreSpace());
    }

    /** The same, among these stars only: a map that knows only some of the galaxy plots the route the server will. */
    public static Optional<Route> plot(List<Star> all, Star from, Star to, Map<Integer, Charting.State> known, double reach, int level, CoreSpace core) {
        if (from.address() == to.address() || reach <= 0) return Optional.empty();
        if (known.getOrDefault(to.address(), Charting.State.UNKNOWN) == Charting.State.UNKNOWN) return Optional.empty();
        Map<Integer, Star> byAddress = new HashMap<>();
        for (Star s : all) if (known.getOrDefault(s.address(), Charting.State.UNKNOWN) != Charting.State.UNKNOWN) byAddress.put(s.address(), s);
        byAddress.put(from.address(), from);
        StarGrid grid = new StarGrid(List.copyOf(byAddress.values()));
        record Stop(Star star, long cost, int hops) {}
        Map<Integer, Stop> best = new HashMap<>();
        Map<Integer, Integer> back = new HashMap<>();
        java.util.Set<Integer> done = new java.util.HashSet<>();
        // The cheapest first, then the fewest hops, then the lowest address: the map and the server settle a tie alike.
        java.util.PriorityQueue<Stop> next = new java.util.PriorityQueue<>(java.util.Comparator.comparingLong(Stop::cost).thenComparingInt(Stop::hops).thenComparingInt(x -> x.star().address()));
        Stop start = new Stop(from, 0, 0);
        best.put(from.address(), start);
        next.add(start);
        while (true) {
            Stop at = next.poll();
            if (at == null) return Optional.empty();
            if (at.star().address() == to.address()) break;
            if (!done.add(at.star().address()) || at.hops() >= MOST_HOPS) continue;
            for (Star s : grid.near(at.star().x(), at.star().y(), reach)) {
                double d = at.star().distance(s);
                if (d <= 0 || d > core.reach(at.star(), s, reach, level) || done.contains(s.address())) continue;
                Stop by = new Stop(s, at.cost() + DriveRange.cost(d), at.hops() + 1), had = best.get(s.address());
                if (had != null && (by.cost() > had.cost() || by.cost() == had.cost() && by.hops() >= had.hops())) continue;
                best.put(s.address(), by);
                back.put(s.address(), at.star().address());
                next.add(by);
            }
        }
        List<Integer> stars = new ArrayList<>();
        for (Integer a = to.address(); a != null && a != from.address(); a = back.get(a)) stars.add(a);
        Collections.reverse(stars);
        List<Integer> costs = new ArrayList<>();
        Star prev = from;
        for (int a : stars) {
            Star s = byAddress.get(a);
            costs.add(DriveRange.cost(prev.distance(s)));
            prev = s;
        }
        return Optional.of(new Route(stars, costs));
    }
}
