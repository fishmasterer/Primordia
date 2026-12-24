package dev.primordia.core.civ;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * How hard the Civilization stage is on a town's purse. What other cities pay it, and what it gets back for a building or
 * a vehicle it sells, are multiplied by a share. The usual shares are Spore's: all of it, three quarters, or half. They are
 * the {@code difficulty} section of {@code data/primordia/civ_tuning.json}.
 */
public enum CivDifficulty {
    EASY(1), NORMAL(0.75), HARD(0.5);

    private static volatile Map<String, Double> now = Map.of();
    private final double usual;

    CivDifficulty(double usual) {
        this.usual = usual;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The share in use, 0 to 1: more than all of it back would be money from nothing. */
    public double share() {
        Double n = now.get(id());
        return n == null || !Double.isFinite(n) ? usual : Math.max(0, Math.min(1, n));
    }

    /** Uses a file's section. A name nobody knows goes into {@code problems}. */
    public static void use(Map<String, Double> section, List<String> problems) {
        for (String k : section.keySet()) if (!List.of("easy", "normal", "hard").contains(k)) problems.add("unknown difficulty number " + k);
        now = Map.copyOf(section);
    }

    /** A sum paid to a town, never less than 1 if there was one. */
    public int pays(int sum) {
        return sum <= 0 ? 0 : Math.max(1, (int) Math.round(sum * share()));
    }

    /** How many of a pile come back, rounded down. */
    public int back(int count) {
        return (int) Math.floor(count * share() + 1e-9);
    }

    /** What a server may set. {@code WORLD} goes by the world's own difficulty, and peaceful counts as easy. */
    public enum Setting {
        WORLD, EASY, NORMAL, HARD;

        /** @param world the world's difficulty, 0 for peaceful to 3 for hard */
        public CivDifficulty in(int world) {
            return switch (this) {
                case EASY -> CivDifficulty.EASY;
                case NORMAL -> CivDifficulty.NORMAL;
                case HARD -> CivDifficulty.HARD;
                case WORLD -> world <= 1 ? CivDifficulty.EASY : world == 2 ? CivDifficulty.NORMAL : CivDifficulty.HARD;
            };
        }
    }
}
