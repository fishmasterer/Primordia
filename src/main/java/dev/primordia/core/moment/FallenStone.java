package dev.primordia.core.moment;

/** The stone the ship drops, as plain corners. The pictures it wears are made by {@code tools/art/make_opening.py}. */
public final class FallenStone {
    private FallenStone() {}

    private static final int ALONG = 14, ACROSS = 20;
    public static final int FACES = ALONG * ACROSS;

    /** Four corners to a face: x, y and z of each; u and v of each, 0 to 1; and a normal to a face, outward. */
    public static final float[] AT = new float[FACES * 12], UV = new float[FACES * 8], NORMAL = new float[FACES * 3];

    static {
        for (int i = 0, k = 0; i < ALONG; i++) for (int j = 0; j < ACROSS; j++, k++) {
            int[][] c = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j + 1}};
            double[] a = point(i, j), b = point(i + 1, j), e = point(i + 1, j + 1), f = point(i, j + 1);
            // Across both diagonals, so a face that closes to a point at the ends still has one.
            double x1 = e[0] - a[0], y1 = e[1] - a[1], z1 = e[2] - a[2], x2 = f[0] - b[0], y2 = f[1] - b[1], z2 = f[2] - b[2];
            double[] n = {y1 * z2 - z1 * y2, z1 * x2 - x1 * z2, x1 * y2 - y1 * x2};
            double l = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
            if (n[0] * (a[0] + e[0]) + n[1] * (a[1] + e[1]) + n[2] * (a[2] + e[2]) < 0) l = -l;
            for (int x = 0; x < 3; x++) NORMAL[k * 3 + x] = (float) (n[x] / l);
            for (int q = 0; q < 4; q++) {
                int[] at = c[l < 0 ? 3 - q : q];
                double[] p = point(at[0], at[1]);
                for (int x = 0; x < 3; x++) AT[k * 12 + q * 3 + x] = (float) p[x];
                UV[k * 8 + q * 2] = (float) at[1] / ACROSS;
                UV[k * 8 + q * 2 + 1] = (float) at[0] / ALONG;
            }
        }
    }

    private static double[] point(int i, int j) {
        double h = Math.PI * i / ALONG, a = 2 * Math.PI * j / ACROSS;
        double r = 1 + 0.10 * Math.sin(a * 3 + 1) * Math.sin(h * 2) + 0.07 * Math.sin(a * 5) * Math.sin(h * 3);
        return new double[]{0.62 * r * Math.sin(h) * Math.cos(a), -0.86 * r * Math.cos(h), 0.62 * r * Math.sin(h) * Math.sin(a)};
    }
}
