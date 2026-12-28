package dev.primordia.core.tidepool;

import java.util.Arrays;

/**
 * Where the sea's surface is drawn: which squares of it, how wide, and how strongly under something that hangs over the
 * water. Only for the client: no rule reads any of it. A grid is {@code n} by {@code n} columns, the one at x, z being
 * {@code x * n + z}; a column without a surface has the height NaN.
 */
public final class SeaSurface {
    private SeaSurface() {}

    /** How many blocks in under a roof the light on the water still reaches. */
    static final double REACH = 12;
    /** Surfaces further apart than this, in blocks, are not the same water. */
    private static final float SAME = 0.6f;

    /** A square of surface: its first column, how many it is wide, its height and how strongly it is lit, 0 to 1. */
    public record Piece(int x, int z, int wide, float y, float lit) {}

    /**
     * How strongly the water under a roof is lit, 0 to 1, by the game's light of the sky in it (0 to 15). Open water has 14 of
     * it in its top block, and every block further in one less.
     */
    public static float covered(int sky) {
        return (float) Math.max(0, Math.min(1, 1 - (14 - sky) / REACH));
    }

    /** Lets the light of lit columns run on under roofs next to them, a little less each block, also where no sky reaches. */
    public static void spread(float[] height, float[] lit, int n) {
        float less = (float) (1 / REACH);
        // Twice there and back: enough to go round a corner or two.
        for (int round = 0; round < 4; round++) {
            int way = round % 2 == 0 ? 1 : -1;
            for (int i = way > 0 ? 0 : n * n - 1; i >= 0 && i < n * n; i += way) {
                if (Float.isNaN(height[i])) continue;
                int x = i / n - way, z = i % n - way;
                if (x >= 0 && x < n) from(height, lit, i, x * n + i % n, less);
                if (z >= 0 && z < n) from(height, lit, i, i / n * n + z, less);
            }
        }
    }

    private static void from(float[] height, float[] lit, int i, int next, float less) {
        if (Math.abs(height[i] - height[next]) < SAME) lit[i] = Math.max(lit[i], lit[next] - less);
    }

    /** How strongly the corner between four columns is lit, {@code x, z} being the one after it: as its brightest, so no step shows. */
    public static float corner(float[] height, float[] lit, int n, int x, int z, float y) {
        float most = 0;
        for (int cx = Math.max(0, x - 1); cx <= Math.min(n - 1, x); cx++)
            for (int cz = Math.max(0, z - 1); cz <= Math.min(n - 1, z); cz++)
                if (Math.abs(height[cx * n + cz] - y) < SAME) most = Math.max(most, lit[cx * n + cz]);
        return most;
    }

    /** The surface in as few squares as hold only one height and light each. {@code n} is a power of two. */
    public static Piece[] pieces(float[] height, float[] lit, int n) {
        Piece[] out = new Piece[n * n];
        return Arrays.copyOf(out, cut(height, lit, n, 0, 0, n, out, 0));
    }

    private static int cut(float[] height, float[] lit, int n, int x, int z, int wide, Piece[] out, int count) {
        float y = height[x * n + z], k = lit[x * n + z];
        boolean one = true, none = true;
        for (int cx = x; cx < x + wide; cx++)
            for (int cz = z; cz < z + wide; cz++) {
                float h = height[cx * n + cz];
                boolean dark = Float.isNaN(h) || lit[cx * n + cz] <= 0;
                none &= dark;
                one &= !dark && h == y && lit[cx * n + cz] == k;
            }
        if (none) return count;
        if (one) {
            out[count++] = new Piece(x, z, wide, y, k);
            return count;
        }
        int half = wide / 2;
        for (int i = 0; i < 4; i++) count = cut(height, lit, n, x + (i >> 1) * half, z + (i & 1) * half, half, out, count);
        return count;
    }
}
