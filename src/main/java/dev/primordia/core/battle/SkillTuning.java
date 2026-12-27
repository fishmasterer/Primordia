package dev.primordia.core.battle;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What {@link Skill} goes by: the {@code skill} section of {@code civ_tuning.json}. The rules and these figures are Mount & Blade II:
 * Bannerlord's, in our own words, but for the levels (docs/battle-ai.md says why).
 *
 * @param level1      how well a soldier of tier I fights, from 0 to 1, and so on up to tier VI
 * @param guards      the chance to do something about a blow, and {@code guardsMore} what the root of the level adds
 * @param right       the chance that one who doesn't read the blow answers it right, and {@code rightMore} what the level adds
 * @param changesLess what is taken off the chance to change a blow that would be guarded
 * @param shields     how often a shield is up when a shot comes, and {@code shieldsMore} what the level adds, and {@code shieldsHeld} what an order to hold does
 * @param shoots      how fast the worst shooter shoots beside the best
 */
public record SkillTuning(double level1, double level2, double level3, double level4, double level5, double level6, double guards, double guardsMore,
                          double right, double rightMore, double changesLess, double shields, double shieldsMore, double shieldsHeld, double shoots) {
    public static final SkillTuning USUAL = new SkillTuning(0.10, 0.25, 0.40, 0.55, 0.70, 0.85, 0.5, 0.49, 0.5, 0.45, 0.1, 0.1, 0.8, 0.2, 0.3);
    private static volatile SkillTuning now = USUAL;

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static SkillTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        SkillTuning u = USUAL;
        SkillTuning t = new SkillTuning(of(left, "level_1", u.level1, 0, 1),
                of(left, "level_2", u.level2, 0, 1),
                of(left, "level_3", u.level3, 0, 1),
                of(left, "level_4", u.level4, 0, 1),
                of(left, "level_5", u.level5, 0, 1),
                of(left, "level_6", u.level6, 0, 1),
                of(left, "guards", u.guards, 0, 1),
                of(left, "guards_more", u.guardsMore, 0, 1),
                of(left, "right", u.right, 0, 1),
                of(left, "right_more", u.rightMore, 0, 1),
                of(left, "changes_less", u.changesLess, 0, 1),
                of(left, "shields", u.shields, 0, 1),
                of(left, "shields_more", u.shieldsMore, 0, 1),
                of(left, "shields_held", u.shieldsHeld, 0, 1),
                of(left, "shoots", u.shoots, 0, 1));
        for (String id : left.keySet()) problems.add("unknown skill number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual, double least, double most) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(least, Math.min(most, n));
    }

    public static SkillTuning now() {
        return now;
    }

    public static void use(SkillTuning t) {
        now = t;
    }
}
