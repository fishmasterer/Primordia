package dev.primordia.core.civ.road;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The long way from one place to another where there are roads: a block of road counts for less than one of open country, so a party
 * goes a little out of its way for one, and from one road over to the next. Worked out anew at every step. Pure.
 */
public final class Trails {
    private Trails() {}

    /** What a block of road counts for beside one of open country. */
    public static final double ROAD = 0.6;
    /** With that, the shortest way to a road meets it this many blocks further on for every block it is off. */
    private static final double SLANT = ROAD / Math.sqrt(1 - ROAD * ROAD);
    /** This near a place on the way, it goes on to the next. */
    private static final double THERE = 8;

    /** A place on the way: {@code road} is -1 for either end of it. */
    private record Node(double x, double z, int road, double t) {}

    /** Where to walk towards next: {@code ahead} blocks on along a road, where the way meets the next road, or the place itself. */
    public static double[] next(List<RouteLine> roads, double x, double z, double tx, double tz, double ahead) {
        double straight = RouteLine.apart(tx - x, tz - z);
        List<Node> all = new ArrayList<>(List.of(new Node(x, z, -1, 0), new Node(tx, tz, -1, 0)));
        for (int i = 0; i < roads.size() && straight > ahead; i++) {
            RouteLine r = roads.get(i);
            if (!r.usable()) continue;
            double len = r.length();
            int from = all.size();
            meets(all, r, i, len, x, z);
            Node on = all.get(from);
            if (RouteLine.apart(on.x - x, on.z - z) >= straight) { // farther off than the place itself
                all.subList(from, all.size()).clear();
                continue;
            }
            meets(all, r, i, len, tx, tz);
            add(all, r, i, len, 0);
            add(all, r, i, len, len);
        }
        // By road all the way, going by such a place would still be no shorter than going straight.
        all.removeIf(o -> o.road >= 0 && ROAD * (RouteLine.apart(o.x - x, o.z - z) + RouteLine.apart(o.x - tx, o.z - tz)) >= straight);
        int n = all.size();
        double[] cost = new double[n];
        int[] before = new int[n];
        boolean[] done = new boolean[n];
        Arrays.fill(cost, Double.MAX_VALUE);
        cost[0] = 0;
        while (!done[1]) {
            int at = -1;
            for (int i = 0; i < n; i++) if (!done[i] && (at < 0 || cost[i] < cost[at])) at = i;
            done[at] = true;
            if (at != 0 && cost[at] + ROAD * RouteLine.apart(all.get(at).x - tx, all.get(at).z - tz) >= cost[1]) continue; // nor is going on from here
            for (int i = 0; i < n; i++) {
                double c = done[i] ? Double.MAX_VALUE : cost[at] + cost(all.get(at), all.get(i));
                if (c < cost[i]) {
                    cost[i] = c;
                    before[i] = at;
                }
            }
        }
        List<Node> way = new ArrayList<>();
        for (int i = 1; i != 0; i = before[i]) way.add(0, all.get(i));
        int i = 0;
        while (i < way.size() - 1 && RouteLine.apart(way.get(i).x - x, way.get(i).z - z) <= THERE) i++;
        Node to = way.get(i), was = i == 0 ? null : way.get(i - 1);
        if (was == null || was.road < 0 || was.road != to.road) return new double[]{to.x, to.z};
        double go = Math.min(ahead, Math.abs(to.t - was.t));
        RouteLine.Point p = roads.get(to.road).at(was.t + Math.signum(to.t - was.t) * go);
        return new double[]{p.x(), p.z()};
    }

    private static double cost(Node a, Node b) {
        double straight = RouteLine.apart(a.x - b.x, a.z - b.z);
        return a.road >= 0 && a.road == b.road ? Math.min(straight, ROAD * Math.abs(a.t - b.t)) : straight;
    }

    /** Where one at (x, z) would step onto a road, or off it: nearest to them, and slanting on either way. */
    private static void meets(List<Node> all, RouteLine r, int i, double len, double x, double z) {
        var on = r.project(x, z);
        double t = Math.max(0, Math.min(len, on.t()));
        add(all, r, i, len, t);
        if (on.off() * SLANT < 1) return;
        add(all, r, i, len, t + on.off() * SLANT);
        add(all, r, i, len, t - on.off() * SLANT);
    }

    private static void add(List<Node> all, RouteLine r, int i, double len, double t) {
        double at = Math.max(0, Math.min(len, t));
        RouteLine.Point p = r.at(at);
        all.add(new Node(p.x(), p.z(), i, at));
    }
}
