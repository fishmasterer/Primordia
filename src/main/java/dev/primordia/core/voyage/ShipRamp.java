package dev.primordia.core.voyage;

import dev.primordia.core.voyage.ShipMesh.Face;
import dev.primordia.core.voyage.ShipMesh.Moves;
import dev.primordia.core.voyage.ship.ShipAnim;
import dev.primordia.core.voyage.ship.ShipAnim.Motion;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleUnaryOperator;

/**
 * A ramp that swings down from a bay door, and how it lies on the ground there is. A ramp in leaves runs them out as far as it
 * must at a comfortable slope; one that still falls short lies steeper, and on higher ground it lies flatter. It is drawn that
 * way ({@link #laid}) and walked on that way ({@link #steps}).
 *
 * @param hinge what it swings on, in blocks of rig space
 * @param out   which way it lies from there: 1 or -1 along x or z
 * @param from  how far it reaches to one side along the other of the two, and {@code to} to the other, in blocks of rig space
 * @param shut  how long it is with its leaves in, and {@code most} with all of them out, in blocks
 * @param faces its faces as its module's file has them, in pixels of rig space
 */
public record ShipRamp(double[] hinge, int[] out, double from, double to, double shut, double most, List<Face> faces) {
    /** How steep it lies when it can run out far enough, at most, and up onto higher ground, in degrees. */
    private static final double SLOPE = 40, STEEP = 55, RISE = -20;
    /** How far its last leaf lies under its hinge, in blocks. */
    private static final double THICK = 3 / 16.0;
    /** Its foot this near to the ground is on it, in blocks. */
    public static final double REST = 0.15;
    /** How far apart the ground under it is looked at, in blocks. */
    public static final double LOOK = 0.25;
    /** How long a step of it is for whoever walks on it, and how thick, in blocks. */
    private static final double STEP = 0.125, DEEP = 0.3;

    /** How it lies: how many degrees down from level, how long it is run out, and how far its foot is over the ground, in blocks. */
    public record Lie(double angle, double length, double gap) {
        /** How far out from the hinge its foot is. */
        public double reach() {
            return length * Math.cos(Math.toRadians(angle));
        }
    }

    /** Every ramp among a ship's faces. */
    static List<ShipRamp> of(List<Face> faces) {
        Map<Integer, List<Face>> by = new LinkedHashMap<>();
        for (Face f : faces) if (hinge(f) != null) by.computeIfAbsent(f.cell(), c -> new ArrayList<>()).add(f);
        List<ShipRamp> out = new ArrayList<>();
        for (List<Face> some : by.values()) {
            Motion hinge = hinge(some.get(0));
            int along = Math.abs(hinge.way()[2]) > 0.5f ? 0 : 2, side = 2 - along;
            double shut = 0, most = 0, from = 1e9, to = -1e9, middle = 0;
            for (Face f : some) {
                Motion leaf = leaf(f);
                for (float[] c : f.corners()) {
                    double far = Math.abs(c[along] - hinge.at()[along]);
                    middle += c[along] - hinge.at()[along];
                    shut = Math.max(shut, far);
                    most = Math.max(most, far + (leaf == null ? 0 : Math.abs(leaf.from())));
                    from = Math.min(from, c[side]);
                    to = Math.max(to, c[side]);
                }
            }
            int[] way = new int[3];
            way[along] = middle < 0 ? -1 : 1;
            out.add(new ShipRamp(new double[]{hinge.at()[0] / 16.0, hinge.at()[1] / 16.0, hinge.at()[2] / 16.0}, way, from / 16, to / 16, shut / 16, most / 16, List.copyOf(some)));
        }
        return List.copyOf(out);
    }

    /** What a ramp swings on, or null. */
    private static Motion hinge(Face f) {
        return f.box().moves() != Moves.RAMP ? null : f.motions().stream().filter(m -> m.on() == ShipAnim.On.RAMP && m.does() == ShipAnim.Does.SWING).findFirst().orElse(null);
    }

    /** How a leaf of a ramp runs out, or null. */
    private static Motion leaf(Face f) {
        return f.motions().stream().filter(m -> m.on() == ShipAnim.On.RAMP && m.does() == ShipAnim.Does.SLIDE).findFirst().orElse(null);
    }

    /** A place on the ship this far out from the hinge and this far to its side, 0 to 1 from one edge to the other, at the hinge's height. */
    public double[] spot(double far, double across) {
        double side = from + (to - from) * across;
        return new double[]{out[0] == 0 ? side : hinge[0] + out[0] * far, hinge[1], out[2] == 0 ? side : hinge[2] + out[2] * far};
    }

    /** How it lies on flat ground as high as the ship stands. */
    public Lie flat() {
        double down = Math.max(0, hinge[1] - THICK), length = Math.max(shut, Math.min(most, down / Math.sin(Math.toRadians(SLOPE))));
        double angle = Math.min(STEEP, Math.toDegrees(Math.asin(Math.min(1, down / length))));
        return new Lie(angle, length, down - length * Math.sin(Math.toRadians(angle)));
    }

    /**
     * How it lies on this ground: swung down until something holds it up, and run out so far that its foot is what does. The
     * shortest that is no steeper than {@link #SLOPE}, else the least steep, else the one that hangs least.
     *
     * @param ground how high the ground is so far out from the hinge, in blocks over the ship's own foot
     */
    public Lie on(DoubleUnaryOperator ground) {
        double[] high = new double[(int) Math.ceil(most / LOOK) + 1];
        boolean even = true;
        for (int i = 0; i < high.length; i++) {
            high[i] = ground.applyAsDouble(i * LOOK);
            even &= Math.abs(high[i]) < 1e-6;
        }
        if (even) return flat();
        Lie best = null;
        int tries = most - shut < 0.05 ? 0 : 24;
        for (int i = 0; i <= tries; i++) {
            Lie l = swung(shut + (tries == 0 ? 0 : (most - shut) * i / tries), high);
            if (l.gap <= REST && l.angle <= SLOPE) return l;
            if (best == null || (l.gap <= REST ? best.gap > REST || l.angle < best.angle : l.gap < best.gap - 1e-6)) best = l;
        }
        return best;
    }

    private Lie swung(double length, double[] high) {
        double top = hinge[1] - THICK, angle = STEEP;
        for (int i = 1; i < high.length && i * LOOK <= length * Math.cos(Math.toRadians(angle)); i++)
            angle = Math.min(angle, Math.toDegrees(Math.atan2(top - high[i], i * LOOK)));
        angle = Math.max(RISE, angle);
        // Its foot lies between two places looked at: up to the ground there.
        for (int i = 0; i < 4 && gap(length, angle, high) < -1e-6; i++)
            angle = Math.max(RISE, Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, (top - under(length, angle, high)) / length)))));
        return new Lie(angle, length, gap(length, angle, high));
    }

    private double gap(double length, double angle, double[] high) {
        return hinge[1] - THICK - length * Math.sin(Math.toRadians(angle)) - under(length, angle, high);
    }

    /** How high the ground is under its foot. */
    private static double under(double length, double angle, double[] high) {
        return high[Math.min(high.length - 1, (int) Math.round(length * Math.cos(Math.toRadians(angle)) / LOOK))];
    }

    /** What someone on foot walks on: small steps down from the door, as boxes for {@link dev.primordia.core.voyage.ship.HullWalk}. */
    public List<double[]> steps(Lie l) {
        List<double[]> all = new ArrayList<>();
        double reach = l.reach(), down = Math.tan(Math.toRadians(l.angle)) + THICK / reach;
        int n = (int) Math.ceil(reach / STEP);
        for (int i = 0; i < n; i++) {
            double[] a = spot(reach * i / n, 0), b = spot(reach * (i + 1) / n, 1);
            double top = hinge[1] - down * reach * (i + 0.5) / n;
            all.add(new double[]{Math.min(a[0], b[0]), top - DEEP, Math.min(a[2], b[2]), Math.max(a[0], b[0]), top, Math.max(a[2], b[2])});
        }
        return all;
    }

    /** Its faces, opening to lie like this. */
    List<Face> laid(Lie l) {
        float share = most > shut ? (float) ((l.length - shut) / (most - shut)) : 0;
        List<Face> all = new ArrayList<>(faces.size());
        for (Face f : faces) {
            Motion hinge = hinge(f);
            all.add(new Face(f.box(), f.side(), f.corners(), f.w(), f.h(), f.u(), f.v(), f.cell(), f.motions().stream().map(m -> m.on() != ShipAnim.On.RAMP ? m
                    : new Motion(m.does(), m.on(), m == hinge ? Math.signum(m.from()) * (float) l.angle : m.from() * share, m.to(), m.at(), m.way(), m.tool(), m.span(), m.ease())).toList(), f.open()));
        }
        return all;
    }

    /** Whether a face is a ramp's. */
    static boolean has(Face f) {
        return hinge(f) != null;
    }
}
