package dev.primordia.core.civ.vehicle;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How many vehicles a town may have and how they preach, from the {@code vehicles} section of
 * {@code data/primordia/civ_tuning.json}. Spore's own: the vehicles a city and a hall, the strength, and what each more vehicle adds.
 * The rest are ours.
 *
 * @param perCity       vehicles for each city a town holds, its own counted
 * @param perHall       and for each city's hall
 * @param perHouse      and for each finished house in them; Spore's is 3
 * @param most          the most a town may have, however many cities; Spore has none
 * @param harvesters    vehicles that harvest for each, counted apart
 * @param cheaper       the share off a vehicle's cost when a held city is best at its purpose
 * @param strength      citizens one vehicle with the least fitting wins over in a tick
 * @param together      the share all of them gain for each vehicle after the first
 * @param tier          how much stronger each step of a better fitting is
 * @param tickSeconds   the seconds in a tick
 * @param turnBack      citizens a city turns back in a tick
 * @param turnBackEach  and this many more for each building that entertains
 * @param reach         how far from a city's edge its people can hear, in blocks
 * @param angryBelow    a crowd is angry when its city's mood is under this
 * @param dancingFrom   and dances from this up
 * @param driveOff      the chance on a day that an angry crowd drives preachers off
 * @param driveOffSeconds how long it listens first
 * @param mendSeconds   how long a vehicle with next to no hull left takes to mend at home; ours, as Spore's rate isn't known
 */
public record FleetTuning(int perCity, int perHall, int perHouse, int most, int harvesters, double cheaper, double strength, double together, double tier, int tickSeconds,
                          double turnBack, double turnBackEach, int reach, double angryBelow, double dancingFrom, double driveOff, int driveOffSeconds, int mendSeconds) {
    public static final FleetTuning USUAL = new FleetTuning(1, 5, 1, 24, 2, 0.25, 0.15, 0.15, 0.5, 10, 0.02, 0.02, 24, 35, 60, 0.5, 60, 300);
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
                of(left, "drive_off_chance", u.driveOff, 0, 1), (int) of(left, "drive_off_seconds", u.driveOffSeconds, 0, 24000), (int) of(left, "mend_seconds", u.mendSeconds, 1, 72000));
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
