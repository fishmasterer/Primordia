package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What a building's levels 2 and 3 cost and give, from the {@code levels} section of
 * {@code data/primordia/civ_tuning.json}. All ours: Spore adds buildings as a city grows and never raises one.
 *
 * @param more   what each level adds, as a share of what the building does at level 1
 * @param price2 materials and wealth for level 2, as a share of the building's own price, so Spore's order of prices holds
 * @param price3 the same for level 3
 * @param iron   iron ingots for level 2, carried by whoever asks for it
 * @param diamonds diamonds for level 3
 * @param sight  blocks further a Watchtower shoots with each level
 * @param earns  wealth a day a Market or a Workshop earns for each level above the first
 */
public record LevelTuning(double more, double price2, double price3, int iron, int diamonds, int sight, int earns) {
    public static final LevelTuning USUAL = new LevelTuning(0.5, 1, 1.5, 8, 4, 8, 1);
    /** A tower that shot much further would aim at things in land that isn't loaded. */
    private static final int MOST_SIGHT = 16;
    private static volatile LevelTuning now = USUAL;

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static LevelTuning read(Map<String, Double> section, List<String> problems) {
        List<String> known = List.of("more", "price_2", "price_3", "iron", "diamonds", "sight", "earns");
        for (String id : new ArrayList<>(section.keySet())) if (!known.contains(id)) problems.add("unknown levels number " + id);
        return new LevelTuning(of(section, "more", USUAL.more), of(section, "price_2", USUAL.price2), of(section, "price_3", USUAL.price3),
                (int) Math.round(of(section, "iron", USUAL.iron)), (int) Math.round(of(section, "diamonds", USUAL.diamonds)),
                (int) Math.min(MOST_SIGHT, Math.round(of(section, "sight", USUAL.sight))), (int) Math.round(of(section, "earns", USUAL.earns)));
    }

    private static double of(Map<String, Double> section, String id, double usual) {
        Double n = section.get(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(0, Math.min(1000, n));
    }

    public static LevelTuning now() {
        return now;
    }

    public static void use(LevelTuning t) {
        now = t;
    }
}
