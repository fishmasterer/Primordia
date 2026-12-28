package dev.primordia.core.civ.rival;

import dev.primordia.core.tribe.CampShots;

/** Where things stand on the Market screen: a counter with the city's crates at the left, the player's cart at the right, and the keeper between them. */
public final class StallShots {
    private StallShots() {}

    /** Half the way between the counter and the cart, how far apart the crates are, how large one is, and how deep a table is. All in blocks. */
    public static final double WAY = 0.95, APART = 1.05, CRATE = 0.62, DEEP = 0.9;
    /** How high the crates stand on the counter and on the cart. */
    public static final double COUNTER = 0.92, CART = 0.74;
    /** The largest the keeper and the player are drawn, so that neither hides a crate. */
    public static final double KEEPER = 1.9, PLAYER = 1.15;
    private static final double FOV = 40;

    /** How many crates a side shows in a window so many fine pixels wide. */
    public static int fits(double wide) { return wide < 400 ? 3 : wide < 640 ? 4 : 5; }

    /** Where a side's table begins, towards the right. */
    public static double from(boolean cart, int fits) { return cart ? WAY : -WAY - fits * APART; }

    /** The middle of a crate's foot: {how far to the viewer, how far to the right, how high}. */
    public static double[] crate(boolean cart, int i, int fits) { return new double[]{0, from(cart, fits) + (i + 0.5) * APART, cart ? CART : COUNTER}; }

    /** The keeper behind the way between the two, and the player before the cart: {how far to the viewer, how far to the right}. */
    public static double[] keeper() { return new double[]{-0.5, 0}; }

    public static double[] player(int fits) { return new double[]{1.75, WAY + fits * APART * 0.8}; }

    /** Half the width of it all. */
    public static double half(int fits) { return WAY + fits * APART + 0.3; }

    /** The view of it, from {@code lift} blocks higher than the plain one. */
    public static CampShots.Shot shot(double[] middle, double[] dir, int fits, double aspect, double lift) {
        double tall = Math.tan(Math.toRadians(FOV / 2)), far = half(fits) / (0.95 * tall * aspect) + 0.7;
        double up = 0.3 + 0.36 * far, high = up + lift, near = Math.sqrt(Math.max(4, far * far + up * up - high * high)); // as far off from higher up
        double[] eye = CampShots.spot(middle, dir, near, 0), at = CampShots.spot(middle, dir, 0, 0);
        eye[1] += 0.9 + high;
        at[1] += 0.9 - 0.2 * tall * far;
        return new CampShots.Shot(eye, at, FOV);
    }
}
