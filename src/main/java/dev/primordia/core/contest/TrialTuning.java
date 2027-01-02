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
        /** How much its health beside a middling one counts against a push too, within the same least and most: at 0 not at all, at 1 in full. */
        PUSH_HEALTH(1, 0, 3),
        /** A body in the ring braces by its defence: a blow's push is multiplied by {@code BRACE / (BRACE + defence)}, and by {@code BRACE_LEAST} at the least. */
        BRACE(12, 1, 1000), BRACE_LEAST(0.5, 0.1, 1),
        /** The health, attack and defence of a middling rival species: half of those drawn have less. {@code TrialTests} measures them. Half have less than 5 defence; 4.7 keeps the strength of a grade what it was on average. */
        USUAL_HEALTH(14, 1, 200), USUAL_ATTACK(4, 0.1, 40), USUAL_DEFENCE(4.7, 0.1, 20),
        /** How much a body's health, attack and defence beside those shape its fighter: at 0 not at all, at 1 in full. And the least and most any of them is multiplied by. */
        WEIGHT_HEALTH(0.8, 0, 1), WEIGHT_ATTACK(0.5, 0, 1), WEIGHT_DEFENCE(0.5, 0, 1), BODY_LEAST(0.75, 0.1, 1), BODY_MOST(1.1, 1, 5),
        /** The complexity from which a body is of the middle and the heavy class: a third of the rival species drawn are in each. */
        CLASS_MIDDLE(64, 0, 1000), CLASS_HEAVY(83, 0, 1000),
        /** For each class a player's body is above the championship's: the share their blows lose and those they take gain, and the seconds each gate of a race costs them. */
        CLASS_HARM(0.15, 0, 0.45), CLASS_GATE(0.5, 0, 10),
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
