package dev.primordia.core.battle;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the minds of a battle weigh by: the {@code battles} section of {@code civ_tuning.json}. The rules and these figures are Mount & Blade II:
 * Bannerlord's, in our own words (docs/battle-ai.md says where ours differ).
 *
 * @param planKeeps     how many times its score the plan in use counts: a new one has to beat that
 * @param joins         seconds the nearest enemy is from the line when the second stage of a plan begins, and {@code parts} when it ends again
 * @param ridersJoin    the same for Riders first, which goes by its riders, and {@code ridersPart}
 * @param outShot       a side that was attacked waits for its foe only while it isn't shot at this much worse than they are
 * @param pushTogether  what each plan's score is multiplied by; the next seven too
 */
public record BattleTuning(double planKeeps, double joins, double parts, double ridersJoin, double ridersPart, double outShot, double pushTogether, double ridersFirst, double wearThemDown,
                           double takeTheHill, double wallAndShoot, double ring, double holdTheCrossing, double allForward) {
    public static final BattleTuning USUAL = new BattleTuning(1.5, 5, 10, 7, 14, 1.5, 1, 1, 1, 1.1, 1.2, 3, 1.3, 1.6);
    private static volatile BattleTuning now = USUAL;

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static BattleTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        BattleTuning u = USUAL;
        BattleTuning t = new BattleTuning(of(left, "plan_keeps", u.planKeeps, 1, 10),
                of(left, "joins", u.joins, 0, 60),
                of(left, "parts", u.parts, 0, 120),
                of(left, "riders_join", u.ridersJoin, 0, 60),
                of(left, "riders_part", u.ridersPart, 0, 120),
                of(left, "out_shot", u.outShot, 0, 1000),
                of(left, "push_together", u.pushTogether, 0, 100),
                of(left, "riders_first", u.ridersFirst, 0, 100),
                of(left, "wear_them_down", u.wearThemDown, 0, 100),
                of(left, "take_the_hill", u.takeTheHill, 0, 100),
                of(left, "wall_and_shoot", u.wallAndShoot, 0, 100),
                of(left, "ring", u.ring, 0, 100),
                of(left, "hold_the_crossing", u.holdTheCrossing, 0, 100),
                of(left, "all_forward", u.allForward, 0, 100));
        for (String id : left.keySet()) problems.add("unknown battles number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual, double least, double most) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(least, Math.min(most, n));
    }

    public static BattleTuning now() {
        return now;
    }

    public static void use(BattleTuning t) {
        now = t;
    }
}
