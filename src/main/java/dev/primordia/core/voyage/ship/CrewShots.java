package dev.primordia.core.voyage.ship;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Where the view stands inside a ship for the shipmates' screen ({@code docs/ship-interiors.md}, "Shipmates"), and where the creatures stand in
 * it. The viewer always stands on a floor somebody could stand on, so never in a wall or outside the ship. Works in any whole coordinates.
 */
public final class CrewShots {
    private CrewShots() {}

    /** Whether nothing is in the way between two points. */
    public interface Sight {
        boolean clear(double[] from, double[] to);
    }

    /** Where the view stands, what it looks at, and the floor places in the picture that somebody can stand on, from the left to the right. */
    public record Look(double[] eye, double[] at, List<Rooms.Spot> stands) {}

    /** How high the viewer's eyes are over the floor, how high a creature's middle is, and how wide the view is, up and down (degrees). */
    public static final double EYE = 1.9, MIDDLE = 0.8, FOV = 60;
    /** The least two in one picture are apart (degrees and blocks). */
    static final double APART = 10, BLOCKS = 1.6;
    /** The nearest and the furthest somebody stands from the viewer, and the nearest if there is room, in blocks. */
    static final double NEAR = 3.1, FAR = 10, OFF = 4;
    /** Most places the view is tried from. */
    private static final int TRIES = 48;

    /** Where the whole crew gathers: at the longest table, or where the floor is widest. */
    public static Optional<Rooms.Spot> gather(Collection<Rooms.Spot> floor, Collection<Rooms.Spot> tables) {
        return floor.stream().min(Comparator.<Rooms.Spot>comparingDouble(s -> {
            int near = Math.min(6, (int) tables.stream().filter(t -> t.y() == s.y() && flat(t, s) < 4.5).count());
            return -floor.stream().filter(f -> f.y() == s.y() && flat(f, s) < 4.5).count() - 15.0 * near;
        }).thenComparing(CrewPaths.ORDER));
    }

    /**
     * The view with room for the most of {@code n} creatures before it, looking to {@code middle} or a few steps beside it.
     *
     * @param there where somebody stands already, whom nobody is to hide, or null
     * @param side  how far from the middle of the picture somebody may stand, to either side (degrees): {@link #side}
     */
    public static Optional<Look> group(List<Rooms.Spot> floor, Rooms.Spot middle, int n, @Nullable Rooms.Spot there, double side, Sight sight) {
        List<Rooms.Spot> to = new ArrayList<>(List.of(middle));
        for (int[] by : new int[][]{{3, 0}, {-3, 0}, {0, 3}, {0, -3}}) {
            Rooms.Spot s = new Rooms.Spot(middle.x() + by[0], middle.y(), middle.z() + by[1]);
            if (floor.contains(s)) to.add(s);
        }
        Look best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (Rooms.Spot from : tries(floor, middle, 2.5, 8)) {
            double[] eye = up(from, EYE);
            List<Rooms.Spot> seen = floor.stream().filter(s -> s.y() == from.y() && flat(s, from) >= NEAR && flat(s, from) <= FAR && whole(eye, s, sight)).toList();
            for (Rooms.Spot at : to) {
                if (flat(from, at) < 2) continue;
                List<Rooms.Spot> line = List.of();
                // Well apart and not too near; where there is no room for that, closer together.
                for (double apart : new double[]{APART, APART * 0.6}) for (boolean off : new boolean[]{true, false}) {
                    List<Rooms.Spot> more = line.size() >= n ? line : line(seen, eye, up(at, MIDDLE), n, there, side, apart, off);
                    if (more.size() > line.size()) line = more;
                }
                // Everyone in the picture first, then further back, where more of the room is seen, with nobody right before the viewer.
                double near = line.stream().mapToDouble(s -> flat(s, from)).min().orElse(0);
                double good = 10 * line.size() + Math.min(6, flat(from, middle)) - 4 * Math.max(0, OFF - near) - (at.equals(middle) ? 0 : 0.5);
                if (line.isEmpty() || good <= most) continue;
                most = good;
                best = new Look(eye, up(at, MIDDLE), line);
            }
        }
        return Optional.ofNullable(best);
    }

    /** The {@code side} for a picture so many times as wide as it is high: a little in from its edge. */
    public static double side(double wide) {
        return Math.min(38, 0.82 * Math.toDegrees(Math.atan(Math.tan(Math.toRadians(FOV / 2)) * wide)));
    }

    /** Whether somebody who stands there is seen from side to side. */
    private static boolean whole(double[] eye, Rooms.Spot s, Sight sight) {
        double[] p = up(s, 0.8);
        double dx = p[0] - eye[0], dz = p[2] - eye[2], far = Math.max(0.1, Math.hypot(dx, dz));
        for (double by : new double[]{-0.5, 0, 0.5}) if (!sight.clear(eye, new double[]{p[0] - dz / far * by, p[1], p[2] + dx / far * by})) return false;
        return sight.clear(eye, up(s, 0.35));
    }

    /** The view of one at work: from a few steps off, with what it works at in the picture too if that can be. */
    public static Optional<Look> work(List<Rooms.Spot> floor, Rooms.Spot stand, Rooms.Spot piece, Sight sight) {
        Look best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (Rooms.Spot from : tries(floor, stand, 1.9, 5.5)) {
            double[] eye = up(from, EYE), at = up(stand, MIDDLE), it = up(piece, 0.6);
            if (!sight.clear(eye, at) || !sight.clear(eye, up(stand, 0.3))) continue;
            // What it works at counts as seen up to its near side.
            double all = Math.sqrt(sq(eye, it)), k = Math.max(0, all - 0.9) / all;
            boolean seen = sight.clear(eye, new double[]{eye[0] + (it[0] - eye[0]) * k, eye[1] + (it[1] - eye[1]) * k, eye[2] + (it[2] - eye[2]) * k});
            int shown = 0; // how much of it is seen past seats and desks
            double dx = at[0] - eye[0], dz = at[2] - eye[2], flat = Math.max(0.1, Math.hypot(dx, dz));
            for (double side : new double[]{-0.45, 0.45}) for (double high : new double[]{0.35, 0.9})
                if (sight.clear(eye, new double[]{at[0] - dz / flat * side, stand.y() + high, at[2] + dx / flat * side})) shown++;
            double good = (seen ? 2 : 0) + shown - Math.abs(flat(from, stand) - 3.4) - (from.equals(piece) ? 9 : 0);
            if (good <= most) continue;
            most = good;
            best = new Look(eye, new double[]{at[0] * 0.7 + it[0] * 0.3, at[1], at[2] * 0.7 + it[2] * 0.3}, List.of(stand));
        }
        return Optional.ofNullable(best);
    }

    /** Places to look from, some of each distance. */
    private static List<Rooms.Spot> tries(List<Rooms.Spot> floor, Rooms.Spot to, double near, double far) {
        List<Rooms.Spot> all = floor.stream().filter(s -> s.y() == to.y() && flat(s, to) >= near && flat(s, to) <= far)
                .sorted(Comparator.<Rooms.Spot>comparingDouble(s -> flat(s, to)).thenComparing(CrewPaths.ORDER)).toList();
        if (all.size() <= TRIES) return all;
        List<Rooms.Spot> out = new ArrayList<>();
        for (int i = 0; i < TRIES; i++) out.add(all.get(i * all.size() / TRIES));
        return out;
    }

    /** Up to {@code n} of the places in sight, spread over the picture. {@code off}: nobody close to the viewer if that can be helped. */
    private static List<Rooms.Spot> line(List<Rooms.Spot> seen, double[] eye, double[] at, int n, @Nullable Rooms.Spot there, double side, double apart, boolean off) {
        double ahead = Math.atan2(at[2] - eye[2], at[0] - eye[0]);
        record Place(Rooms.Spot spot, double side, double far) {}
        List<Place> could = new ArrayList<>();
        List<Rooms.Spot> all = new ArrayList<>(seen);
        if (there != null) all.add(there);
        Place had = null;
        for (Rooms.Spot s : all) {
            double dx = s.x() + 0.5 - eye[0], dz = s.z() + 0.5 - eye[2], turn = Math.toDegrees(Math.atan2(dz, dx) - ahead);
            turn -= 360 * Math.round(turn / 360);
            Place p = new Place(s, turn, Math.hypot(dx, dz));
            if (s.equals(there)) had = p;
            else if (Math.abs(turn) <= side) could.add(p);
        }
        List<Place> out = new ArrayList<>();
        if (had != null) out.add(had);
        while (out.size() < n + (had == null ? 0 : 1)) {
            Place next = null;
            double most = Double.NEGATIVE_INFINITY;
            for (Place c : could) {
                double gap = 2 * side;
                boolean close = false;
                for (Place o : out) {
                    gap = Math.min(gap, Math.abs(o.side - c.side));
                    close |= flat(o.spot, c.spot) < BLOCKS;
                }
                if (close || gap < apart) continue;
                double good = Math.min(gap, 16) - (off ? 1.5 * Math.abs(c.far - 5) + 12 * Math.max(0, OFF - c.far) : 0) - (out.isEmpty() ? off ? Math.abs(c.side) : -Math.abs(c.side) : 0);
                if (good > most) {
                    most = good;
                    next = c;
                }
            }
            if (next == null) break;
            out.add(next);
        }
        out.remove(had);
        return out.stream().sorted(Comparator.comparingDouble(Place::side)).map(Place::spot).toList();
    }

    private static double[] up(Rooms.Spot s, double by) {
        return new double[]{s.x() + 0.5, s.y() + by, s.z() + 0.5};
    }

    private static double flat(Rooms.Spot a, Rooms.Spot b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z());
    }

    private static double sq(double[] a, double[] b) {
        return (a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]);
    }
}
