package dev.primordia.core.civ;

import java.util.List;

/**
 * Where a town's plan is drawn on a square of pixels: plots as large as fit, whole pixels only, with the streets, avenues,
 * square and wall between them. It reads the bands of {@link CityPlan}, so a bigger grid needs nothing new here. A small
 * town's few plots are drawn larger. Offsets are from the middle of the map, x east and y south.
 */
public final class PlanMap {
    /** Half an avenue, a street between two blocks of plots, and the wall with the street inside it. */
    public static final int AVENUE = 2, STREET = 4, WALL = 5;
    /** The largest a plot is drawn. */
    static final int MOST = 24;

    public final int rings, plot;
    /** From the middle to the outside of the wall. */
    public final int half;
    private final int[] starts;

    /** A square on the map: its corner, and its side. */
    public record Box(int x, int y, int size) {
        public boolean contains(double px, double py) {
            return px >= x && py >= y && px < x + size && py < y + size;
        }

        public int cx() { return x + size / 2; }

        public int cy() { return y + size / 2; }
    }

    public PlanMap(int rings, int side) {
        this.rings = rings;
        int gaps = 0;
        for (int r = 1; r < rings; r++) if (gap(r)) gaps++;
        plot = Math.max(4, Math.min(MOST, (side / 2 - AVENUE - gaps * STREET - WALL) / rings));
        starts = new int[rings];
        int at = AVENUE;
        for (int r = 0; r < rings; r++) {
            if (r > 0 && gap(r)) at += STREET;
            starts[r] = at;
            at += plot;
        }
        half = at + WALL;
    }

    /** Whether a street runs between a band of plots and the one inside it. */
    private static boolean gap(int ring) {
        return CityPlan.start(ring) > CityPlan.start(ring - 1) + CityPlan.PLOT;
    }

    /** Where one plot is drawn. */
    public Box box(CityPlan.Plot p) {
        int x = starts[p.ex()], y = starts[p.ez()];
        return new Box(p.east() ? x : -x - plot, p.south() ? y : -y - plot, plot);
    }

    /** Where a building on several plots (its ward) is drawn. */
    public Box box(List<CityPlan.Plot> plots) {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE;
        for (CityPlan.Plot p : plots) {
            Box b = box(p);
            x0 = Math.min(x0, b.x());
            y0 = Math.min(y0, b.y());
            x1 = Math.max(x1, b.x() + b.size());
        }
        return new Box(x0, y0, x1 - x0);
    }

    /** Half the square in front of the Hall. */
    public int square() {
        return starts[0] + plot;
    }

    /** The Hall, on the ground kept north of the square: x, y, width and height. */
    public int[] hall() {
        int w = square() - 1;
        return new int[]{-w, -square() - plot + 1, 2 * w, plot - 1};
    }

    /** The plot drawn at a point, or null. */
    public CityPlan.Plot at(double x, double y) {
        for (CityPlan.Plot p : CityPlan.plots(rings)) if (box(p).contains(x, y)) return p;
        return null;
    }
}
