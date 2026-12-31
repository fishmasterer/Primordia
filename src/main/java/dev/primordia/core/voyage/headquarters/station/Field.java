package dev.primordia.core.voyage.headquarters.station;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.voyage.headquarters.HqPlan;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The clear field that holds a station's air in: it stands wherever somebody inside could get off the floors or out of the air
 * but by a berth's doorway. One can come in through it and not go out ({@code StationBlocks}). It is worked out from what is built, so
 * it closes whatever a model leaves open.
 */
final class Field {
    static final String ID = "primordia:station_field";
    /** The ways, and what the block calls each: the side of it on which the air is. */
    private static final int[][] WAYS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final String[] AIR_IS = {"west", "east", "down", "up", "north", "south"};
    /** In the order a state's name has them. */
    private static final String[] SIDES = {"down", "east", "north", "south", "up", "west"};
    /** How far over a floor it can be seen, in blocks. */
    private static final int SEEN = 3;

    /** How far beside a floor one walks on something still belongs to it: a railing, a crate, the top of a planter. */
    private static final int BESIDE = 6;

    private final HqPlan p;
    /** The lowest floor one walks on that is near each column. */
    private final int[][] low;
    private final int mid;
    /** The blocks right before the berths' doorways: that is how one leaves. */
    private final Set<Long> doorways = new HashSet<>();

    private Field(HqPlan p) {
        this.p = p;
        mid = p.blocks().half + BESIDE;
        low = new int[2 * mid + 1][2 * mid + 1];
        for (int[] row : low) Arrays.fill(row, Integer.MAX_VALUE);
        for (List<Integer> w : p.walked()) for (int x = mid + w.get(0) - BESIDE; x <= mid + w.get(0) + BESIDE; x++) for (int z = mid + w.get(2) - BESIDE; z <= mid + w.get(2) + BESIDE; z++)
            low[x][z] = Math.min(low[x][z], w.get(1));
        p.all(HqPlan.Use.BERTH).forEach(b -> {
            double a = Math.toRadians(b.yaw());
            for (double across : new double[]{-0.5, 0.5}) for (int up = 0; up < 3; up++)
                doorways.add(key(new int[]{(int) Math.floor(b.x() - Math.sin(a) * 0.5 + Math.cos(a) * across), (int) Math.floor(b.y()) + up, (int) Math.floor(b.z() + Math.cos(a) * 0.5 + Math.sin(a) * across)}));
        });
    }

    /** Whether a block is one that somebody inside may be in: in the air, and over a floor of the station's rather than its hull or nothing. */
    private boolean inside(int[] at) {
        if (!air(p, at)) return false;
        int floor = low[mid + at[0]][mid + at[2]], y = at[1];
        while (y > floor && p.open(at[0], y - 1, at[2])) y--;
        return y >= floor && !p.open(at[0], y - 1, at[2]);
    }

    /** Sets the field into a plan's blocks. */
    static void close(HqPlan p, CityBuilder.Plan blocks) {
        Field f = new Field(p);
        Set<Long> in = new HashSet<>();
        ArrayDeque<int[]> next = new ArrayDeque<>();
        for (HqPlan.Spot s : p.spots()) {
            if (!s.use().stands() && s.use() != HqPlan.Use.BERTH) continue; // a gun stands out on the hull
            // A berth's spot is on its sill: its air begins behind it.
            double a = Math.toRadians(s.yaw()), back = s.use() == HqPlan.Use.BERTH ? 1.5 : 0;
            int[] at = {(int) Math.floor(s.x() + Math.sin(a) * back), (int) Math.floor(s.y()), (int) Math.floor(s.z() - Math.cos(a) * back)};
            if (f.inside(at) && p.open(at[0], at[1], at[2]) && in.add(key(at))) next.add(at);
        }
        Map<Long, int[]> edge = new HashMap<>();
        Map<Long, Set<String>> sides = new HashMap<>();
        Set<Long> seen = new HashSet<>();
        while (!next.isEmpty()) {
            int[] at = next.poll();
            for (int i = 0; i < 6; i++) {
                int[] to = {at[0] + WAYS[i][0], at[1] + WAYS[i][1], at[2] + WAYS[i][2]};
                if (!p.open(to[0], to[1], to[2]) || f.doorways.contains(key(to))) continue;
                if (f.inside(to)) {
                    if (in.add(key(to))) next.add(to);
                } else {
                    edge.put(key(to), to);
                    sides.computeIfAbsent(key(to), k -> new HashSet<>()).add(AIR_IS[i]);
                    if (WAYS[i][1] == 0) for (int d = 1; d <= SEEN; d++) if (!p.open(at[0], at[1] - d, at[2])) seen.add(key(to));
                }
            }
        }
        for (Map.Entry<Long, int[]> e : edge.entrySet()) {
            StringBuilder id = new StringBuilder(ID).append('[');
            for (String side : SIDES) id.append(side).append('=').append(sides.get(e.getKey()).contains(side)).append(',');
            blocks.set(e.getValue()[0], e.getValue()[1], e.getValue()[2], id.append("seen=").append(seen.contains(e.getKey())).append(']').toString());
        }
    }

    /** Whether a block is in the station's air, a block in from the edge of its room, so that the field has room beyond. */
    private static boolean air(HqPlan p, int[] at) {
        HqPlan.Box r = HqPlan.STATION;
        return at[0] > r.x0() && at[0] < r.x1() && at[1] > r.y0() && at[1] < r.y1() && at[2] > r.z0() && at[2] < r.z1() && p.airAt(at[0] + 0.5, at[1] + 0.5, at[2] + 0.5);
    }

    private static long key(int[] at) {
        return CityBuilder.Plan.keyOf(at[0], at[1], at[2]);
    }
}
