package dev.primordia.core.galaxy;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * The ores in a generated planet's rock: iron, copper and coal or redstone on every one, and one or two of the rich
 * ones, so planets are worth telling apart. Worked out from the recipe's seed. Ground made after a change here differs
 * from ground made before it, so change it only with a reason.
 */
public final class PlanetOres {
    private PlanetOres() {}

    /**
     * @param veins how many are tried in a chunk
     * @param size  the most blocks in one
     * @param top   the highest a vein starts; the lowest is the bottom of the world
     */
    public record Ore(String block, int veins, int size, int top) {}

    public static List<Ore> of(PlanetRecipe recipe) {
        SplittableRandom r = new SplittableRandom(recipe.seed() ^ 0x1F83D9ABFB41BD6BL);
        List<Ore> out = new ArrayList<>(List.of(
                new Ore("minecraft:iron_ore", 14, 9, 90),
                new Ore("minecraft:copper_ore", 10, 10, 90),
                r.nextBoolean() ? new Ore("minecraft:coal_ore", 12, 14, 110) : new Ore("minecraft:redstone_ore", 7, 8, 20)));
        List<Ore> rich = new ArrayList<>(List.of(
                new Ore("minecraft:gold_ore", 6, 9, 40),
                new Ore("minecraft:lapis_ore", 4, 7, 50),
                new Ore("minecraft:diamond_ore", 4, 7, 0),
                new Ore("minecraft:emerald_ore", 6, 3, 80)));
        for (int n = 1 + r.nextInt(2); n > 0; n--) out.add(rich.remove(r.nextInt(rich.size())));
        return out;
    }
}
