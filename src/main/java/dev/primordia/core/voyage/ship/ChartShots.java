package dev.primordia.core.voyage.ship;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Where the view stands for the Chart room's lit table and the Lab's bench, and where what hangs in the light is. The picture is laid out for a
 * viewer so far off ({@link Stand}) and drawn smaller where the room lets them stand nearer only, so it always looks the same.
 */
public final class ChartShots {
    private ChartShots() {}

    /**
     * Where the view stands and what it looks at.
     *
     * @param ahead the way the viewer looks, flat and one block long
     * @param of    the middle of what hangs in the light
     * @param size  how large it is: 1 as laid out
     */
    public record Look(double[] eye, double[] at, double[] ahead, double[] of, double size, double fov) {
        /** A place in the light, from its middle: ahead of the viewer, to their right and up, in the measure it is laid out in. */
        public double[] place(double on, double right, double up) {
            return new double[]{of[0] + (ahead[0] * on - ahead[1] * right) * size, of[1] + up * size, of[2] + (ahead[1] * on + ahead[0] * right) * size};
        }
    }

    /**
     * How a screen is laid out: how far off its viewer is, how high their eyes and what hangs in the light are over the floor, how far over that
     * they look and how far past it, and how wide they see, up and down, in degrees.
     */
    public record Stand(double far, double eye, double hangs, double over, double past, double fov) {}

    /** From over the Chart table, looking down on it, and from across the Lab, with its floor in the picture. */
    public static final Stand CHART = new Stand(2.7, 2.45, 1.32, 0.1, 0.25, 74), LAB = new Stand(3.55, 1.75, 1.32, -0.37, 0, 62);

    /** The view of a piece, from a floor somebody could stand on, or empty where there is no room before it. */
    public static Optional<Look> look(Collection<Rooms.Spot> floor, Rooms.Spot piece, Stand s) {
        Look best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (Side d : new Side[]{Side.FRONT, Side.RIGHT, Side.BACK, Side.LEFT}) {
            int wide = 0;
            for (int far = 1; far <= Math.round(s.far); far++) {
                if (!floor.contains(step(piece, d, far, 0))) break;
                for (int side : new int[]{-1, 1}) if (floor.contains(step(piece, d, far, side))) wide++;
                double good = far * 3 + wide;
                if (good <= most) continue;
                most = good;
                double off = Math.min(s.far, far + 0.3), k = off / s.far;
                double x = piece.x() + 0.5, z = piece.z() + 0.5;
                double[] eye = {x + d.x * off, piece.y() + s.eye, z + d.z * off}, of = {x, piece.y() + s.eye - (s.eye - s.hangs) * k, z};
                best = new Look(eye, new double[]{x - d.x * s.past * k, of[1] + s.over * k, z - d.z * s.past * k}, new double[]{-d.x, -d.z}, of, k, s.fov);
            }
        }
        return Optional.ofNullable(best);
    }

    /** How far off the Greenhouse's beds are looked at from, how high the eyes are and where they look, and how wide they see. */
    private static final double BEDS_FAR = 3.7, BEDS_EYE = 1.85, BEDS_AT = 1.1, BEDS_FOV = 64, BEDS_WIDEST = 84;
    /** How high the soil of a bed is: what is laid out over the beds is laid out from there. */
    public static final double SOIL = 0.62;

    /**
     * The view of the Greenhouse's beds along a wall, from across the room: from as far as there is floor to stand on, and seeing wider where that
     * is near. Its middle is that of the beds, on their soil, and nothing is drawn smaller. Empty where there is no floor before them.
     */
    public static Optional<Look> beds(Collection<Rooms.Spot> floor, List<GrowBeds.Bed> beds) {
        if (beds.isEmpty()) return Optional.empty();
        GrowBeds.Bed one = beds.get(beds.size() / 2);
        Side back = one.wall().opposite();
        int far = 0;
        while (far < Math.ceil(BEDS_FAR) && floor.contains(step(one.at(), back, far + 1, 0))) far++;
        if (far == 0) return Optional.empty();
        double off = Math.min(BEDS_FAR, far + 0.35), x = beds.stream().mapToDouble(b -> b.middle()[0]).average().orElseThrow(), z = beds.stream().mapToDouble(b -> b.middle()[2]).average().orElseThrow();
        int y = one.at().y();
        double fov = Math.min(BEDS_WIDEST, 2 * Math.toDegrees(Math.atan(Math.tan(Math.toRadians(BEDS_FOV / 2)) * BEDS_FAR / off)));
        return Optional.of(new Look(new double[]{x + back.x * off, y + BEDS_EYE, z + back.z * off}, new double[]{x, y + BEDS_AT, z}, new double[]{-back.x, -back.z}, new double[]{x, y + SOIL, z}, 1, fov));
    }

    private static Rooms.Spot step(Rooms.Spot s, Side d, int by, int aside) {
        return new Rooms.Spot(s.x() + d.x * by + d.z * aside, s.y(), s.z() + d.z * by + d.x * aside);
    }

    /** Where creatures stand in the room for the Lab's light, the first nearest: ahead of the bench and to the right of it. */
    private static final double[][] STANDS = {{-1.0, 1.3}, {-0.85, -1.6}, {0.05, -0.9}};
    public static final int STANDING = STANDS.length;

    /**
     * Where up to {@link #STANDING} creatures stand, as x, y, z of their feet: as laid out where there is floor, else on the nearest free floor
     * in the picture. Fewer in a room with no floor for all.
     */
    public static List<double[]> stands(Collection<Rooms.Spot> floor, Rooms.Spot piece, Look l, int n) {
        List<double[]> out = new java.util.ArrayList<>();
        for (int i = 0; i < Math.min(n, STANDING); i++) {
            double[] want = l.place(STANDS[i][0], STANDS[i][1], 0), best = null;
            double least = Double.MAX_VALUE;
            for (Rooms.Spot f : floor) {
                if (f.y() != piece.y()) continue;
                boolean in = f.x() == (int) Math.floor(want[0]) && f.z() == (int) Math.floor(want[2]);
                double[] at = in ? new double[]{want[0], f.y(), want[2]} : new double[]{f.x() + 0.5, f.y(), f.z() + 0.5};
                double dx = at[0] - l.eye[0], dz = at[2] - l.eye[2], on = dx * l.ahead[0] + dz * l.ahead[1], aside = Math.abs(dz * l.ahead[0] - dx * l.ahead[1]);
                if (on < 1.2 || aside > on * 0.85 || out.stream().anyMatch(o -> Math.hypot(o[0] - at[0], o[2] - at[2]) < 0.8)) continue;
                double d = Math.hypot(at[0] - want[0], at[2] - want[2]);
                if (d < least) {
                    least = d;
                    best = at;
                }
            }
            if (best != null) out.add(best);
        }
        return out;
    }

    /** One of the places in the light: ahead of its middle, to the right, up, and how large what is there is. */
    public record Slot(double on, double right, double up, double r) {
        public Slot toward(Slot o, double k) {
            return new Slot(on + (o.on - on) * k, right + (o.right - right) * k, up + (o.up - up) * k, r + (o.r - r) * k);
        }
    }

    /** Where the chosen place hangs, where the ship is, and the others behind them. */
    public static final Slot CHOSEN = new Slot(-1.05, 0.97, 0.63, 0.33), HERE = new Slot(-0.5, -1.12, 0.36, 0.15);
    public static final List<Slot> OTHERS = List.of(new Slot(0.95, -0.32, 0.66, 0.2), new Slot(1.3, 0.62, 1.0, 0.17), new Slot(0.95, -1.5, 0.98, 0.18));

    /**
     * Which of {@code n} places hang in the light beside the chosen one: the next in line, never one twice.
     * Each keeps its slot for as long as it is among them.
     */
    public static List<Integer> beside(int n, int chosen, List<Integer> before) {
        java.util.Set<Integer> want = new java.util.LinkedHashSet<>();
        for (int i = 1; i < n && want.size() < OTHERS.size(); i++) want.add(Math.floorMod(chosen + i, n));
        Integer[] out = new Integer[OTHERS.size()];
        for (int i = 0; i < Math.min(out.length, before.size()); i++) if (before.get(i) != null && want.remove(before.get(i))) out[i] = before.get(i);
        var left = want.iterator();
        for (int i = 0; i < out.length && left.hasNext(); i++) if (out[i] == null) out[i] = left.next();
        return java.util.Arrays.asList(out);
    }

    /** A place on the way from one to another, {@code k} from 0 to 1: up in a bow and down again. */
    public static double[] way(double[] a, double[] b, double k, double bow) {
        double[] m = {(a[0] + b[0]) / 2, (a[1] + b[1]) / 2 + bow, (a[2] + b[2]) / 2}, out = new double[3];
        for (int i = 0; i < 3; i++) out[i] = (1 - k) * (1 - k) * a[i] + 2 * k * (1 - k) * m[i] + k * k * b[i];
        return out;
    }
}
