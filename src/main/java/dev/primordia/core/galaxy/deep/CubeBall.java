package dev.primordia.core.galaxy.deep;

/**
 * A ball cut into square cells, as a cube blown up round: six faces of n by n, so its cells are all near one size and
 * none are pinched together at a pole. Pure.
 */
public final class CubeBall {
    private CubeBall() {}

    private static final int[][] ACROSS = {{0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {1, 0, 0}, {1, 0, 0}, {-1, 0, 0}};
    private static final int[][] UP = {{0, 1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {0, 1, 0}, {0, 1, 0}};
    private static final int[][] OUT = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /** The way out through a face at i, j of n; halves are the middles of cells, and a little past the edge is the next face. */
    public static double[] way(int face, double i, double j, int n) {
        double a = Math.tan((i / n * 2 - 1) * Math.PI / 4), b = Math.tan((j / n * 2 - 1) * Math.PI / 4), len = Math.sqrt(1 + a * a + b * b);
        double[] out = new double[3];
        for (int k = 0; k < 3; k++) out[k] = (OUT[face][k] + a * ACROSS[face][k] + b * UP[face][k]) / len;
        return out;
    }

    /** The same through the flat side of the cube, for a sky painted on its inside: where it is on a box 1 to each side. */
    public static double[] box(int face, double i, double j, int n) {
        double a = i / n * 2 - 1, b = j / n * 2 - 1;
        double[] out = new double[3];
        for (int k = 0; k < 3; k++) out[k] = OUT[face][k] + a * ACROSS[face][k] + b * UP[face][k];
        return out;
    }
}
