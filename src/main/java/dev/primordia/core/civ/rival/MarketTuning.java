package dev.primordia.core.civ.rival;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The numbers of a city's market: the {@code market} section of {@code civ_tuning.json}. Goods are counted in crates.
 *
 * @param keep       crates of each good any city likes to hold
 * @param citizens   and one more for every so many citizens
 * @param days       days that would last it, so it uses this part of it a day
 * @param speciality what a city makes a day of the good it is known for, as a share of what it uses
 * @param land       of the other goods its land gives
 * @param other      what passing traders bring of a good its land doesn't give
 * @param want       and of one it is short of
 * @param least      the lowest a price goes, as a share of the usual one
 * @param most       and the highest
 * @param trouble    how much more a city in trouble needs of what the trouble takes
 * @param dire       and one that is starving or besieged
 * @param purse      what a market keeper has to spend each day, for each level of the city
 * @param caravan    crates a rival city's caravan carries
 */
public record MarketTuning(double keep, double citizens, double days, double speciality, double land, double other, double want, double least, double most,
                           double trouble, double dire, double purse, int caravan) {
    public static final MarketTuning USUAL = new MarketTuning(3, 4, 6, 1.6, 1.3, 1, 0.6, 0.3, 3, 1.6, 2.5, 600, 3);
    private static volatile MarketTuning now = USUAL;

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static MarketTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        MarketTuning u = USUAL;
        MarketTuning t = new MarketTuning(of(left, "keep", u.keep, 1, 1000), of(left, "citizens", u.citizens, 0.1, 1000), of(left, "days", u.days, 1, 1000),
                of(left, "speciality", u.speciality, 0.1, 10), of(left, "land", u.land, 0.1, 10), of(left, "other", u.other, 0.1, 10), of(left, "want", u.want, 0.1, 10),
                of(left, "least", u.least, 0.01, 1), of(left, "most", u.most, 1, 100), of(left, "trouble", u.trouble, 1, 10), of(left, "dire", u.dire, 1, 10),
                of(left, "purse", u.purse, 0, 1e6), (int) of(left, "caravan", u.caravan, 0, 64));
        for (String id : left.keySet()) problems.add("unknown market number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual, double least, double most) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(least, Math.min(most, n));
    }

    public static MarketTuning now() {
        return now;
    }

    public static void use(MarketTuning t) {
        now = t;
    }
}
