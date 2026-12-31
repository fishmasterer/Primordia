package dev.primordia.core.moment;

import dev.primordia.core.civ.Ending;

import java.util.ArrayList;
import java.util.List;

/**
 * The fourteen seconds in which the Civilization stage ends (docs/city-moments.md): you at the foot of the Unity Spire, then what each
 * {@link Ending} looks like, its card, and the stars. Places are from the middle of the Spire Stone, or of the Hall's block where no Spire
 * stands: x east, z south and y up from where feet stand.
 */
public final class EndingBeats {
    private EndingBeats() {}

    public static final double LENGTH = 14;
    /** The second the look of the ending begins, its card comes, and the stars come out. */
    public static final double OPENS = 3, CARD = 9, STARS = 12;
    /** The last banner climbs from here until the look begins. */
    public static final double CLIMBS = 0.8;
    /** How high the light stands: over the Spire's gold, or over the roof of a Hall. */
    /** The colour of a union, where one colour stands for all of its rulers'. */
    public static final int UNITED = 0xFFF0C8;
    public static final double SPIRE_TOP = 17, HALL_TOP = 14;
    /** The most rulers that stand in the ring, and how far out. */
    public static final int RULERS = 8;
    private static final double RING = 8.2;

    // ---- the cities ---------------------------------------------------------------------------------------------------------

    /**
     * Where a city's light is seen: its own place, or as far in its direction as the player's game draws. None of them is loaded for this.
     * @param sight how far that is
     */
    public static double[] seen(double x, double z, double sight) {
        double far = Math.hypot(x, z), k = far <= sight ? 1 : sight / far;
        return new double[]{x * k, z * k};
    }

    /** When the arc of light to the i-th of n cities sets out from the top, and it flies for {@link #FLIES} seconds. */
    public static double arc(int i, int n) { return OPENS + 0.5 + i * Math.min(0.4, 1.5 / Math.max(1, n)); }

    public static final double FLIES = 1.4;

    /** A place on that arc, {@code u} from 0 at the top to 1 at the city. */
    public static double[] along(double top, double x, double y, double z, double u) {
        double lift = Math.min(34, 10 + Math.hypot(x, z) * 0.12);
        return new double[]{x * u, top + (y - top) * u + Math.sin(Math.PI * u) * lift, z * u};
    }

    /** The light of a last act: it runs out over the land, and each city turns as it passes. */
    public static LightRing ring(double x, double y, double z, double sight) { return new LightRing(x, y, z, sight, OPENS + 0.15, CARD - OPENS - 0.8); }

    /** When the i-th ruler's beam goes up. The last is up before the card comes. */
    public static double beam(int i, int n) { return OPENS + 0.5 + i * Math.min(0.35, 3.6 / Math.max(1, n)); }

    /** When all of them have met and turned white. */
    public static double meets(int n) { return beam(Math.max(0, n - 1), n) + 0.9; }

    // ---- who stands where and where the view stands --------------------------------------------------------------------------

    /**
     * What was found clear.
     * @param front which way out from the middle the player stands, in radians from +x towards +z
     * @param ring  where the rulers' ring is seen from
     * @param wide  high over the town, or null where there is no seeing the land, as in a cave
     * @param heads what the wide view looks towards, in the same radians
     */
    public record Eyes(double front, double[] near, double[] ring, double[] wide, double heads) {}

    private static double[] spot(double... p) { return p; }

    private static double[] out(double a, double far, double side, double y) { return spot(Math.cos(a) * far - Math.sin(a) * side, y, Math.sin(a) * far + Math.cos(a) * side); }

    /**
     * Looks for places with nothing in the way.
     * @param cities where they are, x and z each: the wide view looks to where most of them lie
     */
    public static Eyes eyes(CityBeats.Ground g, double top, List<double[]> cities) {
        double front = Math.PI / 2, best = -1;
        double[] ring = null;
        for (int i = 0; i < 16; i++) { // south first, where a Hall's square and a Spire's door are
            double a = Math.PI / 2 + (i + 1) / 2 * (i % 2 == 0 ? 1 : -1) * Math.PI / 8;
            double[] eye = near(a), high = spot(0, top * 0.6, 0), over = out(a, 1.6, 0, top * 0.6);
            double[] wide = null;
            for (double far : new double[]{19, 16}) if (wide == null && g.clear(out(a, far, -5, 2.8), over)) wide = out(a, far, -5, 2.8);
            double score = (g.clear(eye, over) ? 2 : 0) + (Double.isNaN(g.top(hero(a)[0], hero(a)[2])) ? 0 : 2) + (wide != null ? 1 : 0) - i * 0.01;
            if (score <= best) continue;
            best = score;
            front = a;
            ring = wide;
        }
        double heads = front + Math.PI;
        double[] wide = null;
        int most = -1;
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8;
            int sees = 0;
            for (double[] c : cities) if (Math.cos(Math.atan2(c[1], c[0]) - a) > 0.8) sees++;
            if (sees <= most) continue;
            for (double s : new double[]{1, 0.75, 0.55}) {
                double[] eye = out(a + Math.PI, 65 * s, 5, top + 19 * s);
                if (!g.clear(eye, spot(eye[0] * 0.06, top + 2, eye[2] * 0.06))) continue;
                wide = eye;
                heads = a;
                most = sees;
                break;
            }
        }
        double[] near = near(front);
        return new Eyes(front, near, ring == null ? near : ring, wide, heads);
    }

    private static double[] near(double front) { return out(front, 14, 2.6, 1.9); }

    private static double[] hero(double front) { return out(front, 9, 0.6, 0); }

    /** Where the one who ended it stands, looking up at the Spire. */
    public static CityBeats.Spot hero(Eyes e, CityBeats.Ground g) {
        double[] h = hero(e.front);
        return new CityBeats.Spot(h[0], stands(g, h), h[2], CityBeats.facing(h[0], h[2], 0, 0), 1.15, 0);
    }

    /** The others of the town who are there, to both sides behind. */
    public static List<CityBeats.Spot> town(Eyes e, int n, CityBeats.Ground g) {
        List<CityBeats.Spot> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double side = (i % 2 == 0 ? 1 : -1) * (2.4 + i / 2 * 2.2);
            double[] p = out(e.front, 10.4 + 0.5 * (i % 3), 0.6 - side, 0);
            if (Double.isNaN(g.top(p[0], p[2]))) continue;
            out.add(new CityBeats.Spot(p[0], stands(g, p), p[2], CityBeats.facing(p[0], p[2], 0, 0), 0.95 + 0.05 * (i % 3), (i + 0.5) / n));
        }
        return out;
    }

    /** The rulers' ring: to both sides of who looks, nearest first, so that one alone is not hidden by the Spire. A place nobody can stand at is null. */
    public static List<CityBeats.Spot> rulers(Eyes e, int n, CityBeats.Ground g) {
        List<CityBeats.Spot> out = new ArrayList<>();
        n = Math.min(n, RULERS);
        double step = Math.min(0.8, 2.3 / Math.max(1, (n + 1) / 2 - 0.5));
        for (int i = 0; i < n; i++) {
            double a = e.front + (i % 2 == 0 ? 1 : -1) * (0.65 + i / 2 * step);
            double[] p = out(a, RING, 0, 0);
            out.add(Double.isNaN(g.top(p[0], p[2])) ? null : new CityBeats.Spot(p[0], stands(g, p), p[2], CityBeats.facing(p[0], p[2], 0, 0), 1.35, (i + 0.5) / n));
        }
        return out;
    }

    private static double stands(CityBeats.Ground g, double[] p) {
        double y = g.top(p[0], p[2]);
        return Double.isNaN(y) ? 0 : y;
    }

    // ---- the view -----------------------------------------------------------------------------------------------------------

    /** What the screen shows. {@code at} is the middle in the world. */
    public static View view(Ending ending, double[] at, Eyes e, double top, double t) {
        double[] eye, to;
        double fov;
        if (t >= OPENS && t < STARS && ending == Ending.UNION) {
            double k = 0.16 * (Ease.line(OPENS, STARS, t) - 0.5), c = Math.cos(k), s = Math.sin(k);
            eye = spot(e.ring[0] * c - e.ring[2] * s, e.ring[1], e.ring[0] * s + e.ring[2] * c);
            to = spot(0, top * 0.44, 0);
            fov = 60;
        } else if (t >= OPENS && t < STARS && e.wide != null) {
            double k = 1 - 0.1 * Ease.line(OPENS, STARS, t);
            eye = spot(e.wide[0] * k, e.wide[1], e.wide[2] * k);
            to = out(e.heads, 65, 0, 3);
            fov = 54;
        } else {
            eye = e.near.clone();
            double up = Ease.soft(STARS, LENGTH - 0.6, t);
            // From the one who did it up to the top, and at the end on into the sky.
            to = spot(0, t < STARS ? Ease.mix(4, top * 0.62, Ease.soft(0.6, 2.8, t)) : Ease.mix(top * 0.8, top * 3, up), 0);
            fov = 64;
        }
        double black = Math.max(1 - Ease.soft(0, 0.6, t), Ease.soft(LENGTH - 0.55, LENGTH - 0.05, t));
        return View.at(spot(at[0] + eye[0], at[1] + eye[1], at[2] + eye[2]), spot(at[0] + to[0], at[1] + to[1], at[2] + to[2]), fov).outside().bars(1).faded(black, 0);
    }

    /** The colour of the air and how thick it lies: a warm dawn over every city won, and night over the other two. It comes as the view rises; until then the sky is the hour's own. */
    public static int air(Ending e) { return e == Ending.EVERY_CITY ? 0xF0A070 : 0x0A1030; }

    public static double airs(Ending e, double t) {
        double night = Ease.soft(STARS - 0.3, STARS + 1, t), comes = Ease.soft(OPENS - 0.2, OPENS + 1.3, t);
        return comes * (e == Ending.EVERY_CITY ? 0.16 : 0.42 + 0.1 * night);
    }
}
