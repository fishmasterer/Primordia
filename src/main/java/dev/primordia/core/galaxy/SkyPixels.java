package dev.primordia.core.galaxy;

import dev.primordia.core.galaxy.PlanetCharacter.RingKind;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * How a planet's sky looks up close (docs/planet-sky.md, "Drawn in pixels"): its suns and ring as grids of flat-coloured
 * cells, so that they are round and still the game's. Its moons and giant are {@link SkyBall}s. Pure numbers:
 * {@link PlanetHeavens} says where things are and how big, this says what colour each of their cells is, and the client
 * draws the cells.
 */
public final class SkyPixels {
    private SkyPixels() {}

    /** How far off the sky is drawn, as the game draws its sun and moon. */
    public static final double FAR = 100;
    /** One cell's side of a sun at {@link #FAR}: half of a texel of the game's own sun picture (60 / 32 / 2), 0.54 degrees. */
    public static final double CELL = 0.9375;
    /** A home sun's bright middle: the 8 middle texels of the game's 32, on a quad 30 to each side. */
    public static final double SUN_CORE = 15;
    /** A home-sized moon, as the angle from its middle to its edge. */
    public static final double MOON_DEGREES = 3.2;

    // ---- the sun ----------------------------------------------------------------------------------------------------

    /**
     * A sun's colours from its middle outward, and its glow.
     *
     * @param hole  a black hole: a dark middle ({@code body}) inside a bright ring ({@code core}, then {@code rim})
     * @param shine how strong its glow is, 1 being the home sun's
     */
    public record SunLook(int core, int body, int rim, int glow, double shine, boolean hole) {
        /** A black hole's bright ring lies outside its dark middle, this many cells wide; the middle keeps the star's size. */
        int ring() { return hole ? 3 : 0; }
    }

    public static SunLook sunLook(Star.Kind kind) {
        return switch (kind) {
            case YELLOW, BINARY -> new SunLook(0xFFFFD9, 0xFFFFAA, 0xFFD54A, 0xFFE27A, 1, false); // the game's own three
            case RED -> new SunLook(0xFFA66E, 0xFF6A42, 0xD63A26, 0xFF5A3A, 0.75, false);
            case BLUE -> new SunLook(0xFFFFFF, 0xD6E6FF, 0x9EC2FF, 0xA8C8FF, 1.15, false);
            case YOUNG -> new SunLook(0xFFFDF0, 0xFFEFC4, 0xFFD98C, 0xFFE6B0, 1, false);
            case CENTRE -> new SunLook(0xFFF6DC, 0xFFDCA0, 0xF5A85A, 0xFFC888, 1, false);
            case BLACK_HOLE -> new SunLook(0xFFF6FF, 0x08040F, 0xC4A8FF, 0xA98CFF, 0.9, true);
        };
    }

    /** A sun of any one colour (the unnamed second sun of a double star): paler inside, itself at the rim. */
    public static SunLook sunLook(int colour) {
        return new SunLook(mixRgb(colour, 0xFFFFFF, 0.7), mixRgb(colour, 0xFFFFFF, 0.3), mixRgb(colour, 0xC04000, 0.12), colour, 0.9, false);
    }

    /** How many cells across a sun's disc is; {@code size} 1 is the home sun (16 cells). */
    public static int sunCells(double size) {
        return Math.max(5, (int) Math.round(SUN_CORE * size / CELL));
    }

    /** How far beyond the disc the glow's three steps reach, in cells. */
    public static int[] glowSteps(int n) {
        double k = 0.5 + 0.5 * n / 16.0;
        int a = Math.max(1, (int) Math.round(2 * k)), b = a + Math.max(1, (int) Math.round(3 * k)), c = b + Math.max(2, (int) Math.round(4 * k));
        return new int[]{a, b, c};
    }

    /** The glow's alpha at each step, nearest first: the glow colour laid over the sky, as everything else is. */
    public static final double[] GLOW = {0.42, 0.22, 0.09};

    /** How many cells across a sun's whole picture is, glow and all. */
    public static int sunSide(SunLook look, int n) {
        return n + 2 * (look.ring() + glowSteps(n)[2]);
    }

    /**
     * The cell ({@code i}, {@code j}) of a sun {@code n} cells across, in a picture {@link #sunSide} cells a side, as
     * ARGB: the disc is solid, the glow three fainter steps of one colour, and 0 is nothing.
     */
    public static int sunCell(SunLook look, int n, int i, int j) {
        int side = sunSide(look, n);
        double x = i + 0.5 - side / 2.0, y = j + 0.5 - side / 2.0, r = Math.sqrt(x * x + y * y), R = n / 2.0;
        if (look.hole()) {
            if (r <= R + look.ring()) return 0xFF000000 | (r <= R ? look.body() : r <= R + look.ring() - 1 ? look.core() : look.rim());
        } else if (r <= R) return 0xFF000000 | (r <= 0.5 * R ? look.core() : r <= 0.75 * R ? look.body() : look.rim());
        int[] steps = glowSteps(n);
        for (int k = 0; k < 3; k++)
            if (r <= R + look.ring() + steps[k]) return (int) Math.round(255 * Math.min(0.95, GLOW[k] * look.shine())) << 24 | look.glow();
        return 0;
    }

    /** One sun of a planet's sky: how far behind the first it crosses, in turns, its size (1 being home's) and its look. */
    public record SunAt(double behind, double size, SunLook look) {
        public int cells() { return sunCells(size); }

        /** Where it is when the first sun is {@code turn} of the way round. */
        public double[] at(double turn) { return PlanetHeavens.onPath(turn - behind, 0); }

        public SunDisc disc(double turn) { return new SunDisc(at(turn), sunSide(look, cells()) / 2.0 * CELL / FAR); }
    }

    /** A planet's suns, the farther first: sizes and paths from {@link PlanetHeavens#sun}, looks by each star's kind. */
    public static List<SunAt> suns(Star.Kind kind, boolean secondSun, Optional<StarPairs.Pair> pair) {
        PlanetHeavens.Sun s = PlanetHeavens.sun(kind, secondSun, pair);
        boolean named = kind == Star.Kind.BINARY && pair.isPresent();
        SunAt first = new SunAt(0, s.size(), sunLook(named ? pair.get().primary() : kind));
        if (!s.twin()) return List.of(first);
        return List.of(new SunAt(s.trail() / 360.0, s.secondSize(), named ? sunLook(pair.get().companion()) : sunLook(s.second())), first);
    }

    /** Every cell of a sun's picture, row by row: {@link #sunSide} squared of them. A sun never changes, so its picture is kept. */
    public static int[] sunPicture(SunLook look, int n) {
        return SUNS.computeIfAbsent(new SunSize(look, n), k -> drawnSun(look, n));
    }

    private record SunSize(SunLook look, int n) {}

    private static final Map<SunSize, int[]> SUNS = new ConcurrentHashMap<>();

    private static int[] drawnSun(SunLook look, int n) {
        int side = sunSide(look, n);
        int[] out = new int[side * side];
        for (int j = 0; j < side; j++) for (int i = 0; i < side; i++) out[j * side + i] = sunCell(look, n, i, j);
        return out;
    }

    /**
     * The frame of a thing on a path across the sky ({@link PlanetHeavens#onPath} with this lean): its right is the
     * line the path turns round, which never changes, so its cells neither crawl nor spin as it crosses, even overhead.
     */
    public static double[][] pathFrame(double[] at, double tilt) {
        double t = Math.toRadians(tilt);
        double[] axis = {0, -Math.sin(t), Math.cos(t)};
        return new double[][]{axis, cross(axis, at)};
    }

    /** A sun as a ball needs to know it, to hide it: where it is and how far its glow reaches, as a tangent. */
    public record SunDisc(double[] at, double reach) {}

    // ---- the ring ---------------------------------------------------------------------------------------------------

    /** One cell of the ring's own grid, which lies in the ring's plane round the planet's middle: in planet radii. */
    public static final double RING_CELL = 0.005;

    /**
     * The ring at the place ({@code a} east, {@code b} toward the pole's side) of its own plane, in planet radii, as
     * alpha; 0 for none. Its bands and gaps are those of the old ring, but taken at the middle of the grid's cell, so
     * that its edges are stepped.
     */
    public static double ringCell(RingKind kind, double a, double b, double day) {
        double ca = (Math.floor(a / RING_CELL) + 0.5) * RING_CELL, cb = (Math.floor(b / RING_CELL) + 0.5) * RING_CELL;
        double r = Math.sqrt(ca * ca + cb * cb);
        double[] edges = PlanetHeavens.ringEdges(kind);
        if (r < edges[0] || r > edges[1]) return 0;
        int bandsOf = kind == RingKind.BROAD ? 4 : 1;
        double share = (r - edges[0]) / (edges[1] - edges[0]) * bandsOf;
        int band = (int) Math.min(bandsOf - 1, Math.floor(share));
        if (share - band > 0.85) return 0; // the gap between bands
        return (bandsOf == 1 ? 0.75 : band % 2 == 0 ? 0.6 : 0.38) * (1 - 0.25 * day);
    }

    /** How many cells the ring reaches from the planet's middle. */
    public static int ringReach(RingKind kind) {
        return (int) Math.ceil(PlanetHeavens.ringEdges(kind)[1] / RING_CELL);
    }

    /** The half of the ring that can be over you, at night's alpha: rows of cells outward from the planet's middle, each twice {@link #ringReach} long, west to east. */
    public static double[] ringSheet(RingKind kind) {
        int most = ringReach(kind);
        double[] out = new double[2 * most * most];
        for (int b = 0; b < most; b++) for (int a = -most; a < most; a++) out[(b * 2 + 1) * most + a] = ringCell(kind, (a + 0.5) * RING_CELL, (b + 0.5) * RING_CELL, 0);
        return out;
    }

    /** Where a place in the ring's plane (in planet radii) is from the ground at {@code latitude}, before the ring's own turn. */
    public static double[] ringPlace(double latitude, double a, double b) {
        double f = Math.toRadians(latitude);
        return new double[]{a, b * Math.cos(f) - 1, b * Math.sin(f)};
    }

    /** How far under the horizon the last of a ring is gone, in degrees. */
    public static final double RING_SINKS = 18;

    /**
     * How much of the ring is there in a direction: all of it above the horizon, then less and less in five steps. The land
     * hides that as a rule, but from high up or where no land is drawn yet, a ring ending at the horizon looks cut off.
     */
    public static double ringFade(double[] at) {
        double down = -Math.toDegrees(Math.asin(clamp(at[1] / Math.sqrt(dot(at, at)), -1, 1)));
        return down <= 0 ? 1 : Math.max(0, 1 - Math.ceil(down / RING_SINKS * 5) / 5.0);
    }

    // ---- sums ----------------------------------------------------------------------------------------------------

    private static int mixRgb(int a, int b, double k) {
        int out = 0;
        for (int s = 0; s <= 16; s += 8) out |= (int) Math.round((a >> s & 255) * (1 - k) + (b >> s & 255) * k) << s;
        return out;
    }

    private static double[] cross(double[] a, double[] b) { return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]}; }

    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    private static double clamp(double v, double a, double b) { return Math.max(a, Math.min(b, v)); }
}
