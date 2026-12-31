package dev.primordia.core.civ.vehicle;

import dev.primordia.core.civ.vehicle.AirRules.Kind;
import dev.primordia.core.civ.vehicle.AirRules.Shut;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * How a crew flies a vehicle of the air: when it takes off, how high it goes, how it gets round shut skies, and how it comes down.
 * It gives the same orders a player's keys do, and {@link AirRules} says what becomes of them. All numbers are ours. Pure.
 */
public final class AirPilot {
    private AirPilot() {}

    /** It takes off for a place at least this far away, and drives to a nearer one. */
    public static double worth(Kind k) {
        return k == Kind.BALLOON ? 24 : 64;
    }

    /** So far over the highest ground ahead it keeps, and so far ahead it looks for it. A balloon climbs where it is; a plane needs the way. */
    public static double clear(Kind k) {
        return k == Kind.BALLOON ? 6 : 14;
    }

    public static int looks(Kind k) {
        return k == Kind.BALLOON ? 12 : 48;
    }

    /** Between so much too low and so much too high it holds its height. */
    private static final double SLACK = 6;
    /** A plane this near where it is to land that doesn't face it flies on and comes round again: there is no room to turn. */
    private static final double ROOM = 70;
    /** How far before the place a plane touches down, in blocks: it rolls the rest. */
    private static final double ROLL = 6;

    /** What a pilot keeps in mind of the highest ground they saw ahead: while they turn away from a cliff to climb, it is still there. */
    public static final class Sight {
        /** Ticks it is kept: a whole turn of a plane and a little more. */
        private static final int KEEPS = 220;
        private double top = -Double.MAX_VALUE;
        private int left;

        /** The height to keep over, a tick later, where the highest ground ahead is this high now. */
        public double see(double ahead) {
            if (--left <= 0 || ahead >= top) {
                top = ahead;
                left = KEEPS;
            }
            return top;
        }
    }

    /** What it is told this tick: where to turn, whether to go on, and to climb (1), sink (-1) or neither. */
    public record Order(float yaw, boolean on, int lift) {}

    /**
     * How it is in the air now.
     *
     * @param dx    where it heads next, from where it is
     * @param far   how far it is from the place in the end, level
     * @param lands whether it is to come down there, and not to stay by it in the air
     * @param speed how fast it goes, in blocks a second
     * @param high  how far over the ground under it
     * @param rise  how far the highest ground ahead is over it: below 0 if it is under it
     * @param near  how near the place it has to come down
     * @param turn  the most it turns in a tick, degrees
     */
    public record Air(Kind kind, double dx, double dz, double far, boolean lands, float yaw, double speed, double high, double rise, double near, double turn) {}

    /** Whether to take off for a place {@code far} away. */
    public static boolean leaves(Kind k, double far, boolean storm, boolean shut) {
        return !storm && !shut && far >= worth(k);
    }

    public static Order fly(Air a) {
        float off = a.dx * a.dx + a.dz * a.dz < 1 ? 0 : CrewOrders.wrap(CrewOrders.yawTowards(a.dx, a.dz) - a.yaw);
        float to = a.yaw + (float) Math.max(-a.turn, Math.min(a.turn, off));
        double low = a.rise + clear(a.kind);
        int lift = low > 0 ? 1 : low < -SLACK ? -1 : 0;
        if (a.kind == Kind.BALLOON) {
            if (a.far <= Math.max(1.5, a.near - 1)) return new Order(a.yaw, false, a.lands ? -1 : lift);
            // It never goes on into what is as high as itself: it climbs first.
            return new Order(to, Math.abs(off) < 60 && a.rise < -2, lift);
        }
        if (a.lands && Math.abs(off) < 30 && a.far <= a.high / a.kind.down * Math.max(a.speed, VehicleTuning.TAKE_OFF) + ROLL) return new Order(to, a.high > 2, -1);
        if (a.rise > -4) return new Order(a.yaw + (float) a.turn, true, 1); // too steep ahead: round and up, until it is over it
        if (a.far < ROOM && Math.abs(off) > 45) return new Order(a.yaw, true, lift);
        return new Order(to, true, lift);
    }

    // ---- round shut skies -------------------------------------------------------------------------------------

    /** So far from the edge of a shut sky it keeps. */
    public static final double BERTH = 5;

    /** Where to come down for a place under a shut sky: the nearest spot to it that is under an open one. A place under an open sky is its own. */
    public static double[] outside(List<Shut> all, double x, double z) {
        double[] best = {x, z};
        if (!AirRules.shut(grown(all, BERTH - 1), x, z)) return best;
        List<Shut> wide = grown(all, BERTH - 1);
        double least = Double.MAX_VALUE;
        List<double[]> tries = corners(all);
        for (Shut s : all) {
            double r = s.reach() + BERTH, rz = s.reachZ() + BERTH;
            tries.addAll(List.of(new double[]{s.x() - r, z}, new double[]{s.x() + r, z}, new double[]{x, s.z() - rz}, new double[]{x, s.z() + rz}));
        }
        for (double[] t : tries) {
            double d = Math.hypot(t[0] - x, t[1] - z);
            if (d < least && !AirRules.shut(wide, t[0], t[1])) {
                least = d;
                best = t;
            }
        }
        return best;
    }

    /** The next place to head for on the shortest way from one spot to another round the shut skies; straight on where there is none. */
    public static double[] next(List<Shut> all, double x, double z, double tx, double tz) {
        double[] goal = {tx, tz};
        // One it is in already it may leave any way.
        List<Shut> in = grown(all, BERTH - 1).stream().filter(s -> !AirRules.shut(List.of(s), x, z)).toList();
        if (open(in, x, z, tx, tz)) return goal;
        List<double[]> at = new ArrayList<>();
        at.add(goal);
        for (double[] c : corners(all)) if (!AirRules.shut(in, c[0], c[1])) at.add(c);
        double[] far = new double[at.size()];
        Arrays.fill(far, Double.MAX_VALUE);
        far[0] = 0;
        boolean[] done = new boolean[at.size()];
        double best = Double.MAX_VALUE;
        double[] next = goal;
        while (true) {
            int i = -1;
            for (int j = 0; j < far.length; j++) if (!done[j] && far[j] < Double.MAX_VALUE && (i < 0 || far[j] < far[i])) i = j;
            if (i < 0 || far[i] >= best) return next;
            done[i] = true;
            double[] a = at.get(i);
            double here = Math.hypot(a[0] - x, a[1] - z);
            // At a corner already, it is the one after that which counts.
            if (here > 2 && far[i] + here < best && open(in, x, z, a[0], a[1])) {
                best = far[i] + here;
                next = a;
            }
            for (int j = 0; j < far.length; j++) {
                double[] b = at.get(j);
                double by = far[i] + Math.hypot(b[0] - a[0], b[1] - a[1]);
                if (!done[j] && by < far[j] && open(in, a[0], a[1], b[0], b[1])) far[j] = by;
            }
        }
    }

    private static List<Shut> grown(List<Shut> all, double by) {
        return all.stream().map(s -> s.grown(by)).toList();
    }

    private static List<double[]> corners(List<Shut> all) {
        List<double[]> out = new ArrayList<>();
        for (Shut s : all) for (int i = -1; i <= 1; i += 2) for (int j = -1; j <= 1; j += 2) out.add(new double[]{s.x() + i * (s.reach() + BERTH), s.z() + j * (s.reachZ() + BERTH)});
        return out;
    }

    /** Whether the straight way from one spot to another is in none of them. */
    static boolean open(List<Shut> all, double x, double z, double tx, double tz) {
        for (Shut s : all) {
            double from = 0, to = 1;
            double[][] axes = {{x - s.x(), tx - x, s.reach()}, {z - s.z(), tz - z, s.reachZ()}};
            for (double[] a : axes) {
                if (Math.abs(a[1]) < 1e-9) {
                    if (Math.abs(a[0]) >= a[2]) to = -1;
                    continue;
                }
                double p = (-a[2] - a[0]) / a[1], q = (a[2] - a[0]) / a[1];
                from = Math.max(from, Math.min(p, q));
                to = Math.min(to, Math.max(p, q));
            }
            if (from < to - 1e-9) return false;
        }
        return true;
    }
}
