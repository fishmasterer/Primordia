package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The street grid around a Town Hall (civilization-stage-research.md section 12, "The city plan"). Coordinates are
 * block offsets from the Hall, {@code dx} east and {@code dz} south.
 *
 * <ul>
 *   <li><b>Plaza:</b> the 9x9 square around the Hall ({@code |dx|, |dz| <= }{@link #PLAZA}).</li>
 *   <li><b>Avenues:</b> two 3-wide roads along the axes ({@code |dx| <= 1} or {@code |dz| <= 1}) out to the gates.</li>
 *   <li><b>Streets:</b> a side street every 6 blocks, at distances 5, 11, 17, ... from the Hall on each axis.</li>
 *   <li><b>Plots:</b> 5x5 squares between the streets, at distances 6-10, 12-16, ... on both axes. Ring {@code r} is
 *       the r-th band out (0 first). The quarter a plot is in is its district.</li>
 * </ul>
 *
 * A village's grid reaches {@link CitySize#VILLAGE}'s rings (16 plots), a town's 3 rings (36) and a city's 4 (64).
 * The research's "about 32 at full size" assumed fewer, smaller rings; these are invented, test at the checkpoint.
 */
public final class CityPlan {
    private CityPlan() {}

    /** Half-width of the plaza. */
    public static final int PLAZA = 4;
    /** Half-width of an avenue (3 wide). */
    public static final int AVENUE = 1;
    /** Plot side and grid step (plot plus one street). */
    public static final int PLOT = 5, STEP = PLOT + 1;
    /** Distance of the first side street from the Hall. */
    public static final int FIRST_STREET = PLAZA + 1;

    /** The four quarters, each one district (named later by its first building). */
    public enum Quarter { NORTH_EAST, SOUTH_EAST, SOUTH_WEST, NORTH_WEST }

    /** What a block offset is part of. */
    public enum Part { PLAZA, AVENUE, STREET, PLOT, VERGE, OUTSIDE }

    /**
     * One plot: its quarter and its ring on each axis ({@code ex} east-west, {@code ez} north-south, 0 nearest).
     * {@link #minX}/{@link #minZ} are its north-west corner as an offset from the Hall.
     */
    public record Plot(Quarter quarter, int ex, int ez) {
        public int ring() {
            return Math.max(ex, ez);
        }

        public int minX() {
            return east() ? start(ex) : -start(ex) - PLOT + 1;
        }

        public int minZ() {
            return south() ? start(ez) : -start(ez) - PLOT + 1;
        }

        private boolean east() {
            return quarter == Quarter.NORTH_EAST || quarter == Quarter.SOUTH_EAST;
        }

        private boolean south() {
            return quarter == Quarter.SOUTH_EAST || quarter == Quarter.SOUTH_WEST;
        }

        /** The plots sharing a side with this one (same quarter only; avenues split the quarters). */
        public List<Plot> neighbours(int rings) {
            List<Plot> out = new ArrayList<>();
            int[][] d = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] o : d) {
                int x = ex + o[0], z = ez + o[1];
                if (x >= 0 && z >= 0 && x < rings && z < rings) out.add(new Plot(quarter, x, z));
            }
            return out;
        }
    }

    /** Distance from the Hall where ring {@code r}'s plots start. */
    static int start(int r) {
        return FIRST_STREET + 1 + r * STEP;
    }

    /** The ring a distance falls in, if it is inside a plot band; empty on a street. */
    static Optional<Integer> band(int a) {
        if (a <= FIRST_STREET) return Optional.empty();
        int off = a - FIRST_STREET - 1;
        return off % STEP < PLOT ? Optional.of(off / STEP) : Optional.empty();
    }

    /** What the block at this offset is part of, for a grid of {@code rings} rings. */
    public static Part partAt(int dx, int dz, int rings) {
        int ax = Math.abs(dx), az = Math.abs(dz), edge = FIRST_STREET + rings * STEP;
        if (ax > edge || az > edge) return Part.OUTSIDE;
        if (ax <= PLAZA && az <= PLAZA) return Part.PLAZA;
        if (ax <= AVENUE || az <= AVENUE) return Part.AVENUE;
        if (ax <= FIRST_STREET || az <= FIRST_STREET) return ax <= PLAZA || az <= PLAZA ? Part.VERGE : Part.STREET;
        if (band(ax).isEmpty() || band(az).isEmpty()) return Part.STREET;
        return Part.PLOT;
    }

    /** The plot holding this offset, if it is inside a plot of a grid of {@code rings} rings. */
    public static Optional<Plot> plotAt(int dx, int dz, int rings) {
        if (partAt(dx, dz, rings) != Part.PLOT) return Optional.empty();
        Quarter q = dx > 0 ? (dz > 0 ? Quarter.SOUTH_EAST : Quarter.NORTH_EAST) : (dz > 0 ? Quarter.SOUTH_WEST : Quarter.NORTH_WEST);
        return Optional.of(new Plot(q, band(Math.abs(dx)).orElseThrow(), band(Math.abs(dz)).orElseThrow()));
    }

    /** Every plot of a grid of {@code rings} rings. */
    public static List<Plot> plots(int rings) {
        List<Plot> out = new ArrayList<>();
        for (Quarter q : Quarter.values())
            for (int x = 0; x < rings; x++) for (int z = 0; z < rings; z++) out.add(new Plot(q, x, z));
        return out;
    }
}
