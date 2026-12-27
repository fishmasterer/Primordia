package dev.primordia.core.field;

import java.util.List;

/**
 * A kind of land a battlefield is made of (docs/battlefields.md), with the blocks, trees and plants of its home biome.
 * Heights are in blocks. Trees are named after the game's own configured features.
 */
public enum FieldLand {
    MEADOW("plains", 68, 1.0, "grass_block", "dirt", "stone", "coarse_dirt", "gravel", "stone_bricks", "mossy_stone_bricks",
            List.of("oak", "oak", "birch", "fancy_oak"), 0.006, List.of("short_grass", "short_grass", "short_grass", "short_grass", "short_grass", "short_grass", "short_grass", "short_grass", "dandelion", "poppy", "oxeye_daisy"), 0.3),
    FOREST("forest", 68, 1.0, "grass_block", "dirt", "stone", "podzol", "gravel", "mossy_cobblestone", "cobblestone",
            List.of("oak", "birch", "oak", "fancy_oak"), 0.11, List.of("short_grass", "fern", "short_grass", "lily_of_the_valley", "short_grass"), 0.22),
    DESERT("desert", 68, 0.9, "sand", "sandstone", "sandstone", "sand", "sand", "cut_sandstone", "sandstone",
            List.of(), 0, List.of("dead_bush"), 0.008),
    SNOW("snowy_plains", 68, 1.1, "grass_block", "dirt", "stone", "snow_block", "gravel", "cobblestone", "stone_bricks",
            List.of("spruce", "spruce", "pine"), 0.008, List.of(), 0),
    SWAMP("swamp", 65, 0.45, "grass_block", "dirt", "stone", "mud", "mud", "mossy_cobblestone", "mossy_stone_bricks",
            List.of("swamp_oak"), 0.025, List.of("short_grass", "short_grass", "short_grass", "fern", "short_grass", "blue_orchid"), 0.25),
    SAVANNA("savanna", 68, 0.9, "grass_block", "dirt", "stone", "coarse_dirt", "gravel", "mud_bricks", "packed_mud",
            List.of("acacia", "acacia", "oak"), 0.012, List.of("short_grass"), 0.4),
    BADLANDS("badlands", 68, 1.0, "red_sand", "orange_terracotta", "terracotta", "orange_terracotta", "red_sand", "cut_red_sandstone", "red_sandstone",
            List.of(), 0, List.of("dead_bush"), 0.012),
    JUNGLE("jungle", 68, 1.0, "grass_block", "dirt", "stone", "podzol", "mud", "mossy_cobblestone", "mossy_stone_bricks",
            List.of("jungle_tree", "jungle_tree", "jungle_tree_no_vine", "jungle_bush"), 0.14, List.of("fern", "short_grass", "short_grass", "fern"), 0.35),
    COAST("beach", 67, 0.8, "grass_block", "dirt", "stone", "sand", "sand", "cobblestone", "mossy_cobblestone",
            List.of("oak", "birch"), 0.006, List.of("short_grass", "short_grass", "short_grass", "short_grass", "short_grass", "oxeye_daisy"), 0.22);

    /** The game's biome it is dressed as, which gives it its sky, its grass and its rain or snow. */
    public final String biome;
    /** How high its level ground lies, and how far it rolls beside other lands. */
    final double base, roll;
    /** The ground, what is under it, its rock, what lies on it in patches, and the ground by and under water. */
    final String top, under, rock, patch, bed;
    /** What people built here is made of, and what mends it. */
    final String wall, worn;
    /** Its trees, the common ones more than once, and how many stand in the open for each spot one could stand. */
    final List<String> trees;
    final double lone;
    /** The small plants on its open ground, and the share of it they cover. */
    final List<String> cover;
    final double covered;

    FieldLand(String biome, double base, double roll, String top, String under, String rock, String patch, String bed, String wall, String worn,
              List<String> trees, double lone, List<String> cover, double covered) {
        this.biome = biome;
        this.base = base;
        this.roll = roll;
        this.top = top;
        this.under = under;
        this.rock = rock;
        this.patch = patch;
        this.bed = bed;
        this.wall = wall;
        this.worn = worn;
        this.trees = trees;
        this.lone = lone;
        this.cover = cover;
        this.covered = covered;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Dry, bare land: water greens its banks, and its high ground stands in steps. */
    boolean dry() {
        return this == DESERT || this == BADLANDS;
    }
}
