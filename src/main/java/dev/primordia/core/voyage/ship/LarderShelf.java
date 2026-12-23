package dev.primordia.core.voyage.ship;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a ship's Larder shows on its door: how many of its slots are in use, and the foods it holds with how many of each,
 * the most first. A short list of names and counts and never the stacks themselves, so it is small to send and tells a
 * client nothing but what the door shows.
 */
public record LarderShelf(int used, int slots, List<Row> rows) {
    /** The most rows a door has room for. */
    public static final int ROWS = 4;
    /** The longest name of an item that is sent. */
    public static final int NAME = 128;

    /** One food by its item's name in the registry, and how many of it there are in all. */
    public record Row(String item, int count) {}

    public static final LarderShelf EMPTY = new LarderShelf(0, 0, List.of());

    public LarderShelf {
        slots = Math.max(0, slots);
        used = Math.max(0, Math.min(used, slots));
        rows = List.copyOf(rows.size() > ROWS ? rows.subList(0, ROWS) : rows);
    }

    /**
     * @param items each slot's item by its name in the registry, null or empty where the slot is empty
     * @param counts how many are in each slot
     */
    public static LarderShelf of(List<String> items, List<Integer> counts) {
        Map<String, Integer> all = new LinkedHashMap<>();
        int used = 0;
        for (int i = 0; i < items.size(); i++) {
            String item = items.get(i);
            int n = i < counts.size() ? counts.get(i) : 0;
            if (item == null || item.isEmpty() || item.length() > NAME || n <= 0) continue;
            used++;
            all.merge(item, n, Integer::sum);
        }
        List<Row> rows = new ArrayList<>();
        all.forEach((item, n) -> rows.add(new Row(item, n)));
        rows.sort((a, b) -> b.count() != a.count() ? Integer.compare(b.count(), a.count()) : a.item().compareTo(b.item()));
        return new LarderShelf(used, items.size(), rows);
    }

    /** How full it is, from 0 to 1. */
    public double full() {
        return slots == 0 ? 0 : (double) used / slots;
    }
}
