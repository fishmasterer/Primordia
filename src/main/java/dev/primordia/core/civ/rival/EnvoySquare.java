package dev.primordia.core.civ.rival;

import java.util.List;

/**
 * Where those whom other cities and towns sent stand in the player's square (docs/rival-relations.md): two rows of four, each beside a banner
 * of its own, with the player before them. Each place is {how far to the viewer, how far to their right}, for the view of
 * {@link dev.primordia.core.civ.war.YardRanks#shot}. No game classes.
 */
public final class EnvoySquare {
    private EnvoySquare() {}

    /** The middle of the front row first, so that a few stand close together. */
    private static final List<double[]> SPOTS = List.of(new double[]{1.6, -2.6}, new double[]{1.6, 2.6}, new double[]{-2.8, -1.1}, new double[]{-2.8, 1.1},
            new double[]{1, -7.3}, new double[]{1, 7.3}, new double[]{-2.8, -6}, new double[]{-2.8, 6});
    /** How many stand there at once. Where there are more, they come in turns. */
    public static final int MOST = SPOTS.size();
    public static final double[] YOU = {3.9, 0};
    /** Bodies larger than this are drawn this large, in blocks. */
    public static final double LARGEST = 1.9;

    public static List<double[]> spots(int n) { return SPOTS.subList(0, Math.min(n, MOST)); }

    /** The foot of the banner behind somebody, on the side away from the middle. */
    public static double[] banner(double[] at) { return new double[]{at[0] - 0.9, at[1] + (at[1] < 0 ? -1 : 1)}; }

    /** Half the width the view has to show. */
    public static double half(int n) { return n <= 4 ? 5 : 9; }

    /** Of {@code n} in all, the first of those who are there with this one. */
    public static int first(int which, int n) { return Math.max(0, Math.min(which, n - 1)) / MOST * MOST; }
}
