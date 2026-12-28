package dev.primordia.core.civ.war;

import dev.primordia.core.tribe.CampShots;

/**
 * How a troop's page lies (docs/squads.md, "A troop's page"): the troop itself large at the left, and beside it its land's tree of small
 * portraits, a column for each tier. No game classes.
 *
 * @param x    where the tree begins, and {@code y} its top, in the window's own pixels
 * @param wide how far apart the columns are, and {@code high} the rows
 * @param size the side of a portrait
 */
public record TroopPage(double x, double y, double wide, double high, double size) {
    /** How much of the width is the troop's own, and where in the picture it stands, from -1 at the left to 1. */
    public static final double OWN = 0.32, STANDS = -0.66;
    /** The highest tier, and the room a name under a portrait takes. */
    public static final int TIERS = 6, NAME = 12;
    private static final double FOV = 40, LARGEST = 46;

    /** The tree between a line at the top and one at the bottom, {@code edge} from the right side. {@code named} leaves room for names. */
    public static TroopPage of(double w, double top, double bottom, double edge, int rows, boolean named) {
        double x = w * OWN + 6, wide = (w - edge - x) / TIERS, high = Math.min(LARGEST + NAME + 8, (bottom - top) / Math.max(1, rows)), size = Math.min(LARGEST, Math.min(wide - 6, high - (named ? NAME + 3 : 3)));
        return new TroopPage(x, top + (bottom - top - high * rows) / 2, wide, high, size);
    }

    /** The left and the upper edge of a portrait. */
    public double left(int tier) { return x + (tier - 1) * wide + (wide - size) / 2; }

    public double up(double row) { return y + row * high; }

    /**
     * The view of the troop.
     *
     * @param size how tall or long it is, in blocks
     * @param low  where on the screen its feet are, and {@code top} the most its head may reach, from -1 at the bottom to 1 at the top
     */
    public static CampShots.Shot shot(double[] feet, double[] dir, double size, double aspect, double low, double top) {
        double tall = Math.tan(Math.toRadians(FOV / 2)), foot = Math.min(low, -0.1);
        double far = Math.max(1.2, size * Math.max(1 / ((top - foot) * tall), 1 / (1.9 * OWN * tall * aspect)) + size * 0.4), side = -STANDS * tall * aspect * far;
        double[] eye = CampShots.spot(feet, dir, far, side), at = CampShots.spot(feet, dir, 0, side);
        double up = -foot * tall * far;
        return new CampShots.Shot(new double[]{eye[0], eye[1] + up, eye[2]}, new double[]{at[0], at[1] + up, at[2]}, FOV);
    }
}
