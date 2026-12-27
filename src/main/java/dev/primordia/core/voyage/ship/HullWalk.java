package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.ShipMesh;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Walking on a ship: its modules are solid, and whoever stands on them goes where the ship goes. All of it is worked out on the
 * ship's own grid, in blocks of rig space ({@link ShipMesh}), so a ship that turns, climbs or leans is as firm as one that stands.
 */
public final class HullWalk {
    private HullWalk() {}

    /** This far into a box still counts as at its side: what is lost to rounding never drops anyone through a deck. */
    private static final double SKIN = 0.05;
    /** Feet this near to a deck rest on it. */
    private static final double REST = 0.02;
    /** Someone this far over a deck they jumped from, or past its edge, still goes with the ship. */
    public static final double AIR = 3, EDGE = 0.7;

    /**
     * Where a step ends.
     *
     * @param at     the middle of the feet
     * @param ground whether they stand on the ship
     * @param touch  whether the ship changed the step at all
     */
    public record Step(double[] at, boolean ground, boolean touch) {}

    /** The solid boxes of a ship, low and high corners. */
    public static List<double[]> boxes(ShipLayout l) {
        return boxes(l, ShipLayout.ACROSS, ShipLayout.UP, p -> true);
    }

    /**
     * The solid boxes of what is built from modules.
     *
     * @param across how many blocks wide and long a cell of it is
     * @param up     and how high
     * @param firm   which modules are solid at all
     */
    public static List<double[]> boxes(ShipLayout l, double across, double up, Predicate<ShipLayout.Placed> firm) {
        float[] o = ShipMesh.model(l).origin();
        List<double[]> out = new ArrayList<>();
        for (ShipLayout.Placed p : l.modules()) {
            if (!firm.test(p)) continue;
            List<float[]> all = ShipMesh.cells(p);
            List<ShipMesh.Box> of = p.variant().map(ModuleVariant::boxes).orElse(List.of());
            for (int i = 0; i < all.size(); i++) {
                if (of.get(i).moves() != ShipMesh.Moves.STILL) continue; // gear and ramps fold away; a ramp that is down has its own steps (ShipRamp)
                double[] b = new double[6];
                for (int k = 0; k < 6; k++) b[k] = (all.get(i)[k] + o[k % 3] / ShipLayout.side(k % 3)) * (k % 3 == 1 ? up : across);
                out.add(b);
            }
        }
        return List.copyOf(out);
    }

    /** How far a place is from the nearest of the boxes, squared; 0 in one. */
    public static double apart(List<double[]> hull, double[] at) {
        double least = Double.MAX_VALUE;
        for (double[] b : hull) {
            double sum = 0;
            for (int k = 0; k < 3; k++) {
                double d = Math.max(0, Math.max(b[k] - at[k], at[k] - b[k + 3]));
                sum += d * d;
            }
            least = Math.min(least, sum);
        }
        return least;
    }

    /**
     * Whether someone with their feet here can't get away from a ship by themselves: the middle of them is in one of its boxes,
     * or there is a box over them and one every way they could walk.
     */
    public static boolean shut(List<double[]> hull, double[] feet, double high) {
        double[] at = {feet[0], feet[1] + high / 2, feet[2]};
        if (apart(hull, at) == 0) return true;
        if (!meets(hull, at, 0, 1, 0)) return false;
        for (int i = 0; i < 16; i++) if (!meets(hull, at, Math.cos(i * Math.PI / 8), 0, Math.sin(i * Math.PI / 8))) return false;
        return true;
    }

    /** Whether a line from a place this way comes to a box. */
    private static boolean meets(List<double[]> hull, double[] at, double... way) {
        for (double[] b : hull) {
            double from = 0, to = Double.MAX_VALUE;
            for (int k = 0; k < 3 && from <= to; k++) {
                if (Math.abs(way[k]) < 1e-9) {
                    if (at[k] < b[k] || at[k] > b[k + 3]) to = -1;
                    continue;
                }
                double one = (b[k] - at[k]) / way[k], two = (b[k + 3] - at[k]) / way[k];
                from = Math.max(from, Math.min(one, two));
                to = Math.min(to, Math.max(one, two));
            }
            if (from <= to) return true;
        }
        return false;
    }

    /** Whether a place is on a ship, or in the air just over it. */
    public static boolean over(List<double[]> hull, double[] at) {
        for (double[] b : hull)
            if (at[0] > b[0] - EDGE && at[0] < b[3] + EDGE && at[2] > b[2] - EDGE && at[2] < b[5] + EDGE && at[1] > b[4] - SKIN && at[1] < b[4] + AIR) return true;
        return false;
    }

    /**
     * One step past a ship's boxes.
     *
     * @param by       where they want to go from {@code from}
     * @param half     half as wide as they are, and {@code high} how high
     * @param up       how high a step they take without a jump
     * @param standing whether they stood on the ship before
     */
    public static Step walk(List<double[]> hull, double[] from, double[] by, double half, double high, double up, boolean standing) {
        List<double[]> near = new ArrayList<>();
        for (double[] b : hull) if (reaches(b, from, by, half, high, up) && !inside(b, from, half, high)) near.add(b);
        double[] at = from.clone();
        // A deck right under the feet counts as stood on, also in a step that doesn't go down.
        double want = by[1] <= 0 ? by[1] - REST : by[1], fall = sweep(near, at, 1, want, half, high);
        boolean ground = by[1] <= 0 && fall > want + 1e-9;
        at[1] += ground || by[1] > 0 ? fall : by[1];
        double[] flat = across(near, at, by, half, high);
        if ((ground || standing) && stopped(flat, at, by)) {
            double[] over = at.clone();
            over[1] += sweep(near, over, 1, up, half, high);
            double[] far = across(near, over, by, half, high);
            if (gone(far, at) > gone(flat, at) + 1e-6) {
                double down = sweep(near, far, 1, at[1] - far[1], half, high);
                boolean lands = down > at[1] - far[1] + 1e-9;
                far[1] += down;
                flat = far;
                ground |= lands;
            }
        }
        boolean touch = ground || stopped(flat, from, by) || Math.abs(flat[1] - from[1] - by[1]) > 1e-9;
        return new Step(flat, ground, touch);
    }

    private static double[] across(List<double[]> near, double[] at, double[] by, double half, double high) {
        double[] out = at.clone();
        int first = Math.abs(by[0]) >= Math.abs(by[2]) ? 0 : 2;
        for (int k : new int[]{first, 2 - first}) out[k] += sweep(near, out, k, by[k], half, high);
        return out;
    }

    private static boolean stopped(double[] to, double[] from, double[] by) {
        return Math.abs(to[0] - from[0] - by[0]) > 1e-9 || Math.abs(to[2] - from[2] - by[2]) > 1e-9;
    }

    private static double gone(double[] to, double[] from) {
        return Math.hypot(to[0] - from[0], to[2] - from[2]);
    }

    private static double low(double[] at, int k, double half) {
        return k == 1 ? at[1] : at[k] - half;
    }

    private static double top(double[] at, int k, double half, double high) {
        return k == 1 ? at[1] + high : at[k] + half;
    }

    private static boolean reaches(double[] b, double[] at, double[] by, double half, double high, double up) {
        for (int k = 0; k < 3; k++) {
            double more = Math.abs(by[k]) + up + SKIN;
            if (b[k] > top(at, k, half, high) + more || b[k + 3] < low(at, k, half) - more) return false;
        }
        return true;
    }

    /** Whether they are in a box already, as when a ship came down round them: it lets them out. */
    private static boolean inside(double[] b, double[] at, double half, double high) {
        for (int k = 0; k < 3; k++) if (b[k] > top(at, k, half, high) - SKIN || b[k + 3] < low(at, k, half) + SKIN) return false;
        return true;
    }

    /** How far they get along one axis. */
    private static double sweep(List<double[]> near, double[] at, int k, double by, double half, double high) {
        if (by == 0) return 0;
        double out = by;
        for (double[] b : near) {
            boolean beside = false;
            for (int j = 0; j < 3; j++) {
                double skin = j == 1 ? SKIN : 1e-3;
                if (j != k && (b[j] > top(at, j, half, high) - skin || b[j + 3] < low(at, j, half) + skin)) beside = true;
            }
            if (beside) continue;
            if (by < 0 && low(at, k, half) >= b[k + 3] - SKIN) out = Math.max(out, b[k + 3] - low(at, k, half));
            if (by > 0 && top(at, k, half, high) <= b[k] + SKIN) out = Math.min(out, b[k] - top(at, k, half, high));
        }
        return out;
    }
}
