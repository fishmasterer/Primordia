package dev.primordia.core.galaxy.deep;

import java.util.Random;

/**
 * What hangs in the light over a ship's chart table and study bench, drawn with a {@link Pen}: the galaxy as a disc of small stars, and the small
 * lights between the worlds. All of it is made of cubes and square cells. The eye is at 0. Pure.
 */
public final class ChartGlow {
    private ChartGlow() {}

    /** How far the disc goes out, in blocks, and how far the galaxy it shows does, in its core's radii. */
    public static final double OUT = 2.05;
    private static final double SHOWS = 1.4, WHOLE = 2.6;
    private static final int CELLS = 96, STARS = 2300, FINE = 280;

    /** The disc, round 0 and flat: its small stars as cubes, and its milk as cells of light. {@code at} has x and z of a cell's first corner. */
    public record Disc(BallMesh stars, float[] at, int[] rgb, double cell) {}

    /** Makes the disc; it takes some tenths of a second, so on another thread. */
    public static Disc disc() {
        int[] fine = GalaxyPaint.sheet(0, 0, SHOWS, FINE, WHOLE, 0);
        double[] sums = new double[fine.length];
        double all = 0;
        for (int i = 0; i < fine.length; i++) all = sums[i] = all + Math.pow(bright(fine[i]) * rim(i % FINE, i / FINE, FINE, 0.2), 1.7);
        Random r = new Random(6);
        float[] at = new float[STARS * 72];
        int[] rgb = new int[STARS * 6];
        for (int s = 0; s < STARS; s++) {
            int i = java.util.Arrays.binarySearch(sums, r.nextDouble() * all);
            i = Math.min(fine.length - 1, i < 0 ? -i - 1 : i);
            double x = ((i % FINE + r.nextDouble()) / FINE * 2 - 1) * OUT, z = ((i / FINE + r.nextDouble()) / FINE * 2 - 1) * OUT, off = Math.hypot(x, z) / OUT;
            double y = r.nextGaussian() * 0.035 + Math.abs(r.nextGaussian()) * 0.16 * Math.max(0, 1 - off * 3), size = 0.0045 + 0.009 * Math.pow(r.nextDouble(), 5);
            cube(at, rgb, s * 6, x, y, z, size, size, size, Grain.mix(full(fine[i]), 0xFFFFFF, 0.3));
        }
        int[] sheet = GalaxyPaint.sheet(0, 0, SHOWS, CELLS, WHOLE, 0);
        float[] cells = new float[CELLS * CELLS * 2];
        int[] lit = new int[CELLS * CELLS];
        int n = 0;
        double cell = 2 * OUT / CELLS;
        for (int i = 0; i < sheet.length; i++) {
            int c = Grain.scale(sheet[i] & 0xFFFFFF, 0.85 * rim(i % CELLS, i / CELLS, CELLS, 0.22));
            if (bright(c) < 0.03) continue;
            cells[n * 2] = (float) (i % CELLS * cell - OUT);
            cells[n * 2 + 1] = (float) (i / CELLS * cell - OUT);
            lit[n++] = 0xFF000000 | c;
        }
        return new Disc(BallMesh.of(at, rgb), java.util.Arrays.copyOf(cells, n * 2), java.util.Arrays.copyOf(lit, n), cell);
    }

    private static double bright(int c) {
        return Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255)) / 255.0;
    }

    /** A colour as bright as it gets. */
    private static int full(int c) {
        return Grain.scale(c & 0xFFFFFF, 1 / Math.max(0.05, bright(c)));
    }

    private static double rim(int i, int j, int n, double soft) {
        double x = (i + 0.5) / n * 2 - 1, z = (j + 0.5) / n * 2 - 1;
        return Math.max(0, Math.min(1, (1 - Math.hypot(x, z)) / soft));
    }

    /** Its stars; then, once all that is solid is drawn, its milk. The pen looks at it as it lies: turned, tipped and moved before. */
    public static void stars(Pen pen, Disc d) {
        pen.ball(d.stars, 0, 0, 0, 1);
        // Three rings, to measure by.
        pen.ink(Pen.Ink.SOLID, true);
        for (double r : new double[]{0.75, 1.35, 2.02}) for (int i = 0; i < 120; i++)
            if (i % 3 != 0) cube(pen, Math.cos(i * Math.PI / 60) * r, -0.02, Math.sin(i * Math.PI / 60) * r, 0.009, 0.002, 0.009, 0x388C9E);
    }

    public static void milk(Pen pen, Disc d, double k) {
        pen.ink(Pen.Ink.LIGHT, true);
        for (int i = 0; i < d.rgb.length; i++) {
            double x = d.at[i * 2], z = d.at[i * 2 + 1];
            int c = 0xFF000000 | Grain.scale(d.rgb[i] & 0xFFFFFF, k);
            pen.patch(new double[]{x, 0, z}, new double[]{x, 0, z + d.cell}, new double[]{x + d.cell, 0, z + d.cell}, new double[]{x + d.cell, 0, z}, c);
        }
    }

    // ---- cubes ------------------------------------------------------------------------------------------------------------

    /** For each side its four corners, 0 or 1 along x, y and z, and how brightly it is lit. */
    private static final int[][] SIDES = {{0, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0}, {0, 0, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1}, {0, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0, 0},
            {0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 1, 1}, {0, 0, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0}, {1, 0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 1}};
    private static final double[] LIT = {1, 0.6, 0.85, 0.85, 0.72, 0.72};

    private static void cube(float[] at, int[] rgb, int from, double x, double y, double z, double rx, double ry, double rz, int c) {
        for (int s = 0; s < 6; s++) {
            for (int k = 0; k < 4; k++) {
                at[(from + s) * 12 + k * 3] = (float) (x + (SIDES[s][k * 3] * 2 - 1) * rx);
                at[(from + s) * 12 + k * 3 + 1] = (float) (y + (SIDES[s][k * 3 + 1] * 2 - 1) * ry);
                at[(from + s) * 12 + k * 3 + 2] = (float) (z + (SIDES[s][k * 3 + 2] * 2 - 1) * rz);
            }
            rgb[from + s] = 0xFF000000 | Grain.scale(c & 0xFFFFFF, LIT[s]);
        }
    }

    /** A small light, its middle and half its size. The ink is the caller's. */
    public static void cube(Pen pen, double x, double y, double z, double rx, double ry, double rz, int c) {
        double[][] v = new double[4][3];
        for (int s = 0; s < 6; s++) {
            for (int k = 0; k < 4; k++) {
                v[k][0] = x + (SIDES[s][k * 3] * 2 - 1) * rx;
                v[k][1] = y + (SIDES[s][k * 3 + 1] * 2 - 1) * ry;
                v[k][2] = z + (SIDES[s][k * 3 + 2] * 2 - 1) * rz;
            }
            pen.patch(v[0], v[1], v[2], v[3], 0xFF000000 | Grain.scale(c & 0xFFFFFF, LIT[s]));
        }
    }

    /** Darkness over all that is drawn so far, {@code k} from 0 to 1, a little blue. */
    public static void dusk(Pen pen, double k) {
        pen.ink(Pen.Ink.GLASS, false);
        int c = (int) Math.round(255 * Math.max(0, Math.min(1, k))) << 24 | 0x070B18;
        // The inside of a box round the eye covers every way it can look, each way once.
        double[][] v = new double[4][3];
        for (int[] side : SIDES) {
            for (int i = 0; i < 12; i++) v[i / 3][i % 3] = side[i] * 2 - 1;
            pen.patch(v[0], v[1], v[2], v[3], c);
        }
    }

    /** A line of small lights straight up from the disc to what hangs over it. */
    public static void beam(Pen pen, double x, double y0, double y1, double z, double size) {
        for (double y = y0; y < y1; y += 0.045 * size) cube(pen, x, y, z, 0.004 * size, 0.012 * size, 0.004 * size, 0x59BFD9);
    }
}
