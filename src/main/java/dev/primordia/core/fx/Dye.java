package dev.primordia.core.fx;

import java.util.Locale;

/** What an effect is made of. Sheets that come in several colours are drawn once for each ({@code tools/art/make_apex_fx.py}). */
public enum Dye {
    MUD, EARTH, CLAY, SAND, SNOW, DUST, WATER, MAGMA, ASH,
    LEAF, RED_LEAF, STRAW, FEATHER,
    ROOT, VINE, ICE,
    STEEL, GOLD, SOUL, BLOOD, GREEN, FIRE;

    static final Dye[] GROUND = {MUD, EARTH, CLAY, SAND, SNOW, DUST, WATER, MAGMA, ASH}, LEAVES = {LEAF, RED_LEAF, STRAW, FEATHER}, WOOD = {ROOT, VINE, ICE},
            LIGHT = {STEEL, GOLD, SOUL, BLOOD, GREEN, FIRE};

    final String file = "_" + name().toLowerCase(Locale.ROOT);

    /** The game's own blocks it is broken out of, commonest first. */
    private String[] blocks() {
        return switch (this) {
            case MUD -> new String[]{"mud", "mud", "packed_mud"};
            case EARTH, ROOT -> new String[]{"dirt", "dirt", "coarse_dirt", "rooted_dirt"};
            case CLAY -> new String[]{"red_sand", "red_sand", "orange_terracotta", "terracotta"};
            case SAND, STRAW -> new String[]{"sand", "sand", "sandstone_top"};
            case SNOW, FEATHER -> new String[]{"snow", "snow", "powder_snow"};
            case DUST -> new String[]{"stone", "cobblestone", "andesite"};
            case WATER -> new String[]{"blue_ice", "packed_ice", "light_blue_concrete_powder"};
            case MAGMA, FIRE -> new String[]{"magma", "blackstone", "magma"};
            case ASH -> new String[]{"gray_concrete_powder", "basalt_side", "black_concrete_powder"};
            case LEAF, VINE, GREEN -> new String[]{"moss_block", "green_concrete_powder"};
            case RED_LEAF -> new String[]{"orange_concrete_powder", "red_concrete_powder"};
            case ICE -> new String[]{"packed_ice", "blue_ice"};
            case STEEL -> new String[]{"quartz_block_top", "iron_block", "light_gray_concrete"};
            case GOLD -> new String[]{"gold_block", "yellow_concrete"};
            case SOUL -> new String[]{"diamond_block", "cyan_concrete"};
            case BLOOD -> new String[]{"redstone_block", "red_concrete"};
        };
    }

    /** One of those blocks' textures. */
    String block(int which) {
        String[] all = blocks();
        return "block/" + all[Math.floorMod(which * 0x9E3779B1 >>> 16, all.length)];
    }

    /** The first of them, and the {@code n}th after it. */
    String tone(int n) { return "block/" + blocks()[Math.min(n, blocks().length - 1)]; }

    /** It gives light of its own. */
    public boolean bright() { return this == GOLD || this == SOUL || this == GREEN || this == FIRE || this == MAGMA; }
}
