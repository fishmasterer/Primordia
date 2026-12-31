package dev.primordia.core.galaxy.deep;

/**
 * A ball ready to draw: flat four-sided patches round 0, in units of its radius, with their colours. A planet's is lit
 * once and kept, as nothing in the Deep moves; what turns (cloud, a giant, a sun) keeps its cells unlit in {@link Cells}.
 * Pure, and safe to make on another thread.
 */
public final class BallMesh {
    /** Twelve numbers a patch: four corners, x y z. */
    public final float[] at;
    /** One a patch, 0xAARRGGBB. */
    public final int[] rgb;

    private BallMesh(float[] at, int[] rgb) {
        this.at = at;
        this.rgb = rgb;
    }

    public int size() { return rgb.length; }

    private static final class Out {
        float[] at = new float[12 * 4096];
        int[] rgb = new int[4096];
        int n;

        void add(double[] a, double ra, double[] b, double rb, double[] c, double rc, double[] d, double rd, int colour) {
            if (n == rgb.length) {
                rgb = java.util.Arrays.copyOf(rgb, n * 2);
                at = java.util.Arrays.copyOf(at, n * 24);
            }
            int k = n * 12;
            for (int i = 0; i < 3; i++) {
                at[k + i] = (float) (a[i] * ra);
                at[k + 3 + i] = (float) (b[i] * rb);
                at[k + 6 + i] = (float) (c[i] * rc);
                at[k + 9 + i] = (float) (d[i] * rd);
            }
            rgb[n++] = 0xFF000000 | colour;
        }
    }

    /** One ball where it is turned {@code way} to within an angle with this cosine, and another where it isn't. */
    static BallMesh joined(BallMesh within, BallMesh without, double[] way, double cos) {
        float[] at = new float[within.at.length + without.at.length];
        int[] rgb = new int[within.size() + without.size()];
        int n = 0;
        for (BallMesh m : new BallMesh[]{within, without}) for (int i = 0; i < m.size(); i++) {
            double x = 0, y = 0, z = 0;
            for (int c = 0; c < 4; c++) {
                x += m.at[i * 12 + c * 3];
                y += m.at[i * 12 + c * 3 + 1];
                z += m.at[i * 12 + c * 3 + 2];
            }
            if ((x * way[0] + y * way[1] + z * way[2]) / Math.sqrt(x * x + y * y + z * z) > cos != (m == within)) continue;
            System.arraycopy(m.at, i * 12, at, n * 12, 12);
            rgb[n++] = m.rgb[i];
        }
        return new BallMesh(java.util.Arrays.copyOf(at, n * 12), java.util.Arrays.copyOf(rgb, n));
    }

    /** How bright a face is in the light it gets, -1 to 1, in steps, and the darkest a night gets. */
    static double shade(double lit) {
        return NIGHT + (1 - NIGHT) * Math.round(Math.pow(Grain.clamp((lit + 0.1) / 1.0), 0.72) * 12) / 12.0;
    }

    static final double NIGHT = 0.1;

    /** A colour in this much sunlight. What little there is at night is starlight, and blue. */
    static int lit(int rgb, int sun, double k) {
        return Grain.lit(rgb, Grain.mix(0x8CA4F0, sun, (k - NIGHT) * 3), k);
    }

    /**
     * A planet's land and sea.
     *
     * @param n     cells along a face's side
     * @param light the way to its sun, as a unit; null for none, where it is dark all over
     * @param sun   the colour of that light
     * @param air   the colour its light turns at dusk, or -1 for no air
     */
    public static BallMesh planet(Globe ground, int n, double[] light, int sun, int air) {
        Out out = new Out();
        int row = n + 1;
        boolean tall = n >= 40; // steps are too small to see on a ball that far off
        double[][] corner = new double[row * row][];
        double[] reach = new double[row * row];
        Globe.Spot[] spots = new Globe.Spot[n * n];
        for (int f = 0; f < 6; f++) {
            for (int j = 0; j <= n; j++) for (int i = 0; i <= n; i++) {
                corner[j * row + i] = CubeBall.way(f, i, j, n);
                reach[j * row + i] = ground.shape(corner[j * row + i]);
            }
            for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) spots[j * n + i] = ground.at(CubeBall.way(f, i + 0.5, j + 0.5, n));
            for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
                Globe.Spot s = spots[j * n + i];
                double[] mid = CubeBall.way(f, i + 0.5, j + 0.5, n);
                double lit = light == null ? -1 : mid[0] * light[0] + mid[1] * light[1] + mid[2] * light[2];
                double level = shade(lit);
                if (light != null) lit += lean(spots, n, i, j, corner, light, mid, lit);
                // Broken up a little where day turns to night, so that its edge is not a drawn circle.
                double k = shade(lit + (Grain.unit(f * 7L + i * 8191L + j * 131071L) - 0.5) * 0.07);
                k = Math.max(k, level * 0.6); // no slope is as dark as night by day
                int glow = air >= 0 && lit > -0.05 && lit < 0.3 ? Grain.mix(sun, 0xFF9A5A, 0.45 * (1 - Math.abs(lit - 0.1) / 0.2)) : sun;
                // As on the game's maps: a cell above the next one catches the light, one below it is in shade.
                int below = j > 0 ? spots[(j - 1) * n + i].height() : s.height(), beside = i > 0 ? spots[j * n + i - 1].height() : s.height();
                double relief = 1 + 0.07 * Math.max(-2, Math.min(2, s.height() - below)) + 0.04 * Math.max(-2, Math.min(2, s.height() - beside));
                int top = s.shines() ? s.rgb() : lit(s.rgb(), glow, k * relief);
                if (s.lamps() >= 0) top = Grain.mix(top, s.lamps(), Grain.clamp(1.3 - 2.6 * k)); // windows come on at dusk
                double r = tall ? 1 + s.height() * BallGround.STEP : 1;
                double[] a = corner[j * row + i], b = corner[(j + 1) * row + i], c = corner[(j + 1) * row + i + 1], d = corner[j * row + i + 1];
                double ra = reach[j * row + i], rb = reach[(j + 1) * row + i], rc = reach[(j + 1) * row + i + 1], rd = reach[j * row + i + 1];
                out.add(a, r * ra, b, r * rb, c, r * rc, d, r * rd, top);
                if (!tall || s.height() == 0) continue;
                int side = Grain.scale(top, 0.72), end = Grain.scale(top, 0.84);
                wall(out, a, ra, d, rd, r, j == 0 ? 0 : below, s.height(), side);
                wall(out, b, rb, c, rc, r, j == n - 1 ? 0 : spots[(j + 1) * n + i].height(), s.height(), side);
                wall(out, a, ra, b, rb, r, i == 0 ? 0 : beside, s.height(), end);
                wall(out, d, rd, c, rc, r, i == n - 1 ? 0 : spots[j * n + i + 1].height(), s.height(), end);
            }
        }
        return new BallMesh(java.util.Arrays.copyOf(out.at, out.n * 12), java.util.Arrays.copyOf(out.rgb, out.n));
    }

    /** How much more light a cell gets than level ground there, by how its land leans toward the sun or away from it. */
    private static double lean(Globe.Spot[] spots, int n, int i, int j, double[][] corner, double[] light, double[] mid, double lit) {
        int i0 = Math.max(0, i - 1), i1 = Math.min(n - 1, i + 1), j0 = Math.max(0, j - 1), j1 = Math.min(n - 1, j + 1), at = j * (n + 1) + i;
        double along = (spots[j * n + i1].rise() - spots[j * n + i0].rise()) / (i1 - i0), down = (spots[j1 * n + i].rise() - spots[j0 * n + i].rise()) / (j1 - j0);
        if (along == 0 && down == 0) return 0;
        double[] a = corner[at], b = corner[at + 1], c = corner[at + n + 1], normal = new double[3];
        double across = 0, below = 0, len = 0;
        for (int k = 0; k < 3; k++) {
            across += (b[k] - a[k]) * (b[k] - a[k]);
            below += (c[k] - a[k]) * (c[k] - a[k]);
        }
        for (int k = 0; k < 3; k++) {
            normal[k] = mid[k] - LEAN * (along * (b[k] - a[k]) / across + down * (c[k] - a[k]) / below);
            len += normal[k] * normal[k];
        }
        return (normal[0] * light[0] + normal[1] * light[1] + normal[2] * light[2]) / Math.sqrt(len) - lit;
    }

    /** How high the highest land counts as, in radii, when it is lit. */
    private static final double LEAN = 0.05;

    private static void wall(Out out, double[] a, double ra, double[] b, double rb, double r, int next, int here, int colour) {
        if (next >= here) return;
        double low = 1 + next * BallGround.STEP;
        out.add(a, low * ra, a, r * ra, b, r * rb, b, low * rb, colour);
    }

    /**
     * Cells to be lit as they are drawn: for each its middle, its four corners and its colour.
     *
     * @param open for cloud, which of a cell's four sides (bits 1 2 4 8) have none beside them
     */
    public record Cells(int n, float[] mid, float[] corners, int[] rgb, byte[] open) {
        public int size() { return rgb.length; }
    }

    private interface Tone {
        /** A cell's colour, or -1 for no cell. */
        int at(double[] way);
    }

    private static Cells cells(int n, Tone tone) {
        float[] mid = new float[6 * n * n * 3], corners = new float[6 * n * n * 12];
        int[] rgb = new int[6 * n * n];
        byte[] open = new byte[6 * n * n];
        int at = 0;
        for (int f = 0; f < 6; f++) {
            int[] tones = new int[(n + 2) * (n + 2)];
            for (int j = -1; j <= n; j++) for (int i = -1; i <= n; i++) tones[(j + 1) * (n + 2) + i + 1] = tone.at(CubeBall.way(f, i + 0.5, j + 0.5, n));
            for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
                int here = (j + 1) * (n + 2) + i + 1;
                if (tones[here] < 0) continue;
                double[][] w = {CubeBall.way(f, i, j, n), CubeBall.way(f, i, j + 1, n), CubeBall.way(f, i + 1, j + 1, n), CubeBall.way(f, i + 1, j, n)};
                double[] m = CubeBall.way(f, i + 0.5, j + 0.5, n);
                for (int k = 0; k < 3; k++) {
                    mid[at * 3 + k] = (float) m[k];
                    for (int c = 0; c < 4; c++) corners[at * 12 + c * 3 + k] = (float) w[c][k];
                }
                rgb[at] = tones[here];
                open[at++] = (byte) ((tones[here - 1] < 0 ? 1 : 0) | (tones[here + n + 2] < 0 ? 2 : 0) | (tones[here + 1] < 0 ? 4 : 0) | (tones[here - n - 2] < 0 ? 8 : 0));
            }
        }
        return new Cells(n, java.util.Arrays.copyOf(mid, at * 3), java.util.Arrays.copyOf(corners, at * 12), java.util.Arrays.copyOf(rgb, at), java.util.Arrays.copyOf(open, at));
    }

    public static Cells clouds(BallGround ground, int colour, int n) {
        return cells(n, w -> ground.cloudy(w) ? colour : -1);
    }

    public static Cells giant(long seed, int light, int dark, int n) {
        return cells(n, w -> GiantBands.at(seed, light, dark, w));
    }

    /** A sun's face. Its colour isn't one: how hot a cell runs (0 to 255) and when in its boil it is (0 to 255, eight bits up). */
    public static Cells sun(long seed, int n) {
        return cells(n, w -> (int) (255 * Grain.clamp((Grain.hills(seed, w[0] * 5 + 9, w[1] * 5 + 9, w[2] * 5 + 9, 3) - 0.25) * 2))
                | (int) (255 * Grain.value(seed + 5, w[0] * 7 + 9, w[1] * 7 + 9, w[2] * 7 + 9)) << 8
                | (Grain.hills(seed + 8, w[0] * 2.7 + 9, w[1] * 4 + 9, w[2] * 2.7 + 9, 3) > 0.69 ? 1 << 16 : 0));
    }

    // ---- kept whole, for the galaxy map -----------------------------------------------------------------------

    /** Cells lit once and kept as they are, on their own or over {@code under}, as cloud is over a planet. {@code low} is where their sides start, or 0 for none. */
    static BallMesh still(BallMesh under, Cells c, double[] light, int sun, double low, double high) {
        Out out = new Out();
        double[][] v = new double[4][3];
        for (int i = 0; i < c.size(); i++) {
            int rgb = lit(c.rgb[i], sun, shade(c.mid[i * 3] * light[0] + c.mid[i * 3 + 1] * light[1] + c.mid[i * 3 + 2] * light[2])), side = Grain.scale(rgb, 0.8);
            for (int k = 0; k < 4; k++) for (int q = 0; q < 3; q++) v[k][q] = c.corners[i * 12 + k * 3 + q];
            out.add(v[0], high, v[1], high, v[2], high, v[3], high, rgb);
            if (low > 0) for (int k = 0; k < 4; k++) if ((c.open[i] >> k & 1) != 0) out.add(v[k], low, v[k], high, v[k + 1 & 3], high, v[k + 1 & 3], low, side);
        }
        int first = under == null ? 0 : under.size();
        float[] at = new float[(first + out.n) * 12];
        int[] rgb = new int[first + out.n];
        if (under != null) {
            System.arraycopy(under.at, 0, at, 0, first * 12);
            System.arraycopy(under.rgb, 0, rgb, 0, first);
        }
        System.arraycopy(out.at, 0, at, first * 12, out.n * 12);
        System.arraycopy(out.rgb, 0, rgb, first, out.n);
        return new BallMesh(at, rgb);
    }

    /** A made shape of any kind: twelve numbers and a colour a patch. */
    static BallMesh of(float[] at, int[] rgb) {
        return new BallMesh(at, rgb);
    }
}
