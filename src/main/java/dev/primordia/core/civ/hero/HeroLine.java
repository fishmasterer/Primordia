package dev.primordia.core.civ.hero;

import java.util.ArrayList;
import java.util.List;

/**
 * Who stands where when one of several is chosen, as for the governor of a place (docs/heroes.md): whoever has it now at its door between
 * two banners, and the others before them on both sides, so that nobody hides them. Each place is {how far to the viewer, how far to their
 * right}, for the view of {@link dev.primordia.core.civ.war.YardRanks#shot}. No game classes.
 */
public final class HeroLine {
    private HeroLine() {}

    /** Where whoever has it now stands. */
    public static final double[] DOOR = {-1.8, 0};
    public static final List<double[]> BANNERS = List.of(new double[]{-2.8, -2.2}, new double[]{-2.8, 2.2});
    /** Bodies larger than this are drawn this large, in blocks. */
    public static final double LARGEST = 2;
    /** How many are in a row, how far apart, how far from the middle the first are, and how far behind each other the rows are. */
    static final int ROW = 6;
    static final double APART = 2.5, FIRST = 1.5, FRONT = 1.7, BEHIND = 2.4;

    /** The places of so many others, from left to right in each row, the front row first. */
    public static List<double[]> spots(int n) {
        List<double[]> out = new ArrayList<>();
        for (int row = 0; out.size() < n; row++) {
            int of = Math.min(ROW, n - out.size()), left = Math.ceilDiv(of, 2);
            double first = FIRST + (row % 2 == 0 ? 0 : APART / 2); // a row behind stands in the gaps of the one before it
            for (int i = 0; i < of; i++) out.add(new double[]{FRONT - row * BEHIND, i < left ? -first - (left - 1 - i) * APART : first + (i - left) * APART});
        }
        return out;
    }

    /** Half the width the view has to show. */
    public static double half(int n) { return Math.max(4.4, spots(n).stream().mapToDouble(s -> Math.abs(s[1])).max().orElse(0) + 1.2); }
}
