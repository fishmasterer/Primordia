package dev.primordia.core.civ.rival;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How rival cities choose whom to go for, from the {@code rivals} section of {@code data/primordia/civ_tuning.json}. The score, the
 * stock an act takes and the shares of each leaning are Spore's; the rest are ours. A side is a city with those that answer to it,
 * or a town with those it holds.
 *
 * @param perCity      score for each city the target's side has
 * @param perSpring    score for each wellspring it holds
 * @param byLand       score for each of its cities that can be reached by land
 * @param bySea        the same for those behind the sea
 * @param again        score for the side it went for last time
 * @param stockCity    money in stock it takes for each city the target's side has, for every two points of strength
 * @param stockBase    the same whatever its size
 * @param resent       steps of opinion that every other city takes off a side for each city past its first
 * @param resentSpring and for each wellspring, once it has more than one city
 * @param rivals       what one rival city takes off another, a town being neither
 * @param resentEasy   how many times as much a town's size counts on easy; on normal it is once
 * @param resentHard   and on hard
 * @param resentMost   the most a town's size takes off, in steps, so that size alone makes nobody hostile
 * @param nemesisHawk  steps of opinion a city that raids takes off its nemesis
 * @param nemesisDove  the same for one that trades
 * @param nemesisPreacher and for one that preaches
 * @param nemesisDays  dawns until it chooses again
 * @param friendlyFrom the relation from which a city leaves a side be
 * @param reach        how far it goes, in blocks
 * @param preachHeld   the loyalty its preachers cost a city that a town holds
 * @param preachFree   what they take off each town's Influence bar in a free one
 * @param majorHawk    of the sides with two cities, the share that raid; the next number is the share that preach, and the others trade
 * @param largeHawk    the same for larger sides
 * @param growLeast    a rival nation may always grow to this many cities, and one of that size is a match for the player
 * @param growAhead    how many more cities than the player's side it may have past that
 * @param growFrom     the cities the player's side has, its first town among them, from which rivals take cities from each other
 * @param growUntil    and from which they do no more
 * @param growOthers   from how many they take cities of larger nations too, and not only ones that stand alone
 * @param peerFrom     from how many the largest nation takes in a neighbour if none has {@code growLeast}
 * @param riseFirst    how many levels a rival city may rise above its ring's while the player has fewer than {@code growFrom} cities
 * @param rise         the same from there on
 * @param riseLast     and from {@code growUntil} on
 */
public record AimTuning(double perCity, double perSpring, double byLand, double bySea, double again, double stockCity, double stockBase,
                        double resent, double resentSpring, double rivals, double resentEasy, double resentHard, double resentMost,
                        double nemesisHawk, double nemesisDove, double nemesisPreacher, int nemesisDays, int friendlyFrom, int reach, int preachHeld, int preachFree,
                        double majorHawk, double majorPreacher, double largeHawk, double largePreacher,
                        int growLeast, int growAhead, int growFrom, int growUntil, int growOthers, int peerFrom,
                        int riseFirst, int rise, int riseLast) {
    public static final AimTuning USUAL = new AimTuning(2, 0.5, 4, 3, 5, 600, 1400, -0.4, -0.2, -3, 0.33, 1.5, -4, -4, -2, -3, 6, 20, 512, -6, -6, 0.5, 0.5, 1 / 3.0, 1 / 3.0, 3, 1, 2, 6, 4, 4, 0, 1, 2);
    private static volatile AimTuning now = USUAL;

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static AimTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        AimTuning u = USUAL;
        AimTuning t = new AimTuning(of(left, "per_city", u.perCity, -100, 100), of(left, "per_spring", u.perSpring, -100, 100), of(left, "by_land", u.byLand, -100, 100),
                of(left, "by_sea", u.bySea, -100, 100), of(left, "again", u.again, -100, 100), of(left, "stock_city", u.stockCity, 0, 1e6), of(left, "stock_base", u.stockBase, 0, 1e6),
                of(left, "resent", u.resent, -10, 0), of(left, "resent_spring", u.resentSpring, -10, 0), of(left, "between_rivals", u.rivals, -20, 0),
                of(left, "resent_easy", u.resentEasy, 0, 10), of(left, "resent_hard", u.resentHard, 0, 10), of(left, "resent_most", u.resentMost, -20, 0),
                of(left, "nemesis_hawk", u.nemesisHawk, -20, 0), of(left, "nemesis_dove", u.nemesisDove, -20, 0), of(left, "nemesis_preacher", u.nemesisPreacher, -20, 0), (int) of(left, "nemesis_days", u.nemesisDays, 1, 1000),
                (int) of(left, "friendly_from", u.friendlyFrom, -100, 101), (int) of(left, "reach", u.reach, 0, 10000), (int) of(left, "preach_held", u.preachHeld, -100, 0),
                (int) of(left, "preach_free", u.preachFree, -100, 0), of(left, "major_hawk", u.majorHawk, 0, 1), of(left, "major_preacher", u.majorPreacher, 0, 1),
                of(left, "large_hawk", u.largeHawk, 0, 1), of(left, "large_preacher", u.largePreacher, 0, 1),
                (int) of(left, "grow_least", u.growLeast, 1, 1000), (int) of(left, "grow_ahead", u.growAhead, 0, 1000), (int) of(left, "grow_from", u.growFrom, 1, 1000),
                (int) of(left, "grow_until", u.growUntil, 1, 1000), (int) of(left, "grow_others", u.growOthers, 1, 1000), (int) of(left, "peer_from", u.peerFrom, 1, 1000),
                (int) of(left, "rise_first", u.riseFirst, 0, 4), (int) of(left, "rise", u.rise, 0, 4), (int) of(left, "rise_last", u.riseLast, 0, 4));
        for (String id : left.keySet()) problems.add("unknown rivals number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual, double least, double most) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(least, Math.min(most, n));
    }

    public static AimTuning now() {
        return now;
    }

    public static void use(AimTuning t) {
        now = t;
    }
}
