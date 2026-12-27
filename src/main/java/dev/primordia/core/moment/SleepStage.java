package dev.primordia.core.moment;

import static dev.primordia.core.moment.Ease.clamp;
import static dev.primordia.core.moment.Ease.mix;
import static dev.primordia.core.moment.Ease.soft;

import dev.primordia.core.anim.CreatureRig;

import java.util.HashMap;
import java.util.Map;

/**
 * Where the long sleep's one outside view stands and where its giant walks, chosen for the land there is: the giant needs ground
 * level enough for its feet all the way. The view likes to look the way the player will wake. Where the land falls away there it turns
 * just as far as it must, and where nothing round the Nest will do, no giant is seen.
 *
 * @param place the Nest, turned the way the outside view looks
 * @param hand  1 if the view stands to the right of the Nest and the giant comes from the left, -1 if they are the other way round
 * @param spot  where the view stands, or null: the scene stays in the player's own eyes
 * @param walk  the giant's way, or null if there is no ground for one
 */
public record SleepStage(Place place, int hand, double[] spot, Walk walk) {
    /** The ground as something heavy stands on it. */
    public interface Land {
        /** The height of the top of this column, water counted as ice and trees left out, or NaN if it isn't known. */
        double top(int x, int z);

        /** Whether a tree or the like stands on it. */
        boolean blocked(int x, int z);
    }

    /** Where the giant is, which way its body points (as {@link Math#atan2} of x and z), and how far it has walked. */
    public record Stand(double x, double y, double z, double way, double gone, double bows, double walks) {
        /** The ground round it as its body, drawn at a size, knows it: from its own feet, to its right and ahead. */
        public CreatureRig.GroundHeight ground(Land land, double size) {
            double fx = Math.sin(way), fz = Math.cos(way);
            return (right, on) -> (under(land, x + (fx * on - fz * right) * size, z + (fz * on + fx * right) * size) - y) / size;
        }
    }

    /** Half the ground a body's feet cover as it walks, along it and across, in blocks. */
    public record Feet(double along, double across) {
        /** Those of a body drawn at a size. */
        public static Feet of(CreatureRig rig, double size) {
            double along = 1, across = 0.6;
            for (int i = 0; i < 16; i++)
                for (var leg : rig.pose(new CreatureRig.Motion(i / 16.0, 0, 0, 1), CreatureRig.FLAT).legs()) {
                    along = Math.max(along, Math.abs(leg.foot().z()) * size);
                    across = Math.max(across, Math.abs(leg.foot().x()) * size);
                }
            return new Feet(along + 0.3, across + 0.3);
        }
    }

    /** How far off the giant is when it first shows, how far it goes on after it stopped, and how far apart the ground is read. */
    static final double FROM = 12.5, ON = 15.5, STEP = 0.5;
    /** How uneven that ground may be, and how steep; and how far over or under the Nest it may stop and may walk. */
    private static final double ROUGH = 1.3, STEEP = 0.5, STOPS = 1.6, WALKS = 5;
    /** How near its middle may come to the Nest's, so that it goes round the shell, and to the view. */
    private static final double SHELL = 4.3, EYE = 5.5;
    /** In place of a way on: it turns round and goes back as it came, where the land ends. */
    private static final int BACK = 1000;
    /** How far the view may turn from the way it likes, in degrees; how far ahead of the Nest the giant may stop; and how far its way may lean, coming and going. */
    private static final int[] TURNS = {0, 15, -15, 30, -30, 45, -45, 60, -60, 75, -75, 90, -90, 110, -110, 130, -130, 150, -150, 180};
    private static final double[] STOP = {5.4, 4.4, 6.6}, COMES = {0, 20, 40, 60}, GOES = {7, 25, 45, 65, BACK};
    private static final double SIDE = 8.6;

    /** @param feet the giant's, or null if there is none */
    public static SleepStage find(Place p, Spots.Ground g, Land land, Feet feet) {
        double[] spot = Sleep.spot(p, g, 1);
        SleepStage best = new SleepStage(p, 1, spot, null);
        if (spot == null || feet == null) return best;
        Map<Long, double[]> known = new HashMap<>();
        double least = Double.MAX_VALUE;
        for (int turn : TURNS) for (int hand = 1; hand >= -1; hand -= 2) {
            double cost = Math.abs(turn) / 12.0 + (hand < 0 ? 0.5 : 0);
            if (cost >= least) continue;
            Place q = p.turned(Math.toRadians(turn));
            double[] eye = Sleep.spot(q, g, hand);
            if (eye == null || !near(q, hand, eye)) continue; // moved round the Nest: the giant would not pass in the picture
            for (double stop : STOP) for (double in : COMES) for (double out : GOES) {
                double c = cost + Math.abs(stop - STOP[0]) * 0.5 + in / 40 + (out == BACK ? 2.5 : (out - GOES[0]) / 40);
                if (c >= least) continue;
                Walk w = Walk.over(q, hand, stop, Math.toRadians(in), out == BACK ? Double.NaN : Math.toRadians(out), eye, land, feet, known);
                if (w == null || c + w.trees * 0.4 >= least) continue;
                least = c + w.trees * 0.4;
                best = new SleepStage(q, hand, eye, w);
            }
        }
        return best;
    }

    private static boolean near(Place p, int hand, double[] eye) {
        double[] likes = Sleep.likes(p, hand);
        double a = Math.atan2(eye[0] - p.x(), eye[2] - p.z()) - Math.atan2(likes[0] - p.x(), likes[2] - p.z());
        return Math.cos(a) > Math.cos(Math.toRadians(20));
    }

    /** The giant's way: straight to where it stops by the shell, and straight on. */
    public static final class Walk {
        /** Where it stops, and the ways it comes and goes, in the world. */
        private final double sx, sz, inX, inZ, outX, outZ;
        /** The height it goes at, every {@link #STEP} of its way from {@link #FROM} before the stop. */
        private final double[] level;
        private final double nestX, nestZ;
        final int trees;

        private Walk(Place p, double sx, double sz, double[] in, double[] out, double[] level, int trees) {
            this.sx = sx;
            this.sz = sz;
            inX = in[0];
            inZ = in[2];
            outX = out[0];
            outZ = out[2];
            nestX = p.x();
            nestZ = p.z();
            this.level = level;
            this.trees = trees;
        }

        private static Walk over(Place p, int hand, double ahead, double in, double out, double[] eye, Land land, Feet feet, Map<Long, double[]> known) {
            boolean back = Double.isNaN(out);
            double[] at = p.at(-SIDE * hand, 0, ahead);
            double[] comes = p.way(Math.cos(in) * hand, 0, Math.sin(in));
            if (back) for (int i = 0; i < 12; i++) { // it turns through all of these, already going
                double off = i % 2 * 1.2, a = Math.PI * (i / 2) / 6;
                double[] way = p.way(Math.cos(a), 0, Math.sin(a));
                if (Double.isNaN(stands(at[0] - comes[0] * off, at[2] - comes[2] * off, way, land, feet, known))) return null;
            }
            double[] goes = back ? new double[]{-comes[0], 0, -comes[2]} : p.way(Math.cos(out) * hand, 0, Math.sin(out));
            int n = (int) Math.round((FROM + (back ? FROM : ON)) / STEP) + 1, stop = (int) Math.round(FROM / STEP), trees = 0;
            double[] level = new double[n];
            for (int k = 0; k < n; k++) {
                // The stop first, then outward: most ways that fail, fail there.
                int i = k <= stop ? stop - k : k;
                double s = i * STEP - FROM;
                double[] way = s <= 0 ? comes : goes;
                double x = at[0] + way[0] * s, z = at[2] + way[2] * s;
                if (Math.hypot(x - p.x(), z - p.z()) < SHELL || Math.hypot(x - eye[0], z - eye[2]) < EYE) return null;
                double h = stands(x, z, way, land, feet, known);
                if (Double.isNaN(h) || Math.abs(h - p.y()) > (Math.abs(s) < 1.5 ? STOPS : WALKS)) return null;
                if (Math.abs(s) < 1.5 && Double.isNaN(stands(x, z, s <= 0 ? goes : comes, land, feet, known))) return null; // it turns here
                level[i] = h;
                if (column(land, known, (int) Math.floor(x), (int) Math.floor(z))[1] > 0) trees++;
            }
            double[] smooth = new double[n];
            for (int i = 0; i < n; i++) {
                int c = 0;
                for (int j = Math.max(0, i - 3); j <= Math.min(n - 1, i + 3); j++, c++) smooth[i] += level[j];
                smooth[i] /= c;
            }
            return new Walk(p, at[0], at[2], comes, goes, smooth, trees);
        }

        /** How many places along the body the ground is read at. */
        private static final int N = 7;

        /** The height a body stands at here, facing this way, or NaN if its feet would not find the ground. */
        private static double stands(double x, double z, double[] way, Land land, Feet feet, Map<Long, double[]> known) {
            double sum = 0, tilt = 0, along = 0;
            double[] h = new double[N * 5];
            for (int i = 0; i < N * 5; i++) {
                double a = feet.along * (i / 5 - N / 2) / (N / 2), c = feet.across * (i % 5 - 2) / 2;
                h[i] = column(land, known, (int) Math.floor(x + way[0] * a - way[2] * c), (int) Math.floor(z + way[2] * a + way[0] * c))[0];
                if (Double.isNaN(h[i])) return Double.NaN;
                sum += h[i];
                tilt += h[i] * a;
                along += a * a;
            }
            double mid = sum / h.length, slope = tilt / along;
            if (Math.abs(slope) > STEEP) return Double.NaN;
            for (int i = 0; i < h.length; i++) if (Math.abs(h[i] - mid - slope * feet.along * (i / 5 - N / 2) / (N / 2)) > ROUGH) return Double.NaN;
            return mid;
        }

        private static double[] column(Land land, Map<Long, double[]> known, int x, int z) {
            return known.computeIfAbsent((long) x << 32 | z & 0xFFFFFFFFL, k -> new double[]{land.top(x, z), land.blocked(x, z) ? 1 : 0});
        }

        /** The giant now, or null while it isn't there. */
        public Stand at(double t) {
            Sleep.Giant g = Sleep.giant(t);
            if (g == null) return null;
            double s = Math.max(-FROM, Math.min((level.length - 1) * STEP - FROM, g.along()));
            double x = sx + (s <= 0 ? inX : outX) * s, z = sz + (s <= 0 ? inZ : outZ) * s;
            double i = (s + FROM) / STEP;
            int a = Math.min(level.length - 2, (int) i);
            // It turns to the way it goes on as it lifts its head again, away from the shell, and a little to the shell while it bends to it.
            double from = Math.atan2(inX, inZ), by = Math.IEEEremainder(Math.atan2(outX, outZ) - from, Math.PI * 2);
            double shell = Math.IEEEremainder(Math.atan2(nestX - x, nestZ - z) - from, Math.PI * 2);
            boolean back = Math.abs(by) > 3;
            if (back) by = shell > 0 ? -Math.PI : Math.PI;
            double way = from + by * (back ? soft(21.9, 23.5, t) : soft(22.2, 23.4, t)) + 0.33 * g.bows() * Math.signum(shell);
            return new Stand(x, mix(level[a], level[a + 1], clamp(i - a)), z, way, s, g.bows(), g.walks());
        }
    }

    /** The ground under a foot: a column's own top, run together over a hand's breadth at its edges so that nothing jumps. */
    public static double under(Land land, double x, double z) {
        double a = x - 0.5, b = z - 0.5;
        int ix = (int) Math.floor(a), iz = (int) Math.floor(b);
        double kx = soft(0.4, 0.6, a - ix), kz = soft(0.4, 0.6, b - iz);
        double p = land.top(ix, iz), q = land.top(ix + 1, iz), r = land.top(ix, iz + 1), s = land.top(ix + 1, iz + 1);
        return mix(kx <= 0 ? p : kx >= 1 ? q : mix(p, q, kx), kx <= 0 ? r : kx >= 1 ? s : mix(r, s, kx), kz);
    }
}
