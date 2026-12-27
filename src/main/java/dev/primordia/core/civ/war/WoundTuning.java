package dev.primordia.core.civ.war;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Who of a battle's fallen troops is dead and who only knocked out: the {@code wounds} section of {@code civ_tuning.json}.
 * The figures are Mount & Blade II: Bannerlord's: a better soldier, and one with a healer in the party, more often lives.
 *
 * @param firstLevel  a Levy's level, for this only
 * @param levelStep   levels each rank above adds
 * @param perLevel    what a level counts for
 * @param perSkill    what a point of the healer's skill counts for
 * @param healerSkill the skill of a healer in the party
 * @param unseenBlunt the share of the blows that only knock out in a fight nobody sees, where no part is asked what it does
 */
public record WoundTuning(double firstLevel, double levelStep, double perLevel, double perSkill, double healerSkill, double unseenBlunt) {
    public static final WoundTuning USUAL = new WoundTuning(6, 5, 0.02, 0.01, 100, 0.1);
    private static volatile WoundTuning now = USUAL;

    /** The level a troop of this rank counts as. */
    public double level(int rank) {
        return firstLevel + levelStep * (Math.max(1, rank) - 1);
    }

    /**
     * The chance that a troop which would have died does.
     *
     * @param rank   its rank, 1 for the lowest
     * @param healer whether its party has a healer
     */
    public double dies(int rank, boolean healer) {
        return dies(rank, healer ? healerSkill : 0);
    }

    private double dies(int rank, double skill) {
        return 1 / (1 + perLevel * level(rank) + perSkill * skill);
    }

    /** What a healer's skill counts for where their player isn't. */
    public static final double HEALER_UNSEEN = 0.25;

    /** The same in a fight nobody sees. */
    public double diesUnseen(int rank, boolean healer) {
        return dies(rank, healer ? healerSkill * HEALER_UNSEEN : 0) * (1 - unseenBlunt);
    }

    /** The same for one of a garrison or a city's own, who have no healer with them, win or lose. {@code seen} is whether anybody was there to see the fight. */
    public double diesAtHome(int rank, boolean seen) {
        return seen ? dies(rank, false) : diesUnseen(rank, false);
    }

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static WoundTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        WoundTuning u = USUAL;
        WoundTuning t = new WoundTuning(of(left, "first_level", u.firstLevel, 1000),
                of(left, "level_step", u.levelStep, 1000),
                of(left, "per_level", u.perLevel, 10),
                of(left, "per_skill", u.perSkill, 10),
                of(left, "healer_skill", u.healerSkill, 1000),
                of(left, "unseen_blunt", u.unseenBlunt, 1));
        for (String id : left.keySet()) problems.add("unknown wounds number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual, double most) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(0, Math.min(most, n));
    }

    public static WoundTuning now() { return now; }

    public static void use(WoundTuning t) { now = t; }
}
