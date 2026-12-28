package dev.primordia.core.civ.war;

import java.util.List;

/**
 * Who stands where in a city that was just taken (docs/sieges.md): its governor between two of the player's troops, more of them at the
 * sides, its people behind, and what would be taken from it at the right. Each place is {how far to the viewer, how far to their right}, for
 * the view of {@link YardRanks#shot}. No game classes.
 */
public final class TakenSquare {
    private TakenSquare() {}

    /** Half the width the view has to show. */
    public static final double HALF = 5;
    public static final double[] GOVERNOR = {0.8, 0.6}, YOU = {3.4, -1.9}, GOODS = {1.6, 4};
    /** The player's troops, the two beside the governor first. */
    public static final List<double[]> TROOPS = List.of(new double[]{0, -1.6}, new double[]{0, 2.7}, new double[]{0.9, -4.1}, new double[]{-1.3, -4.6}, new double[]{-1, 5});
    public static final List<double[]> PEOPLE = List.of(new double[]{-2.9, -2.3}, new double[]{-3.1, 0.1}, new double[]{-3, 2.4}, new double[]{-3.6, 4.4});
    public static final List<double[]> BANNERS = List.of(new double[]{-2.4, -3.4}, new double[]{-2.4, 3.7});
    /** Bodies larger than this are drawn this large, in blocks. */
    public static final double LARGEST = 2;

    /** The crates of what would be taken, the first two on the ground: {to the right, up, to the viewer}, from {@link #GOODS}. */
    public static final double CRATE = 0.85;
    private static final double[][] PILE = {{-0.45, 0, 0}, {0.45, 0, 0.1}, {0, 1, 0}, {0.5, 0, -0.95}, {-0.4, 0, -0.95}, {0.1, 1, -0.95}};

    /** So many of them for a share of what the city has: none for nothing. */
    public static List<double[]> crates(double share) {
        int n = share <= 0 ? 0 : share <= 0.2 ? 3 : PILE.length;
        return List.of(PILE).subList(0, n);
    }
}
