package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.List;

/**
 * The 81 x 81 city plan (city-design/DESIGN.md section 6, drawn by {@code src/city.py}), which replaces the 5 x 5 plot
 * grid. Coordinates are block offsets from the bell stone at the centre of the square, {@code dx} east and {@code dz}
 * south.
 *
 * <ul>
 *   <li><b>Square:</b> 0 to 10 out, 21 x 21.</li>
 *   <li><b>Avenues:</b> the two axes, 5 wide ({@code |d| <= 2}), with a 1-block verge each side for lamps and trees.</li>
 *   <li><b>Hall:</b> the north side of the square, 21 wide and 9 deep (z -18 to -10). The north avenue passes through
 *       its gate.</li>
 *   <li><b>Frame lots:</b> ten 7 x 7 lots 11 to 17 out round the other three sides, fronts on the square.</li>
 *   <li><b>Inner street</b> 18 to 20 out, <b>wards</b> 21 to 34 (twelve of 14 x 14, three a quarter), <b>wall street</b>
 *       35 to 37, <b>wall</b> 38 to 39 with towers to 40.</li>
 * </ul>
 */
public final class CityGrid {
    private CityGrid() {}

    public static final int SQUARE = 10, AVENUE = 2, VERGE = 3, LOT = 7, WARD = 14;
    public static final int INNER_STREET = 18, WARDS_OUT = 21, WALL_STREET = 35, WALL = 38, TOWER = 40;
    /** Half the city's width: it is {@code 2 * HALF + 1} = 81 blocks across. */
    public static final int HALF = TOWER;
    /** The Hall's footprint. */
    public static final int HALL_X0 = -10, HALL_X1 = 10, HALL_Z0 = -18, HALL_Z1 = -10;
    /** Where the near and far wards start and end on an axis (spec J1, J2). */
    public static final int NEAR0 = 4, NEAR1 = 17, FAR0 = 21, FAR1 = 34;
    /** Lamps along each avenue, this far out, one on each verge (spec "Street rules"). */
    public static final int[] AVENUE_LAMPS = {12, 23, 33};

    public enum Quarter { NORTH_EAST, SOUTH_EAST, SOUTH_WEST, NORTH_WEST }

    public enum Part { SQUARE, HALL, AVENUE, VERGE, LOT, STREET, WARD, WALL_STREET, WALL, OUTSIDE }

    /**
     * A 7 x 7 frame lot: its north-west corner, and its turn (quarter turns clockwise from facing south, as the renders
     * stamp it) so its front faces the square. The first six sit beside the avenues, the last four in the corners.
     */
    public record Lot(int index, int x0, int z0, int turn) {
        public boolean contains(int dx, int dz) {
            return dx >= x0 && dx < x0 + LOT && dz >= z0 && dz < z0 + LOT;
        }

        /** The lots beside the avenues are the city's front row: arcades and the tallest houses. */
        public boolean front() {
            return index < 6;
        }
    }

    public static final List<Lot> LOTS = List.of(
            new Lot(0, 11, -10, 1), new Lot(1, 11, 4, 1), new Lot(2, -17, -10, 3), new Lot(3, -17, 4, 3),
            new Lot(4, -10, 11, 2), new Lot(5, 4, 11, 2), new Lot(6, 11, -17, 3), new Lot(7, 11, 11, 0),
            new Lot(8, -17, 11, 0), new Lot(9, -17, -17, 1));

    /**
     * A 14 x 14 ward: its quarter and kind (A beside the avenue running north-south, B beside the east-west one, C in
     * the corner), north-west corner and turn.
     */
    public record Ward(Quarter quarter, char kind, int x0, int z0, int turn) {
        public boolean contains(int dx, int dz) {
            return dx >= x0 && dx < x0 + WARD && dz >= z0 && dz < z0 + WARD;
        }

        public String id() {
            return quarter.name() + "_" + kind;
        }
    }

    public static final List<Ward> WARDS = wards();

    static List<Ward> wards() {
        List<Ward> out = new ArrayList<>();
        for (Quarter q : Quarter.values()) {
            int sx = q == Quarter.NORTH_EAST || q == Quarter.SOUTH_EAST ? 1 : -1;
            int sz = q == Quarter.SOUTH_EAST || q == Quarter.SOUTH_WEST ? 1 : -1;
            for (char kind : new char[] {'A', 'B', 'C'}) {
                boolean xNear = kind == 'A', zNear = kind == 'B';
                int x0 = sx > 0 ? (xNear ? NEAR0 : FAR0) : -(xNear ? NEAR1 : FAR1);
                int z0 = sz > 0 ? (zNear ? NEAR0 : FAR0) : -(zNear ? NEAR1 : FAR1);
                int turn = kind == 'A' ? (sx > 0 ? 1 : 3) : kind == 'B' ? (sz > 0 ? 2 : 0) : (sz > 0 ? 0 : sx > 0 ? 3 : 1);
                out.add(new Ward(q, kind, x0, z0, turn));
            }
        }
        return List.copyOf(out);
    }

    /** What a block offset is part of. */
    public static Part partAt(int dx, int dz) {
        int ax = Math.abs(dx), az = Math.abs(dz), m = Math.max(ax, az), n = Math.min(ax, az);
        if (m > HALF) return Part.OUTSIDE;
        if (m >= WALL) return Part.WALL;
        if (m >= WALL_STREET) return Part.WALL_STREET;
        if (dx >= HALL_X0 && dx <= HALL_X1 && dz >= HALL_Z0 && dz <= HALL_Z1) return Part.HALL;
        if (m <= SQUARE) return Part.SQUARE;
        if (n <= AVENUE) return Part.AVENUE;
        if (n <= VERGE) return Part.VERGE;
        for (Lot l : LOTS) if (l.contains(dx, dz)) return Part.LOT;
        for (Ward w : WARDS) if (w.contains(dx, dz)) return Part.WARD;
        return Part.STREET;
    }

    /** Lamp positions: each avenue's verges at {@link #AVENUE_LAMPS}, and the square's four corners. */
    public static List<int[]> lamps() {
        List<int[]> out = new ArrayList<>();
        for (int d : AVENUE_LAMPS)
            for (int s : new int[] {-1, 1}) {
                for (int v : new int[] {-VERGE, VERGE}) {
                    out.add(new int[] {v, s * d});
                    out.add(new int[] {s * d, v});
                }
            }
        for (int sx : new int[] {-1, 1}) for (int sz : new int[] {-1, 1}) out.add(new int[] {sx * SQUARE, sz * SQUARE});
        out.removeIf(p -> partAt(p[0], p[1]) == Part.HALL);
        return out;
    }
}
