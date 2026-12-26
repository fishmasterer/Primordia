package dev.primordia.core.civ.rival;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The numbers of what a town may ask of rival cities by its weight: the {@code demands} section of {@code civ_tuning.json}. Tribute is
 * priced by {@code dealings.tribute_per_level}, as a city's own demand is.
 *
 * @param stockShare   the most of its stock that a city pays, as a share
 * @param tributeLeast how likely a city barely weaker than the town's side is to pay
 * @param tributeMost  how likely one that is far weaker is to
 * @param tributeSure  its share of the town's strength at which it counts as far weaker
 * @param martial      a Martial city is this many times as likely to pay as another
 * @param sparedDays   online days the town must leave a city that paid be
 * @param restDays     online days before the same city can be asked again
 * @param tributeSteps steps of opinion that asking costs with that city, whatever it answers
 * @param friends      what each of its friends takes off the relation when it pays
 * @param embargoDays  online days a city that agreed doesn't trade with the town's enemy
 * @param embargoPays  what it asks for that
 * @param embargoFree  how likely it is to do it for nothing instead
 * @param enemyDays    online days a named enemy stays named
 * @param enemyThinks  what naming it takes off the relation with it for that long
 * @param enemysFoes   what it adds with its enemies
 * @param stand        how likely one of those is, at least, to stand with the town against it
 */
public record DemandTuning(double stockShare, double tributeLeast, double tributeMost, double tributeSure, double martial, int sparedDays, int restDays, int tributeSteps, int friends,
                           int embargoDays, double embargoPays, double embargoFree, int enemyDays, int enemyThinks, int enemysFoes, double stand) {
    public static final DemandTuning USUAL = new DemandTuning(0.2, 0.3, 0.9, 0.25, 0.6, 3, 6, -1, -5, 5, 2000, 0.5, 6, -20, 10, 0.4);
    private static volatile DemandTuning now = USUAL;

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static DemandTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        DemandTuning u = USUAL;
        DemandTuning t = new DemandTuning(of(left, "stock_share", u.stockShare, 0, 1), of(left, "tribute_least", u.tributeLeast, 0, 1), of(left, "tribute_most", u.tributeMost, 0, 1),
                of(left, "tribute_sure", u.tributeSure, 0, 0.7), of(left, "martial", u.martial, 0, 1), (int) of(left, "spared_days", u.sparedDays, 0, 1000),
                (int) of(left, "rest_days", u.restDays, 1, 1000), (int) of(left, "tribute_steps", u.tributeSteps, -20, 0), (int) of(left, "friends", u.friends, -100, 0),
                (int) of(left, "embargo_days", u.embargoDays, 1, 1000), of(left, "embargo_pays", u.embargoPays, 0, 1e6), of(left, "embargo_free", u.embargoFree, 0, 1),
                (int) of(left, "enemy_days", u.enemyDays, 1, 1000), (int) of(left, "enemy_thinks", u.enemyThinks, -100, 0), (int) of(left, "enemys_foes", u.enemysFoes, 0, 100),
                of(left, "stand", u.stand, 0, 1));
        for (String id : left.keySet()) problems.add("unknown demands number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual, double least, double most) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(least, Math.min(most, n));
    }

    public static DemandTuning now() {
        return now;
    }

    public static void use(DemandTuning t) {
        now = t;
    }
}
