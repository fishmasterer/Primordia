package dev.primordia.core.tidepool;

import dev.primordia.core.progress.Diet;

/**
 * What a Spawnling has eaten. The mix decides the diet it crawls onto land with: mostly plants makes a herbivore,
 * mostly meat a carnivore, a real mix an omnivore.
 */
public record FoodLog(int plant, int meat) {
    public static final FoodLog EMPTY = new FoodLog(0, 0);
    /** A share of meat at or above this makes a carnivore; at or below {@code 1 - MOSTLY} a herbivore. */
    public static final double MOSTLY = 0.65;

    public FoodLog {
        plant = Math.max(0, plant);
        meat = Math.max(0, meat);
    }

    public FoodLog eat(boolean isMeat) {
        return isMeat ? new FoodLog(plant, meat + 1) : new FoodLog(plant + 1, meat);
    }

    public int total() {
        return plant + meat;
    }

    /** The diet this log points to. Nothing eaten yet counts as a mix. */
    public Diet diet() {
        if (total() == 0) return Diet.OMNIVORE;
        double meatShare = meat / (double) total();
        if (meatShare >= MOSTLY) return Diet.CARNIVORE;
        if (meatShare <= 1 - MOSTLY) return Diet.HERBIVORE;
        return Diet.OMNIVORE;
    }
}
