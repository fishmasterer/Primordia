package dev.primordia.core.civ.road;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;

/**
 * Where a road that nobody rode runs (docs/roads.md, "The roads of a civilization"): straight where it may, else round land that belongs to
 * somebody and round the sea. Looked for in squares of {@link #CELL} blocks before any of the land is loaded. Pure.
 */
public final class RoadLine {
    private RoadLine() {}

    /** The land as far as it is known without loading it. */
    public interface Land {
        /** No road may run here. */
        boolean closed(int x, int z);

        /** Open sea. */
        boolean sea(int x, int z);
    }

    static final int CELL = 32;
    /** Sea wider than this isn't bridged, and a block of sea counts for this many of land. */
    public static final int WIDEST_SEA = 128;
    private static final double SEA = 5;
    /** Squares looked at before it is given up. */
    static final int LOOKS = 600;
    /** A way this many times as long as the straight one isn't worth a road. */
    private static final double ROUNDABOUT = 2;
    /** Near either end the land is its own. */
    private static final int ENDS = 40;

    /** The line from a to b, a point every {@link RouteLine#POINT_EVERY} blocks; empty if there is no way. */
    public static Optional<List<RouteLine.Point>> find(RouteLine.Point a, RouteLine.Point b, Land land) {
        Known k = new Known(a, b, land);
        List<RouteLine.Point> straight = RouteLine.straight(a, b);
        if (straight.stream().noneMatch(p -> k.closed(p.x(), p.z()) || k.sea(p.x(), p.z()))) return Optional.of(straight);
        List<RouteLine.Point> corners = round(a, b, k);
        if (corners == null) return Optional.empty();
        List<RouteLine.Point> out = new ArrayList<>(List.of(a));
        for (int i = 0; i < corners.size() - 1; ) {
            int to = i + 1;
            for (int j = corners.size() - 1; j > to; j--) if (clear(corners.get(i), corners.get(j), k)) to = j;
            List<RouteLine.Point> leg = RouteLine.straight(corners.get(i), corners.get(to));
            out.addAll(leg.subList(1, leg.size()));
            i = to;
        }
        double sea = 0, length = 0;
        for (int i = 1; i < out.size(); i++) {
            double step = out.get(i - 1).dist(out.get(i));
            length += step;
            sea = k.sea(out.get(i).x(), out.get(i).z()) ? sea + step : 0;
            if (sea > WIDEST_SEA) return Optional.empty();
        }
        return length <= ROUNDABOUT * a.dist(b) ? Optional.of(out) : Optional.empty();
    }

    /** Whether the straight way between two corners is open, dry land. */
    private static boolean clear(RouteLine.Point a, RouteLine.Point b, Known k) {
        for (RouteLine.Point p : RouteLine.straight(a, b)) if (k.closed(p.x(), p.z()) || k.sea(p.x(), p.z())) return false;
        return true;
    }

    private record Step(int x, int z, double cost, double guess) {}

    /** The squares' middles from a to b, or null. */
    private static List<RouteLine.Point> round(RouteLine.Point a, RouteLine.Point b, Known k) {
        int tx = Math.round((b.x() - a.x()) / (float) CELL), tz = Math.round((b.z() - a.z()) / (float) CELL);
        Map<Long, Double> cost = new HashMap<>();
        Map<Long, Long> before = new HashMap<>();
        PriorityQueue<Step> open = new PriorityQueue<>((s, o) -> Double.compare(s.guess, o.guess));
        long start = new RouteLine.Point(0, 0).key(), goal = new RouteLine.Point(tx, tz).key();
        cost.put(start, 0.0);
        open.add(new Step(0, 0, 0, 0));
        for (int looks = 0; !open.isEmpty() && looks < LOOKS; looks++) {
            Step s = open.poll();
            long at = new RouteLine.Point(s.x, s.z).key();
            if (s.cost > cost.get(at)) continue;
            if (at == goal) {
                List<RouteLine.Point> out = new ArrayList<>();
                for (Long c = at; c != null; c = before.get(c)) out.add(0, new RouteLine.Point(a.x() + (int) (c >> 32) * CELL, a.z() + (int) (long) c * CELL));
                out.set(0, a);
                if (out.size() == 1) out.add(b);
                else out.set(out.size() - 1, b);
                return out;
            }
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                int x = s.x + dx, z = s.z + dz, bx = a.x() + x * CELL, bz = a.z() + z * CELL;
                if (dx == 0 && dz == 0 || k.closed(bx, bz) || k.closed(bx - dx * CELL / 2, bz - dz * CELL / 2)) continue;
                double c = s.cost + Math.hypot(dx, dz) * (k.sea(bx, bz) || k.sea(bx - dx * CELL / 2, bz - dz * CELL / 2) ? SEA : 1);
                long to = new RouteLine.Point(x, z).key();
                if (c >= cost.getOrDefault(to, Double.MAX_VALUE)) continue;
                cost.put(to, c);
                before.put(to, at);
                open.add(new Step(x, z, c, c + Math.hypot(tx - x, tz - z)));
            }
        }
        return null;
    }

    /** What has been read of the land, each spot once. */
    private static final class Known {
        private final RouteLine.Point a, b;
        private final Land land;
        private final Map<Long, Boolean> closed = new HashMap<>(), sea = new HashMap<>();

        Known(RouteLine.Point a, RouteLine.Point b, Land land) {
            this.a = a;
            this.b = b;
            this.land = land;
        }

        boolean closed(int x, int z) {
            RouteLine.Point p = new RouteLine.Point(x, z);
            return p.dist(a) > ENDS && p.dist(b) > ENDS && closed.computeIfAbsent(p.key(), n -> land.closed(x, z));
        }

        boolean sea(int x, int z) {
            return sea.computeIfAbsent(new RouteLine.Point(x, z).key(), n -> land.sea(x, z));
        }
    }
}
