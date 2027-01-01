package dev.primordia.core.battle;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** What a {@link Breed} goes by: the {@code peoples} section of {@code civ_tuning.json}. docs/battle-ai.md, "Bodies, ground and hour", says how the figures were found. */
public final class BreedTuning {
    public enum Key {
        /** How far one sees wholly out of its own hours, of as far as it does in them, unless it has night eyes. */
        SIGHT_OFF(0.5, 0.1, 1),
        /** How much more of everything that costs courage one feels then, and how much further its shots go astray. */
        WARY_OFF(0.2, 0, 5), STRAYS_OFF(0.3, 0, 5),
        /** From how much room a body is heavy, width times length in blocks, and up to how much it is small. */
        HEAVY(3, 0, 100), SMALL(0.6, 0, 100),
        /** The pace in mud of a heavy body and of any other. */
        MUD_HEAVY(0.6, 0.1, 1), MUD(0.9, 0.1, 1),
        /** What a blow is worth from one who stands in water and doesn't swim. */
        WADES(0.85, 0.1, 1),
        /** From how near a small body is seen in a wood, of as near as others are. */
        HIDES(0.5, 0.1, 1),
        /** What a loss costs one of a herd with three friends within three blocks, and without. */
        HERD_CLOSE(0.7, 0, 5), HERD_ALONE(1.1, 0, 5),
        /** How much of the courage it came with a herd loses when who leads its side falls, and a group of it when its captain does. */
        HERD_LEADER(0.35, 0, 1), HERD_CAPTAIN(0.1, 0, 1),
        /** How many times as much one who runs costs the rest of a herd. */
        HERD_RUNS(1.25, 0, 10),
        /** How many times as much a pack gains by a foe brought down; after how many seconds of an even fight it tires of it, and what that costs each a second. */
        PACK_GAINS(1.5, 0, 10), PACK_EVEN_AFTER(45, 0, 10_000), PACK_EVEN(0.7, 0, 100),
        /** What a blow is worth from a tank worn down to under 45% of its courage: it doesn't run. */
        TANK_WORN(0.65, 0.1, 1),
        /** What a loss costs a hidden hunter whose group surprised its foe, for how many seconds of its fight, and what it costs otherwise. */
        STALKER_SURPRISE(0.6, 0, 5), STALKER_LASTS(20, 0, 10_000), STALKER_LATER(1.2, 0, 5),
        /** Under how much of its courage it slips away, once; for how many seconds at most; and how much it comes back with. */
        STALKER_SLIPS(0.4, 0, 1), STALKER_BACK(15, 1, 1000), STALKER_HEART(0.7, 0, 1),
        /** What a loss costs a winged one in the open, and under trees or with two foes on it. */
        WING_FREE(0.85, 0, 5), WING_PINNED(1.4, 0, 5),
        /** The same for a burrower on earth, and on stone or in water. */
        BURROWER_EARTH(0.9, 0, 5), BURROWER_STONE(1.2, 0, 5),
        /** What a loss costs a scrounger whose side has lost more than the other, and how many times as much it gains where the other has. */
        SCAVENGER_BEHIND(1.3, 0, 5), SCAVENGER_AHEAD(1.4, 0, 10),
        /** What a loss costs one of a school in water, and on land. */
        SCHOOL_WATER(0.7, 0, 5), SCHOOL_DRY(1.2, 0, 5),
        /** What the first roar costs each foe who hears it, if its body is as big as the one that roars. */
        ROAR(8, 0, 100),
        /** Fliers: from how far off they cross, how fast beside their walk, how many seconds to take off and to rest after, and what a shot does to one in the air beside one on the ground. */
        FLY_FAR(56, 5, 200), FLY_PACE(3, 0.5, 6), FLY_READY(0.6, 0, 20), FLY_REST(30, 0, 1000), FLY_SHOT(1.25, 0.1, 10),
        /** The same for diggers, who are slower at it and can't be shot. They go down before the lines meet, so a slow one comes up after its own line needs it. */
        DIG_FAR(34, 5, 200), DIG_PACE(1.6, 0.1, 6), DIG_READY(1.5, 0, 20), DIG_REST(45, 0, 1000),
        /** What it costs one in courage when somebody comes down or up within four blocks of it, once. */
        STARTLES(6, 0, 100),
        /** What a swimmer's blow is worth from the water, and how far off it is seen when it lies in deep water. */
        SWIM_STRIKES(1.25, 0.1, 10), SWIM_SEEN(8, 0, 96);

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

    public static final BreedTuning USUAL = new BreedTuning(Map.of());
    private static volatile BreedTuning now = USUAL;

    private final EnumMap<Key, Double> is = new EnumMap<>(Key.class);

    private BreedTuning(Map<Key, Double> other) {
        for (Key k : Key.values()) is.put(k, other.getOrDefault(k, k.usual));
    }

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static BreedTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        Map<Key, Double> out = new EnumMap<>(Key.class);
        for (Key k : Key.values()) {
            Double n = left.remove(k.id());
            if (n != null && Double.isFinite(n)) out.put(k, Math.max(k.least, Math.min(k.most, n)));
        }
        for (String id : left.keySet()) problems.add("unknown peoples number " + id);
        return new BreedTuning(out);
    }

    public double of(Key k) {
        return is.get(k);
    }

    static double now(Key k) {
        return now.of(k);
    }

    public static BreedTuning now() {
        return now;
    }

    public static void use(BreedTuning t) {
        now = t;
    }
}
