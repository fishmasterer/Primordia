package dev.primordia.core.civ;

import dev.primordia.core.tribe.CampPlan;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static dev.primordia.core.civ.CityKit.mix;

/**
 * What the biome a city stands in gives its buildings (docs/city-look.md, "The land's style"). A look laid over a land
 * ({@link CityKit#on}) keeps its colour, lamps, wall height and special buildings. The lands are the camps' biome groups
 * ({@link CampPlan#biome}), so a camp and the city it grows into agree; plains is no land: a city there has its look's own
 * materials.
 *
 * <p>A land's name is saved with towns and cities and is part of blueprint ids ({@link TownForms}). So once a land is in
 * {@link #SHIPPED}, what it builds never changes: another way of building there is another name.
 *
 * @param foot     the walls of a ground storey
 * @param body     the walls above
 * @param roof     what the roof's stairs and slabs are made of
 * @param roofFull the roof's whole block
 * @param timber   whether timber frames show
 * @param pave     a city's streets, and its square where {@code square} says so
 * @param stone    the masonry of the Hall and the wall
 * @param footing  a Martial wall's first four courses, and {@code band} every fifth
 * @param cap      the wall's caps; null here, and for the trim, chimney and kerb, leaves the look's
 * @param towers   whether towers have a pitched roof, in {@code roof}, where the look has one
 * @param flowers  what stands in its pots, and grows where the ground bears it
 * @param earth    the open ground of verges and gardens
 */
public record Land(String name, CityKit.Mix foot, CityKit.Mix body, String roof, String roofFull, CityKit.RoofShape shape, boolean timber,
                   CityKit.Mix pave, boolean square, CityKit.Mix stone, CityKit.Mix footing, String band, String cap, String trim, String chimney,
                   String kerb, boolean towers, String leaf, String log, List<String> flowers, CityKit.Mix earth, Growth growth) {

    /** What grows and lies about: the shape of the trees, and what gardens are. */
    public enum Growth {
        /** Round trees and kitchen gardens. */ LEAFY,
        /** Palms, round pools. */ PALMS,
        /** Firs, frozen ponds and woodpiles, and snow on whatever the sky sees. */ FIRS,
        /** Mangroves on their roots and lily ponds, all on piles over the marsh ({@link LandShapes#DECK}). */ MARSH,
        /** Firs, boulders and berries, and sod on every roof. */ SOD,
        /** Flat-topped acacias, and thatch on every roof. */ THATCH,
        /** Giants over the houses, bamboo, bridges over the avenues, and roofs gone green. */ JUNGLE,
        /** Coral trees and seagrass, all of it under water ({@link LowCity}). */ REEF,
        /** Giant mushrooms and moss, under a roof of rock ({@link LowCity}). */ HOLLOW
    }

    private static final CityKit.Mix WILD_FOOTING = mix("cobbled_deepslate", 3, "mossy_cobblestone", 4, "cobblestone", 2);

    public static final List<Land> ALL = List.of(
            new Land("taiga", mix("cobblestone", 5, "mossy_cobblestone", 3, "andesite", 1), mix("spruce_wood", 5, "stripped_spruce_wood", 1),
                    "spruce", "spruce_planks", CityKit.RoofShape.GABLE, false, mix("coarse_dirt", 3, "gravel", 3, "podzol", 2, "cobblestone", 1), true,
                    mix("cobblestone", 5, "stone_bricks", 2, "mossy_cobblestone", 3), WILD_FOOTING, "chiseled_stone_bricks", "mossy_cobblestone",
                    "mossy_cobblestone", null, "mossy_cobblestone", true, "spruce_leaves", "spruce_log", List.of("fern", "short_grass", "poppy"),
                    mix("podzol", 3, "grass_block", 2, "coarse_dirt", 1), Growth.SOD),
            new Land("snow", mix("cobbled_deepslate", 3, "cobblestone", 4, "stone", 2), mix("spruce_planks", 3, "stripped_spruce_log", 2, "dark_oak_planks", 1),
                    "spruce", "spruce_planks", CityKit.RoofShape.STEEP, true, mix("snow_block", 5, "gravel", 2, "cobblestone", 2), false,
                    mix("stone_bricks", 6, "polished_andesite", 2, "andesite", 2, "packed_ice", 1), CityKit.MARTIAL_DARK, "polished_deepslate", null, null,
                    null, null, true, "spruce_leaves", "spruce_log", List.of("fern"), mix("snow_block", 9, "packed_ice", 1), Growth.FIRS),
            new Land("desert", mix("sandstone", 4, "cut_sandstone", 3, "chiseled_sandstone", 1), mix("smooth_sandstone", 5, "sandstone", 3, "cut_sandstone", 2),
                    "smooth_sandstone", "smooth_sandstone", CityKit.RoofShape.FLAT, false,
                    mix("smooth_sandstone", 6, "sandstone", 3, "cut_sandstone", 1), true, mix("sandstone", 5, "cut_sandstone", 3, "smooth_sandstone", 2),
                    mix("red_sandstone", 5, "cut_red_sandstone", 3), "chiseled_sandstone", "sandstone", "sandstone", "cut_sandstone", "cut_sandstone", false,
                    "jungle_leaves", "jungle_log", List.of("dead_bush", "cactus"), CityKit.one("sand"), Growth.PALMS),
            new Land("savanna", mix("mud_bricks", 4, "packed_mud", 3), mix("packed_mud", 5, "mud_bricks", 2, "terracotta", 1),
                    "mud_brick", "hay_block", CityKit.RoofShape.HIP, false, mix("coarse_dirt", 4, "packed_mud", 3, "dirt_path", 2, "red_sand", 1), true,
                    mix("mud_bricks", 5, "packed_mud", 3, "terracotta", 1), mix("granite", 4, "polished_granite", 2, "terracotta", 2), "terracotta",
                    "mud_brick", "mud_brick", "mud_bricks", "mud_bricks", false, "acacia_leaves", "acacia_log", List.of("dead_bush", "dandelion", "short_grass"),
                    mix("grass_block", 3, "coarse_dirt", 2), Growth.THATCH),
            new Land("swamp", mix("mangrove_planks", 4, "stripped_mangrove_log", 1), mix("bamboo_planks", 5, "bamboo_mosaic", 1),
                    "mud_brick", "mud_bricks", CityKit.RoofShape.HIP, true, mix("mangrove_planks", 5, "spruce_planks", 2), true,
                    mix("mossy_stone_bricks", 4, "mud_bricks", 4, "mossy_cobblestone", 2), mix("mud_bricks", 5, "packed_mud", 2), "mossy_stone_bricks",
                    "mud_brick", "mud_brick", "mud_bricks", "mangrove_planks", false, "mangrove_leaves", "mangrove_log",
                    List.of("blue_orchid", "fern", "red_mushroom"), mix("mud", 3, "grass_block", 3, "moss_block", 1), Growth.MARSH),
            new Land("jungle", mix("mossy_cobblestone", 4, "cobblestone", 3, "mossy_stone_bricks", 2), mix("bamboo_planks", 4, "bamboo_mosaic", 1),
                    "jungle", "jungle_planks", CityKit.RoofShape.HIP, true, mix("mossy_cobblestone", 4, "cobblestone", 2, "moss_block", 2, "podzol", 2), true,
                    mix("mossy_stone_bricks", 5, "stone_bricks", 2, "mossy_cobblestone", 3), WILD_FOOTING, "chiseled_stone_bricks", "mossy_cobblestone",
                    "mossy_cobblestone", null, "mossy_cobblestone", true, "jungle_leaves", "jungle_log", List.of("fern", "blue_orchid", "allium"),
                    mix("grass_block", 3, "podzol", 2, "moss_block", 1), Growth.JUNGLE));

    /**
     * The lands of the cities of the sea floor and the caves (docs/low-cities.md). No biome gives one: such a city names it. What stands
     * for wood, doors and plants there is {@link LowCity}'s.
     */
    public static final Land SEA = new Land("reef", mix("prismarine_bricks", 5, "prismarine", 3), mix("calcite", 5, "smooth_sandstone", 3, "bone_block[axis=y]", 1),
            "dark_prismarine", "dark_prismarine", CityKit.RoofShape.HIP, true, mix("sandstone", 4, "smooth_sandstone", 4, "prismarine", 1), true,
            mix("prismarine_bricks", 6, "prismarine", 3, "dark_prismarine", 1), mix("dark_prismarine", 4, "prismarine", 2), "sea_lantern",
            "prismarine", "prismarine_brick", "prismarine_bricks", "prismarine_bricks", true, "tube_coral_block", "bone_block",
            List.of("fire_coral", "horn_coral", "brain_coral", "seagrass"), mix("sand", 7, "gravel", 1, "sandstone", 1), Growth.REEF);
    public static final Land CAVES = new Land("hollow", mix("cobbled_deepslate", 4, "deepslate_bricks", 3, "tuff", 2), mix("calcite", 7, "polished_diorite", 2, "dripstone_block", 1),
            "mud_brick", "mud_bricks", CityKit.RoofShape.GABLE, true, mix("polished_tuff", 4, "tuff_bricks", 3, "tuff", 2), true,
            mix("deepslate_bricks", 6, "polished_deepslate", 2, "cracked_deepslate_bricks", 1), CityKit.MARTIAL_DARK, "chiseled_tuff_bricks",
            "deepslate_brick", "deepslate_brick", "cobbled_deepslate", "polished_deepslate", true, "brown_mushroom_block", "mushroom_stem",
            List.of("brown_mushroom", "red_mushroom", "fern"), mix("moss_block", 5, "tuff", 2, "coarse_dirt", 2), Growth.HOLLOW);

    /** The land of a home that isn't on dry land; null for one that is. */
    public static Land of(dev.primordia.core.dwell.Dwelling home) {
        return home == dev.primordia.core.dwell.Dwelling.WATER ? SEA : home == dev.primordia.core.dwell.Dwelling.UNDERGROUND ? CAVES : null;
    }

    /** Whether it is one of the two that aren't under the open sky. */
    public boolean low() {
        return growth == Growth.REEF || growth == Growth.HOLLOW;
    }

    /**
     * The lands towns and cities build for: all of them now. One that comes later stays out until its shapes are final;
     * nothing names it till then, so what it builds may still change.
     */
    public static final Set<String> SHIPPED = Set.of("taiga", "snow", "desert", "savanna", "swamp", "jungle");

    /** Whether its cities stand on a deck over the marsh. */
    public boolean marsh() {
        return growth == Growth.MARSH;
    }

    /** Whether something grows or lies over its roofs ({@link LandShapes#cover}). */
    boolean covered() {
        return growth == Growth.SOD || growth == Growth.THATCH || growth == Growth.JUNGLE;
    }

    /**
     * What its city walls are built of on every look, where that isn't the masonry of its Hall: a mossy foot, then stakes
     * of bark in the taiga and poles of bamboo in the jungle, with a band of logs every fifth course. Null for the masonry.
     */
    CityKit.Mix wall() {
        CityKit.Mix stakes = growth == Growth.SOD ? mix("spruce_wood", 7, "spruce_log[axis=y]", 3) : growth == Growth.JUNGLE ? CityKit.one("bamboo_block[axis=y]") : null;
        String band = growth == Growth.SOD ? "stripped_spruce_wood" : "jungle_wood";
        return stakes == null ? null : (x, y, z) -> y <= 3 ? footing.at(x, y, z) : y % 5 == 0 ? band : stakes.at(x, y, z);
    }

    /** Whether its towns have a stone wall, having no timber for a palisade. */
    public boolean stoneTown() {
        return shape == CityKit.RoofShape.FLAT;
    }

    /** The land in use with this name, if there is one: no palette or blueprint id may name one that can still change. */
    public static Optional<Land> named(String name) {
        for (Land l : ALL) if (l.name.equals(name) && SHIPPED.contains(name)) return Optional.of(l);
        for (Land l : List.of(SEA, CAVES)) if (l.name.equals(name)) return Optional.of(l);
        return Optional.empty();
    }

    /** The name of the land new towns and cities in a biome build for; "" in the plains and where the land hasn't shipped. */
    public static String at(String biomeId) {
        String name = CampPlan.biome(biomeId).name();
        return SHIPPED.contains(name) ? name : "";
    }
}
