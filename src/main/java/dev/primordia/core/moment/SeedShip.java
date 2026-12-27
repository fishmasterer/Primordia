package dev.primordia.core.moment;

/**
 * The seed ship's shapes, as plain corners: a seed pod of dark stone in nine gores, whose keel seam can part, and the stone
 * it drops. The pictures they wear are made by {@code tools/art/make_seed_ship.py}. Built once; the front end colours and
 * draws them.
 */
public final class SeedShip {
    private SeedShip() {}

    /** As in the picture: strips between two seams. */
    static final int GORES = 9;
    private static final int PLATES = 6, ALONG = 72, ACROSS = GORES * 6;
    /** Half its length, width and height, in blocks. */
    public static final double LONG = 29.9, WIDE = 17.2, HIGH = 8.8, LOW = 8.3;

    /**
     * Four corners each, in order round the outside.
     *
     * @param at     x, y, z of each corner
     * @param normal of each face
     * @param uv     of each corner, 0 to 1
     * @param reach  of each corner: 0 amidships to 1 at the tips, for light running along the seams
     * @param part   how each corner moves when the keel is wide open
     */
    public record Mesh(int faces, float[] at, float[] normal, float[] uv, float[] reach, float[] part) {}

    public static final Mesh HULL = hull(), STONE = stone();

    /** The mouth inside the keel: half its width and length, and how far under the middle of the hull it lies. */
    public static final double MOUTH_WIDE = 5.7, MOUTH_LONG = 9.6, MOUTH_DOWN = 3.5;

    private static Mesh hull() {
        double[][][] p = new double[ALONG + 1][ACROSS + 1][], d = new double[ALONG + 1][ACROSS + 1][];
        for (int i = 0; i <= ALONG; i++) {
            double u = (double) i / ALONG, f = Math.max(Math.pow(Math.max(0, Math.sin(Math.PI * Math.pow(u, 1.16))), 0.86), 0.012);
            for (int j = 0; j <= ACROSS; j++) {
                double v = (double) j / ACROSS, a = -Math.PI / 2 + v * 2 * Math.PI;
                int gore = Math.min((int) (v * GORES), GORES - 1);
                double in = v * GORES - gore, edge = Math.min(in, 1 - in);
                double seam = 1 - 0.075 * Math.exp(-(edge / 0.055) * (edge / 0.055)) + 0.055 * Math.sin(Math.PI * in);
                double plate = u * PLATES + gore * 0.37 % 1, r = f * seam * (1 + 0.030 * (plate - Math.floor(plate) - 0.5));
                double sag = -4.4 * Math.pow(Math.max(0, u - 0.62), 2) * 12 + 1.7 * Math.sin(Math.PI * u);
                p[i][j] = new double[]{WIDE * r * Math.cos(a), (Math.sin(a) > 0 ? HIGH : LOW) * r * Math.sin(a) + sag, (u - 0.5) * 2 * LONG};
                double w = Math.min(v, 1 - v), out = (u - 0.5) / 0.17;
                double lens = Math.pow(Math.max(0, 1 - out * out), 0.8) * Math.pow(Math.max(0, 1 - w * GORES / 1.6), 0.7);
                d[i][j] = new double[]{(v < 0.5 ? 1 : -1) * lens * 6, -lens * 1.3, 0};
            }
        }
        // The tail's sag is part of the shape; the first and last gores meet at the keel, so opening pulls them apart there.
        return mesh(p, d, ALONG, ACROSS);
    }

    private static Mesh stone() {
        int along = 14, across = 20;
        double[][][] p = new double[along + 1][across + 1][], d = new double[along + 1][across + 1][3];
        for (int i = 0; i <= along; i++) for (int j = 0; j <= across; j++) {
            double h = Math.PI * i / along, a = 2 * Math.PI * j / across;
            double r = 1 + 0.10 * Math.sin(a * 3 + 1) * Math.sin(h * 2) + 0.07 * Math.sin(a * 5) * Math.sin(h * 3);
            p[i][j] = new double[]{0.62 * r * Math.sin(h) * Math.cos(a), -0.86 * r * Math.cos(h), 0.62 * r * Math.sin(h) * Math.sin(a)};
        }
        return mesh(p, d, along, across);
    }

    private static Mesh mesh(double[][][] p, double[][][] d, int along, int across) {
        int n = along * across, k = 0;
        Mesh m = new Mesh(n, new float[n * 12], new float[n * 3], new float[n * 8], new float[n * 4], new float[n * 12]);
        for (int i = 0; i < along; i++) for (int j = 0; j < across; j++, k++) {
            int[][] c = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j + 1}};
            double[] nor = normal(p, c);
            double[] mid = p[i][j];
            // Faces look outward: away from the middle of their own ring.
            double[] ring = {0, 0, mid[2]};
            for (int q = 0; q < across; q++) ring[1] += p[i][q][1] / across;
            boolean flip = along != 14 ? nor[0] * (mid[0] - ring[0]) + nor[1] * (mid[1] - ring[1]) < 0 : nor[0] * mid[0] + nor[1] * mid[1] + nor[2] * mid[2] < 0;
            for (int q = 0; q < 4; q++) {
                int[] at = c[flip ? 3 - q : q];
                double[] a = p[at[0]][at[1]], b = d[at[0]][at[1]];
                for (int x = 0; x < 3; x++) {
                    m.at[k * 12 + q * 3 + x] = (float) a[x];
                    m.part[k * 12 + q * 3 + x] = (float) b[x];
                }
                m.uv[k * 8 + q * 2] = (float) at[1] / across;
                m.uv[k * 8 + q * 2 + 1] = (float) at[0] / along;
                m.reach[k * 4 + q] = (float) Math.abs(2.0 * at[0] / along - 1);
            }
            for (int x = 0; x < 3; x++) m.normal[k * 3 + x] = (float) (flip ? -nor[x] : nor[x]);
        }
        return m;
    }

    private static double[] normal(double[][][] p, int[][] c) {
        double[] a = p[c[0][0]][c[0][1]], b = p[c[1][0]][c[1][1]], e = p[c[2][0]][c[2][1]], f = p[c[3][0]][c[3][1]];
        double x1 = e[0] - a[0], y1 = e[1] - a[1], z1 = e[2] - a[2], x2 = f[0] - b[0], y2 = f[1] - b[1], z2 = f[2] - b[2];
        double x = y1 * z2 - z1 * y2, y = z1 * x2 - x1 * z2, z = x1 * y2 - y1 * x2, l = Math.sqrt(x * x + y * y + z * z);
        return l < 1e-9 ? new double[]{0, 1, 0} : new double[]{x / l, y / l, z / l};
    }
}
