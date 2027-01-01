package dev.primordia.core.civ.rival;

import dev.primordia.core.dwell.Dwelling;

import java.util.List;

/**
 * What the land, the sea and the caves each make, and what each can't (docs/doors.md). A city never makes what its own home can't, so
 * it is always short of it: that alone, with the usual prices of {@link CityGoods}, is why goods are worth carrying between them.
 */
public final class LayerGoods {
    private LayerGoods() {}

    private static final List<String> SEA = List.of("minecraft:cod", "minecraft:prismarine_shard", "minecraft:ink_sac"),
            CAVES = List.of("minecraft:iron_ingot", "minecraft:copper_ingot", "minecraft:coal", "minecraft:cobblestone", "minecraft:redstone", "minecraft:amethyst_shard");
    /** No tree or field grows under water, and nothing burns there. */
    private static final List<String> SEA_LACKS = List.of("minecraft:oak_log", "minecraft:spruce_log", "minecraft:wheat", "minecraft:leather", "minecraft:white_wool", "minecraft:pumpkin",
            "minecraft:glass", "minecraft:iron_ingot", "minecraft:copper_ingot", "minecraft:coal", "minecraft:amethyst_shard", "minecraft:beef", "minecraft:porkchop");
    /** No sun, and no water to speak of. */
    private static final List<String> CAVES_LACK = List.of("minecraft:oak_log", "minecraft:spruce_log", "minecraft:wheat", "minecraft:leather", "minecraft:white_wool", "minecraft:pumpkin",
            "minecraft:sugar_cane", "minecraft:cod", "minecraft:prismarine_shard", "minecraft:ink_sac", "minecraft:beef", "minecraft:porkchop");
    private static final List<String> LAND_LACKS = List.of("minecraft:prismarine_shard", "minecraft:amethyst_shard");

    /** What a city of the sea or the caves makes. On land that goes by the biome. */
    public static List<String> made(Dwelling home) {
        return switch (home) {
            case WATER -> SEA;
            case UNDERGROUND -> CAVES;
            default -> List.of();
        };
    }

    /** What nobody of this home can make. */
    public static List<String> lacks(Dwelling home) {
        return switch (home) {
            case WATER -> SEA_LACKS;
            case UNDERGROUND -> CAVES_LACK;
            default -> LAND_LACKS;
        };
    }
}
