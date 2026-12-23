package dev.primordia.core.civ.mood;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** The mood's numbers as read from the data file; the server's go to its clients, so both work out the same mood. */
public final class MoodTuning {
    public static final MoodTuning USUAL = new MoodTuning(Map.of());
    private static volatile MoodTuning now = USUAL;

    private final Map<MoodValue, Double> set = new EnumMap<>(MoodValue.class);

    private MoodTuning(Map<MoodValue, Double> set) {
        this.set.putAll(set);
    }

    /** Reads a section by name. A name nobody knows, or a number that is none, goes into {@code problems} and is left out. */
    public static MoodTuning read(Map<String, Double> section, List<String> problems) {
        Map<MoodValue, Double> out = new EnumMap<>(MoodValue.class);
        section.forEach((id, n) -> {
            var v = MoodValue.byId(id);
            if (v.isEmpty()) problems.add("unknown mood number " + id);
            else if (n == null || !Double.isFinite(n)) problems.add("mood number " + id + " is not a number");
            else out.put(v.get(), n);
        });
        return new MoodTuning(out);
    }

    public double of(MoodValue v) {
        return set.getOrDefault(v, v.usual);
    }

    /** The values the file doesn't give. */
    public List<MoodValue> missing() {
        List<MoodValue> out = new ArrayList<>(List.of(MoodValue.values()));
        out.removeAll(set.keySet());
        return out;
    }

    public static MoodTuning now() {
        return now;
    }

    public static void use(MoodTuning t) {
        now = t;
    }
}
