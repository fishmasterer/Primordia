package dev.primordia.core.civ.rival;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The numbers of the bargaining table: the {@code bargain} section of {@code civ_tuning.json}. What a pact, an embargo and tribute are worth
 * comes from the {@code dealings}, {@code offers} and {@code demands} sections.
 *
 * @param gets     what goods handed to the other side count for there, as a share of their worth
 * @param gives    what goods it hands over count for
 * @param purse    the most of its purse that a deal takes, as a share
 * @param restDays online days before the same city bargains again
 * @param thanks   the most that paying too much adds to the relation
 */
public record BargainTuning(double gets, double gives, double purse, int restDays, int thanks) {
    public static final BargainTuning USUAL = new BargainTuning(0.4, 2.1, 0.25, 3, 3);
    private static volatile BargainTuning now = USUAL;

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static BargainTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        BargainTuning u = USUAL;
        // Goods must never be worth more to the one who gets them than to the one who gives them, or a swap and a swap back would pay.
        BargainTuning t = new BargainTuning(of(left, "gets", u.gets, 0, 1), of(left, "gives", u.gives, 1, 100), of(left, "purse", u.purse, 0, 1),
                (int) of(left, "rest_days", u.restDays, 0, 1000), (int) of(left, "thanks", u.thanks, 0, 100));
        for (String id : left.keySet()) problems.add("unknown bargain number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual, double least, double most) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(least, Math.min(most, n));
    }

    public static BargainTuning now() {
        return now;
    }

    public static void use(BargainTuning t) {
        now = t;
    }
}
