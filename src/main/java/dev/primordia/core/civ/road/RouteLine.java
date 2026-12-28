package dev.primordia.core.civ.road;

import dev.primordia.core.civ.rival.RobberyRules;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * A trade route as a line in the world (roads design, build step 1): the way a member first rode from the town's land
 * to the city, kept as a point every {@link #POINT_EVERY} blocks. Everything about the road hangs off this line: the
 * crew paves its {@link #columns()}, Waystations and ambushes measure along it, the Atlas draws it. Pure.
 */
public record RouteLine(List<Point> points) {
    public RouteLine {
        points = List.copyOf(points);
    }

    /** A block column, x and z. */
    public record Point(int x, int z) {
        public long key() {
            return ((long) x << 32) ^ (z & 0xffffffffL);
        }

        public double dist(Point o) {
            return apart(o.x - x, o.z - z);
        }
    }

    /** {@link Math#hypot} many times as fast: parties look along every road near them at each step. Nothing here is so far that its square is too big. */
    static double apart(double dx, double dz) {
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** One point is kept every this many blocks of the ride. */
    public static final int POINT_EVERY = 16;
    /** A survey stake stands beside the line every this many columns. */
    public static final int STAKE_EVERY = 32;
    /** A line shorter than this (in points) is no road: a short hop never makes one. */
    public static final int MIN_POINTS = 3;

    public boolean usable() {
        return points.size() >= MIN_POINTS;
    }

    // ---- recording ----------------------------------------------------------------------------------------------

    /**
     * The ride so far with the rider now at (x, z): a new point once they are {@link #POINT_EVERY} blocks from the last
     * one. Returns the same list when nothing was added.
     */
    public static List<Point> extend(List<Point> so, int x, int z) {
        Point p = new Point(x, z);
        if (!so.isEmpty() && so.get(so.size() - 1).dist(p) < POINT_EVERY) return so;
        List<Point> out = new ArrayList<>(so);
        out.add(p);
        return out;
    }

    /** The ride's last stretch: the end point is kept even when it is nearer than {@link #POINT_EVERY}. */
    public static List<Point> finish(List<Point> so, int x, int z) {
        Point p = new Point(x, z);
        if (!so.isEmpty() && so.get(so.size() - 1).equals(p)) return so;
        List<Point> out = new ArrayList<>(so);
        out.add(p);
        return out;
    }

    // ---- columns ------------------------------------------------------------------------------------------------

    /** The block columns between two points, without the first, 8-connected. */
    public static List<Point> segment(Point a, Point b) {
        List<Point> out = new ArrayList<>();
        int dx = b.x - a.x, dz = b.z - a.z, n = Math.max(Math.abs(dx), Math.abs(dz));
        for (int i = 1; i <= n; i++)
            out.add(new Point(a.x + (int) Math.round((double) dx * i / n), a.z + (int) Math.round((double) dz * i / n)));
        return out;
    }

    /** Every centre column of the road in order from the town's end, each once. Its index is how far along the road it is. */
    public List<Point> columns() {
        LinkedHashSet<Point> out = new LinkedHashSet<>();
        if (points.isEmpty()) return List.of();
        out.add(points.get(0));
        for (int i = 1; i < points.size(); i++) out.addAll(segment(points.get(i - 1), points.get(i)));
        return List.copyOf(out);
    }

    /** The road runs mostly along x at column {@code i} (so its width is across z), or along z. */
    public static boolean alongX(List<Point> cols, int i) {
        Point a = cols.get(Math.max(0, i - 2)), b = cols.get(Math.min(cols.size() - 1, i + 2));
        return Math.abs(b.x - a.x) >= Math.abs(b.z - a.z);
    }

    /** The column {@code side} blocks to the side of centre column {@code i} (positive: right of the way to the city). */
    public static Point side(List<Point> cols, int i, int side) {
        Point c = cols.get(i);
        if (alongX(cols, i)) {
            int dir = cols.get(Math.min(cols.size() - 1, i + 1)).x >= c.x ? 1 : -1;
            return new Point(c.x, c.z + side * dir);
        }
        int dir = cols.get(Math.min(cols.size() - 1, i + 1)).z >= c.z ? 1 : -1;
        return new Point(c.x - side * dir, c.z);
    }

    // ---- measuring along it -------------------------------------------------------------------------------------

    public double length() {
        double len = 0;
        for (int i = 1; i < points.size(); i++) len += points.get(i - 1).dist(points.get(i));
        return len;
    }

    /** Where (x, z) lies relative to the line: how far along it and how far off it, as the straight route's projection did. */
    public RobberyRules.Along project(double x, double z) {
        if (points.size() < 2) {
            Point p = points.isEmpty() ? new Point(0, 0) : points.get(0);
            return new RobberyRules.Along(0, Math.hypot(x - p.x, z - p.z));
        }
        double best = Double.MAX_VALUE, bestT = 0, walked = 0;
        for (int i = 1; i < points.size(); i++) {
            Point a = points.get(i - 1), b = points.get(i);
            double dx = b.x - a.x, dz = b.z - a.z, len = apart(dx, dz);
            double f = len < 1e-6 ? 0 : ((x - a.x) * dx + (z - a.z) * dz) / (len * len);
            boolean first = i == 1, last = i == points.size() - 1;
            if (!first) f = Math.max(0, f);
            if (!last) f = Math.min(1, f);
            double px = a.x + dx * f, pz = a.z + dz * f, off = apart(x - px, z - pz);
            if (off < best) { best = off; bestT = walked + f * len; }
            walked += len;
        }
        return new RobberyRules.Along(bestT, best);
    }

    /** The point {@code t} blocks along the line (clamped to its ends). */
    public Point at(double t) {
        if (points.isEmpty()) return new Point(0, 0);
        double walked = 0;
        for (int i = 1; i < points.size(); i++) {
            Point a = points.get(i - 1), b = points.get(i);
            double len = a.dist(b);
            if (walked + len >= t) {
                double f = len < 1e-6 ? 0 : Math.max(0, (t - walked) / len);
                return new Point((int) Math.round(a.x + (b.x - a.x) * f), (int) Math.round(a.z + (b.z - a.z) * f));
            }
            walked += len;
        }
        return points.get(points.size() - 1);
    }

    /** The index of the point nearest (x, z), and its distance. */
    public int nearestPoint(int x, int z) {
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < points.size(); i++) {
            double d = points.get(i).dist(new Point(x, z));
            if (d < bd) { bd = d; best = i; }
        }
        return best;
    }

    /**
     * The line with the stretch between points {@code from} and {@code to} replaced by {@code walked} (the Survey
     * Flag): the way the player walked between two points of the line becomes the road there.
     */
    public RouteLine splice(int from, int to, List<Point> walked) {
        if (from > to) {
            int k = from; from = to; to = k;
            walked = new ArrayList<>(walked);
            java.util.Collections.reverse(walked);
        }
        List<Point> out = new ArrayList<>(points.subList(0, from + 1));
        for (Point p : walked) if (!p.equals(out.get(out.size() - 1))) out.add(p);
        for (Point p : points.subList(to, points.size())) if (!p.equals(out.get(out.size() - 1))) out.add(p);
        return new RouteLine(out);
    }

    // ---- rival roads (roads design, step 5) ---------------------------------------------------------------------

    /** A new rival line that comes this near an existing road joins it there. */
    public static final int MERGE = 32;

    /** Where a road leaves a city of half-width {@code half} at (cx, cz) toward (tx, tz): out of the gate on that side. */
    public static Point gate(int cx, int cz, int half, int tx, int tz) {
        int dx = tx - cx, dz = tz - cz;
        if (Math.abs(dx) >= Math.abs(dz)) return new Point(cx + Integer.signum(dx) * half, cz);
        return new Point(cx, cz + Integer.signum(dz) * half);
    }

    /** A straight line from a to b, a point every {@link #POINT_EVERY} blocks. */
    public static List<Point> straight(Point a, Point b) {
        List<Point> out = new ArrayList<>();
        int n = Math.max(1, (int) Math.ceil(a.dist(b) / POINT_EVERY));
        for (int i = 0; i <= n; i++)
            out.add(new Point((int) Math.round(a.x + (b.x - a.x) * (double) i / n), (int) Math.round(a.z + (b.z - a.z) * (double) i / n)));
        return out;
    }

    /**
     * Joins a new line to the roads already there: each point between its ends that comes within {@link #MERGE} of an
     * existing road moves onto it, so the two share that stretch and meet at crossroads instead of running side by side.
     */
    public static List<Point> merge(List<Point> pts, List<RouteLine> existing) {
        return merge(pts, existing, p -> true);
    }

    /** As above, but no point moves onto ground that isn't {@code open}. */
    public static List<Point> merge(List<Point> pts, List<RouteLine> existing, java.util.function.Predicate<Point> open) {
        List<Point> out = new ArrayList<>(pts);
        for (int i = 1; i < out.size() - 1; i++) {
            Point p = out.get(i);
            double best = MERGE + 1;
            Point snap = null;
            for (RouteLine l : existing) {
                if (!l.usable()) continue;
                Point on = l.at(l.project(p.x, p.z).t()); // clamped to the road's ends
                double off = on.dist(p);
                if (off < best && open.test(on)) { best = off; snap = on; }
            }
            if (snap != null && best <= MERGE) out.set(i, snap);
        }
        List<Point> clean = new ArrayList<>();
        for (Point p : out) if (clean.isEmpty() || !clean.get(clean.size() - 1).equals(p)) clean.add(p);
        return clean;
    }

    /** The line run the other way: a partner city's crew paves your road from its end. */
    public RouteLine reversed() {
        List<Point> r = new ArrayList<>(points);
        java.util.Collections.reverse(r);
        return new RouteLine(r);
    }
}
