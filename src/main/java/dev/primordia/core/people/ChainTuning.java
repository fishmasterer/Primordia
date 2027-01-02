package dev.primordia.core.people;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** What {@link Chain}, {@link WarWays}, {@link Greeting} and {@link GiftFood} go by: the {@code chain} section of {@code civ_tuning.json}. docs/wars.md says how the figures were found. */
public final class ChainTuning {
    public enum Key {
        /** What a people thinks of the one that could prey on it, of its own prey, of one that wants the same land, and of one that lives elsewhere. */
        TO_HUNTER(-20, -100, 100), TO_PREY(-10, -100, 100), TO_RIVAL(-10, -100, 100), TO_APART(10, -100, 100),
        /** How many times as strong its hunter looks to a people that looks for an ally. */
        FEAR(1.25, 1, 5),
        /** What a war on its prey has to be worth to a pack, of what it has to be worth to others, and how likely it weighs one with a neighbour who is at war already. */
        PACK_ENOUGH(0.8, 0, 1), PACK_EYES(2, 1, 20),
        /** How many dawns a raid or a siege is held against who did it. */
        REMEMBERS(10, 0, 1000),
        /** How far under 0 a herd has to think of its hunter to begin a war with it, and a herd of plain rivals of one that wants the same land. 100 or more: never. */
        HERD_DISLIKE(40, 0, 100), HERD_RIVAL(100, 0, 100),
        /** How much a herd tires, of what others do, in a war that took a city of its own. */
        HERD_TIRES(0.7, 0, 1),
        /** The dawn of a war before which a tank hears nothing of peace. */
        TANK_SITS(20, 0, 1000),
        /** How often a stalker's war goes ahead, of as often as others'. */
        STALKER_CHANCE(0.5, 0, 1),
        /** What a display before a talk does to the standing: one they like shown well, one they like shown weakly, and one they dislike. */
        GREET_LIKED(3, 0, 20), GREET_WEAK(1, 0, 20), GREET_DISLIKED(-3, -20, 0),
        /** Once in so many days with somebody of the town on, a city or a lord waits to be greeted. */
        GREET_DAYS(3, 1, 100),
        /** What a crate of their favourite food counts for as a gift, of what it is worth. */
        GIFT_FAVOURITE(2, 1, 10);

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

    public static final ChainTuning USUAL = new ChainTuning(Map.of());
    private static volatile ChainTuning now = USUAL;

    private final EnumMap<Key, Double> is = new EnumMap<>(Key.class);

    private ChainTuning(Map<Key, Double> other) {
        for (Key k : Key.values()) is.put(k, other.getOrDefault(k, k.usual));
    }

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static ChainTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        Map<Key, Double> out = new EnumMap<>(Key.class);
        for (Key k : Key.values()) {
            Double n = left.remove(k.id());
            if (n != null && Double.isFinite(n)) out.put(k, Math.max(k.least, Math.min(k.most, n)));
        }
        for (String id : left.keySet()) problems.add("unknown chain number " + id);
        return new ChainTuning(out);
    }

    public double of(Key k) {
        return is.get(k);
    }

    static double now(Key k) {
        return now.of(k);
    }

    public static ChainTuning now() {
        return now;
    }

    public static void use(ChainTuning t) {
        now = t;
    }
}
