package dev.primordia.core.civ.hero;

import dev.primordia.core.skill.Skill;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The numbers of heroes who are sent to a city ({@link HeroErrand}), from the {@code heroes} section of {@code data/primordia/civ_tuning.json}. All ours.
 *
 * @param days      dawns they work there, before the day it takes them to come home
 * @param pay       what each of those costs the town's fund, in credits before the money scale
 * @param first     the cities a town has, its first counted, for one hero out at once, and {@code second} and {@code third} for one more each
 * @param crates    what a hero's delivery is worth, by Trading; a cart of the town's carries 6
 * @param perform   the share of what a stage vehicle does with somebody playing on it, by Befriending
 * @param defenders what they add to a city's Defenders before its walls, by how they fight
 * @param cutShort  the chance each day that it goes wrong at a city that doesn't like the town
 */
public record ErrandTuning(int days, int pay, int first, int second, int third, BySkill crates, BySkill perform, BySkill defenders, double cutShort) {
    /** A number by a skill: at 0, at 100 and at the most there is, with a straight line between. */
    public record BySkill(double none, double able, double best) {
        public double at(int skill) {
            int s = Math.clamp(skill, 0, Skill.TOP);
            return s <= 100 ? none + (able - none) * s / 100 : able + (best - able) * (s - 100) / (Skill.TOP - 100);
        }
    }

    public static final ErrandTuning USUAL = new ErrandTuning(3, 100, 2, 4, 6, new BySkill(4, 6, 8), new BySkill(0.5, 0.6, 0.75), new BySkill(3, 5, 8), 0.1667);
    private static volatile ErrandTuning now = USUAL;

    public static ErrandTuning now() { return now; }

    public static void use(ErrandTuning t) { now = t; }

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static ErrandTuning read(Map<String, Double> section, List<String> problems) {
        ErrandTuning u = USUAL;
        List<String> left = new ArrayList<>(section.keySet());
        ErrandTuning t = new ErrandTuning((int) of(section, left, "errand_days", u.days, 1, 30), (int) of(section, left, "errand_pay_a_day", u.pay, 0, 1_000_000),
                (int) of(section, left, "first_out_from_cities", u.first, 1, 100), (int) of(section, left, "second_out_from_cities", u.second, 1, 100), (int) of(section, left, "third_out_from_cities", u.third, 1, 100),
                by(section, left, "trade_crates", u.crates, 100), by(section, left, "perform_share", u.perform, 1), by(section, left, "guard_defenders", u.defenders, 1_000),
                of(section, left, "cold_city_cut_short", u.cutShort, 0, 1));
        for (String id : left) problems.add("unknown heroes number " + id);
        return t;
    }

    private static BySkill by(Map<String, Double> section, List<String> left, String id, BySkill u, double most) {
        return new BySkill(of(section, left, id, u.none, 0, most), of(section, left, id + "_able", u.able, 0, most), of(section, left, id + "_best", u.best, 0, most));
    }

    private static double of(Map<String, Double> section, List<String> left, String id, double usual, double least, double most) {
        left.remove(id);
        Double n = section.get(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(least, Math.min(most, n));
    }
}
