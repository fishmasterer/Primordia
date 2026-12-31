package dev.primordia.core.voyage;

import dev.primordia.core.voyage.ship.HullWalk;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.core.voyage.ship.ShipLayout;

import java.util.List;
import java.util.Optional;

/**
 * How a ship is drawn in until its docking collar meets what it docks to: another ship's collar, the bay door of a ship that is
 * being boarded, or a berth. The ship turns so that the two openings face each other and comes as near as the two hulls allow; a
 * short sleeve closes what is left between them. Pure.
 */
public final class DockRules {
    private DockRules() {}

    /** The shortest and the longest sleeve between two openings, and by how much it grows while the hulls would touch, in blocks. */
    public static final double LEAST = 0.5, MOST = 16, STEP = 0.5;
    /** How fast a ship is drawn in, in blocks a tick, and the least and most ticks that takes. */
    private static final double PACE = 0.3;
    public static final int SOONEST = 20, LATEST = 80;
    /** Two hulls that share less than this are only touching. */
    private static final double TOUCH = 0.05;

    /**
     * An opening that a ship docks by or docks to: the middle of its face, and the level way out of it, of length one.
     */
    public record Port(double x, double y, double z, double ox, double oz) {
        /** The port a doorway makes: a berth's. */
        public static Port of(ShipDoor.Frame f) {
            return new Port(f.x(), f.y() + ShipDoor.HIGH / 2, f.z(), f.ox(), f.oz());
        }

        /** A port of a ship's own space as it is in the world, for a ship that lies so. */
        public Port placed(Pose at) {
            double[] p = turned(x, z, at.yaw), o = turned(ox, oz, at.yaw);
            return new Port(at.x + p[0], at.y + y, at.z + p[1], o[0], o[1]);
        }
    }

    /** Where a ship is, and which way it faces in degrees. */
    public record Pose(double x, double y, double z, float yaw) {
        /** On the way from here to another pose, from 0 to 1: it starts and stops gently, and turns the short way round. */
        public Pose towards(Pose to, double done) {
            double t = Math.max(0, Math.min(1, done)), s = t * t * (3 - 2 * t);
            return t >= 1 ? to : new Pose(x + (to.x - x) * s, y + (to.y - y) * s, z + (to.z - z) * s, (float) (yaw + wrap(to.yaw - yaw) * s));
        }

        public double apart(Pose o) {
            return Math.sqrt((x - o.x) * (x - o.x) + (y - o.y) * (y - o.y) + (z - o.z) * (z - o.z));
        }
    }

    private static double[] turned(double x, double z, float yaw) {
        double a = -Math.toRadians(yaw), cos = Math.cos(a), sin = Math.sin(a);
        return new double[]{x * cos + z * sin, z * cos - x * sin};
    }

    private static double wrap(double degrees) {
        double d = degrees % 360;
        return d >= 180 ? d - 360 : d < -180 ? d + 360 : d;
    }

    /** The opening of the first module of a kind, in the ship's own space, or empty without one that opens to a side. */
    public static Optional<Port> port(ShipLayout l, ModuleKind kind) {
        return ShipMesh.opening(l, kind).flatMap(at -> {
            double dx = at[1][0] - at[0][0], dz = at[1][2] - at[0][2], len = Math.hypot(dx, dz);
            return len < 1e-6 ? Optional.empty() : Optional.of(new Port(at[0][0], at[0][1], at[0][2], dx / len, dz / len));
        });
    }

    /** Where a ship lies when its own opening ({@code mine}, in its own space) faces another so many blocks off. */
    public static Pose meet(Port mine, Port to, double gap) {
        double a = Math.atan2(-to.ox, -to.oz) - Math.atan2(mine.ox, mine.oz);
        float yaw = (float) wrap(-Math.toDegrees(a));
        double[] c = turned(mine.x, mine.z, yaw);
        return new Pose(to.x + to.ox * gap - c[0], to.y - mine.y, to.z + to.oz * gap - c[1], yaw);
    }

    /**
     * How long the sleeve between two ships has to be: the shortest at which their hulls don't touch. Both openings and both hulls
     * are in their own ship's space.
     */
    public static double gap(Port mine, List<double[]> hull, Port to, List<double[]> other) {
        for (double g = LEAST; g < MOST; g += STEP) if (clear(meet(mine, to, g), hull, other)) return g;
        return MOST;
    }

    public static double gap(ShipLayout mine, Port by, ShipLayout other, Port to) {
        return gap(by, HullWalk.boxes(mine), to, HullWalk.boxes(other));
    }

    private static boolean clear(Pose at, List<double[]> hull, List<double[]> other) {
        for (double[] h : hull) {
            // Openings face along the grid, so a turned box of the hull is a box still.
            double[] a = turned(h[0], h[2], at.yaw), b = turned(h[3], h[5], at.yaw);
            double x0 = at.x + Math.min(a[0], b[0]), x1 = at.x + Math.max(a[0], b[0]), z0 = at.z + Math.min(a[1], b[1]), z1 = at.z + Math.max(a[1], b[1]);
            double y0 = at.y + h[1], y1 = at.y + h[4];
            for (double[] o : other)
                if (Math.min(x1, o[3]) - Math.max(x0, o[0]) > TOUCH && Math.min(y1, o[4]) - Math.max(y0, o[1]) > TOUCH && Math.min(z1, o[5]) - Math.max(z0, o[2]) > TOUCH) return false;
        }
        return true;
    }

    /** The boxes of a ship's hull in the world as it lies there, drawn in a little so that touching isn't being in the way: x, y and z from, then to. */
    public static List<double[]> hull(ShipLayout l, Pose at) {
        double in = 0.1;
        return HullWalk.boxes(l).stream().map(h -> {
            double x0 = Double.MAX_VALUE, z0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
            for (int i = 0; i < 4; i++) {
                double[] c = turned(h[i % 2 * 3], h[2 + i / 2 * 3], at.yaw);
                x0 = Math.min(x0, c[0]);
                x1 = Math.max(x1, c[0]);
                z0 = Math.min(z0, c[1]);
                z1 = Math.max(z1, c[1]);
            }
            return new double[]{at.x + x0 + in, at.y + h[1] + in, at.z + z0 + in, at.x + x1 - in, at.y + h[4] - in, at.z + z1 - in};
        }).filter(b -> b[3] > b[0] && b[4] > b[1] && b[5] > b[2]).toList();
    }

    /** How many ticks a ship takes from one pose to another. */
    public static int ticks(Pose from, Pose to) {
        double turn = Math.abs(wrap(to.yaw - from.yaw)) / 4;
        return (int) Math.max(SOONEST, Math.min(LATEST, Math.max(from.apart(to) / PACE, turn)));
    }
}
