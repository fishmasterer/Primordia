package dev.primordia.core.galaxy;

import dev.primordia.core.galaxy.PlanetCharacter.Giant;
import dev.primordia.core.galaxy.PlanetCharacter.Moon;
import dev.primordia.core.galaxy.PlanetCharacter.RingKind;
import dev.primordia.core.galaxy.deep.Globe;
import dev.primordia.core.galaxy.deep.MoonGround;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * How a planet's sky looks up close (docs/planet-sky.md, "Drawn in pixels"): its suns, moons, giant and ring as grids of
 * flat-coloured cells, so that they are round and still the game's. Pure numbers: {@link PlanetHeavens} says where things
 * are and how big, this says what colour each of their cells is, and the client draws the cells.
 */
public final class SkyPixels {
    private SkyPixels() {}

    /** How far off the sky is drawn, as the game draws its sun and moon. */
    public static final double FAR = 100;
    /** One cell's side at {@link #FAR}: half of a texel of the game's own sun picture (60 / 32 / 2), 0.54 degrees. */
    public static final double CELL = 0.9375;
    /** The giant's cells are this many moon cells a side: a texel of the game's own sun picture, 1.07 degrees. */
    public static final int GIANT_CELLS = 2;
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

    // ---- moons and the giant ----------------------------------------------------------------------------------------

    /** How many cells across a ball {@code degrees} from middle to edge is, in cells {@code cell} a side. Never under 5. */
    public static int ballCells(double degrees, double cell) {
        return Math.max(5, (int) Math.round(2 * Math.tan(Math.toRadians(degrees)) * FAR / cell));
    }

    /** Light on a face (0 dark side, 1 facing the sun) to a step: 0 the brightest, {@code steps} the dark side. */
    public static int lightStep(double light, int steps) {
        double[] over = steps == 4 ? new double[]{0.66, 0.40, 0.18, 0.03} : new double[]{0.55, 0.24, 0.03};
        for (int k = 0; k < steps; k++) if (light > over[k]) return k;
        return steps;
    }

    /** How bright each lit step is at night, and by day (when a ball is pale and its shade is the sky's, not black). */
    public static final double[] SHADE3 = {1, 0.80, 0.58}, SHADE4 = {1, 0.85, 0.68, 0.50};
    public static final double[] DAY_SHADE3 = {1, 0.94, 0.88}, DAY_SHADE4 = {1, 0.93, 0.85, 0.76};
    /** How much of each lit step shows by day, of the ball's own day alpha. */
    public static final double[] DAY_ALPHA3 = {1, 0.85, 0.65}, DAY_ALPHA4 = {1, 0.88, 0.72, 0.52};
    /** The dark side's colour, as a share of the ball's own. */
    public static final double DARK = 0.07;

    /**
     * A moon's surface colour at a cell: its own colour, with one wide dark sea and a few craters (one cell, a block
     * of four, or on big moons a round dozen), from its seed. Moons under 8 cells across are plain.
     */
    public static int moonTone(int n, int i, int j, int colour, long seed) {
        if (n < 8) return colour;
        double R = n / 2.0, x = i + 0.5 - R, y = j + 0.5 - R;
        int marks = 2 + n / 5;
        double tone = 1;
        for (int c = 0; c < marks; c++) {
            long h = mix(seed * 31 + c * 0x632BE59BD9B4E019L);
            double angle = unit(h) * 2 * Math.PI, far = Math.sqrt(unit(mix(h + 1))) * 0.7 * R;
            double cx = Math.round(far * Math.cos(angle)), cy = Math.round(far * Math.sin(angle)); // a corner between cells
            if (c == 0) { // the sea: a wide flat oval
                double dx = (x - cx) / (0.42 * R), dy = (y - cy) / (0.26 * R);
                if (dx * dx + dy * dy <= 1) tone = Math.min(tone, 0.91);
                continue;
            }
            int kind = (int) (unit(mix(h + 2)) * (n >= 14 ? 3 : 2));
            double dx = x - cx - (kind == 0 ? 0.5 : 0), dy = y - cy - (kind == 0 ? 0.5 : 0), wide = kind == 0 ? 0.3 : kind == 1 ? 0.8 : 1.6;
            if (dx * dx + dy * dy <= wide * wide) tone = Math.min(tone, 0.8);
        }
        return scale(colour, tone);
    }

    /**
     * The giant's surface colour at a place on its face ({@code cu} right, {@code cv} up, the edge at 1): its bands in
     * four flat tones between its two colours, as the old smooth bands ran, and one storm.
     */
    public static int giantTone(double cu, double cv, int colour, int bands, long seed) {
        double lat = cv + 0.08 * Math.sin(cu * 5 + seed % 7), band = 0.5 + 0.5 * Math.sin(lat * 13 + (seed & 15)), k = band * band;
        int tone = mixRgb(colour, bands, k < 0.12 ? 0 : k < 0.42 ? 0.38 : k < 0.78 ? 0.72 : 1);
        long h = mix(seed ^ 0x2545F4914F6CDD1DL);
        double sx = (unit(h) - 0.5) * 0.9, sy = (unit(mix(h + 1)) - 0.5) * 0.8;
        double ex = (cu - sx) / 0.15, ey = (cv - sy) / 0.065, e = ex * ex + ey * ey;
        if (e <= 0.35) return mixRgb(colour, 0xFFFFFF, 0.3);
        if (e <= 1) return scale(bands, 0.8);
        return tone;
    }

    /**
     * The frame of a thing on a path across the sky ({@link PlanetHeavens#onPath} with this lean): its right is the
     * line the path turns round, which never changes, so its cells neither crawl nor spin as it crosses, even overhead.
     * The giant never moves: {@link #stillFrame} does for it.
     */
    public static double[][] pathFrame(double[] at, double tilt) {
        double t = Math.toRadians(tilt);
        double[] axis = {0, -Math.sin(t), Math.cos(t)};
        return new double[][]{axis, cross(axis, at)};
    }

    /**
     * What a ball needs to be drawn: where it is, how big, its colours, and its own right and up. {@code giant} gives
     * it bands and the bigger cells. {@code face} is the surface of a moon that isn't grey and pocked, or null.
     */
    public record Ball(double[] at, double degrees, int colour, int bands, long seed, boolean giant, double[][] frame, Globe face) {
        /** By day its lit side is this much there. */
        double dayAlpha() { return giant ? 0.9 : 0.8; }

        /** By day its dark side is this much there. */
        double darkByDay() { return giant ? 0.3 : 0; }

        public double cell() { return giant ? CELL * GIANT_CELLS : CELL; }
    }

    /** A sun as a ball needs to know it, to hide it: where it is and how far its glow reaches, as a tangent. */
    public record SunDisc(double[] at, double reach) {}

    /**
     * The cell ({@code i}, {@code j}) of a ball {@code n} cells across, as ARGB; 0 off the ball. {@code base} is its
     * surface's own colour there, or -1 past the edge of one that isn't round.
     *
     * <p>Lit cells take one of three flat shades (four on the giant) and fade a little by day; the dark side is near
     * black and solid at night and fades out as the sky lightens. A cell in front of a sun or its glow is drawn solid, in the
     * colour it would have had over plain sky, so that the ball hides the sun.
     */
    public static int ballCell(Ball b, int n, int i, int j, int base, double[] toSun, double day, int sky, List<SunDisc> suns) {
        double R = n / 2.0, x = i + 0.5 - R, y = j + 0.5 - R, rr = x * x + y * y;
        if (rr > R * R || base < 0) return 0;
        double[] right = b.frame()[0], up = b.frame()[1];
        double cu = x / R, cv = y / R;
        // The light is taken at the cell's outer corner, not its middle, so that a thin crescent is an unbroken arc.
        double r = Math.sqrt(rr), out = r > 0 ? Math.min(R, r + 0.71) / r : 1, lu = cu * out, lv = cv * out, w = Math.sqrt(Math.max(0, 1 - lu * lu - lv * lv));
        double[] d = b.at();
        double light = 0;
        for (int a = 0; a < 3; a++) light += (lu * right[a] + lv * up[a] - w * d[a]) * toSun[a];
        int steps = b.giant() ? 4 : 3;
        int step = lightStep(light, steps);
        int colour;
        double alpha;
        if (step == steps) {
            colour = scale(b.colour(), DARK); // the dark side is plain
            alpha = lerp((1 - day) * (1 - day), b.darkByDay(), 1); // solid at night, a faint shadow at dusk, gone (a moon) or faint (the giant) by day
        } else {
            double[] night = steps == 4 ? SHADE4 : SHADE3, byDay = steps == 4 ? DAY_SHADE4 : DAY_SHADE3, show = steps == 4 ? DAY_ALPHA4 : DAY_ALPHA3;
            colour = scale(base, lerp(day, night[step], byDay[step]));
            alpha = lerp(day, 1, b.dayAlpha() * show[step]);
        }
        if (alpha < 1 && hidesSun(b, x, y, suns)) {
            colour = mixRgb(sky, colour, alpha);
            alpha = 1;
        }
        return (int) Math.round(alpha * 255) << 24 | colour;
    }

    /** Whether the cell at ({@code x}, {@code y}) cells from the ball's middle is in front of a sun or its glow. */
    public static boolean hidesSun(Ball b, double x, double y, List<SunDisc> suns) {
        double[] right = b.frame()[0], up = b.frame()[1];
        double[] p = new double[3];
        for (int a = 0; a < 3; a++) p[a] = b.at()[a] * FAR + (right[a] * x + up[a] * y) * b.cell();
        p = norm(p);
        for (SunDisc s : suns) {
            double k = dot(p, s.at());
            if (k > 0 && Math.sqrt(1 - k * k) / k <= s.reach()) return true;
        }
        return false;
    }

    /** A ball's own right and up when it never moves: up toward the top of the sky. */
    public static double[][] stillFrame(double[] at) {
        double[] r = norm(cross(at, Math.abs(at[1]) > 0.98 ? new double[]{0, 0, 1} : new double[]{0, 1, 0}));
        return new double[][]{r, cross(r, at)};
    }

    public static Ball giant(Giant g, long seed) {
        double[] at = PlanetHeavens.giantAt(seed);
        return new Ball(at, PlanetHeavens.giantRadius(g), g.colour(), g.bands(), seed, true, stillFrame(at), null);
    }

    /** A moon {@code turn} of the way round a path leant by {@code tilt} degrees; {@code index} keeps two alike moons' marks apart. */
    public static Ball moon(int index, Moon m, double turn, double tilt) {
        if (FACES.size() > 64) FACES.clear();
        double[] at = PlanetHeavens.onPath(turn, tilt);
        return new Ball(at, MOON_DEGREES * m.size(), m.colour(), m.colour(), m.seed(index), false, pathFrame(at, tilt),
                m.kind() == PlanetCharacter.MoonKind.CRATERED ? null : FACES.computeIfAbsent(new Face(m, index), k -> MoonGround.of(m, index)));
    }

    private record Face(Moon moon, int index) {}

    /** Moons' surfaces, one each, so that a sky drawn again finds its cells again. */
    private static final Map<Face, Globe> FACES = new ConcurrentHashMap<>();

    /** Every cell of a ball, row by row: {@code ballCells} squared of them. */
    public static int[] ballCells(Ball b, double[] toSun, double day, int sky, List<SunDisc> suns) {
        int n = ballCells(b.degrees(), b.cell());
        int[] tones = tones(b, n), out = new int[n * n];
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) out[j * n + i] = ballCell(b, n, i, j, tones[j * n + i], toSun, day, sky, suns);
        return out;
    }

    private record Marks(int n, int colour, int bands, long seed, boolean giant, Globe face) {}

    private static final Map<Marks, int[]> TONES = new ConcurrentHashMap<>();

    /** The surface's own colours, before any light: they never change, so they are kept for the last few balls. */
    private static int[] tones(Ball b, int n) {
        if (TONES.size() > 32) TONES.clear();
        return TONES.computeIfAbsent(new Marks(n, b.colour(), b.bands(), b.seed(), b.giant(), b.face()), k -> {
            int[] out = new int[n * n];
            double R = n / 2.0;
            for (int j = 0; j < n; j++)
                for (int i = 0; i < n; i++) {
                    double x = i + 0.5 - R, y = j + 0.5 - R, rr = x * x + y * y;
                    if (rr > R * R) continue;
                    if (b.face() != null) {
                        double r = Math.max(0.01, Math.sqrt(rr));
                        // A lump's outline is where it reaches to, seen from below.
                        double reach = b.face().shape(new double[]{x / r, y / r, 0});
                        out[j * n + i] = r > R * reach + 0.3 ? -1 : b.face().at(new double[]{x / R, y / R, Math.sqrt(1 - rr / (R * R))}).rgb();
                        continue;
                    }
                    int base = b.giant() ? giantTone(x / R, y / R, b.colour(), b.bands(), b.seed()) : moonTone(n, i, j, b.colour(), b.seed());
                    out[j * n + i] = n >= 9 && Math.sqrt(rr) > R - 1 ? scale(base, 0.88) : base; // a darker edge, one cell wide
                }
            return out;
        });
    }

    // ---- the ring ---------------------------------------------------------------------------------------------------

    /** One cell of the ring's own grid, which lies in the ring's plane round the planet's middle: in planet radii. */
    public static final double RING_CELL = 0.02;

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

    /** A run of the ring's cells with one alpha: a row {@code b}, from {@code from} to before {@code to}, all in cells. */
    public record Run(int b, int from, int to, double alpha) {}

    private static final Map<RingKind, List<Run>> RUNS = new ConcurrentHashMap<>();

    /** The longest run, in cells: short enough that the ring fades in steps where it goes down past the horizon. */
    private static final int LONGEST = 6;

    /** The half of the ring that can be over you, as runs of cells at night's alpha. */
    public static List<Run> ringRuns(RingKind kind) {
        return RUNS.computeIfAbsent(kind, k -> {
            List<Run> out = new ArrayList<>();
            int most = (int) Math.ceil(PlanetHeavens.ringEdges(k)[1] / RING_CELL);
            for (int b = 0; b < most; b++) {
                int from = -most;
                double was = 0;
                for (int a = -most; a <= most; a++) {
                    double now = a == most ? 0 : ringCell(k, (a + 0.5) * RING_CELL, (b + 0.5) * RING_CELL, 0);
                    if (now == was && (now == 0 || a - from < LONGEST)) continue;
                    if (was > 0) out.add(new Run(b, from, a, was));
                    from = a;
                    was = now;
                }
            }
            return List.copyOf(out);
        });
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

    private static int scale(int rgb, double k) { return mixRgb(0, rgb, clamp(k, 0, 1)); }

    private static double[] cross(double[] a, double[] b) { return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]}; }

    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    private static double[] norm(double[] v) {
        double l = Math.sqrt(dot(v, v));
        return new double[]{v[0] / l, v[1] / l, v[2] / l};
    }

    private static double lerp(double k, double a, double b) { return a + (b - a) * k; }

    private static long mix(long a) {
        a *= 0x9E3779B97F4A7C15L;
        a ^= a >>> 31;
        a *= 0xBF58476D1CE4E5B9L;
        return a ^ a >>> 29;
    }

    private static double unit(long h) { return (h >>> 11) / (double) (1L << 53); }

    private static double clamp(double v, double a, double b) { return Math.max(a, Math.min(b, v)); }
}
