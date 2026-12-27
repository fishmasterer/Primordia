package dev.primordia.core.moment;

/**
 * The stone the ship drops, as plain corners. The pictures it wears are made by {@code tools/art/make_fallen_stone.py}.
 */
public final class FallenStone {
    private FallenStone() {}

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

    public static final Mesh STONE = stone();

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
