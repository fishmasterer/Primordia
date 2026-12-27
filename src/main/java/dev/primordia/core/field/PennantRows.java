package dev.primordia.core.field;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Where the pennants over the groups go on the screen when some would cover others: the nearest stays put, and those behind it slide up over it. Pure. */
public final class PennantRows {
    private PennantRows() {}

    /**
     * @param x   its middle, and {@code y} its foot, on the screen
     * @param far how far off its group is
     */
    public record Mark(double x, double y, double far) {}

    /** The foot of each, in the order given, so that no two boxes {@code wide} by {@code high} meet. */
    public static double[] lay(List<Mark> marks, double wide, double high) {
        double[] out = new double[marks.size()];
        List<Integer> order = new ArrayList<>(), done = new ArrayList<>();
        for (int i = 0; i < out.length; i++) order.add(i);
        order.sort(Comparator.comparingDouble(i -> marks.get(i).far));
        for (int i : order) {
            double y = marks.get(i).y;
            // Each slide clears at least one for good, since it only ever goes up.
            for (boolean moved = true; moved; ) {
                moved = false;
                for (int j : done) if (Math.abs(marks.get(i).x - marks.get(j).x) < wide && y > out[j] - high && y < out[j] + high) {
                    y = out[j] - high;
                    moved = true;
                }
            }
            out[i] = y;
            done.add(i);
        }
        return out;
    }
}
