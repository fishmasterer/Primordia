package dev.primordia.core.civ.war;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * The way of an engine through a city that has been broken into: block by block and at the height it stands at, so that it goes under an arch or
 * a gallery and never over a roof. {@link dev.primordia.core.civ.road.WayPlan} sees only what is on top, in squares too coarse for a street. Pure.
 */
public final class EngineWay {
    /** What {@link Ground#at} says where nobody could stand. */
    public static final int NONE = Integer.MIN_VALUE;
    /** So many places are looked at before it is given up, a block along costs this much more beside a wall, and up or down a step. */
    private static final int MOST = 6000;
    private static final double BESIDE = 1.5, STEP = 1;
    /** How far ahead on its way it heads for. */
    private static final double AHEAD = 10;

    /** The ground of a city, for something as tall as this engine. */
    public interface Ground {
        /** How high it would stand in a column if it came from {@code from}, no more than a block up or down; or {@link #NONE}. */
        int at(int x, int z, int from);
    }

    /** A block it comes over, and how high it stands there. */
    public record Spot(int x, int y, int z) {}

    private final Ground ground;
    private final double wide;
    private final List<Spot> spots;
    /** How far it is from each spot to the last. */
    private final double[] left;
    private int passed;

    private EngineWay(Ground ground, double wide, List<Spot> spots) {
        this.ground = ground;
        this.wide = wide;
        this.spots = spots;
        left = new double[spots.size()];
        for (int i = spots.size() - 2; i >= 0; i--) left[i] = left[i + 1] + Math.hypot(spots.get(i + 1).x - spots.get(i).x, spots.get(i + 1).z - spots.get(i).z);
    }

    public List<Spot> spots() {
        return spots;
    }

    /** How many blocks to each side of the one its middle is in something so wide takes up. */
    public static int reach(double wide) {
        return Math.max(0, (int) Math.ceil(wide / 2 - 0.5));
    }

    private record Open(Spot at, double cost, double worth) {}

    /**
     * The shortest way from a place to within {@code near} of another, or null if there is none.
     *
     * @param y how high it stands now
     */
    public static EngineWay plan(Ground ground, double wide, double x, int y, double z, double tx, double tz, double near) {
        int reach = reach(wide);
        Spot from = new Spot((int) Math.floor(x), y, (int) Math.floor(z));
        Map<Long, Double> cost = new HashMap<>();
        Map<Long, Spot> before = new HashMap<>();
        // Every column and every place is looked at once, not once from each side.
        Map<Spot, Integer> columns = new HashMap<>(), room = new HashMap<>(), wider = new HashMap<>();
        Ground seen = (cx, cz, high) -> columns.computeIfAbsent(new Spot(cx, high, cz), k -> ground.at(cx, cz, high));
        PriorityQueue<Open> open = new PriorityQueue<>((a, b) -> Double.compare(a.worth, b.worth));
        cost.put(key(from), 0.0);
        open.add(new Open(from, 0, 0));
        for (int looked = 0; !open.isEmpty() && looked < MOST; ) {
            Open o = open.poll();
            if (o.cost > cost.get(key(o.at))) continue;
            looked++;
            if (far(o.at, tx, tz) <= near) {
                List<Spot> way = new ArrayList<>();
                for (Spot s = o.at; s != null; s = before.get(key(s))) way.add(s);
                Collections.reverse(way);
                return new EngineWay(ground, wide, way);
            }
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                int nx = o.at.x + dx, nz = o.at.z + dz, to = room.computeIfAbsent(new Spot(nx, o.at.y, nz), k -> stands(seen, reach, k.x, k.z, k.y));
                if (to == NONE) continue;
                Spot next = new Spot(nx, to, nz);
                double c = o.cost + Math.hypot(dx, dz) + (wider.computeIfAbsent(next, k -> stands(seen, reach + 1, k.x, k.z, k.y)) == NONE ? BESIDE : 0) + (to == o.at.y ? 0 : STEP);
                if (c >= cost.getOrDefault(key(next), Double.MAX_VALUE)) continue;
                cost.put(key(next), c);
                before.put(key(next), o.at);
                open.add(new Open(next, c, c + Math.max(0, far(next, tx, tz) - near)));
            }
        }
        return null;
    }

    private static long key(Spot s) {
        return (s.x & 0x3FFFFFFL) << 26 | s.z & 0x3FFFFFFL;
    }

    private static double far(Spot s, double x, double z) {
        return Math.hypot(s.x + 0.5 - x, s.z + 0.5 - z);
    }

    /** How high something so wide stands with its middle here, or {@link #NONE} where any of it has no room. */
    private static int stands(Ground g, int reach, int x, int z, int from) {
        int y = g.at(x, z, from);
        if (y == NONE) return NONE;
        for (int dx = -reach; dx <= reach; dx++) for (int dz = -reach; dz <= reach; dz++) if (g.at(x + dx, z + dz, y) == NONE) return NONE;
        return y;
    }

    /** Where one at (x, z) heads for next: as far along as it gets in a straight line, so that it cuts no corner. */
    public Spot next(double x, double z) {
        for (int i = passed; i < spots.size(); i++) if (far(spots.get(i), x, z) < far(spots.get(passed), x, z)) passed = i;
            else if (left[passed] - left[i] > AHEAD) break;
        int to = Math.min(passed + 1, spots.size() - 1);
        for (int i = to + 1; i < spots.size() && left[passed] - left[i] <= AHEAD; i++) if (straight(x, z, spots.get(i))) to = i;
        return spots.get(to);
    }

    /** How far one at (x, z) still has to go along it. */
    public double left(double x, double z) {
        next(x, z);
        return left[passed] + far(spots.get(passed), x, z);
    }

    /** Whether nothing stands between a place and a spot further on, for all its width. */
    private boolean straight(double x, double z, Spot to) {
        double far = far(to, x, z), dx = to.x + 0.5 - x, dz = to.z + 0.5 - z;
        int y = spots.get(passed).y, steps = (int) Math.ceil(far * 2);
        for (int i = 1; i <= steps; i++) {
            // Off the middle of a block it takes up part of one more.
            double ax = x + dx * i / steps, az = z + dz * i / steps, half = wide / 2;
            y = ground.at((int) Math.floor(ax), (int) Math.floor(az), y);
            if (y == NONE) return false;
            for (int bx = (int) Math.floor(ax - half); bx <= Math.floor(ax + half); bx++) for (int bz = (int) Math.floor(az - half); bz <= Math.floor(az + half); bz++) if (ground.at(bx, bz, y) == NONE) return false;
        }
        return true;
    }
}
