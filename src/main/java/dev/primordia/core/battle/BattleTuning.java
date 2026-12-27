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
 * @param jobKeepsNew   how many times its weight the job a group is at counts for the first 5 seconds, falling to {@code jobKeeps} at 10
 * @param pushTogether  what each plan's score is multiplied by; the next seven too
 * @param holds2       how many Levies one of tier II is a match for, as {@code battleTables} measures it; the next four are the tiers' above
 */
public record BattleTuning(double planKeeps, double joins, double parts, double ridersJoin, double ridersPart, double outShot, double jobKeepsNew, double jobKeeps, double pushTogether, double ridersFirst, double wearThemDown,
                           double takeTheHill, double wallAndShoot, double ring, double holdTheCrossing, double allForward,
                           double holds2, double holds3, double holds4, double holds5, double holds6) {
    public static final BattleTuning USUAL = new BattleTuning(1.5, 5, 10, 7, 14, 1.5, 2, 1.2, 1, 1, 1, 1.1, 1.2, 3, 1.3, 1.6, 1.6, 2.2, 2.9, 3.8, 4.1);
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
                of(left, "job_keeps_new", u.jobKeepsNew, 1, 10),
                of(left, "job_keeps", u.jobKeeps, 1, 10),
                of(left, "push_together", u.pushTogether, 0, 100),
                of(left, "riders_first", u.ridersFirst, 0, 100),
                of(left, "wear_them_down", u.wearThemDown, 0, 100),
                of(left, "take_the_hill", u.takeTheHill, 0, 100),
                of(left, "wall_and_shoot", u.wallAndShoot, 0, 100),
                of(left, "ring", u.ring, 0, 100),
                of(left, "hold_the_crossing", u.holdTheCrossing, 0, 100),
                of(left, "all_forward", u.allForward, 0, 100),
                of(left, "holds_2", u.holds2, 0.1, 100),
                of(left, "holds_3", u.holds3, 0.1, 100),
                of(left, "holds_4", u.holds4, 0.1, 100),
                of(left, "holds_5", u.holds5, 0.1, 100),
                of(left, "holds_6", u.holds6, 0.1, 100));
        for (String id : left.keySet()) problems.add("unknown battles number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual, double least, double most) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(least, Math.min(most, n));
    }

    /** How many Levies one of this tier is a match for. */
    public double holds(int tier) {
        return switch (Math.max(1, Math.min(6, tier))) {
            case 1 -> 1;
            case 2 -> holds2;
            case 3 -> holds3;
            case 4 -> holds4;
            case 5 -> holds5;
            default -> holds6;
        };
    }

    public static BattleTuning now() {
        return now;
    }

    public static void use(BattleTuning t) {
        now = t;
    }
}
