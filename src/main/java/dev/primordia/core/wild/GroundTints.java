package dev.primordia.core.wild;

import java.util.HashMap;
import java.util.Map;

/** The colour each block a generated planet's ground is made of looks from a few steps away: its texture's average. */
public final class GroundTints {
    private GroundTints() {}

    /** For a block that isn't listed: plain stone. */
    static final int PLAIN = 0x7E7E7E;

    private static final Map<String, Integer> TINTS = new HashMap<>();

    static {
        String all = """
            amethyst_block 8662BF, andesite 888889, basalt 515156, black_concrete 080A0F, black_terracotta 251710, blackstone 2A242A,
            blue_concrete 2D2F8F, blue_ice 74A8FD, blue_terracotta 4A3C5B, bone_block D2CEB3, brown_terracotta 4D3324, calcite DFE0DD, clay A1A6B3,
            coarse_dirt 77563B, cobbled_deepslate 4D4D51, crimson_nylium 831F1F, cut_sandstone DACEA0, cyan_terracotta 575B5B,
            dark_prismarine 345C4C, deepslate 575759, diorite BDBCBD, dirt 866043, dripstone_block 866C5D, granite 956756, grass_block 466F34,
            gravel 847F7F, gray_concrete 373A3E, gray_terracotta 3A2A24, green_concrete 495B24, green_terracotta 4C532A, honeycomb_block E5941E,
            light_blue_concrete 2489C7, light_blue_concrete_powder 4AB5D5, light_blue_terracotta 716D8A, light_gray_concrete 7D7D73,
            light_gray_concrete_powder 9B9B94, light_gray_terracotta 876B62, lime_concrete 5EA918, lime_concrete_powder 7DBD2A,
            lime_terracotta 687635, magenta_concrete A9309F, magenta_concrete_powder C154B9, magenta_terracotta 96586D, magma_block 8F3F20,
            moss_block 596E2D, mossy_cobblestone 6E765F, mud 3C393D, mycelium 6F6365, nether_wart_block 730302, netherrack 622626, obsidian 0F0B19,
            orange_concrete E06101, orange_terracotta A25426, packed_ice 8EB4FA, packed_mud 8E6B50, pink_concrete D6658F,
            pink_concrete_powder E599B5, pink_terracotta A24E4F, podzol 5C3F18, polished_andesite 848786, polished_blackstone 353139,
            polished_granite 9A6B59, prismarine 639C97, prismarine_bricks 63AC9E, purple_concrete 64209C, purple_concrete_powder 8438B2,
            purple_terracotta 764656, purpur_block AA7EAA, quartz_pillar EBE6DF, red_concrete 8E2121, red_concrete_powder A83633, red_sand BF6721,
            red_sandstone B5621F, red_terracotta 8F3D2F, rooted_dirt 90684D, sand DBCFA3, sandstone E0D6AA, smooth_basalt 49484E,
            smooth_quartz EDE6E0, smooth_red_sandstone B5621F, smooth_sandstone E0D6AA, snow_block F9FEFE, stone 7E7E7E, terracotta 985E44,
            tuff 6C6D67, verdant_froglight E5F4E4, warped_nylium 2B7265, warped_wart_block 177879, white_concrete CFD5D6, white_terracotta D2B2A1,
            white_wool EAECED, yellow_concrete F1AF15, yellow_terracotta BA8523
            """;
        for (String one : all.split(",")) {
            String[] w = one.strip().split(" ");
            TINTS.put("minecraft:" + w[0], Integer.parseInt(w[1], 16));
        }
    }

    public static int of(String block) {
        return TINTS.getOrDefault(block, PLAIN);
    }

    public static boolean known(String block) {
        return TINTS.containsKey(block);
    }
}
