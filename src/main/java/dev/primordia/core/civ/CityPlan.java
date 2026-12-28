package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The player's town on the city plan ({@link CityGrid}, city-design/DESIGN.md section 6, step 5 of section
 * 12). Coordinates are block offsets from the Town Hall block, which stands where the rival cities' bell stone does,
 * in the middle of the square; {@code dx} east and {@code dz} south.
 *
 * <ul>
 *   <li><b>Square:</b> 21 x 21 round the Hall block ({@code |dx|, |dz| <= }{@link #PLAZA}).</li>
 *   <li><b>Avenues:</b> 5 wide along the axes, with a verge each side, out to the gates.</li>
 *   <li><b>Plots:</b> 7 x 7, in bands 4-10, 11-17, 21-27 and 28-34 out on each axis, and in a Great City
 *       38-44 and 45-51 too. A plot is a cell
 *       {@code (ex, ez)} of its quarter, 0 nearest. Ring 1 is the ten frame lots round the square; rings 2 and 3 are
 *       the twelve wards, four plots each (a ward is a 2 x 2 block of them, so houses share side walls); rings 4 and 5
 *       are a Great City's twenty outer wards; rings 6 to 9 a Capital's fifty-two, at 55-61, 62-68, 72-78 and 79-85,
 *       with a place in the corner of three quarters.</li>
 *   <li><b>Streets:</b> the inner street 18-20 out between the frame lots and the wards, and the wall street 35-37. In a
 *       Great City that is a middle street, and its wall street is 52-54. A Capital has streets at 52-54 and 69-71 and its wall street at 86-88.</li>
 *   <li>The cells north of the square, where a rival city's Hall stands, are kept for your own Hall later.</li>
 * </ul>
 *
 * A village's grid is the frame lots (rings 0-1, 10 plots); a town and a city lay the wards round them (58 plots,
 * as the spec counts), a Great City has 138 and a Capital all of it (346). The quarter a plot is in is its district.
 */
public final class CityPlan {
    private CityPlan() {}

    /** Half-width of the square. */
    public static final int PLAZA = CityGrid.SQUARE;
    /** Half-width of an avenue (5 wide), and where its verge is. */
    public static final int AVENUE = CityGrid.AVENUE, VERGE = CityGrid.VERGE;
    /** Plot side. */
    public static final int PLOT = CityGrid.LOT;
    /** Where each band of plots starts on an axis. */
    static final int[] BANDS = {CityGrid.NEAR0, CityGrid.NEAR0 + PLOT, CityGrid.FAR0, CityGrid.FAR0 + PLOT,
            CityGrid.WALL, CityGrid.WALL + PLOT, 55, 62, 72, 79};
    /** How much further out a Great City's wall street and wall are than a city's: a ward and a street. A Capital's are three of those further. */
    public static final int GREAT_OUT = CityGrid.WARD + 3;
    /** The first ring of plots a Capital's places take the corners of, and where they start and end on each axis. */
    static final int PLACE_RING = 6, PLACE0 = 55, PLACE1 = 85;
    /** The most rings a grid has. */
    public static final int MAX_RINGS = BANDS.length;

    /** The four quarters, each one district (named later by its first building). */
    public enum Quarter { NORTH_EAST, SOUTH_EAST, SOUTH_WEST, NORTH_WEST }

    /** What a block offset is part of. HALL is the ground kept north of the square, PLACE one of a Capital's ({@link CapitalPlaces}). */
    public enum Part { PLAZA, AVENUE, STREET, PLOT, VERGE, HALL, PLACE, OUTSIDE }

    /**
     * One plot: its quarter and its cell on each axis ({@code ex} east-west, {@code ez} north-south, 0 nearest).
     * {@link #minX}/{@link #minZ} are its north-west corner as an offset from the Hall.
     */
    public record Plot(Quarter quarter, int ex, int ez) {
        /** Its name in a save: the quarter and the cell. */
        public String key() {
            return quarter.name() + ":" + ex + ":" + ez;
        }

        public int ring() {
            return Math.max(ex, ez);
        }

        public int minX() {
            return east() ? start(ex) : -start(ex) - PLOT + 1;
        }

        public int minZ() {
            return south() ? start(ez) : -start(ez) - PLOT + 1;
        }

        boolean east() {
            return quarter == Quarter.NORTH_EAST || quarter == Quarter.SOUTH_EAST;
        }

        boolean south() {
            return quarter == Quarter.SOUTH_EAST || quarter == Quarter.SOUTH_WEST;
        }

        /** Whether this cell holds a plot at all: not the square, not the ground kept north of it. */
        public boolean real() {
            if (ex < 0 || ez < 0 || ex >= MAX_RINGS || ez >= MAX_RINGS) return false;
            if (ex == 0 && ez == 0 || inPlace()) return false;
            return !(ex == 0 && ez == 1 && !south());
        }

        /** Whether a Capital has one of its places there: the outer corners of three of its quarters. */
        private boolean inPlace() {
            return ex >= PLACE_RING && ez >= PLACE_RING && CapitalPlaces.in(quarter).isPresent();
        }

        /** Whether it shares a side with the square, where the Hall is. */
        public boolean besideHall() {
            return real() && ex + ez == 1;
        }

        /** The four plots of this plot's ward, its anchor (nearest the Hall) first; empty for a frame lot. */
        public Optional<List<Plot>> ward() {
            if (ring() < 2) return Optional.empty();
            int bx = ex & ~1, bz = ez & ~1;
            return Optional.of(List.of(new Plot(quarter, bx, bz), new Plot(quarter, bx + 1, bz), new Plot(quarter, bx, bz + 1),
                    new Plot(quarter, bx + 1, bz + 1)));
        }

        /** The north-west corner of this plot's ward (offsets from the Hall); the plot's own for a frame lot. */
        public int[] wardMin() {
            int x = Integer.MAX_VALUE, z = Integer.MAX_VALUE;
            for (Plot p : ward().orElse(List.of(this))) {
                x = Math.min(x, p.minX());
                z = Math.min(z, p.minZ());
            }
            return new int[] {x, z};
        }

        /**
         * The way a ward's front faces, as the rival cities' plan turns it: onto the avenue for the two wards beside
         * one, outward for the corner ward. Empty for a frame lot.
         */
        public Optional<int[]> wardFront() {
            if (ward().isEmpty()) return Optional.empty();
            if (ex < 2) return Optional.of(new int[] {east() ? -1 : 1, 0});
            if (ez < 2) return Optional.of(new int[] {0, south() ? -1 : 1});
            return Optional.of(south() ? new int[] {0, 1} : new int[] {east() ? 1 : -1, 0});
        }

        /** The plots sharing a side with this one (same quarter only; avenues split the quarters). */
        public List<Plot> neighbours(int rings) {
            List<Plot> out = new ArrayList<>();
            int[][] d = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] o : d) {
                Plot n = new Plot(quarter, ex + o[0], ez + o[1]);
                if (n.ex < rings && n.ez < rings && n.real()) out.add(n);
            }
            return out;
        }

        /**
         * The way the plot's front faces, as a unit step (dx, dz): toward the square for a frame lot, and for a ward's
         * plot onto whichever street or avenue it touches, the one nearer the Hall first.
         */
        public int[] front() {
            int sx = east() ? 1 : -1, sz = south() ? 1 : -1;
            if (ring() <= 1) {
                // Frame lots face the square; the corner ones face out, south in the south and east or west in the north.
                if (ex == 1 && ez == 1) return south() ? new int[] {0, sz} : new int[] {sx, 0};
                return ex >= ez ? new int[] {-sx, 0} : new int[] {0, -sz};
            }
            // A ward's plot: even bands meet a street or avenue on their inner side, odd ones on their outer.
            if (ex % 2 == 0) return new int[] {-sx, 0};
            if (ez % 2 == 0) return new int[] {0, -sz};
            return new int[] {sx, 0};
        }
    }

    /** Distance from the Hall where band {@code r}'s plots start. */
    static int start(int r) {
        return BANDS[r];
    }

    /** How far the streets of a grid of {@code rings} reach: the inner street for a village, the wall street after. */
    public static int edge(int rings) {
        return rings <= 2 ? CityGrid.INNER_STREET + 2 : CityGrid.WALL_STREET + 2 + out(rings);
    }

    /** How much further out the wall street and the wall of a grid of {@code rings} are than a city's. */
    public static int out(int rings) {
        return rings <= 4 ? 0 : (rings - 4) / 2 * GREAT_OUT;
    }

    /** The band a distance falls in, if it is inside one; empty between them. */
    static Optional<Integer> band(int a) {
        for (int i = 0; i < BANDS.length; i++) if (a >= BANDS[i] && a < BANDS[i] + PLOT) return Optional.of(i);
        return Optional.empty();
    }

    /** What the block at this offset is part of, for a grid of {@code rings} rings. */
    public static Part partAt(int dx, int dz, int rings) {
        int ax = Math.abs(dx), az = Math.abs(dz), n = Math.min(ax, az);
        if (Math.max(ax, az) > edge(rings)) return Part.OUTSIDE;
        if (ax <= PLAZA && az <= PLAZA) return Part.PLAZA;
        if (n <= AVENUE) return Part.AVENUE;
        if (dz < 0 && ax <= PLAZA && az <= CityGrid.INNER_STREET) return Part.HALL;
        if (n == VERGE) return Part.VERGE;
        if (rings > PLACE_RING && n >= PLACE0 && Math.max(ax, az) <= PLACE1 && CapitalPlaces.in(quarter(dx, dz)).isPresent()) return Part.PLACE;
        Optional<Integer> bx = band(ax), bz = band(az);
        if (bx.isPresent() && bz.isPresent() && bx.get() < rings && bz.get() < rings) return Part.PLOT;
        return Part.STREET;
    }

    private static Quarter quarter(int dx, int dz) {
        return dx > 0 ? (dz > 0 ? Quarter.SOUTH_EAST : Quarter.NORTH_EAST) : (dz > 0 ? Quarter.SOUTH_WEST : Quarter.NORTH_WEST);
    }

    /** The plot holding this offset, if it is inside a plot of a grid of {@code rings} rings. */
    public static Optional<Plot> plotAt(int dx, int dz, int rings) {
        if (partAt(dx, dz, rings) != Part.PLOT) return Optional.empty();
        return Optional.of(new Plot(quarter(dx, dz), band(Math.abs(dx)).orElseThrow(), band(Math.abs(dz)).orElseThrow()));
    }

    /** Every plot of a grid of {@code rings} rings. */
    public static List<Plot> plots(int rings) {
        List<Plot> out = new ArrayList<>();
        for (Quarter q : Quarter.values())
            for (int x = 0; x < rings; x++)
                for (int z = 0; z < rings; z++) {
                    Plot p = new Plot(q, x, z);
                    if (p.real()) out.add(p);
                }
        return out;
    }
}
