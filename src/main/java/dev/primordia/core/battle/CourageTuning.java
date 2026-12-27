package dev.primordia.core.battle;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What {@link Fear} goes by: the {@code courage} section of {@code civ_tuning.json}. The rules and these figures are Mount & Blade II:
 * Bannerlord's, in our own words (docs/battle-ai.md says where ours differ).
 *
 * @param start      what everyone has to begin with, before luck, morale and the balance of the two sides
 * @param luck       how much more than that anyone may have
 * @param fallLoses  what a friend's fall to a blow costs, times how much the fallen one matters; {@code fallGains} is what an enemy's is worth
 * @param shotLoses  the same for a fall to a shot, and {@code shotGains}
 * @param routLoses  the same for one who runs, and {@code routGains}
 * @param gone       how much more a loss costs once the whole side is gone: at 2, a loss with half gone costs twice as much
 * @param sees       how many of each side a fall or a flight touches
 * @param near       within how many blocks they are looked for first
 * @param mends      what one under half of its start gets back a second, up to that half
 * @param leader     how many times as much a leader matters, and {@code captain} a group's captain
 * @param crowd      how big a group these figures were made for: in a smaller one each fall and flight counts for more
 */
public record CourageTuning(double start, double luck, double fallLoses, double fallGains, double shotLoses, double shotGains, double routLoses, double routGains,
                            double gone, double sees, double near, double mends, double leader, double captain, double crowd) {
    public static final CourageTuning USUAL = new CourageTuning(35, 29, 3, 2.25, 2, 1.5, 1.1, 2, 2, 10, 4, 0.4, 2, 1.2, 100);
    private static volatile CourageTuning now = USUAL;

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static CourageTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        CourageTuning u = USUAL;
        CourageTuning t = new CourageTuning(of(left, "start", u.start, 1, 100),
                of(left, "luck", u.luck, 0, 100),
                of(left, "fall_loses", u.fallLoses, 0, 100),
                of(left, "fall_gains", u.fallGains, 0, 100),
                of(left, "shot_loses", u.shotLoses, 0, 100),
                of(left, "shot_gains", u.shotGains, 0, 100),
                of(left, "rout_loses", u.routLoses, 0, 100),
                of(left, "rout_gains", u.routGains, 0, 100),
                of(left, "gone", u.gone, 0, 100),
                of(left, "sees", u.sees, 0, 100),
                of(left, "near", u.near, 0, 100),
                of(left, "mends", u.mends, 0, 100),
                of(left, "leader", u.leader, 0, 100),
                of(left, "captain", u.captain, 0, 100),
                of(left, "crowd", u.crowd, 1, 1000));
        for (String id : left.keySet()) problems.add("unknown courage number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual, double least, double most) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(least, Math.min(most, n));
    }

    public static CourageTuning now() {
        return now;
    }

    public static void use(CourageTuning t) {
        now = t;
    }
}
