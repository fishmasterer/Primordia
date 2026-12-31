package dev.primordia.core.galaxy;

import dev.primordia.core.galaxy.PlanetCharacter.Giant;
import dev.primordia.core.galaxy.PlanetCharacter.Moon;
import dev.primordia.core.galaxy.deep.CubeBall;
import dev.primordia.core.galaxy.deep.GiantBands;
import dev.primordia.core.galaxy.deep.Globe;
import dev.primordia.core.galaxy.deep.MoonGround;

import java.util.List;
import java.util.function.ToIntFunction;

/**
 * A moon or a giant in a planet's sky (docs/planet-sky.md, "Drawn in pixels"): a round ball with its own ground on all
 * sides, the same as from the Deep, in cells no larger than a block's own pixels are a little way off. A giant stands at
 * a place far over the land, so it moves and turns a little against the sky as you cross the map. Pure numbers.
 *
 * @param at      the way to its middle
 * @param degrees how large it is, from its middle to its edge
 * @param axes    where its own right, up and out point; out is the side it first showed the land
 * @param giant   whether it is a gas giant and not a moon
 * @param key     what it looks like: two of one key have one {@link #skin}
 */
public record SkyBall(double[] at, double degrees, double[][] axes, boolean giant, Object key, Globe ground, ToIntFunction<double[]> tone) {
    /** One cell's side at {@link SkyPixels#FAR}, 0.14 degrees: a pixel of a block 25 blocks away. */
    public static final double CELL = 0.25;
    /** How far from the middle of the land a giant stands, in blocks: the way across a planet's map moves it some 20 degrees. */
    public static final double AWAY = 4500;
    /** The height of the land under it. */
    private static final double GROUND = 64;
    /** The story planet home is seen from, where in its sky home hangs, and how large. A moon shows home one side, so home never moves there. */
    public static final String HOME_FROM = "primordia:hush";
    public static final double[] HOME_AT = norm(new double[]{0.34, 0.6, -0.86});
    /** Where its light comes from: that sky is always at midnight, and by the game's sun home would be dark. */
    public static final double[] HOME_SUN = norm(new double[]{-0.75, 0.35, 0.55});
    private static final double HOME_DEGREES = 11;
    /** The dark side's colour, as a share of the ball's own. */
    public static final double DARK = 0.07;

    private record Face(Moon moon, int index) {}

    private record Clouds(int colour, int bands, long seed) {}

    /** A giant, seen from a place on the land. */
    public static SkyBall giant(Giant g, long seed, double x, double y, double z) {
        double[] first = PlanetHeavens.giantAt(seed);
        double[] d = {first[0] * AWAY - x, first[1] * AWAY - (y - GROUND), first[2] * AWAY - z};
        double far = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
        double wide = Math.toDegrees(Math.asin(Math.min(0.95, Math.sin(Math.toRadians(PlanetHeavens.giantRadius(g))) * AWAY / far)));
        double[] right = norm(cross(first, new double[]{0, 1, 0})), up = cross(right, first);
        double lean = Math.toRadians((seed >>> 8 & 31) - 15.5), c = Math.cos(lean), s = Math.sin(lean);
        double[][] axes = {new double[3], new double[3], {-first[0], -first[1], -first[2]}};
        for (int k = 0; k < 3; k++) {
            axes[0][k] = right[k] * c + up[k] * s;
            axes[1][k] = up[k] * c - right[k] * s;
        }
        return new SkyBall(new double[]{d[0] / far, d[1] / far, d[2] / far}, wide, axes, true, new Clouds(g.colour(), g.bands(), seed), null,
                n -> GiantBands.at(seed, g.colour(), g.bands(), n));
    }

    /** Home, as it looks from its moon. */
    public static SkyBall home() {
        Globe ground = GROUNDS.computeIfAbsent(new Face(null, -1), k -> new dev.primordia.core.galaxy.deep.BallGround(dev.primordia.core.galaxy.deep.BallLook.HOME, 0));
        double[] right = norm(cross(HOME_AT, new double[]{0, 1, 0})), up = cross(right, HOME_AT);
        return new SkyBall(HOME_AT, HOME_DEGREES, new double[][]{right, up, {-HOME_AT[0], -HOME_AT[1], -HOME_AT[2]}}, false, "home", ground, n -> ground.at(n).rgb());
    }

    /** A moon {@code turn} of the way round a path leant by {@code tilt} degrees; {@code index} keeps two alike moons' marks apart. It always shows one side, as ours does. */
    public static SkyBall moon(int index, Moon m, double turn, double tilt) {
        double[] at = PlanetHeavens.onPath(turn, tilt);
        double[][] f = SkyPixels.pathFrame(at, tilt);
        if (GROUNDS.size() > 64) GROUNDS.clear();
        Globe ground = GROUNDS.computeIfAbsent(new Face(m, index), k -> MoonGround.of(m, index));
        return new SkyBall(at, SkyPixels.MOON_DEGREES * m.size(), new double[][]{f[0], f[1], {-at[0], -at[1], -at[2]}}, false, new Face(m, index), ground, n -> ground.at(n).rgb());
    }

    /** How far out its ground stands in a direction of its own, 1 for a round one. */
    public double shape(double[] own) {
        return ground == null ? 1 : ground.shape(own);
    }

    // ---- its ground ------------------------------------------------------------------------------------------------

    /** How many cells a side each of its six faces has ({@link CubeBall}). */
    public int cells() {
        return Math.max(20, Math.min(360, (int) Math.round(Math.sin(Math.toRadians(degrees)) * SkyPixels.FAR * Math.PI / 2 / CELL)));
    }

    /** One face's own colours, row by row, {@code n} a side: before any light, so they never change. */
    public int[] skin(int face, int n) {
        int[] out = new int[n * n];
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) out[j * n + i] = tone.applyAsInt(CubeBall.way(face, i + 0.5, j + 0.5, n)) & 0xFFFFFF;
        return out;
    }

    // ---- its light -------------------------------------------------------------------------------------------------

    /**
     * The light on a spot, as a grey to make its colour darker by, and how much of it is there: 0xAARRGGBB. By night its dark
     * side is nearly black and solid; as the sky lightens it pales, and a moon's dark side is not there at all.
     *
     * @param out   the way out of the ball there
     * @param toEye how much that spot faces you, 0 at the ball's edge to 1
     */
    public int light(double[] out, double toEye, double[] toSun, double day) {
        double dot = out[0] * toSun[0] + out[1] * toSun[1] + out[2] * toSun[2], lit = Math.sqrt(clamp(dot * 1.15)), there = Math.min(1, lit * 2.5);
        double night = DARK + (1 - DARK) * lit, pale = lerp(there, DARK, 0.76 + 0.24 * lit);
        double shade = lerp(day, night, pale) * (0.8 + 0.2 * Math.sqrt(clamp(toEye)));
        double dark = lerp((1 - day) * (1 - day), giant ? 0.3 : 0, 1), bright = lerp(day, 1, (giant ? 0.9 : 0.8) * (0.55 + 0.45 * lit));
        int g = (int) Math.round(255 * clamp(shade));
        return (int) Math.round(255 * clamp(lerp(there, dark, bright))) << 24 | g << 16 | g << 8 | g;
    }

    /** Whether a direction is toward a sun or its glow, give or take this much (a tangent): a ball there is drawn over the plain sky's colour, and so hides it. */
    public static boolean hidesSun(double[] d, List<SkyPixels.SunDisc> suns, double by) {
        for (SkyPixels.SunDisc s : suns) {
            double k = dot(d, s.at()) / Math.sqrt(dot(d, d));
            if (k > 0 && Math.sqrt(Math.max(0, 1 - k * k)) / k <= s.reach() + by) return true;
        }
        return false;
    }

    /** What is seen of it in a direction, as ARGB, or 0 past its edge: as the client's ball comes out on the screen, for tests and previews. */
    public int seen(double[] d, double[] toSun, double day, int sky, List<SkyPixels.SunDisc> suns) {
        double r = Math.sin(Math.toRadians(degrees)), along = dot(d, at), off = along * along - 1 + r * r;
        if (along <= 0) return 0;
        double[] out = new double[3], own = new double[3];
        double t = along - Math.sqrt(Math.max(0, off));
        for (int k = 0; k < 3; k++) out[k] = (d[k] * t - at[k]) / r;
        if (ground != null) { // a lump's outline is where it reaches to, seen from below
            double cx = 0, cy = 0;
            for (int k = 0; k < 3; k++) {
                cx += (d[k] - at[k] * along) * axes[0][k] / r;
                cy += (d[k] - at[k] * along) * axes[1][k] / r;
            }
            double wide = Math.max(1e-6, Math.hypot(cx, cy));
            if (wide > ground.shape(new double[]{cx / wide, cy / wide, 0})) return 0;
        }
        if (off < 0) return 0;
        for (int k = 0; k < 3; k++) own[k] = dot(out, axes[k]);
        int n = cells(), light = light(out, -dot(out, d), toSun, day), rgb = tone.applyAsInt(cell(own, n));
        double grey = (light & 255) / 255.0, a = (light >>> 24) / 255.0;
        boolean solid = hidesSun(d, suns, 0);
        int c = 0;
        for (int s = 0; s <= 16; s += 8) {
            double v = (rgb >> s & 255) * grey;
            c |= (int) Math.round(solid ? (sky >> s & 255) * (1 - a) + v * a : v) << s;
        }
        return (solid ? 255 : (int) Math.round(a * 255)) << 24 | c;
    }

    /** The middle of the cell a direction falls in. */
    private static double[] cell(double[] own, int n) {
        for (int face = 0; face < 6; face++) {
            double[] mid = CubeBall.way(face, n / 2.0, n / 2.0, n), across = CubeBall.box(face, n, n / 2.0, n), up = CubeBall.box(face, n / 2.0, n, n);
            double w = dot(own, mid), a = 0, b = 0;
            for (int k = 0; k < 3; k++) {
                a += own[k] * (across[k] - mid[k]);
                b += own[k] * (up[k] - mid[k]);
            }
            if (w <= 0 || Math.abs(a) > w * 1.000001 || Math.abs(b) > w * 1.000001) continue;
            double i = (Math.atan(a / w) / (Math.PI / 4) + 1) / 2 * n, j = (Math.atan(b / w) / (Math.PI / 4) + 1) / 2 * n;
            return CubeBall.way(face, Math.min(n - 1, Math.floor(Math.max(0, i))) + 0.5, Math.min(n - 1, Math.floor(Math.max(0, j))) + 0.5, n);
        }
        return own;
    }

    /** Moons' ground, one each: working one out takes a moment. */
    private static final java.util.Map<Face, Globe> GROUNDS = new java.util.concurrent.ConcurrentHashMap<>();

    private static double[] cross(double[] a, double[] b) { return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]}; }

    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    private static double[] norm(double[] v) {
        double l = Math.sqrt(dot(v, v));
        return new double[]{v[0] / l, v[1] / l, v[2] / l};
    }

    private static double lerp(double k, double a, double b) { return a + (b - a) * k; }

    private static double clamp(double v) { return Math.max(0, Math.min(1, v)); }
}
