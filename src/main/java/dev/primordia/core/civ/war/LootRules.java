package dev.primordia.core.civ.war;

import java.util.Map;

/** What a beaten army leaves behind (docs/loot.md). Pure. */
public final class LootRules {
    private LootRules() {}

    /** The share of the recruit prices of those who fell that is found on them. */
    public static final double MONEY = 0.2;
    /** The food each of them had left. */
    public static final int FOOD = 2;

    /** What is found on the fallen, by how many of each tier there are, before the money scale. */
    public static double money(Map<Integer, Integer> fallen) {
        double all = 0;
        for (var e : fallen.entrySet()) all += SquadTuning.now().price(e.getKey()) * e.getValue();
        return all * MONEY;
    }

    public static int food(int fallen) {
        return Math.max(0, fallen) * FOOD;
    }
}
