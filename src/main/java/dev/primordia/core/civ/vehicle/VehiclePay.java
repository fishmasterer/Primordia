package dev.primordia.core.civ.vehicle;

import java.util.LinkedHashMap;
import java.util.Map;

/** Where the materials for a vehicle come from: pockets first, then the chests by the pad, then the wood in the town's stockpile. */
public final class VehiclePay {
    private VehiclePay() {}

    /** What the town's stockpile gives in place of an item, each at what a Town Chest makes of it. */
    public static final Map<String, Integer> FROM_STOCK = Map.of("#minecraft:logs", 4, "#minecraft:planks", 1);

    /**
     * What is taken from where.
     *
     * @param stock the materials that leave the stockpile
     * @param lacks the first thing there isn't enough of, or ""; then nothing is taken
     * @param have  how many of that there are, wherever they are
     */
    public record Plan(Map<String, Integer> pockets, Map<String, Integer> chests, int stock, String lacks, int have) {
        public boolean paid() {
            return lacks.isEmpty();
        }
    }

    /** @param stock the materials in the stockpile that may be spent on this */
    public static Plan plan(Map<String, Integer> cost, Map<String, Integer> pockets, Map<String, Integer> chests, long stock) {
        Map<String, Integer> fromPockets = new LinkedHashMap<>(), fromChests = new LinkedHashMap<>();
        long left = stock;
        for (var e : cost.entrySet()) {
            String key = e.getKey();
            int need = e.getValue(), a = Math.min(need, pockets.getOrDefault(key, 0)), b = Math.min(need - a, chests.getOrDefault(key, 0)), rest = need - a - b;
            int each = FROM_STOCK.getOrDefault(key, 0);
            if (rest > 0 && (each == 0 || (long) rest * each > left)) return new Plan(Map.of(), Map.of(), 0, key, a + b + (each == 0 ? 0 : (int) (left / each)));
            left -= (long) rest * each;
            if (a > 0) fromPockets.put(key, a);
            if (b > 0) fromChests.put(key, b);
        }
        return new Plan(fromPockets, fromChests, (int) (stock - left), "", 0);
    }

    /** How many of one thing there are, wherever they are. */
    public static int have(String key, Map<String, Integer> pockets, Map<String, Integer> chests, long stock) {
        int each = FROM_STOCK.getOrDefault(key, 0);
        return (int) Math.min(Integer.MAX_VALUE, (long) pockets.getOrDefault(key, 0) + chests.getOrDefault(key, 0) + (each == 0 ? 0 : stock / each));
    }
}
