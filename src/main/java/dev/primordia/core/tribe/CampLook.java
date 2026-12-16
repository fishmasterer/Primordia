package dev.primordia.core.tribe;

import java.util.List;
import java.util.Locale;

/**
 * How a rival tribe's camp looks: building materials from its biome (sandstone in deserts, spruce and snow in the
 * cold, mangrove and mud in swamps...) and a highlight colour of its own on banners, wool, carpets and Totem paint
 * (0.20 playtest: "do the tribes all look different?"). The camp blueprint is written in a forest camp's blocks;
 * {@link #remap} swaps them.
 */
public final class CampLook {
    private CampLook() {}

    /**
     * One biome's materials.
     *
     * @param wood   the wood for fences, seats and the like ("spruce")
     * @param ground the camp's floor
     * @param path   its paths
     * @param floor  hut floors
     * @param wall   hut walls
     * @param corner hut corner posts
     * @param roof   hut roofs
     */
    public record Style(String name, String wood, String ground, String path, String floor, String wall, String corner, String roof) {}

    public static final Style FOREST = new Style("forest", "spruce", "minecraft:coarse_dirt", "minecraft:dirt_path", "minecraft:spruce_planks",
            "minecraft:stripped_spruce_log", "minecraft:spruce_log", "minecraft:hay_block");
    public static final Style PLAINS = new Style("plains", "oak", "minecraft:coarse_dirt", "minecraft:dirt_path", "minecraft:oak_planks",
            "minecraft:stripped_oak_log", "minecraft:oak_log", "minecraft:hay_block");
    public static final Style BIRCH = new Style("birch", "birch", "minecraft:coarse_dirt", "minecraft:dirt_path", "minecraft:birch_planks",
            "minecraft:stripped_birch_log", "minecraft:birch_log", "minecraft:hay_block");
    public static final Style DARK = new Style("dark forest", "dark_oak", "minecraft:podzol", "minecraft:dirt_path", "minecraft:dark_oak_planks",
            "minecraft:stripped_dark_oak_log", "minecraft:dark_oak_log", "minecraft:moss_block");
    public static final Style SNOW = new Style("snow", "spruce", "minecraft:snow_block", "minecraft:gravel", "minecraft:spruce_planks",
            "minecraft:spruce_log", "minecraft:stripped_spruce_log", "minecraft:snow_block");
    public static final Style DESERT = new Style("desert", "birch", "minecraft:sand", "minecraft:smooth_sandstone", "minecraft:cut_sandstone",
            "minecraft:sandstone", "minecraft:chiseled_sandstone", "minecraft:smooth_sandstone");
    public static final Style BADLANDS = new Style("badlands", "acacia", "minecraft:red_sand", "minecraft:terracotta", "minecraft:cut_red_sandstone",
            "minecraft:red_sandstone", "minecraft:chiseled_red_sandstone", "minecraft:orange_terracotta");
    public static final Style SAVANNA = new Style("savanna", "acacia", "minecraft:coarse_dirt", "minecraft:dirt_path", "minecraft:acacia_planks",
            "minecraft:stripped_acacia_log", "minecraft:acacia_log", "minecraft:hay_block");
    public static final Style SWAMP = new Style("swamp", "mangrove", "minecraft:mud", "minecraft:packed_mud", "minecraft:mangrove_planks",
            "minecraft:stripped_mangrove_log", "minecraft:mangrove_log", "minecraft:moss_block");
    public static final Style JUNGLE = new Style("jungle", "jungle", "minecraft:podzol", "minecraft:dirt_path", "minecraft:bamboo_planks",
            "minecraft:bamboo_block", "minecraft:jungle_log", "minecraft:jungle_leaves[persistent=true]");
    public static final Style CHERRY = new Style("cherry", "cherry", "minecraft:coarse_dirt", "minecraft:dirt_path", "minecraft:cherry_planks",
            "minecraft:stripped_cherry_log", "minecraft:cherry_log", "minecraft:cherry_leaves[persistent=true]");
    public static final Style MUSHROOM = new Style("mushroom", "oak", "minecraft:mycelium", "minecraft:dirt_path", "minecraft:oak_planks",
            "minecraft:mushroom_stem", "minecraft:mushroom_stem", "minecraft:red_mushroom_block");

    /** Every style, for previews and tests. */
    public static final List<Style> ALL = List.of(FOREST, PLAINS, BIRCH, DARK, SNOW, DESERT, BADLANDS, SAVANNA, SWAMP, JUNGLE, CHERRY, MUSHROOM);

    /** The style for a biome id ("minecraft:snowy_taiga"); unknown biomes build like a forest camp. */
    public static Style style(String biomeId) {
        String b = biomeId == null ? "" : biomeId.toLowerCase(Locale.ROOT);
        int colon = b.indexOf(':');
        if (colon >= 0) b = b.substring(colon + 1);
        if (b.contains("mushroom")) return MUSHROOM;
        if (b.contains("snow") || b.contains("frozen") || b.contains("ice") || b.contains("grove") && !b.contains("mangrove")
                || b.contains("jagged") || b.contains("peaks")) return SNOW;
        if (b.contains("badlands") || b.contains("mesa")) return BADLANDS;
        if (b.contains("desert") || b.contains("beach") || b.contains("dune")) return DESERT;
        if (b.contains("swamp") || b.contains("mangrove") || b.contains("bog") || b.contains("marsh")) return SWAMP;
        if (b.contains("jungle") || b.contains("bamboo")) return JUNGLE;
        if (b.contains("savanna")) return SAVANNA;
        if (b.contains("cherry")) return CHERRY;
        if (b.contains("dark_forest") || b.contains("roofed")) return DARK;
        if (b.contains("birch")) return BIRCH;
        if (b.contains("plains") || b.contains("meadow") || b.contains("sunflower")) return PLAINS;
        return FOREST;
    }

    /** Highlight colours, as Minecraft dye names; one per rival, never two alike among a tribe's first eight. */
    public static final List<String> DYES = List.of("red", "blue", "yellow", "purple", "lime", "orange", "cyan", "magenta");

    /** The dye of a tribe's {@code index}th rival, the run started at {@code offset} so worlds differ. */
    public static String dye(int offset, int index) {
        return DYES.get(Math.floorMod(offset + index, DYES.size()));
    }

    /** Minecraft's dye id (0 white ... 15 black) for a dye name. */
    public static int dyeId(String dye) {
        return switch (dye) {
            case "white" -> 0; case "orange" -> 1; case "magenta" -> 2; case "light_blue" -> 3; case "yellow" -> 4;
            case "lime" -> 5; case "pink" -> 6; case "gray" -> 7; case "light_gray" -> 8; case "cyan" -> 9;
            case "purple" -> 10; case "blue" -> 11; case "brown" -> 12; case "green" -> 13; case "red" -> 14;
            default -> 15;
        };
    }

    /**
     * The block to place for one of the forest camp's blocks: its biome's material, or the tribe's colour for the
     * placeholders (white wool and banners, brown carpet). Block states carry over where the new block has them.
     */
    public static String remap(String block, Style s, String dye) {
        int bracket = block.indexOf('[');
        String id = bracket < 0 ? block : block.substring(0, bracket);
        String states = bracket < 0 ? "" : block.substring(bracket);
        String to = switch (id) {
            case "minecraft:coarse_dirt" -> s.ground();
            case "minecraft:dirt_path" -> s.path();
            case "minecraft:spruce_planks" -> s.floor();
            case "minecraft:stripped_spruce_log" -> s.wall();
            case "minecraft:spruce_log" -> states.contains("axis=y") ? s.corner() : "minecraft:" + s.wood() + "_log";
            case "minecraft:spruce_fence" -> "minecraft:" + s.wood() + "_fence";
            case "minecraft:hay_block" -> states.contains("axis=y") ? s.roof() : id; // a lying bale is a bed
            case "minecraft:brown_carpet" -> "minecraft:" + dye + "_carpet";
            case "minecraft:white_wool" -> "minecraft:" + dye + "_wool";
            case "minecraft:white_banner" -> "minecraft:" + dye + "_banner";
            default -> id;
        };
        if (to.contains("[")) return to;
        return keepsStates(id, to) ? to + states : to;
    }

    /** Whether the new block has the old one's states: logs keep their axis, banners their rotation. */
    static boolean keepsStates(String from, String to) {
        if (to.equals(from)) return true;
        if (to.endsWith("_banner")) return true;
        boolean axisFrom = from.endsWith("_log") || from.equals("minecraft:hay_block");
        boolean axisTo = to.endsWith("_log") || to.equals("minecraft:bamboo_block") || to.equals("minecraft:hay_block");
        return axisFrom && axisTo;
    }
}
