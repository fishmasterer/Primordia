package dev.primordia.core.moment;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A tribe becomes a city (docs/city-moments.md): the Totem's flame swells and leaps to the new Town Hall, a gold ring runs out from there,
 * and lines of light draw the Hall its citizens are about to build. Times are seconds, places the world's.
 */
public final class Founding {
    private Founding() {}

    /** When the flame leaps, when it lands, when the card comes, and the end. */
    public static final double LEAPS = 2, LANDS = 4, CARD = 7.5, LENGTH = 10;
    /** A player who wants short scenes sees it from here. */
    public static final double SHORT_FROM = 3.2;
    /** How far the ring runs, how many lines draw the Hall at most, and how far off a member still sees the scene. */
    public static final double RING = 44, NEAR = 64;
    public static final int LINES = 600;

    /** From the Totem's flame to the Hall, and the ways the two views are turned off that line, in degrees, and raised, in blocks. */
    public record Place(double[] flame, double[] hall, double turnA, double upA, double turnB, double upB) {}

    /** The turns and heights tried for a view, best first: past the shoulder, then further round, then from higher up. */
    public static final double[][] TRIES = tries();

    private static double[][] tries() {
        List<double[]> out = new ArrayList<>();
        for (double up : new double[]{0, 5, 11, 18}) for (double turn : new double[]{30, -30, 55, -55, 85, -85, 120, -120}) out.add(new double[]{turn, up});
        return out.toArray(double[][]::new);
    }

    /** Where the first view stands at a second of it: behind the Totem, and rising. */
    public static double[] eyeA(double[] flame, double[] hall, double turn, double up, double t) {
        return off(flame, hall, turn, 11, 2.5 + up + 3.5 * Ease.soft(0, LANDS, t));
    }

    /** Where the second one stands: before the whole of the Hall. */
    public static double[] eyeB(double[] flame, double[] hall, double turn, double up, double t) {
        return off(hall, hall[0] == flame[0] && hall[2] == flame[2] ? new double[]{hall[0], 0, hall[2] - 1} : new double[]{2 * hall[0] - flame[0], 0, 2 * hall[2] - flame[2]}, turn, 34 - 2 * Ease.line(LANDS, LENGTH, t), 11 + up);
    }

    /** A place {@code back} blocks behind {@code at} as one looks from it toward {@code to}, turned about it and raised. */
    private static double[] off(double[] at, double[] to, double turn, double back, double up) {
        double dx = to[0] - at[0], dz = to[2] - at[2], a = (Math.hypot(dx, dz) < 0.01 ? 0 : Math.atan2(dz, dx)) + Math.PI + Math.toRadians(turn);
        return new double[]{at[0] + Math.cos(a) * back, at[1] + up, at[2] + Math.sin(a) * back};
    }

    /** Where the flame is: over the Totem, then on its way in a high arc, then at the Hall. */
    public static double[] flame(double[] flame, double[] hall, double t) {
        double u = Ease.line(LEAPS, LANDS, t), go = u * u * (3 - 2 * u), high = Math.min(16, 6 + 0.25 * Math.hypot(hall[0] - flame[0], hall[2] - flame[2]));
        return new double[]{Ease.mix(flame[0], hall[0], go), Ease.mix(flame[1], hall[1], go) + 4 * high * go * (1 - go), Ease.mix(flame[2], hall[2], go)};
    }

    public static View view(Place p, double t, double from) {
        double k = Ease.soft(LEAPS + 0.6, LANDS + 1, t);
        double[] a = eyeA(p.flame, p.hall, p.turnA, p.upA, t), b = eyeB(p.flame, p.hall, p.turnB, p.upB, t), f = flame(p.flame, p.hall, t), eye = new double[3], to = new double[3];
        double look = Ease.soft(LANDS - 0.3, LANDS + 1.4, t);
        for (int i = 0; i < 3; i++) {
            eye[i] = Ease.mix(a[i], b[i], k);
            to[i] = Ease.mix(f[i], p.hall[i] + (i == 1 ? 4 : 0), look);
        }
        eye[1] += 5 * Math.sin(Math.PI * k); // over whatever stands between the two
        double black = Math.max(1 - Ease.soft(from, from + 0.4, t), Ease.soft(LENGTH - 0.4, LENGTH - 0.1, t));
        return View.at(eye, to, 58).outside().bars(1).faded(black, 0).shaken(t < LANDS ? 0 : 0.9 * Math.exp(-(t - LANDS) * 4.5));
    }

    /** How bright the lines are: they come with the ring and fade as the building starts. */
    public static double lines(double t) { return Ease.soft(LANDS, LANDS + 0.3, t) * (1 - Ease.soft(CARD + 0.6, LENGTH - 0.5, t)); }

    /** How much of a line is drawn: the ground first as the ring passes, and up from there. */
    public static double drawn(LightRing ring, double[] line, double x, double floor, double z, double t) {
        if (!ring.passed(x + line[0], z + line[2], t)) return 0;
        double comes = ring.starts() + 0.3 + 0.13 * Math.max(0, line[1] - floor);
        return Ease.soft(comes, comes + 0.5, t);
    }

    // ---- a building in lines ------------------------------------------------------------------------------------------------

    /** Whether something stands at a place. */
    public interface Solid {
        boolean at(int x, int y, int z);
    }

    private record Edge(int axis, int x, int y, int z) {}

    /**
     * The outline of these blocks: the edges with nothing beside them, end to end in one line each, the longest {@code most} of them.
     * @return x, y, z of one end and of the other
     */
    public static List<double[]> outline(List<int[]> blocks, Solid solid, int most) {
        Set<Edge> edges = new HashSet<>();
        for (int[] b : blocks) for (int axis = 0; axis < 3; axis++) for (int u = 0; u < 2; u++) for (int v = 0; v < 2; v++) {
            int x = b[0] + (axis == 0 ? 0 : u), y = b[1] + (axis == 1 ? 0 : axis == 0 ? u : v), z = b[2] + (axis == 2 ? 0 : v);
            int n = 0;
            for (int p = -1; p <= 0; p++) for (int q = -1; q <= 0; q++)
                if (axis == 0 ? solid.at(x, y + p, z + q) : axis == 1 ? solid.at(x + p, y, z + q) : solid.at(x + p, y + q, z)) n++;
            if (n == 1) edges.add(new Edge(axis, x, y, z));
        }
        List<double[]> out = new ArrayList<>();
        for (Edge e : edges) {
            int dx = e.axis == 0 ? 1 : 0, dy = e.axis == 1 ? 1 : 0, dz = e.axis == 2 ? 1 : 0;
            if (edges.contains(new Edge(e.axis, e.x - dx, e.y - dy, e.z - dz))) continue;
            int n = 1;
            while (edges.contains(new Edge(e.axis, e.x + n * dx, e.y + n * dy, e.z + n * dz))) n++;
            out.add(new double[]{e.x, e.y, e.z, e.x + n * dx, e.y + n * dy, e.z + n * dz});
        }
        out.sort(java.util.Comparator.<double[]>comparingDouble(l -> -length(l)).thenComparingDouble(l -> l[1]).thenComparingDouble(l -> l[0]).thenComparingDouble(l -> l[2]));
        return List.copyOf(out.subList(0, Math.min(most, out.size())));
    }

    private static double length(double[] l) { return Math.abs(l[3] - l[0]) + Math.abs(l[4] - l[1]) + Math.abs(l[5] - l[2]); }
}
