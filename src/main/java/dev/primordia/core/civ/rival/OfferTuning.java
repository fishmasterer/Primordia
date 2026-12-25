package dev.primordia.core.civ.rival;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The numbers of what rival cities ask of a town by themselves: the {@code offers} section of {@code civ_tuning.json}. The steps of
 * opinion, the two sums and the cities a town needs are Spore's; the rest are ours.
 *
 * @param chance      how likely a city that has something to ask does so at a dawn
 * @param cities      cities a town has, its own counted, before one offers it a pact
 * @param days        dawns with a leader or steward on before an offer left unanswered counts as refused
 * @param rest        online days before the same city asks again
 * @param dislikes    a relation at or under this is dislike
 * @param pactMore    what a city pays for a pact when the town bargains and it agrees
 * @param stopPays    what it pays a town that bargains over stopping its trade
 * @param stopMore    how likely it is to
 * @param stopSteps   steps of opinion for doing as it asked
 * @param stopDays    online days the trade has to stay stopped
 * @param stopBroken  steps of opinion for starting it again sooner
 * @param foughtDays  online days a city stays pleased that the town fought its enemy
 */
public record OfferTuning(double chance, int cities, int days, int rest, int dislikes, double pactMore, double stopPays, double stopMore, int stopSteps, int stopDays,
                          int stopBroken, int foughtDays) {
    public static final OfferTuning USUAL = new OfferTuning(0.25, 2, 3, 6, -20, 4000, 2000, 0.5, 1, 5, -3, 5);
    private static volatile OfferTuning now = USUAL;

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static OfferTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        OfferTuning u = USUAL;
        OfferTuning t = new OfferTuning(of(left, "chance", u.chance, 0, 1), (int) of(left, "cities", u.cities, 1, 100), (int) of(left, "days", u.days, 1, 100),
                (int) of(left, "rest", u.rest, 1, 1000), (int) of(left, "dislikes", u.dislikes, -100, 0), of(left, "pact_more", u.pactMore, 0, 1e6),
                of(left, "stop_pays", u.stopPays, 0, 1e6), of(left, "stop_more", u.stopMore, 0, 1), (int) of(left, "stop_steps", u.stopSteps, 0, 20),
                (int) of(left, "stop_days", u.stopDays, 0, 1000), (int) of(left, "stop_broken", u.stopBroken, -20, 0), (int) of(left, "fought_days", u.foughtDays, 0, 1000));
        for (String id : left.keySet()) problems.add("unknown offers number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual, double least, double most) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(least, Math.min(most, n));
    }

    public static OfferTuning now() {
        return now;
    }

    public static void use(OfferTuning t) {
        now = t;
    }
}
