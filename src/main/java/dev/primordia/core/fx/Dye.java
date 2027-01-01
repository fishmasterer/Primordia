package dev.primordia.core.fx;

/** What an effect is made of. */
public enum Dye {
    MUD, EARTH, CLAY, SAND, SNOW, DUST, WATER, MAGMA, ASH,
    LEAF, RED_LEAF, STRAW, FEATHER,
    ROOT, VINE, ICE,
    STEEL, GOLD, SOUL, BLOOD, GREEN, FIRE, ENDER, WIND;

    /** The game's own blocks it is broken out of, commonest first; of what shines, from its hottest to its darkest. */
    private String[] blocks() {
        return switch (this) {
            case MUD -> new String[]{"mud", "mud", "packed_mud"};
            case EARTH -> new String[]{"dirt", "dirt", "coarse_dirt", "rooted_dirt"};
            case CLAY -> new String[]{"red_sand", "red_sand", "orange_terracotta", "terracotta"};
            case SAND -> new String[]{"sand", "sand", "sandstone_top"};
            case SNOW -> new String[]{"snow", "snow", "powder_snow"};
            case DUST -> new String[]{"stone", "cobblestone", "andesite"};
            case WATER -> new String[]{WATER_ITSELF, WATER_ITSELF, "white_concrete_powder"}; // and foam
            case MAGMA -> new String[]{"magma", "blackstone", "magma"};
            case ASH -> new String[]{"gray_concrete_powder", "basalt_side", "black_concrete_powder"};
            case LEAF -> new String[]{"azalea_leaves", "moss_block", "azalea_leaves"};
            case RED_LEAF -> new String[]{"orange_wool", "red_wool", "orange_concrete_powder"};
            case STRAW -> new String[]{"hay_block_side", "hay_block_top"};
            case FEATHER -> new String[]{"white_wool", "calcite"};
            case ROOT -> new String[]{"oak_log", "spruce_log"};
            case VINE -> new String[]{"moss_block", "jungle_log"};
            case ICE -> new String[]{"packed_ice", "blue_ice"};
            case STEEL -> new String[]{"quartz_block_top", "iron_block", "light_gray_concrete"};
            case GOLD -> new String[]{"gold_block", "ochre_froglight_side", "raw_gold_block"};
            case SOUL -> new String[]{"sea_lantern", "diamond_block", "warped_wart_block"};
            case BLOOD -> new String[]{"redstone_block", "red_concrete"};
            case GREEN -> new String[]{"lime_concrete_powder", "verdant_froglight_side", "green_concrete_powder"};
            case FIRE -> new String[]{"ochre_froglight_side", "shroomlight", "orange_wool", "red_wool"};
            case ENDER -> new String[]{"purple_concrete_powder", "obsidian", "purple_wool"};
            case WIND -> new String[]{"light_blue_wool", "white_wool", "packed_ice"};
        };
    }

    /** One of those blocks' textures. */
    String block(int which) {
        String[] all = blocks();
        return "block/" + all[Math.floorMod(which * 0x9E3779B1 >>> 16, all.length)];
    }

    /** The first of them, and the {@code n}th after it. */
    String tone(int n) { return "block/" + blocks()[Math.min(n, blocks().length - 1)]; }

    /** How many frames that move a block's texture has, one under the other. */
    static int frames(String block) { return switch (block) { case "block/magma" -> 3; case "block/sea_lantern" -> 5; case "block/" + WATER_ITSELF, "minecraft:block/" + WATER_ITSELF -> 32; default -> 1; }; }

    /** The game's own picture of water. It is grey, and whoever draws it gives it the colour the water has there ({@link #isWater}). */
    public static final String WATER_ITSELF = "water_still";

    /** Whether a texture is that one. */
    public static boolean isWater(String block) { return block.endsWith("block/" + WATER_ITSELF); }

    /** It lies over the ground, so that it is this and not the ground that is lifted. */
    boolean covers() { return this == WATER || this == SNOW || this == MAGMA; }

    /** It gives light of its own. */
    public boolean bright() { return this == GOLD || this == SOUL || this == GREEN || this == FIRE || this == MAGMA || this == ENDER || this == WIND; }
}
