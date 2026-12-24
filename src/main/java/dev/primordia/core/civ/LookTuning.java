package dev.primordia.core.civ;

import java.util.List;
import java.util.Map;

/**
 * What a town's looks cost, from the {@code look} section of {@code data/primordia/civ_tuning.json}. All ours: Spore's
 * nation keeps the style and colour it began with.
 *
 * @param changeLook   money for another look, colour included
 * @param changeColour money for another colour alone
 * @param raiseHouse   materials for a standing House's third storey
 */
public record LookTuning(int changeLook, int changeColour, int raiseHouse) {
    public static final LookTuning USUAL = new LookTuning(2000, 500, 15);
    private static volatile LookTuning now = USUAL;

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static LookTuning read(Map<String, Double> section, List<String> problems) {
        for (String id : section.keySet())
            if (!List.of("change_look", "change_colour", "raise_house").contains(id)) problems.add("unknown look number " + id);
        return new LookTuning(of(section, "change_look", USUAL.changeLook), of(section, "change_colour", USUAL.changeColour),
                of(section, "raise_house", USUAL.raiseHouse));
    }

    private static int of(Map<String, Double> section, String id, int usual) {
        Double n = section.get(id);
        return n == null || !Double.isFinite(n) ? usual : (int) Math.max(0, Math.round(n));
    }

    public static LookTuning now() {
        return now;
    }

    public static void use(LookTuning t) {
        now = t;
    }
}
