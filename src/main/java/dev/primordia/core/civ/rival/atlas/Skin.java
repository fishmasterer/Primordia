package dev.primordia.core.civ.rival.atlas;

/** The block pictures the Atlas is built of. {@code turns}: its top is turned any way, so that no pattern shows. */
public enum Skin {
    GRASS("grass_block_top", true), GRASS_SIDE("grass_block_side"), DIRT("dirt", true), STONE("stone", true), SNOW("snow"), SNOW_SIDE("grass_block_snow"),
    SAND("sand", true), RED_SAND("red_sand", true), SANDSTONE("sandstone_top"), RED_CLAY("terracotta"), MUD("mud", true), COBBLE("cobblestone"),
    PATH("dirt_path_top"), WATER("water_still"), PLANKS("spruce_planks"), OAK_PLANKS("oak_planks"), DARK_PLANKS("dark_oak_planks"),
    SPRUCE_LOG("spruce_log"), OAK_LOG("oak_log"), BARE_LOG("stripped_oak_log"), OAK_LEAVES("oak_leaves"), SPRUCE_LEAVES("spruce_leaves"),
    CACTUS("cactus_side"), PLASTER("white_terracotta"), BRICKS("bricks"), WOOL("white_wool"), BROWN_WOOL("brown_wool"), STONE_BRICKS("stone_bricks"),
    BARREL("barrel_side"), HAY("hay_block_side"), FARMLAND("farmland"), BONE("bone_block_side"), MOSS("mossy_cobblestone"), ORE("iron_ore");

    /** Its picture under {@code minecraft:block/}. */
    public final String picture;
    public final boolean turns;

    Skin(String picture) { this(picture, false); }

    Skin(String picture, boolean turns) {
        this.picture = picture;
        this.turns = turns;
    }
}
