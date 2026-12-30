package dev.primordia.core.tribe;

/**
 * Where things lie on the trade screen of a rival tribe's chief (docs/tribe-market.md): its mat at the left and the player's at the right,
 * a crate on them for each good, the chief behind the way between the two, and the player and their Trader at their end. All in blocks.
 */
public final class SwapShots {
    private SwapShots() {}

    /** Half the way between the mats, how far apart the crates are, how large one is and how deep a mat is. */
    public static final double WAY = 0.85, APART = 1.18, CRATE = 0.62, DEEP = 1.5;
    /** Crates on the tribe's mat: what it makes and what its land gives. */
    public static final int THEIRS = 1 + TribeMarket.LAND_GOODS;
    /** The largest they are drawn, so that nobody hides a crate. */
    public static final double CHIEF = 1.9, PLAYER = 1.3, TRADER = 1.5;
    private static final double FOV = 42;

    /** How many crates of the player's are shown in a window so many fine pixels wide. */
    public static int fits(double wide) { return wide < 400 ? 3 : wide < 640 ? 4 : 5; }

    /** The way between the mats, towards the right: the middle of it all is the middle of the picture. */
    public static double between(int fits) { return (THEIRS - fits) * APART / 2; }

    /** Where a side's mat begins, towards the right. */
    public static double from(boolean mine, int fits) { return between(fits) + (mine ? WAY : -WAY - THEIRS * APART); }

    /** The middle of a crate's foot: {how far to the viewer, how far to the right}. */
    public static double[] crate(boolean mine, int i, int fits) { return new double[]{0, from(mine, fits) + (i + 0.5) * APART}; }

    public static double[] chief(int fits) { return new double[]{-1.1, between(fits)}; }

    /** The player before their mat, past its last crate, and their Trader behind it. */
    public static double[] player(int fits) { return new double[]{1.7, from(true, fits) + fits * APART + 0.45}; }

    public static double[] trader(int fits) { return new double[]{-2.1, from(true, fits) + (fits - 0.6) * APART}; }

    /** Half the width of it all. */
    public static double half(int fits) { return WAY + (THEIRS + fits) * APART / 2 + 0.7; }

    /** The view of it, from {@code lift} blocks higher than the plain one. */
    public static CampShots.Shot shot(double[] middle, double[] dir, int fits, double aspect, double lift) {
        double tall = Math.tan(Math.toRadians(FOV / 2)), far = half(fits) / (0.95 * tall * aspect) + 0.7;
        double up = 0.42 * far, high = up + lift, near = Math.sqrt(Math.max(4, far * far + up * up - high * high)); // as far off from higher up
        double[] eye = CampShots.spot(middle, dir, near, 0), at = CampShots.spot(middle, dir, -0.6, 0);
        eye[1] += 0.6 + high;
        at[1] += 0.6 - 0.12 * tall * far;
        return new CampShots.Shot(eye, at, FOV);
    }
}
