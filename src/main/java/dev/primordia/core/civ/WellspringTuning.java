package dev.primordia.core.civ;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How wellsprings are worked and changed hands, from the {@code wellsprings} section of {@code data/primordia/civ_tuning.json}.
 * Spore's own: the least and most a harvester carries (100 and 1,000 of its money, at 50 to one of our goods) the share
 * lost on the way, and what one costs to buy. The rest are ours. Sums are before the money scale.
 *
 * @param store        goods a wellspring holds when full
 * @param refill       goods it gains each dawn
 * @param loadLeast    the least a harvester sets out for home with
 * @param loadMost     the most it carries
 * @param cartLoad     the most any other vehicle carries, driven there by a member of the town
 * @param loss         the share of a load lost on the way
 * @param loadSeconds  seconds to load one
 * @param cityDraws    goods a city that holds one takes from it each day, before the loss
 * @param buy          what the city that holds a full one wants for it, before what is added for the buyer's cities
 * @param buyACity     and this much more for each city the buyer holds, its own counted; an empty one costs half
 * @param bribe        the share of that its guards want to walk away
 * @param merchant     what a Merchant city wants, as a share of that
 * @param inPerson     the same for whoever comes with no trader vehicle
 * @param dealSeconds  seconds a trader vehicle takes to hand over all of it
 * @param buyFrom      the relation from which a city sells
 * @param bribeSteps   steps of opinion a bribe costs, once the city hears of it at dawn
 * @param swayRelation what the city thinks of losing one to preachers
 * @param people       the people at a wellspring who can be preached to
 * @param caveStore    goods the cave under a spice wellspring holds when full
 * @param caveRefill   goods it gains each dawn
 * @param railLoss     the share of a load lost from a wellspring with a railway home
 * @param railDays     online days a railway counts after a member last rode it with a load
 * @param digDays      days a city that holds one takes to dig down to its cave
 */
public record WellspringTuning(int store, int refill, int loadLeast, int loadMost, int cartLoad, double loss, int loadSeconds, int cityDraws,
                               double buy, double buyACity, double bribe, double merchant, double inPerson, int dealSeconds, int buyFrom, int bribeSteps,
                               int swayRelation, int people, int caveStore, int caveRefill, int digDays, double railLoss, int railDays) {
    public static final WellspringTuning USUAL = new WellspringTuning(60, 12, 2, 20, 6, 0.3, 3, 6, 1400, 600, 0.5, 1.25, 1.25, 30, 0, -2, -6, 6, 100, 18, 3, 0.15, 10);
    private static volatile WellspringTuning now = USUAL;

    public WellspringTuning {
        loadLeast = Math.min(loadLeast, loadMost);
    }

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static WellspringTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        WellspringTuning u = USUAL;
        WellspringTuning t = new WellspringTuning((int) of(left, "store", u.store, 1, 100000), (int) of(left, "refill", u.refill, 0, 100000),
                (int) of(left, "load_least", u.loadLeast, 1, 100000), (int) of(left, "load_most", u.loadMost, 1, 100000),
                (int) of(left, "cart_load", u.cartLoad, 0, 100000), of(left, "loss", u.loss, 0, 1), (int) of(left, "load_seconds", u.loadSeconds, 1, 600),
                (int) of(left, "city_draws", u.cityDraws, 0, 100000), of(left, "buy", u.buy, 0, 1e6), of(left, "buy_a_city", u.buyACity, 0, 1e6), of(left, "bribe", u.bribe, 0, 100),
                of(left, "merchant_price", u.merchant, 0, 100), of(left, "in_person", u.inPerson, 0, 100), (int) of(left, "deal_seconds", u.dealSeconds, 1, 3600),
                (int) of(left, "buy_from", u.buyFrom, -100, 100), (int) of(left, "bribe_steps", u.bribeSteps, -10, 0),
                (int) of(left, "sway_relation", u.swayRelation, -100, 0), (int) of(left, "people", u.people, 1, 1000),
                (int) of(left, "cave_store", u.caveStore, 0, 100000), (int) of(left, "cave_refill", u.caveRefill, 0, 100000), (int) of(left, "dig_days", u.digDays, 0, 1000),
                of(left, "rail_loss", u.railLoss, 0, 1), (int) of(left, "rail_days", u.railDays, 0, 1000));
        for (String id : left.keySet()) problems.add("unknown wellsprings number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual, double least, double most) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(least, Math.min(most, n));
    }

    public static WellspringTuning now() {
        return now;
    }

    public static void use(WellspringTuning t) {
        now = t;
    }
}
