package dev.primordia.core.crowd;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The way to one place from everywhere on a {@link WalkGrid}: worked out once, then read by everybody who goes there. A
 * path search for each walker costs as many searches as walkers; this costs one for each place. The idea is that of the
 * flow fields crowd games use (Planet Coaster's guests); written fresh here.
 */
public final class FlowField {
    private static final int STRAIGHT = 10, DIAGONAL = 14;
    /** The most any one step costs, which is all the buckets the search needs. */
    private static final int BUCKETS = DIAGONAL + 12 + 1;

    private final WalkGrid grid;
    /** The step to take from each cell, by its place in {@link WalkGrid#AROUND}; -1 at the goal, -2 where no way leads there. */
    private final byte[] next;
    public final int x, z;

    private FlowField(WalkGrid grid, int x, int z, byte[] next) {
        this.grid = grid;
        this.x = x;
        this.z = z;
        this.next = next;
    }

    /** The ways to a walkable cell. */
    public static FlowField to(WalkGrid g, int x, int z) {
        int n = g.side * g.side;
        byte[] next = new byte[n];
        Arrays.fill(next, (byte) -2);
        if (!g.walkable(x, z)) return new FlowField(g, x, z, next);
        int[] cost = new int[n];
        Arrays.fill(cost, Integer.MAX_VALUE);
        // Costs are small whole numbers, so a ring of buckets does for the queue.
        IntList[] ring = new IntList[BUCKETS];
        for (int i = 0; i < BUCKETS; i++) ring[i] = new IntList();
        int goal = g.index(x, z), waiting = 1;
        cost[goal] = 0;
        next[goal] = -1;
        ring[0].add(goal);
        for (int at = 0; waiting > 0; at++) {
            IntList now = ring[at % BUCKETS];
            for (int k = 0; k < now.size; k++) {
                int i = now.items[k];
                waiting--;
                if (cost[i] != at) continue; // reached more cheaply since
                int cx = i % g.side - g.half, cz = i / g.side - g.half;
                for (int d = 0; d < 8; d++) {
                    int dx = WalkGrid.AROUND[d][0], dz = WalkGrid.AROUND[d][1];
                    if (!g.step(cx, cz, dx, dz)) continue;
                    int j = g.index(cx + dx, cz + dz), c = at + (d < 4 ? STRAIGHT : DIAGONAL) + g.squeeze(cx + dx, cz + dz);
                    if (c >= cost[j]) continue;
                    cost[j] = c;
                    next[j] = (byte) (d < 4 ? (d + 2) % 4 : 4 + (d - 4 + 2) % 4); // back the way the search came
                    ring[c % BUCKETS].add(j);
                    waiting++;
                }
            }
            now.size = 0;
        }
        return new FlowField(g, x, z, next);
    }

    public boolean reaches(int fromX, int fromZ) {
        return grid.inside(fromX, fromZ) && next[grid.index(fromX, fromZ)] != -2;
    }

    /** The cells from here to the goal, the first one left out; empty at the goal or where no way leads there. */
    public List<int[]> path(int fromX, int fromZ) {
        List<int[]> out = new ArrayList<>();
        if (!reaches(fromX, fromZ)) return out;
        int cx = fromX, cz = fromZ;
        for (int d = next[grid.index(cx, cz)]; d >= 0 && out.size() < next.length; d = next[grid.index(cx, cz)]) {
            cx += WalkGrid.AROUND[d][0];
            cz += WalkGrid.AROUND[d][1];
            out.add(new int[] {cx, cz});
        }
        return out;
    }

    /**
     * The same way kept {@code lane} cells to the right where the street is wide enough. Those going the other way keep to
     * their own right, so the two streams pass each other instead of meeting head on.
     */
    public List<int[]> path(int fromX, int fromZ, int lane) {
        List<int[]> way = path(fromX, fromZ);
        if (lane <= 0 || way.size() < 6) return way;
        List<int[]> out = new ArrayList<>(way.size());
        int[] last = {fromX, fromZ};
        for (int i = 0; i < way.size(); i++) {
            int[] c = way.get(i), use = c;
            if (i < way.size() - 2) {
                int[] a = way.get(Math.max(0, i - 2)), b = way.get(Math.min(way.size() - 1, i + 2));
                int rx = -Integer.signum(b[1] - a[1]), rz = Integer.signum(b[0] - a[0]);
                for (int s = lane; s > 0; s--) {
                    int sx = c[0] + rx * s, sz = c[1] + rz * s;
                    if (!grid.straight(c[0], c[1], sx, sz) || !grid.straight(last[0], last[1], sx, sz)) continue;
                    use = new int[] {sx, sz};
                    break;
                }
            }
            // Back from a lane to the way itself only in a clear line; else the lane's last cell leads back by the way's own.
            if (use == c && i > 0 && last != way.get(i - 1) && !grid.straight(last[0], last[1], c[0], c[1])) out.add(way.get(i - 1));
            out.add(use);
            last = use;
        }
        return out;
    }

    private static final class IntList {
        int[] items = new int[64];
        int size;

        void add(int i) {
            if (size == items.length) items = Arrays.copyOf(items, size * 2);
            items[size++] = i;
        }
    }
}
