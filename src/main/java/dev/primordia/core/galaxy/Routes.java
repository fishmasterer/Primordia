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
     */
    public static Optional<Route> plot(Galaxy g, Star from, Star to, Map<Integer, Charting.State> known, double reach) {
        return plot(g.stars(), from, to, known, reach, g.coreSpace());
    }

    /** The same, among these stars only: a map that knows only some of the galaxy plots the route the server will. */
    public static Optional<Route> plot(List<Star> all, Star from, Star to, Map<Integer, Charting.State> known, double reach, CoreSpace core) {
        if (from.address() == to.address() || reach <= 0) return Optional.empty();
        if (known.getOrDefault(to.address(), Charting.State.UNKNOWN) == Charting.State.UNKNOWN) return Optional.empty();
        Map<Integer, Star> byAddress = new HashMap<>();
        for (Star s : all) byAddress.put(s.address(), s);
        byAddress.put(from.address(), from);
        List<Star> nodes = new ArrayList<>();
        for (Star s : byAddress.values())
            if (s.address() == from.address() || known.getOrDefault(s.address(), Charting.State.UNKNOWN) != Charting.State.UNKNOWN) nodes.add(s);
        Map<Integer, long[]> best = new HashMap<>(); // address -> {cost, hops}
        Map<Integer, Integer> back = new HashMap<>();
        java.util.Set<Integer> done = new java.util.HashSet<>();
        best.put(from.address(), new long[]{0, 0});
        while (true) {
            Star at = null;
            long[] atBest = null;
            for (Star s : nodes) {
                long[] b = best.get(s.address());
                if (b == null || done.contains(s.address())) continue;
                if (atBest == null || b[0] < atBest[0] || b[0] == atBest[0] && (b[1] < atBest[1] || b[1] == atBest[1] && s.address() < at.address())) {
                    at = s;
                    atBest = b;
                }
            }
            if (at == null) return Optional.empty();
            if (at.address() == to.address()) break;
            done.add(at.address());
            if (atBest[1] >= MOST_HOPS) continue;
            for (Star s : nodes) {
                if (done.contains(s.address())) continue;
                double d = at.distance(s);
                if (d > core.reach(at, s, reach) || d <= 0) continue;
                long[] next = {atBest[0] + DriveRange.cost(d), atBest[1] + 1};
                long[] had = best.get(s.address());
                if (had == null || next[0] < had[0] || next[0] == had[0] && next[1] < had[1]) {
                    best.put(s.address(), next);
                    back.put(s.address(), at.address());
                }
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
