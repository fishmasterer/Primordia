package dev.primordia.core.civ.war;

import java.util.Map;

/** What a beaten army leaves behind (docs/loot.md). Pure. */
public final class LootRules {
    private LootRules() {}

    /** The share of the recruit prices of those who fell that is found on them. */
    public static final double MONEY = 0.2;
    /** The food each of them had left: a day's. */
    public static final int FOOD = dev.primordia.core.tribe.TribeRules.UPKEEP_PER_MEMBER;

    /** Of the good their city is known for, how many each had along. */
    public static final double GOODS = 0.5;

    /** What is found on the fallen, by how many of each tier there are, before the money scale. */
    public static double money(Map<Integer, Integer> fallen) {
        double all = 0;
        for (var e : fallen.entrySet()) all += SquadTuning.now().price(e.getKey()) * e.getValue();
        return all * MONEY;
    }

    public static int food(int fallen) {
        return Math.max(0, fallen) * FOOD;
    }

    public static int goods(int fallen) {
        return (int) Math.round(Math.max(0, fallen) * GOODS);
    }
}
