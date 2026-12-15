package dev.primordia.core.work;

import java.util.List;

/**
 * Where a builder takes its materials from: chests at the site today, a group's stockpile later. Item ids are
 * "namespace:path". Kept free of game classes so the builder rules can be tested on a plain JVM.
 */
public interface MaterialStore {
    /** How many of the item are on hand. */
    int count(String itemId);

    /** Takes up to {@code n} of the item and returns how many were taken. */
    int take(String itemId, int n);

    /** Unlimited materials: creative players, wild tribe camps, op commands. */
    MaterialStore FREE = new MaterialStore() {
        @Override public int count(String itemId) { return Integer.MAX_VALUE; }
        @Override public int take(String itemId, int n) { return n; }
    };

    /** Tries each store in order: the first ones are used up first. */
    static MaterialStore chain(List<MaterialStore> stores) {
        return new MaterialStore() {
            @Override
            public int count(String itemId) {
                long sum = 0;
                for (MaterialStore s : stores) sum += s.count(itemId);
                return (int) Math.min(Integer.MAX_VALUE, sum);
            }

            @Override
            public int take(String itemId, int n) {
                int got = 0;
                for (MaterialStore s : stores) {
                    if (got >= n) break;
                    got += s.take(itemId, n - got);
                }
                return got;
            }
        };
    }
}
