package dev.primordia.core.civ.road;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.BiPredicate;

/**
 * The next stretch of a party's way over the ground as it lies: round cliffs, ravines and water, and along a road where there is one.
 * Minecraft's own path finding looks some 24 blocks ahead and ends at the edge of whatever is wider. This looks as far as
 * {@link #REACH}, in squares of {@link #CELL} blocks, and the next stretch is planned before this one ends ({@link #ends}). Pure.
 */
public final class WayPlan {
    static final int CELL = 4;
    /** How far it plans, in squares, and in blocks. */
    private static final int WIDE = 16;
    public static final int REACH = WIDE * CELL;
    /** What a column counts for on a road, more for one in water, which is swum a little slower than walked, and more for a step up that has to be jumped or walked round. */
    private static final double ROAD = 0.5, WATER = 0.6, STEP = 6;
    /** The next point it walks to is no farther on than this; further off its way than the second it has left it; with less than the third to go the next stretch is due. */
    private static final double AHEAD = 14, OFF = 14, LEFT = 24;
    /** How near a point one may stop and count as there. */
    private static final double THERE = 3;
    /** A place with no way out of no more squares than this is shut in; round a bigger one there may be a way it can't see the whole of. */
    private static final int SHUT = 64;

    private final List<Footing.Spot> points;
    private final double goalX, goalZ;
    private final boolean whole, shortOf;
    /** The last point it came by. */
    private int passed;

    private WayPlan(List<Footing.Spot> points, double goalX, double goalZ, boolean whole, boolean shortOf) {
        this.points = points;
        this.goalX = goalX;
        this.goalZ = goalZ;
        this.whole = whole;
        this.shortOf = shortOf;
    }

    public List<Footing.Spot> points() {
        return points;
    }

    /** Whether the place it was to go to is shut in, and it only goes as near as there is a way. */
    public boolean stopsShort() {
        return shortOf;
    }

    /** Whether it is time for the next stretch: this one is nearly walked, the place it goes to has moved, or it has been left. */
    public boolean ends(double x, double z, double tx, double tz) {
        if (Math.hypot(tx - goalX, tz - goalZ) > CELL * 4) return true;
        pass(x, z);
        return far(points.get(passed), x, z) > OFF || !whole && far(points.get(points.size() - 1), x, z) < LEFT;
    }

    /** Where one at (x, z) walks to next: as far along as the way there is straight, so that it cuts no corner that is a wall. */
    public Footing.Spot next(Footing.Ground g, double x, double z) {
        pass(x, z);
        int to = Math.min(passed + 1, points.size() - 1);
        for (int i = to + 1; i < points.size() && far(points.get(i), x, z) <= AHEAD && Footing.walkable(g, x, z, points.get(i).x() + 0.5, points.get(i).z() + 0.5); i++) to = i;
        return points.get(to);
    }

    /** One has stopped here. If that is just before its next point, that one counts as passed: a wide body gets no nearer, and would stand there for ever. */
    public void stopped(double x, double z) {
        pass(x, z);
        if (passed + 1 < points.size() - 1 && far(points.get(passed + 1), x, z) <= THERE) passed++;
    }

    /** Only the points just ahead count: the way may come back close by, on the other side of a wall. */
    private void pass(double x, double z) {
        for (int i = passed + 1; i <= Math.min(passed + 4, points.size() - 1); i++) if (far(points.get(i), x, z) <= far(points.get(passed), x, z)) passed = i;
    }

    private static double far(Footing.Spot s, double x, double z) {
        return Math.hypot(s.x() + 0.5 - x, s.z() + 0.5 - z);
    }

    private record Open(int cell, double worth) {}

    /**
     * Plans from one place towards another, or as far that way as it reaches. To a place that is shut in, such as a post under
     * a gate or a yard behind a wall, it goes as near as there is a way, and not off to look for one far round.
     *
     * @param road whether there is road in the square of this column
     * @return null if there is no way, or nothing of it is known
     */
    public static WayPlan of(Footing.Ground g, BiPredicate<Integer, Integer> road, double x, double z, double tx, double tz) {
        int side = 2 * WIDE + 1, ox = Math.floorDiv((int) Math.floor(x), CELL) - WIDE, oz = Math.floorDiv((int) Math.floor(z), CELL) - WIDE, start = WIDE * side + WIDE;
        int gx = Math.floorDiv((int) Math.floor(tx), CELL) - ox, gz = Math.floorDiv((int) Math.floor(tz), CELL) - oz;
        double[] cost = new double[side * side];
        int[] before = new int[side * side];
        boolean[] done = new boolean[side * side];
        Arrays.fill(cost, Double.MAX_VALUE);
        Heights h = new Heights(g, ox * CELL, oz * CELL, side * CELL);
        PriorityQueue<Open> open = new PriorityQueue<>((a, b) -> Double.compare(a.worth, b.worth));
        if (h.y(mid(WIDE), mid(WIDE)) == Footing.Ground.UNKNOWN) return null;
        boolean shut = gx >= 0 && gz >= 0 && gx < side && gz < side && shut(h, side, gx, gz, start);
        int near = start;
        cost[start] = 0;
        open.add(new Open(start, 0));
        while (!open.isEmpty()) {
            int at = open.poll().cell, cx = at % side, cz = at / side;
            if (done[at]) continue;
            done[at] = true;
            boolean there = cx == gx && cz == gz, known = h.y(mid(cx), mid(cz)) != Footing.Ground.UNKNOWN, edge = cx == 0 || cz == 0 || cx == side - 1 || cz == side - 1;
            if (shut) {
                if (!known) continue;
                if (Math.hypot(cx - gx, cz - gz) < Math.hypot(near % side - gx, near / side - gz)) near = at;
                if (edge) continue;
            } else if (there || !known || edge) return plan(ox, oz, side, before, start, known ? at : before[at], tx, tz, there, false);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                int nx = cx + dx, nz = cz + dz, to = nz * side + nx;
                if (dx == 0 && dz == 0 || done[to]) continue;
                double step = step(h, cx, cz, dx, dz) * (road.test(ox * CELL + mid(nx), oz * CELL + mid(nz)) ? ROAD : 1);
                if (cost[at] + step >= cost[to]) continue;
                cost[to] = cost[at] + step;
                before[to] = at;
                open.add(new Open(to, cost[to] + 0.8 * CELL * Math.hypot(gx - nx, gz - nz)));
            }
        }
        return shut ? plan(ox, oz, side, before, start, near, tx, tz, true, true) : null;
    }

    /** The way that was found to a square, or null if that is where it starts. */
    private static WayPlan plan(int ox, int oz, int side, int[] before, int start, int to, double tx, double tz, boolean whole, boolean shortOf) {
        ArrayDeque<Footing.Spot> way = new ArrayDeque<>();
        for (int c = to; c != start; c = before[c]) way.addFirst(new Footing.Spot(ox * CELL + mid(c % side), oz * CELL + mid(c / side)));
        return way.isEmpty() ? null : new WayPlan(new ArrayList<>(way), tx, tz, whole, shortOf);
    }

    /** Whether nobody can come to a square from outside: looked at from there outwards, by the steps that lead in. */
    private static boolean shut(Heights h, int side, int gx, int gz, int start) {
        BitSet seen = new BitSet(side * side);
        ArrayDeque<Integer> open = new ArrayDeque<>(List.of(gz * side + gx));
        seen.set(gz * side + gx);
        while (!open.isEmpty()) {
            int at = open.poll(), cx = at % side, cz = at / side;
            if (at == start || cx == 0 || cz == 0 || cx == side - 1 || cz == side - 1 || h.y(mid(cx), mid(cz)) == Footing.Ground.UNKNOWN || seen.cardinality() > SHUT) return false;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                int from = (cz + dz) * side + cx + dx;
                if (seen.get(from) || step(h, cx + dx, cz + dz, -dx, -dz) == Double.POSITIVE_INFINITY) continue;
                seen.set(from);
                open.add(from);
            }
        }
        return true;
    }

    private static int mid(int cell) {
        return cell * CELL + CELL / 2;
    }

    /** What it takes from the middle of one square to the next, endless where nobody can walk. */
    private static double step(Heights h, int cx, int cz, int dx, int dz) {
        double cost = CELL * Math.hypot(dx, dz);
        int last = h.y(mid(cx), mid(cz));
        for (int i = 1; i <= CELL; i++) {
            int x = mid(cx) + dx * i, z = mid(cz) + dz * i, y = h.y(x, z);
            if (y == Footing.Ground.UNKNOWN) return cost;
            if (!h.goes(last, y, x, z)) return Double.POSITIVE_INFINITY;
            if (y - last > 1) cost += STEP;
            if (h.wet(x, z)) cost += WATER;
            last = y;
        }
        return cost;
    }

    /** Each column is asked for once. */
    private static final class Heights {
        private static final int NEW = Integer.MIN_VALUE + 1;
        private final Footing.Ground g;
        private final int ox, oz, side;
        private final int[] y;
        private final byte[] wet;

        Heights(Footing.Ground g, int ox, int oz, int side) {
            this.g = g;
            this.ox = ox;
            this.oz = oz;
            this.side = side;
            y = new int[side * side];
            wet = new byte[side * side];
            Arrays.fill(y, NEW);
        }

        int y(int x, int z) {
            int i = z * side + x;
            return y[i] == NEW ? y[i] = g.y(ox + x, oz + z) : y[i];
        }

        boolean goes(int from, int to, int x, int z) {
            return g.goes(from, to, ox + x, oz + z);
        }

        boolean wet(int x, int z) {
            int i = z * side + x;
            if (wet[i] == 0) wet[i] = (byte) (g.wet(ox + x, oz + z) ? 1 : 2);
            return wet[i] == 1;
        }
    }
}
