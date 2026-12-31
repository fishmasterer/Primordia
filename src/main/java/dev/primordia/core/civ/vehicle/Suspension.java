package dev.primordia.core.civ.vehicle;

import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.ArrayList;
import java.util.List;

/**
 * How a vehicle on land rides over uneven ground: every wheel, leg or track feels for the ground under it, the body lies on what they find
 * and is sprung, and each wheel goes up and down by itself to stay on the ground. It is worked out from where a design's wheels are, so it
 * is right for any design. Looks only: the box a vehicle moves as stays level and goes up a step at once.
 */
public final class Suspension {
    private Suspension() {}

    /** Where a wheel touches the ground, across to the left and along from the vehicle's foot in blocks, and its part's cell ({@link ShipMesh#cellKey}), or -1 for one that is drawn with the body. */
    public record Wheel(double x, double z, int cell) {}

    /** What the ground is like. */
    public interface Ground {
        /** There is a wall here, and nothing to stand on. */
        double WALL = Double.POSITIVE_INFINITY;
        /** There is no ground here, as far down as a wheel could reach. */
        double HOLE = Double.NEGATIVE_INFINITY;

        /** How high the ground is at a place across and along from the foot, looked for from a step over {@code from} on down. Heights are over the foot. */
        double top(double x, double z, double from);
    }

    /** The most a body tips its nose and its side on land, in degrees. */
    public static final double NOSE = 26, LEAN = 16;
    /** How far a wheel goes down and up from where it is on the level, and how far one over a hole hangs, in blocks. */
    public static final double TRAVEL = 0.6, UP = 0.9, HANGS = 0.4;
    /** How far a body sinks between its wheels at most: its foot stands on the highest ground under its middle, which would go through its floor. */
    private static final double CLEARS = 0.4;
    /** How much a body with its wheels close together holds itself level, in square blocks. */
    private static final double STIFF = 0.35;

    /** Where a design's wheels are; for one from before parts, at the corners of its body. */
    public static List<Wheel> wheels(VehicleDesign d) {
        if (d.frame() == null) {
            VehicleMesh.Frame f = VehicleMesh.frame(d.chassis());
            double x = f.hw() * VehicleTuning.BIG, z = f.hl() * VehicleTuning.BIG * 0.7;
            return List.of(new Wheel(-x, -z, -1), new Wheel(x, -z, -1), new Wheel(-x, z, -1), new Wheel(x, z, -1));
        }
        ShipLayout l = d.frame().layout();
        float[] o = ShipMesh.model(l).origin();
        double size = FrameStats.size(l);
        List<Wheel> out = new ArrayList<>();
        for (Placed p : l.modules()) {
            if (VehicleParts.spec(p).map(s -> s.group() != VehiclePartSpec.Group.WHEELS).orElse(true)) continue;
            // One longer than a cell, such as a track, feels the ground all along.
            for (ShipLayout.Cell c : p.cells())
                out.add(new Wheel(size * (c.x() + 0.5 + o[0] / ShipLayout.WIDE), size * (c.z() + 0.5 + o[2] / ShipLayout.WIDE), ShipMesh.cellKey(p.x(), p.y(), p.z())));
        }
        return List.copyOf(out);
    }

    /** How high the ground is under a wheel: followed there from the foot a block at a time, so that a roof or a wall beside it is never taken for ground. */
    public static double under(Ground g, double x, double z) {
        double far = Math.hypot(x, z), at = 0;
        int steps = Math.max(1, (int) Math.ceil(far));
        for (int i = 0; i <= steps; i++) {
            double k = i / (double) steps, h = g.top(x * k, z * k, at);
            if (h == Ground.WALL) return at;
            if (h != Ground.HOLE) at = h;
            else if (i == steps) return at - HANGS;
        }
        return at;
    }

    /** How high a wheel of this radius stands: it is round, so it begins to go up a step before its middle is there. */
    public static double stands(Ground g, Wheel w, double radius) {
        double reach = 0.7 * radius, less = radius - Math.sqrt(radius * radius - reach * reach);
        return Math.max(under(g, w.x(), w.z()), Math.max(under(g, w.x(), w.z() + reach), under(g, w.x(), w.z() - reach)) - less);
    }

    /** How high each wheel of a vehicle stands whose cells are this many blocks a side. */
    public static double[] stands(Ground g, List<Wheel> wheels, double size) {
        double[] out = new double[wheels.size()];
        for (int i = 0; i < out.length; i++) out[i] = stands(g, wheels.get(i), size / 2);
        return out;
    }

    /** How a body lies on wheels that stand this high, its rise over the foot: the plane nearest to all of them. */
    public static Handling.Lie lie(List<Wheel> wheels, double[] high) {
        int n = wheels.size();
        if (n == 0) return Handling.Lie.LEVEL;
        double mx = 0, mz = 0, mh = 0;
        for (int i = 0; i < n; i++) {
            mx += wheels.get(i).x() / n;
            mz += wheels.get(i).z() / n;
            mh += high[i] / n;
        }
        double xx = STIFF * n, zz = STIFF * n, xz = 0, xh = 0, zh = 0;
        for (int i = 0; i < n; i++) {
            double x = wheels.get(i).x() - mx, z = wheels.get(i).z() - mz, h = high[i] - mh;
            xx += x * x;
            zz += z * z;
            xz += x * z;
            xh += x * h;
            zh += z * h;
        }
        double det = xx * zz - xz * xz, across = (xh * zz - zh * xz) / det, along = (zh * xx - xh * xz) / det;
        double nose = Math.clamp(Math.toDegrees(Math.atan(along)), -NOSE, NOSE), lean = Math.clamp(Math.toDegrees(Math.atan(across)), -LEAN, LEAN);
        return new Handling.Lie(nose, lean, Math.max(-CLEARS, mh - Math.tan(Math.toRadians(lean)) * mx - Math.tan(Math.toRadians(nose)) * mz));
    }

    /** How far each wheel is off its place on a body that lies like this, to stand on its own ground; those of one part go together. */
    public static double[] travel(List<Wheel> wheels, double[] high, Handling.Lie lie, double middle) {
        double[] out = new double[wheels.size()];
        for (int i = 0; i < out.length; i++) {
            Wheel w = wheels.get(i);
            double sum = 0;
            int n = 0;
            for (int j = 0; j < out.length; j++) if (j == i || w.cell() >= 0 && wheels.get(j).cell() == w.cell()) {
                sum += high[j] - Handling.tipped(lie, middle, wheels.get(j).x(), 0, wheels.get(j).z())[1];
                n++;
            }
            out[i] = Math.clamp(sum / n, -TRAVEL, UP);
        }
        return out;
    }

    /** How much higher a body must be that lies like this, so that no wheel is in the ground though it is up as far as it goes. */
    public static double sunk(List<Wheel> wheels, double[] high, Handling.Lie lie, double middle) {
        double most = 0;
        for (int i = 0; i < wheels.size(); i++) most = Math.max(most, high[i] - Handling.tipped(lie, middle, wheels.get(i).x(), 0, wheels.get(i).z())[1] - UP);
        return most;
    }

    /** What is left of a wheel's speed on the steepest way up, a block for a block, and what one gains on the way down. Legs go the same. */
    public static final double UPHILL = 0.7, DOWNHILL = 1.15;

    /** The share of its speed a vehicle makes for on ground that rises this much for each block ahead. */
    public static double pull(double rises) {
        double k = Math.clamp(rises, -1, 1);
        return k > 0 ? 1 - (1 - UPHILL) * k : 1 - (DOWNHILL - 1) * k;
    }
}
