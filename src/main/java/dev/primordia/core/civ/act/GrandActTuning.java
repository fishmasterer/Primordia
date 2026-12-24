package dev.primordia.core.civ.act;

import dev.primordia.core.civ.CivTuning;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The grand acts' numbers, from the {@code acts} section of {@code data/primordia/civ_tuning.json}. Cities needed,
 * prices and rests (3 and 5 of its minutes, a minute being one of our days) are Spore's, and so are the Dark Sky's seconds
 * and a Golden Week filling the bar; the other strengths and the vote are ours. Prices are before the money scale.
 */
public record GrandActTuning(Map<String, Double> numbers) {
    public static final GrandActTuning USUAL = new GrandActTuning(usual());
    private static volatile GrandActTuning now = USUAL;

    private static Map<String, Double> usual() {
        Map<String, Double> m = new LinkedHashMap<>();
        act(m, "stonefall", 2, 4000, 3);
        act(m, "broken_gates", 4, 16000, 5);
        act(m, "quiet_day", 1, 2000, 3);
        act(m, "dark_sky", 4, 16000, 5);
        act(m, "fat_purse", 2, 4000, 3);
        act(m, "golden_week", 4, 16000, 5);
        m.put("last_cities", 6.0);
        m.put("last_price", 12000.0);
        m.put("last_force_loyalty", 50.0);
        m.put("last_loyalty", 100.0);
        m.put("stonefall_gate", 0.75);
        m.put("stonefall_giant", 0.6);
        m.put("dark_sky_seconds", 120.0);
        m.put("quiet_day_mood", 60.0);
        m.put("golden_week_trade", 100.0);
        m.put("vote_minutes", 5.0);
        m.put("vote_again_days", 1.0);
        return m;
    }

    private static void act(Map<String, Double> m, String id, int cities, int price, int rest) {
        m.put(id + "_cities", (double) cities);
        m.put(id + "_price", (double) price);
        m.put(id + "_rest", (double) rest);
    }

    public GrandActTuning {
        numbers = Map.copyOf(numbers);
    }

    /** Reads the section by name. A name nobody knows, or a number below 0, goes into {@code problems}; what is left out keeps its usual value. */
    public static GrandActTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> m = new LinkedHashMap<>(USUAL.numbers);
        section.forEach((id, n) -> {
            if (!m.containsKey(id)) problems.add("unknown act number " + id);
            else if (n == null || !Double.isFinite(n) || n < 0) problems.add("act number " + id + " must be 0 or more");
            else m.put(id, n);
        });
        return new GrandActTuning(m);
    }

    public double get(String id) {
        return numbers.get(id);
    }

    public int whole(String id) {
        return (int) Math.round(get(id));
    }

    public int money(String id) {
        return (int) Math.min(Integer.MAX_VALUE, Math.round(get(id) * CivTuning.now().moneyScale()));
    }

    public static GrandActTuning now() {
        return now;
    }

    public static void use(GrandActTuning t) {
        now = t;
    }
}
