package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The ground of a town its citizens have levelled, as heights over the ground under its Hall. All of it out to the inner
 * street is level with the Hall. From there each street climbs or falls toward the land at the town's gates, a block at most
 * every {@link #STEP} blocks, so everybody walks it; the wall street runs from one gate's height to the next. A ward is flat,
 * at the height its streets have halfway along it, so it always meets one of them level.
 *
 * @param gates the land at the four gates: north, east, south, west
 */
public record TownGround(int north, int east, int south, int west) {
    /** A street rises one block in this many. */
    public static final int STEP = 3;
    /** How far out the ground is level. */
    public static final int LEVEL = CityGrid.INNER_STREET + 2;
    /** The most a gate lies over or under the Hall: what a street can climb on its way there. */
    public static final int MAX = 4;
    /** Where the land is measured for a gate, and how far to each side. */
    public static final int GATE = CityGrid.WALL_STREET + 1, GATE_HALF = 3;
    /** Past the plan the citizens ease the ground into the land round it, a block for each block out, over this many. */
    public static final int EASE = 6;
    /** Ground further than this from where it should be is a cliff, a ravine or a mine: it stays. */
    public static final int DEEPEST = 12;
    private static final int HALFWAY = 27;

    public TownGround {
        north = clamp(north);
        east = clamp(east);
        south = clamp(south);
        west = clamp(west);
    }

    private static int clamp(int h) {
        return Math.max(-MAX, Math.min(MAX, h));
    }

    /** The height of the land at a gate, of those measured there. Level with the Hall when none could be. */
    public static int gate(int[] measured) {
        if (measured.length == 0) return 0;
        int[] v = measured.clone();
        Arrays.sort(v);
        return v[v.length / 2];
    }

    /** How far out from the square's middle a column is, as the plan counts it. */
    public static int out(int dx, int dz) {
        return Math.max(Math.abs(dx), Math.abs(dz));
    }

    /** How far the citizens shape the ground for a size of town: to its wall, that included. A Great City's outer wards stay as the land lies. */
    public static int reach(CitySize size) {
        return size == CitySize.VILLAGE ? CityBuilder.VILLAGE_HALF + 2 : CityGrid.HALF;
    }

    /** The height of a column. Past {@link CityGrid#HALF} it is that of the plan's edge beside it. */
    public int at(int dx, int dz) {
        int ax = Math.abs(dx), az = Math.abs(dz), out = Math.max(ax, az), side = Math.min(ax, az);
        if (out <= LEVEL) return 0;
        if (out >= CityGrid.WALL_STREET) return round(dx, dz);
        boolean alongX = ax > az;
        if (side <= CityGrid.VERGE) return climb(out, gate(dx, dz));
        int sx = dx > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1, beside = CityGrid.INNER_STREET + 1, edge = CityGrid.WALL_STREET;
        if (side < CityGrid.INNER_STREET) return climb(HALFWAY, gate(dx, dz));
        int byX = round(sx * edge, sz * beside), byZ = round(sx * beside, sz * edge);
        if (side <= LEVEL) return climb(out, alongX ? byX : byZ);
        return Math.round((climb(HALFWAY, byX) + climb(HALFWAY, byZ)) / 2f);
    }

    /** The gate on a column's side of town. */
    private int gate(int dx, int dz) {
        return Math.abs(dx) > Math.abs(dz) ? dx > 0 ? east : west : dz > 0 ? south : north;
    }

    /** A street's height so far out, on its way to {@code end} at the wall street. */
    private static int climb(int out, int end) {
        return Integer.signum(end) * Math.min(Math.abs(end), Math.max(0, (out - LEVEL) / STEP));
    }

    /** The wall street and the wall: a gate's height in front of it, halfway to the next gate's at the corner. */
    private int round(int dx, int dz) {
        int ax = Math.abs(dx), az = Math.abs(dz), from = gate(dx, dz), next = ax > az ? dz > 0 ? south : north : dx > 0 ? east : west;
        if (ax == az) return Math.round((from + next) / 2f);
        double way = Math.max(0, Math.min(1, (Math.min(ax, az) - CityGrid.VERGE) / (double) (CityGrid.WALL_STREET - CityGrid.VERGE)));
        return Math.round((float) (from + (Math.round((from + next) / 2f) - from) * way));
    }

    /** The height a column past the plan's edge is eased to, from the land as it lies there. */
    public int eased(int dx, int dz, int land, int reach) {
        int out = out(dx, dz) - reach, h = at(dx, dz);
        return out <= 0 ? h : Math.max(h - out, Math.min(h + out, land));
    }

    /** Ground by the Totem stays as it is, and slopes away from it a block at a time: {@code far} out, to the plan's {@code h}. */
    public static int byTotem(int h, int totem, int far) {
        int most = Math.max(0, far - 2);
        return Math.max(totem - most, Math.min(totem + most, h));
    }

    private static final Map<Integer, List<int[]>> ROUNDS = new ConcurrentHashMap<>();

    /** The columns so far out, in the order they are walked round. */
    public static List<int[]> round(int out) {
        return ROUNDS.computeIfAbsent(out, r -> {
            List<int[]> cells = new ArrayList<>();
            for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) if (out(x, z) == r) cells.add(new int[] {x, z});
            cells.sort(Comparator.comparingDouble(c -> Math.atan2(c[0], -c[1])));
            return List.copyOf(cells);
        });
    }

    /** The corner ward nearest free, for the huts of the camp the town grew from: south-west first. */
    public static final List<CityPlan.Quarter> CAMP = List.of(CityPlan.Quarter.SOUTH_WEST, CityPlan.Quarter.SOUTH_EAST, CityPlan.Quarter.NORTH_WEST, CityPlan.Quarter.NORTH_EAST);

    /** The four plots of a quarter's corner ward. */
    public static List<CityPlan.Plot> corner(CityPlan.Quarter q) {
        return new CityPlan.Plot(q, 2, 2).ward().orElseThrow();
    }
}
