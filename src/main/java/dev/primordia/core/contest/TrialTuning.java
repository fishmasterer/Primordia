package dev.primordia.core.contest;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** What {@link TrialRules} and {@link RaceRules} go by: the {@code contests} section of {@code civ_tuning.json} ({@code docs/championships.md}). */
public final class TrialTuning {
    public enum Key {
        /** In a long bout one yields who would be left with this share of their health, and the seconds it may last. */
        BOUT_YIELD(0.1, 0.01, 0.3), BOUT_SECONDS(240, 30, 600),
        /** Blocks from the middle of a stand's ring to its edge, and the seconds a stand lasts. */
        STAND_RADIUS(6, 3, 15), STAND_SECONDS(90, 20, 600),
        /** What a blow's push in the ring is multiplied by, at the least and the most, and the size of a body it does nothing to. */
        PUSH_LEAST(0.6, 0.1, 1), PUSH_MOST(1.5, 1, 5), PUSH_SIZE(1.45, 0.5, 5),
        /** What a blow's push and its harm are multiplied by for a body in the ring that lives on plants alone: a herd stands its ground. */
        GRAZER_PUSH(0.5, 0, 1), GRAZER_HARM(0.7, 0.1, 1),
        /** The seconds a race may last, those a gate costs who passes under it, and how far from their pace a racer may be that day. */
        RACE_SECONDS(180, 30, 600), RACE_UNDER(3, 0, 30), RACE_SPREAD(0.08, 0, 0.5),
        /** Days until the same player has another step toward a part from the same city, and what its other cities think of their town for a champion. */
        PART_DAYS(10, 1, 1000), KIN_STANDING(5, 0, 100),
        /** Days a lord who was challenged says no, and days the party of one who lost leaves the town and its parties alone. */
        LORD_RESTS(5, 0, 100), LORD_PEACE(3, 0, 100),
        /** What the lord's city thinks of a town that won, and of one that lost; the Influence of the first win over each lord; and what it adds to the chance to win them over, in points of 100. */
        LORD_WON(5, 0, 100), LORD_LOST(-3, -100, 0), LORD_INFLUENCE(8, 0, 100), LORD_LIKES(10, 0, 80);

        final double usual, least, most;

        Key(double usual, double least, double most) {
            this.usual = usual;
            this.least = least;
            this.most = most;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final TrialTuning USUAL = new TrialTuning(Map.of());
    private static volatile TrialTuning now = USUAL;

    private final EnumMap<Key, Double> is = new EnumMap<>(Key.class);

    private TrialTuning(Map<Key, Double> other) {
        for (Key k : Key.values()) is.put(k, other.getOrDefault(k, k.usual));
    }

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static TrialTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        Map<Key, Double> out = new EnumMap<>(Key.class);
        for (Key k : Key.values()) {
            Double n = left.remove(k.id());
            if (n != null && Double.isFinite(n)) out.put(k, Math.max(k.least, Math.min(k.most, n)));
        }
        for (String id : left.keySet()) problems.add("unknown contest number " + id);
        return new TrialTuning(out);
    }

    public double of(Key k) {
        return is.get(k);
    }

    static double now(Key k) {
        return now.of(k);
    }

    public static TrialTuning now() {
        return now;
    }

    public static void use(TrialTuning t) {
        now = t;
    }
}
