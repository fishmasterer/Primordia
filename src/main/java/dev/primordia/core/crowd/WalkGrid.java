package dev.primordia.core.crowd;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

/**
 * Where a crowd can walk: one standing height for each column of a square of ground, read once and shared by everybody
 * there ({@link FlowField} finds the ways over it). Offsets are from the middle. Pure: the mod side reads the world.
 */
public final class WalkGrid {
    /** A column nobody can stand on. */
    public static final int BLOCKED = Integer.MIN_VALUE;

    public final int half, side;
    private final short[] height;
    private final boolean[] main;
    /** Extra cost of a cell beside something in the way, so ways keep to the middle of a street. */
    private final byte[] squeeze;

    /** @param at the standing height at (dx, dz), or {@link #BLOCKED} */
    public WalkGrid(int half, IntBinaryOperator at) {
        this.half = half;
        this.side = 2 * half + 1;
        height = new short[side * side];
        for (int z = -half; z <= half; z++)
            for (int x = -half; x <= half; x++) {
                int h = at.applyAsInt(x, z);
                height[index(x, z)] = h == BLOCKED ? Short.MIN_VALUE : (short) h;
            }
        main = largest();
        squeeze = new byte[side * side];
        for (int z = -half; z <= half; z++)
            for (int x = -half; x <= half; x++)
                for (int[] d : AROUND) if (!open(x + d[0], z + d[1])) { squeeze[index(x, z)] = 12; break; }
    }

    static final int[][] AROUND = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}, {1, 1}, {-1, 1}, {-1, -1}, {1, -1}};

    int index(int x, int z) { return (z + half) * side + x + half; }

    public boolean inside(int x, int z) { return Math.abs(x) <= half && Math.abs(z) <= half; }

    /** Whether somebody can stand here at all, reachable or not. */
    boolean open(int x, int z) { return inside(x, z) && height[index(x, z)] != Short.MIN_VALUE; }

    /** Whether somebody can stand here and walk to the rest of the streets. */
    public boolean walkable(int x, int z) { return inside(x, z) && main[index(x, z)]; }

    public int height(int x, int z) { return open(x, z) ? height[index(x, z)] : BLOCKED; }

    int squeeze(int x, int z) { return squeeze[index(x, z)]; }

    /** Whether one step leads from a cell to the next: at most a block up or down, and never across a blocked corner. */
    boolean step(int x, int z, int dx, int dz) {
        if (!open(x, z) || !open(x + dx, z + dz) || Math.abs(height(x, z) - height(x + dx, z + dz)) > 1) return false;
        return dx == 0 || dz == 0 || open(x + dx, z) && open(x, z + dz)
                && height(x + dx, z) == height(x, z) && height(x, z + dz) == height(x, z) && height(x + dx, z + dz) == height(x, z);
    }

    /** The biggest piece of ground that hangs together: the streets, and not a shut room or a roof. */
    private boolean[] largest() {
        int[] piece = new int[side * side], queue = new int[side * side];
        int best = 0, most = 0, pieces = 0;
        for (int start = 0; start < piece.length; start++) {
            if (piece[start] != 0 || height[start] == Short.MIN_VALUE) continue;
            int id = ++pieces, head = 0, tail = 0;
            queue[tail++] = start;
            piece[start] = id;
            while (head < tail) {
                int i = queue[head++], x = i % side - half, z = i / side - half;
                for (int d = 0; d < 4; d++) {
                    int nx = x + AROUND[d][0], nz = z + AROUND[d][1];
                    if (!step(x, z, AROUND[d][0], AROUND[d][1]) || piece[index(nx, nz)] != 0) continue;
                    piece[index(nx, nz)] = id;
                    queue[tail++] = index(nx, nz);
                }
            }
            if (tail > most) { most = tail; best = id; }
        }
        boolean[] out = new boolean[piece.length];
        for (int i = 0; i < out.length; i++) out[i] = best != 0 && piece[i] == best;
        return out;
    }

    /** The nearest walkable cell within {@code reach}, or null. */
    public int[] nearest(int x, int z, int reach) {
        int[] best = null;
        int least = Integer.MAX_VALUE;
        for (int dz = -reach; dz <= reach; dz++)
            for (int dx = -reach; dx <= reach; dx++) {
                int d = dx * dx + dz * dz;
                if (d < least && walkable(x + dx, z + dz)) { least = d; best = new int[] {x + dx, z + dz}; }
            }
        return best;
    }

    /** Whether a straight line between two cells is walkable and level all the way. */
    boolean straight(int x0, int z0, int x1, int z1) {
        int n = 2 * Math.max(Math.abs(x1 - x0), Math.abs(z1 - z0));
        for (int i = 0; i <= n; i++) {
            double t = n == 0 ? 0 : (double) i / n;
            double x = x0 + (x1 - x0) * t, z = z0 + (z1 - z0) * t;
            for (int cx = (int) Math.floor(x + 0.25); cx <= (int) Math.ceil(x - 0.25); cx++)
                for (int cz = (int) Math.floor(z + 0.25); cz <= (int) Math.ceil(z - 0.25); cz++)
                    if (!walkable(cx, cz) || height(cx, cz) != height(x0, z0)) return false;
        }
        return true;
    }

    /** How many cells can be walked. */
    public int size() {
        int n = 0;
        for (boolean b : main) if (b) n++;
        return n;
    }

    /** Every walkable cell (tests and pictures). */
    public List<int[]> cells() {
        List<int[]> out = new ArrayList<>();
        for (int z = -half; z <= half; z++) for (int x = -half; x <= half; x++) if (walkable(x, z)) out.add(new int[] {x, z});
        return out;
    }
}
