package dev.primordia.core.civ;

/**
 * The view of the planner's map mode (docs/planner.md): an eye above a town, looking at a point of it. It turns a place in the
 * world into one on the screen and back, so the pointer and the picture always agree. Angles are the game's: yaw 0 looks south,
 * 90 west, and a pitch above 0 looks down. On the screen x runs from -1 on the left to 1, and y from -1 at the bottom to 1.
 *
 * @param x    the point it looks at, with {@code y} and {@code z}
 * @param dist how far the eye is from there
 * @param fov  how much it sees from top to bottom, in degrees
 */
public record PlanView(double x, double y, double z, double yaw, double pitch, double dist, double fov) {
    /** How it stands at first: from the south-east, so every building shows its front or its side, with the north away from the player. */
    public static final double YAW = 135;
    /** How wide it looks: as narrow as the view distance allows, for the least bending. */
    private static final double[] FOVS = {45, 55, 65, 75};
    /** How steep it may look, the least steep first: a short view distance is made up for by looking further down, then wider. */
    private static final double[] PITCHES = {48, 52, 56, 60, 64, 68, 72, 76, 80, 84};
    /** What the town may take of the screen: the strip of buildings keeps the bottom clear. */
    private static final double SIDE = 0.96, TOP = 0.92, BOTTOM = -0.7;
    /** The nearest the eye comes, and how high buildings are taken to be when the town is made to fit. */
    public static final double NEAREST = 24;
    private static final double TALL = 12;
    /** Ground this far under the Hall's still shows. */
    private static final double BELOW = 16;

    private double[] look() {
        double a = Math.toRadians(yaw), b = Math.toRadians(pitch);
        return new double[]{-Math.sin(a) * Math.cos(b), -Math.sin(b), Math.cos(a) * Math.cos(b)};
    }

    private double[] right() {
        double a = Math.toRadians(yaw);
        return new double[]{-Math.cos(a), 0, -Math.sin(a)};
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    /** Where the eye is. */
    public double[] eye() {
        double[] l = look();
        return new double[]{x - l[0] * dist, y - l[1] * dist, z - l[2] * dist};
    }

    /** The way from the eye through a point of the screen, one block long. */
    public double[] ray(double sx, double sy, double aspect) {
        double[] l = look(), r = right(), u = cross(r, l);
        double t = Math.tan(Math.toRadians(fov) / 2);
        double[] d = new double[3];
        for (int i = 0; i < 3; i++) d[i] = l[i] + r[i] * sx * t * aspect + u[i] * sy * t;
        double n = Math.sqrt(dot(d, d));
        for (int i = 0; i < 3; i++) d[i] /= n;
        return d;
    }

    /** Where a place in the world is on the screen; null behind the eye. */
    public double[] onScreen(double px, double py, double pz, double aspect) {
        double[] e = eye(), l = look(), r = right(), u = cross(r, l), d = {px - e[0], py - e[1], pz - e[2]};
        double deep = dot(d, l), t = Math.tan(Math.toRadians(fov) / 2);
        return deep < 0.05 ? null : new double[]{dot(d, r) / (deep * t * aspect), dot(d, u) / (deep * t)};
    }

    /** The view with another point to look at. */
    public PlanView at(double x, double y, double z) {
        return new PlanView(x, y, z, yaw, pitch, dist, fov);
    }

    public PlanView from(double yaw, double pitch, double dist) {
        return new PlanView(x, y, z, yaw, pitch, dist, fov);
    }

    /** Whether a square town {@code edge} blocks out from its Hall shows whole. */
    private boolean shows(double hx, double hy, double hz, int edge, double aspect) {
        for (int i = 0; i < 8; i++) {
            double[] s = onScreen(hx + (i & 1) * 2 * edge - edge, hy + (i >> 2) * TALL, hz + (i & 2) * edge - edge, aspect);
            if (s == null || Math.abs(s[0]) > SIDE || s[1] > TOP || s[1] < BOTTOM) return false;
        }
        return true;
    }

    /** How far the game has to draw for the whole town to show: across the ground in a circle round the eye, and as far down. */
    public double reach(double hx, double hz, int edge) {
        double[] e = eye();
        return Math.max(Math.hypot(Math.abs(e[0] - hx) + edge, Math.abs(e[2] - hz) + edge), e[1] - y + BELOW);
    }

    /** The nearest view that shows a whole town and reaches its far corners within {@code sees} blocks, or null if none does. */
    public static PlanView whole(double hx, double hy, double hz, int edge, double aspect, double sees) {
        for (double fov : FOVS) for (double pitch : PITCHES) {
            PlanView v = nearest(hx, hy, hz, edge, aspect, pitch, fov);
            if (v != null && v.reach(hx, hz, edge) <= sees) return v;
        }
        return null;
    }

    private static PlanView nearest(double hx, double hy, double hz, int edge, double aspect, double pitch, double fov) {
        double a = Math.toRadians(YAW);
        for (double d = NEAREST; d < 400; d += 2) for (double by = 0; by <= d / 2; by += 2) {
            // The point looked at lies nearer the eye than the Hall does, which lifts the town clear of the strip.
            PlanView v = new PlanView(hx + Math.sin(a) * by, hy, hz - Math.cos(a) * by, YAW, pitch, d, fov);
            if (v.shows(hx, hy, hz, edge, aspect)) return v;
        }
        return null;
    }
}
