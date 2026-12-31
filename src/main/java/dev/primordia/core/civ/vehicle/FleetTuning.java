package dev.primordia.core.civ.vehicle;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How many vehicles a town may have and how they preach, from the {@code vehicles} section of
 * {@code data/primordia/civ_tuning.json}. From Spore's code: the vehicles a city, that harvesters are counted apart, the strength, and what each more
 * vehicle adds. From a wiki on Spore: the vehicles a hall. The rest are ours.
 *
 * @param perCity       vehicles of each kind (land, sea, air) for each city a town holds, its own counted; Spore's
 * @param perHall       and for each city's hall; a wiki's
 * @param perHouse      and for each finished house in them; ours, where a wiki has 3 for Spore
 * @param most          the most a town may have of the three kinds together, however many cities; ours
 * @param harvesters    vehicles that harvest for each, counted apart
 * @param cheaper       the share off a vehicle's cost when a held city is best at its purpose
 * @param strength      citizens one vehicle with the least fitting wins over in a minute with someone playing
 * @param together      the share all of them gain for each vehicle after the first
 * @param tier          how much stronger each step of a better fitting is
 * @param tickSeconds   how often preaching is counted, in seconds
 * @param turnBack      citizens a city turns back in a minute
 * @param turnBackEach  and this many more for each building that entertains
 * @param reach         how far from a city's edge its people can hear, in blocks
 * @param angryBelow    a crowd is angry when its city's mood is under this
 * @param dancingFrom   and dances from this up
 * @param sets          what a set played for the crowd does ({@link PreachSets})
 * @param mendSeconds   how long a vehicle with next to no hull left takes to mend at home; ours, as Spore's rate isn't known
 * @param price         what one costs in money, on top of its items, by what it goes on; Spore's
 */
public record FleetTuning(int perCity, int perHall, int perHouse, int most, int harvesters, double cheaper, double strength, double together, double tier, int tickSeconds,
                          double turnBack, double turnBackEach, int reach, double angryBelow, double dancingFrom, Sets sets, int mendSeconds, Price price) {
    /** Money for a vehicle that goes on land, at sea or in the air, before {@code money_scale}. One that harvests costs what its kind does. */
    public record Price(int land, int sea, int air) {
        public int of(VehiclePart.Domain d) {
            return d == VehiclePart.Domain.SEA ? sea : d == VehiclePart.Domain.AIR ? air : land;
        }
    }

    /**
     * Playing for a crowd, and how it takes that.
     *
     * @param unattended     the share of its strength a vehicle preaches with by itself
     * @param citizens       citizens each star of a set wins
     * @param less           the share taken off for each set before it at the same city that day
     * @param least          and the least share a set is worth
     * @param duelFrom       the Influence bar from which the city sends its own performer out
     * @param duelLoss       citizens a failed call loses while one is out
     * @param angryFail      temper a failed call adds in an angry crowd
     * @param angryMinute    temper a minute of preaching with nobody playing adds there
     * @param angryPass      temper a passed call takes off there
     * @param fail           temper a failed call adds in any other crowd
     * @param pass           and a passed one takes off
     * @param shows          the temper from which the crowd shows it, and those aboard are told
     * @param warns          and from which they are told again
     */
    public record Sets(double unattended, double citizens, double less, double least, int duelFrom, double duelLoss, double angryFail, double angryMinute, double angryPass,
                       double fail, double pass, int shows, int warns) {}

    public static final FleetTuning USUAL = new FleetTuning(1, 5, 1, 36, 2, 0.25, 0.15, 0.15, 0.5, 10, 0.06, 0.05, 24, 35, 60,
            new Sets(0.5, 0.75, 0.25, 0.25, 50, 0.5, 25, 10, 10, 10, 10, 50, 75), 300, new Price(1000, 1500, 3000));
    private static volatile FleetTuning now = USUAL;

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static FleetTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        FleetTuning u = USUAL;
        FleetTuning t = new FleetTuning((int) of(left, "per_city", u.perCity, 0, 1000), (int) of(left, "per_hall", u.perHall, 0, 1000),
                (int) of(left, "per_house", u.perHouse, 0, 1000), (int) of(left, "most", u.most, 0, 1000), (int) of(left, "harvesters_per_city", u.harvesters, 0, 1000),
                of(left, "cheaper", u.cheaper, 0, 0.5), of(left, "preach_strength", u.strength, 0, 100), of(left, "preach_together", u.together, 0, 10),
                of(left, "preach_tier", u.tier, 0, 10), (int) of(left, "preach_tick_seconds", u.tickSeconds, 1, 600),
                of(left, "turn_back", u.turnBack, 0, 100), of(left, "turn_back_each", u.turnBackEach, 0, 100), (int) of(left, "preach_reach", u.reach, 0, 128),
                of(left, "angry_below", u.angryBelow, 0, 100), of(left, "dancing_from", u.dancingFrom, 0, 100),
                new Sets(of(left, "preach_unattended", u.sets.unattended, 0, 1), of(left, "set_citizens", u.sets.citizens, 0, 100), of(left, "set_less", u.sets.less, 0, 1), of(left, "set_least", u.sets.least, 0, 1),
                        (int) of(left, "duel_from", u.sets.duelFrom, 0, 101), of(left, "duel_loss", u.sets.duelLoss, 0, 100),
                        of(left, "temper_angry_fail", u.sets.angryFail, 0, 100), of(left, "temper_angry_minute", u.sets.angryMinute, 0, 100), of(left, "temper_angry_pass", u.sets.angryPass, 0, 100),
                        of(left, "temper_fail", u.sets.fail, 0, 100), of(left, "temper_pass", u.sets.pass, 0, 100),
                        (int) of(left, "temper_shows", u.sets.shows, 1, 100), (int) of(left, "temper_warns", u.sets.warns, 1, 100)), (int) of(left, "mend_seconds", u.mendSeconds, 1, 72000),
                new Price((int) of(left, "price_land", u.price.land, 0, 1e6), (int) of(left, "price_sea", u.price.sea, 0, 1e6), (int) of(left, "price_air", u.price.air, 0, 1e6)));
        for (String id : left.keySet()) problems.add("unknown vehicles number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual, double least, double most) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(least, Math.min(most, n));
    }

    public static FleetTuning now() {
        return now;
    }

    public static void use(FleetTuning t) {
        now = t;
    }
}
