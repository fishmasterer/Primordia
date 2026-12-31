package dev.primordia.core.moment;

import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarSystem;
import dev.primordia.core.moment.LightRing.Light;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * What happens when a star is won, second by second ({@link VoyageBeats.Kind#STAR}): first where it was decided, then from above the star. There
 * a ring leaves the sun, each world it goes over raises a light in the town's colour, and ships come in the way that won it. Places round the
 * star are in the galaxy map's own units, x and y on the plane and h over it, with the sun at 0.
 */
public final class StarBeats {
    private StarBeats() {}

    /** When the picture goes from the ground to over the star, and when the ring sets out there, in the whole one and in the short one. */
    public static final double OVER = 4, SETS_OUT = 4.4, SHORT_SETS_OUT = VoyageBeats.Kind.STAR.from(false) + 0.35;
    /** How far the ring runs, how long it takes in either, and the nearest and furthest orbit. */
    public static final double FAR = 3.95, LASTS = 2.1, SHORT_LASTS = 1.6, IN = 1.45, OUT = 3.2;
    private static final double GIANT = 0.42, WORLD = 0.33, MOON = 0.15, MOON_AT = 0.62;

    public static LightRing ring(boolean whole) { return new LightRing(0, 0, 0, FAR, whole ? SETS_OUT : SHORT_SETS_OUT, whole ? LASTS : SHORT_LASTS); }

    /** How large its sun is. */
    public static double sun(Star.Kind kind) {
        return switch (kind) {
            case RED -> 0.56;
            case BLUE -> 0.68;
            case BLACK_HOLE -> 0.4;
            default -> 0.62;
        };
    }

    // ---- its worlds -------------------------------------------------------------------------------------------------

    /**
     * One thing that goes round the star.
     *
     * @param world its number among the star's worlds, or -1 for a giant
     * @param giant its number among its giants, or -1
     * @param round what it goes round, x and y, and {@code orbit} how far from it
     */
    public record Body(int world, int giant, double x, double y, double size, double[] round, double orbit) {
        /** The second the ring goes over it. */
        public double passed(LightRing ring) {
            double away = Math.hypot(x, y);
            for (double t = ring.starts(); t < ring.starts() + ring.lasts(); t += 0.02) if (ring.radius(t) >= away) return t;
            return ring.starts() + ring.lasts();
        }
    }

    /**
     * Where a star's worlds and giants are, from the numbers the galaxy map gets ({@link StarSystem#packWorlds}).
     *
     * @param gone worlds that were broken for good
     */
    public static List<Body> bodies(int[] worlds, int[] giants, int[] gone) {
        record Path(int orbit, int world, int giant, int bearing) {}
        List<Path> paths = new ArrayList<>();
        for (int g = 0; g < giants.length; g++) paths.add(new Path(StarSystem.orbit(giants[g]), -1, g, StarSystem.bearing(giants[g])));
        for (int w = 0; w < worlds.length; w++) if (!StarSystem.moon(worlds[w]) && !has(gone, w)) paths.add(new Path(StarSystem.orbit(worlds[w]), w, -1, StarSystem.bearing(worlds[w])));
        paths.sort(Comparator.comparingInt(Path::orbit));
        double[] sun = {0, 0};
        List<Body> out = new ArrayList<>();
        int n = paths.size();
        for (int i = 0; i < n; i++) {
            Path p = paths.get(i);
            double far = n == 1 ? (IN + OUT) / 2 : IN + (OUT - IN) * i / (n - 1), a = Math.toRadians(p.bearing - 90), room = n == 1 ? 1 : (OUT - IN) / (n - 1);
            out.add(new Body(p.world, p.giant, Math.cos(a) * far, Math.sin(a) * far, Math.min(p.giant >= 0 ? GIANT : WORLD, Math.max(0.16, room * 0.45)), sun, far));
        }
        for (int w = 0; w < worlds.length; w++) {
            int of = StarSystem.giant(worlds[w]);
            if (!StarSystem.moon(worlds[w]) || has(gone, w)) continue;
            Body giant = out.stream().filter(b -> b.giant == of).findFirst().orElse(null);
            if (giant == null) continue;
            double a = Math.toRadians(StarSystem.bearing(worlds[w]) - 90);
            out.add(new Body(w, -1, giant.x + Math.cos(a) * MOON_AT, giant.y + Math.sin(a) * MOON_AT, MOON, new double[]{giant.x, giant.y}, MOON_AT));
        }
        return out;
    }

    private static boolean has(int[] some, int one) {
        for (int i : some) if (i == one) return true;
        return false;
    }

    // ---- the view ---------------------------------------------------------------------------------------------------

    /** How far off the view stands: near enough for the ring to fill the picture, whatever its shape. {@code wide} is its width over its height. */
    public static double off(double wide, double t) { return (7.2 - 0.5 * Ease.soft(OVER, VoyageBeats.Kind.STAR.length, t)) * Math.max(1, 1.7 / Math.max(0.4, wide)); }

    /** The way it looks, x and y: with the furthest world near the front, to the right of the sun, as the ships come from the left, and turning slowly. */
    public static double[] looks(List<Body> bodies, double t) {
        double a = bodies.stream().filter(b -> b.world < 0 || b.round[0] == 0 && b.round[1] == 0).max(Comparator.comparingDouble(Body::orbit)).map(b -> Math.atan2(b.y, b.x)).orElse(0.0);
        a += Math.PI + 0.85 + 0.03 * (t - OVER);
        return new double[]{Math.cos(a), Math.sin(a)};
    }

    // ---- the ships --------------------------------------------------------------------------------------------------

    /**
     * A ship in the picture.
     *
     * @param ours   the town's, or the empire's
     * @param right  how far right of the sun it is as the view looks, {@code away} how far behind it, and {@code h} how high
     * @param toRight the way its nose points, with {@code toAway}
     * @param wreck  it doesn't fly any more, and turns as it drifts
     * @param k      how much of it there is, 0 to 1
     */
    public record Ship(boolean ours, double right, double away, double h, double toRight, double toAway, double bank, boolean wreck, double size, double k) {}

    /** The ships at a second. {@code s} is counted from when the ring sets out; {@code few} is for a machine with less to give. */
    public static List<Ship> ships(Light way, double s, boolean few, boolean theirs) {
        List<Ship> out = new ArrayList<>();
        switch (way) {
            case TRADE -> { // freighters come in one behind the other, from beside the view to the sun
                for (int i = 0; i < (few ? 3 : 6); i++) {
                    double u = 0.6 + 0.13 * s - 0.17 * i, v = u + 0.01;
                    if (u <= 0.02 || u >= 0.97) continue;
                    double[] at = lane(u), next = lane(v);
                    out.add(new Ship(i % 2 == 1 || !theirs, at[0], at[1], 0.12, next[0] - at[0], next[1] - at[1], 3 * Math.sin(s + i), false, 0.62, Ease.soft(0.02, 0.1, u) * (1 - Ease.soft(0.88, 0.97, u))));
                }
            }
            case FORCE -> { // warships line up behind the ring, and what it came through drifts
                int n = few ? 3 : 5;
                for (int i = 0; i < n; i++) {
                    double back = i - (n - 1) / 2.0, x = -2.3 + 0.5 * s - 0.28 * Math.abs(back) + 0.42 * back, y = -1.75 + 0.36 * back;
                    out.add(new Ship(true, x, y, 0.15 + 0.05 * (i % 2), 1, 0.16, 2 * Math.sin(s * 1.3 + i), false, 0.7, 1));
                }
                if (theirs) for (int i = 0; i < (few ? 1 : 3); i++)
                    out.add(new Ship(false, 1.6 + 0.5 * i + 0.04 * s, 0.1 - 0.75 * i, 0.3 + 0.12 * i, Math.cos(i * 2.1 + s * 0.35), Math.sin(i * 2.1 + s * 0.35), 60 + 40 * i + 22 * s, true, 0.55, 1));
            }
            default -> { // theirs and the town's own, in turn, on one circle round the sun
                int n = few ? 4 : 6;
                for (int i = 0; i < n; i++) {
                    double a = 2 * Math.PI * i / n + 0.55 * s, r = 1.18;
                    out.add(new Ship(i % 2 == 0 || !theirs, r * Math.cos(a), r * Math.sin(a), 0.1, -Math.sin(a), Math.cos(a), 12, false, 0.5, 1));
                }
            }
        }
        return out;
    }

    /** The way the freighters take, 0 to 1: right of the sun, and behind it. */
    private static double[] lane(double u) {
        double v = 1 - u;
        double[] a = {-3.4, -2.6}, b = {-1.3, -2.1}, c = {0.9, -0.9};
        return new double[]{v * v * a[0] + 2 * u * v * b[0] + u * u * c[0], v * v * a[1] + 2 * u * v * b[1] + u * u * c[1]};
    }

    // ---- where it was decided ---------------------------------------------------------------------------------------

    /** Where one stands, east and south of the middle, and what they face; {@code late} from 0 to 1 tells one of a crowd from the next. */
    public record Spot(double x, double z, double yaw, double size, double late) {}

    private static Spot spot(double x, double z, double toX, double toZ, double size, double late) { return new Spot(x, z, CityBeats.facing(x, z, toX, toZ), size, late); }

    /** The one who won it. */
    public static Spot hero(Light way) {
        return switch (way) {
            case TRADE -> spot(-1.9, 0, 0, 0, 1.1, 0);
            case INFLUENCE -> spot(-1.9, 2, 0, 0, 1.05, 0);
            default -> spot(-1.1, 1, 2.6, 2, 1.15, 0);
        };
    }

    /** The town's own beside them. */
    public static List<Spot> ours(Light way, boolean few) {
        List<Spot> out = switch (way) {
            case TRADE -> List.of(spot(-3.7, -1.1, 0, 0, 0.95, 0.2), spot(-3.9, 1, 0, 0, 1, 0.6));
            case INFLUENCE -> List.of(spot(-2.9, 0.2, 0, 0, 0.95, 0.4));
            default -> List.of(spot(-2.9, 0.1, 3, 2, 1, 0.1), spot(-3.5, 2, 3, 2, 0.95, 0.4), spot(-4.8, 0.7, 3, 2, 1.05, 0.6), spot(-2.6, -1.8, 3, 2, 0.95, 0.9));
        };
        return few ? out.subList(0, (out.size() + 1) / 2) : out;
    }

    /** The star's own people. The first of them, for Trade, is their ruler. */
    public static List<Spot> theirs(Light way, boolean few) {
        List<Spot> out = new ArrayList<>();
        switch (way) {
            case TRADE -> out.addAll(List.of(spot(1.9, 0, 0, 0, 1.25, 0), spot(3.8, -1.3, 0, 0, 0.95, 0.3), spot(3.9, 1, 0, 0, 1, 0.6), spot(5.3, -0.1, 0, 0, 0.95, 0.9)));
            case INFLUENCE -> { // a circle round the fire, open towards the view
                int n = 8;
                for (int i = 0; i < n; i++) {
                    double a = Math.toRadians(-205 + 250.0 * i / (n - 1));
                    double x = 3 * Math.cos(a), z = 3 * Math.sin(a);
                    if (x < -2.1 && z > -0.9) continue; // the town's own stand there
                    out.add(spot(x, z, 0, 0, i % 3 == 1 ? 0.7 : 0.95, (i + 0.5) / n));
                }
            }
            default -> {
                for (int i = 0; i < 6; i++) out.add(spot(2.3 + 1.5 * (i % 3), i < 3 ? 0.5 : 2.3, -1.1, 1, 0.95 + 0.05 * (i % 2), (i + 0.5) / 6));
            }
        }
        return few ? out.subList(0, (out.size() + 1) / 2) : out;
    }

    /** The view there, from the middle: where the eye is and what it looks at. */
    public static double[][] eye(Light way, double t) {
        double k = Ease.soft(0, OVER, t);
        return switch (way) {
            case TRADE -> new double[][]{{0.7 - 0.7 * k, 2.4 - 0.2 * k, 7.6 - 1.2 * k}, {0, 1.5, 0}};
            case INFLUENCE -> new double[][]{{1.4 - 0.8 * k, 3.2 - 0.9 * k, 8.4 - 0.4 * k}, {0, 1.4 + 2.2 * Ease.soft(2, OVER, t), 0}};
            default -> new double[][]{{0.8, 1.7, 8.8 - 0.8 * k}, {0.3, 2.2 + 0.9 * k, 0}};
        };
    }

    public static final double SEALED = CityBeats.SEALED;
}
