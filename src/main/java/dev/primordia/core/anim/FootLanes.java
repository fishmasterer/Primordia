package dev.primordia.core.anim;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Where each foot of a body stands so that no foot goes through another as it walks: neighbours on one side swing past one another, so they go in
 * lanes, one nearer the body's middle and one further out, and feet that share a lane swing together ({@link GaitPlanner}) and are kept a foot's
 * length apart. A foot is moved for good and not from step to step, so one on the ground still stays where it was put.
 */
public final class FootLanes {
    /**
     * A foot as it is drawn at rest, in blocks.
     *
     * @param index the leg, as the rig counts them
     * @param side  -1 left, 0 the middle, 1 right
     * @param x     how far out from the body's middle its ankle is, and {@code z} how far forward its hip: the foot swings about there
     * @param in    how far the foot reaches from there toward the middle, {@code out} away from it, {@code front} and {@code back} along the body
     * @param shin  half as wide as its shin is, which stays so when the foot is drawn smaller
     * @param reach the leg's length, and {@code hip} how far out it starts
     */
    public record Foot(int index, int side, double x, double z, double in, double out, double front, double back, double shin, double reach, double hip) {
        public Foot {
            in = Math.max(in, shin);
            out = Math.max(out, shin);
        }

        Foot sized(double k) { return new Foot(index, side, x, z, in * k, out * k, front * k, back * k, shin, reach, hip); }
    }

    /** How a body stands: each foot's way from where it would be, as {@link #find} has it or null, and how far toes are held together, 0 to 1. */
    public record Stance(Vec3[] feet, double fold) {}

    private FootLanes() {}

    /** Air between two feet, in blocks: what a bent back and spread toes take up. */
    static final double AIR = 0.09;
    /** How far a shin leans over the ground behind or before its foot at the ends of a step, of the step. */
    static final double LEAN = 0.35;
    /** How far out from its hip a foot stands before feet are drawn smaller instead, the furthest it ever does, and the furthest it is moved along the body, of its leg's length. */
    static final double WIDE = 0.22, MOST = 0.59, ALONG = 0.45;
    /** The smallest a foot is drawn, of its size, so that two abreast fit under a body. */
    static final double SMALL = 0.6;

    /**
     * How far out (x) and how far forward (z) to move each foot, by the leg's index, and by how much of its size to draw it smaller (y): null when they are clear as they are.
     *
     * @param step the longest step this body takes, in blocks
     */
    public static Vec3[] find(List<Foot> feet, double step) {
        int most = feet.stream().mapToInt(Foot::index).max().orElse(-1) + 1;
        Vec3[] by = new Vec3[most];
        java.util.Arrays.fill(by, Vec3.ZERO);
        boolean moved = false;
        for (int side = -1; side <= 1; side += 2) {
            int s = side;
            List<Foot> row = new ArrayList<>(feet.stream().filter(f -> f.side() == s).sorted(Comparator.comparingDouble(Foot::z).thenComparingInt(Foot::index)).toList());
            int n = row.size();
            if (n == 0) continue;
            boolean across = feet.stream().anyMatch(f -> f.side() == -s);
            double[] x = new double[n], z = new double[n];
            for (int i = 0; i < n; i++) {
                x[i] = row.get(i).x();
                z[i] = row.get(i).z();
                if (across) x[i] = Math.max(x[i], row.get(i).in() + AIR / 2); // clear of the one across from it
            }
            boolean pass = false;
            double small = 1;
            for (int i = 1; i < n; i++) pass |= z[i] - z[i - 1] < step + row.get(i - 1).front() + row.get(i).back();
            if (pass) {
                small = small(row, across);
                for (int i = 0; i < n; i++) {
                    row.set(i, row.get(i).sized(small));
                    x[i] = Math.max(row.get(i).x(), across ? row.get(i).in() + AIR / 2 : 0);
                }
                // Which of the two lanes is the outer one: that whose feet stand further out already, or with nothing in it the one with fewer feet.
                double[] out = new double[2];
                int[] count = new int[2];
                for (int i = 0; i < n; i++) {
                    out[i % 2] += x[i];
                    count[i % 2]++;
                }
                double more = out[1] / count[1] - out[0] / count[0];
                int outer = n % 2 == 1 ? 1 : more > 0.02 ? 1 : 0;
                double inEdge = 0, need = 0;
                for (int i = 0; i < n; i++) if (i % 2 != outer) inEdge = Math.max(inEdge, x[i] + row.get(i).out());
                for (int i = 0; i < n; i++) if (i % 2 == outer) need = Math.max(need, inEdge + AIR - (x[i] - row.get(i).in()));
                if (need > 0) {
                    // Half of it by drawing the inner ones in, as far as those across from them leave room, and the rest by setting the outer ones out.
                    double give = need / 2;
                    for (int i = 0; i < n; i++) if (i % 2 != outer) give = Math.min(give, Math.max(0, x[i] - (across ? row.get(i).in() + AIR / 2 : 0)));
                    for (int i = 0; i < n; i++) x[i] += i % 2 == outer ? need - give : -give;
                }
                spread(row, z, LEAN * step);
            }
            for (int i = 0; i < n; i++) {
                Foot f = row.get(i);
                Vec3 v = new Vec3(Math.min(x[i], Math.max(f.x(), f.hip() + MOST * f.reach())) - f.x(), 1 - small, clamp(z[i] - f.z(), ALONG * f.reach()));
                if (v.length() > 1e-4) moved = true;
                by[f.index()] = v;
            }
        }
        return moved ? by : null;
    }

    /** Whether any foot was set aside for another to pass: then all are, or none. */
    public static boolean passes(Vec3[] found) {
        if (found != null) for (Vec3 v : found) if (Math.abs(v.x()) > 0.02 || v.y() > 0) return true;
        return false;
    }

    /** What size feet have to be for two abreast to stand no further out than legs like these reach. */
    private static double small(List<Foot> row, boolean across) {
        double small = 1;
        for (int i = 1; i < row.size(); i++) {
            Foot a = row.get(i - 1), b = row.get(i);
            double inner = Math.min((across ? a.in() : 0) + a.out() + b.in(), (across ? b.in() : 0) + b.out() + a.in()), room = (a.hip() + b.hip()) / 2 + WIDE * Math.min(a.reach(), b.reach()) - 1.5 * AIR;
            small = Math.min(small, room / inner);
        }
        return Math.max(SMALL, small);
    }

    /** Sets feet that share a lane, every other one, a foot's length apart along the body. */
    private static void spread(List<Foot> row, double[] z, double lean) {
        int n = z.length;
        for (int round = 0; round < 12; round++) for (int i = 0; i + 2 < n; i++) {
            double lap = row.get(i).front() + row.get(i + 2).back() + lean - (z[i + 2] - z[i]);
            if (lap <= 0) continue;
            z[i] -= lap / 2;
            z[i + 2] += lap / 2;
        }
    }

    private static double clamp(double v, double most) { return Math.max(-most, Math.min(most, v)); }
}
