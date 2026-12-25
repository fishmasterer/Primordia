package dev.primordia.core.civ.vehicle;

import java.util.Optional;

/**
 * How a vehicle on rail wheels follows a track: which way it goes along the rails under it, over curves and slopes, and which way a crew
 * sets out to get somewhere. Pure: the game says what rails there are through {@link Track}.
 */
public final class RailRules {
    private RailRules() {}

    /** Blocks a second off the rails, whatever pulls it. */
    public static final double CRAWL = 2;
    /** The box it moves as on rails is this wide at most and this far off the ground, as a minecart's, so that it clears slopes and curves. */
    public static final double WIDE = 0.98, LIFT = 0.55;
    /** A vehicle that lies further across the rails than this (the cosine of it) drives over them and isn't put on them. */
    public static final double ACROSS = 0.35;
    /** How far off a rail's own height it may be and still be on it. */
    private static final double REACH = 0.75;
    /** The rails a crew looks along for its way, each way. */
    public static final int LOOK = 1024;

    /** One end of a rail, on the side of its block it leads out of; {@code up} when that end is a block higher. */
    public record End(int dx, int dz, boolean up) {
        double x() {
            return 0.5 + dx * 0.5;
        }

        double z() {
            return 0.5 + dz * 0.5;
        }

        double y() {
            return up ? 1 : 0;
        }
    }

    /** The game's own rail shapes, by its names for them. */
    public enum Shape {
        NORTH_SOUTH(0, -1, false, 0, 1, false), EAST_WEST(-1, 0, false, 1, 0, false),
        ASCENDING_EAST(-1, 0, false, 1, 0, true), ASCENDING_WEST(-1, 0, true, 1, 0, false),
        ASCENDING_NORTH(0, -1, true, 0, 1, false), ASCENDING_SOUTH(0, -1, false, 0, 1, true),
        SOUTH_EAST(0, 1, false, 1, 0, false), SOUTH_WEST(0, 1, false, -1, 0, false),
        NORTH_WEST(0, -1, false, -1, 0, false), NORTH_EAST(0, -1, false, 1, 0, false);

        public final End a, b;
        /** Along the ground, and along the rail, from one end to the other. */
        final double flat, length;

        Shape(int ax, int az, boolean aUp, int bx, int bz, boolean bUp) {
            a = new End(ax, az, aUp);
            b = new End(bx, bz, bUp);
            flat = Math.hypot(b.x() - a.x(), b.z() - a.z());
            length = Math.hypot(flat, b.y() - a.y());
        }

        public boolean slope() {
            return a.up || b.up;
        }
    }

    /** What rail there is in a block, or null. */
    @FunctionalInterface
    public interface Track {
        Shape at(int x, int y, int z);
    }

    /** A place on a rail: its block, its shape, and how far along it from {@link Shape#a} to {@link Shape#b}, 0 to 1. */
    public record Spot(int bx, int by, int bz, Shape shape, double t) {
        public double x() {
            return bx + shape.a.x() + (shape.b.x() - shape.a.x()) * t;
        }

        public double y() {
            return by + shape.a.y() + (shape.b.y() - shape.a.y()) * t;
        }

        public double z() {
            return bz + shape.a.z() + (shape.b.z() - shape.a.z()) * t;
        }

        /** The way along the ground from a to b, of length 1, or back. */
        public double headX(boolean on) {
            return (on ? 1 : -1) * (shape.b.x() - shape.a.x()) / shape.flat;
        }

        public double headZ(boolean on) {
            return (on ? 1 : -1) * (shape.b.z() - shape.a.z()) / shape.flat;
        }

        /** How far it rises for each block along the ground, that way. */
        public double rise(boolean on) {
            return (on ? 1 : -1) * (shape.b.y() - shape.a.y()) / shape.flat;
        }
    }

    /** Where it comes to, whether that is on from a to b of the rail there, and whether the track ends there. */
    public record Go(Spot at, boolean on, boolean end) {
        public double headX() {
            return at.headX(on);
        }

        public double headZ() {
            return at.headZ(on);
        }
    }

    /** The rail that something at this place is on. */
    public static Optional<Spot> on(Track track, double x, double y, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z), by = (int) Math.floor(y + 1e-3);
        for (int h = by; h >= by - 1; h--) {
            Shape s = track.at(bx, h, bz);
            if (s == null) continue;
            double dx = s.b.x() - s.a.x(), dz = s.b.z() - s.a.z();
            double t = Math.clamp(((x - bx - s.a.x()) * dx + (z - bz - s.a.z()) * dz) / (s.flat * s.flat), 0, 1);
            Spot at = new Spot(bx, h, bz, s, t);
            if (Math.abs(at.y() - y) <= REACH) return Optional.of(at);
        }
        return Optional.empty();
    }

    /** Whether something that heads this way goes on from a to b, or empty when it lies across the rails. */
    public static Optional<Boolean> along(Spot at, double headX, double headZ) {
        double cos = at.headX(true) * headX + at.headZ(true) * headZ;
        return Math.abs(cos) < ACROSS ? Optional.empty() : Optional.of(cos > 0);
    }

    /** Where it is after this many blocks along the track. It stops just inside the last rail when the track ends. */
    public static Go go(Track track, Spot from, boolean on, double far) {
        Spot at = from;
        for (int i = 0; i < 4096; i++) {
            double left = (on ? 1 - at.t : at.t) * at.shape.length;
            if (far < left - 1e-6) return new Go(moved(at, on, far), on, false);
            Go next = next(track, at, on);
            if (next == null) return new Go(moved(at, on, Math.max(0, left - 0.01)), on, true);
            far = Math.max(1e-6, far - left);
            at = next.at;
            on = next.on;
        }
        return new Go(at, on, false);
    }

    private static Spot moved(Spot s, boolean on, double far) {
        return new Spot(s.bx, s.by, s.bz, s.shape, Math.clamp(s.t + (on ? far : -far) / s.shape.length, 0, 1));
    }

    /** The start of the rail that joins on to this one that way, or null. */
    private static Go next(Track track, Spot s, boolean on) {
        End out = on ? s.shape.b : s.shape.a;
        int x = s.bx + out.dx, z = s.bz + out.dz, y = s.by + (out.up ? 1 : 0);
        for (int h = y; h >= y - 1; h--) {
            Shape n = track.at(x, h, z);
            if (n == null) continue;
            for (End in : new End[]{n.a, n.b})
                if (in.dx == -out.dx && in.dz == -out.dz && in.up == (h < y)) return new Go(new Spot(x, h, z, n, in == n.a ? 0 : 1), in == n.a, false);
        }
        return null;
    }

    /**
     * The way a crew goes along the track to get to a place, as a heading along the ground, or empty when the track comes no nearer than
     * here. It takes the way that leads nearest to it, as far as rails can be seen.
     *
     * @param y how high the place is, or NaN when that doesn't matter
     */
    public static Optional<double[]> way(Track track, Spot from, double x, double y, double z) {
        double best = far(from, x, y, z) - 2;
        double[] out = null;
        for (boolean first : new boolean[]{true, false}) {
            Spot at = from;
            boolean on = first;
            for (int i = 0; i < LOOK; i++) {
                Go n = next(track, at, on);
                if (n == null || n.at.bx == from.bx && n.at.by == from.by && n.at.bz == from.bz) break;
                at = n.at;
                on = n.on;
                double d = far(new Spot(at.bx, at.by, at.bz, at.shape, 0.5), x, y, z);
                if (d >= best) continue;
                best = d;
                out = new double[]{from.headX(first), from.headZ(first)};
            }
        }
        return Optional.ofNullable(out);
    }

    private static double far(Spot s, double x, double y, double z) {
        double flat = Math.hypot(s.x() - x, s.z() - z);
        return Double.isNaN(y) ? flat : Math.hypot(flat, s.y() - y);
    }
}
