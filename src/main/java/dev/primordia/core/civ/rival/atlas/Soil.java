package dev.primordia.core.civ.rival.atlas;

import dev.primordia.core.civ.rival.AtlasLand;

/** What each kind of land is made of: its top, its side and what lies under that, and the colour of its top. */
record Soil(Skin top, Skin side, Skin under, double[] tint) {
    private static final double[] WHITE = {1, 1, 1};

    static Soil of(AtlasLand.Kind k) {
        return switch (k) {
            case MEADOW -> grass(0.56, 0.78, 0.36);
            case FOREST -> grass(0.50, 0.75, 0.33);
            case CONIFER -> grass(0.50, 0.73, 0.45);
            case JUNGLE -> grass(0.42, 0.80, 0.26);
            case SWAMP -> grass(0.46, 0.53, 0.29);
            case SAVANNA -> grass(0.76, 0.73, 0.33);
            case SAND, WATER, DEEP -> new Soil(Skin.SAND, Skin.SAND, Skin.SAND, WHITE);
            case DESERT -> new Soil(Skin.SAND, Skin.SAND, Skin.SANDSTONE, WHITE);
            case BADLANDS -> new Soil(Skin.RED_SAND, Skin.RED_SAND, Skin.RED_CLAY, WHITE);
            case SNOW -> new Soil(Skin.SNOW, Skin.SNOW_SIDE, Skin.DIRT, new double[]{0.82, 0.87, 0.95});
            case ROCK -> new Soil(Skin.STONE, Skin.STONE, Skin.STONE, new double[]{0.84, 0.87, 0.92});
        };
    }

    private static Soil grass(double r, double g, double b) {
        return new Soil(Skin.GRASS, Skin.GRASS_SIDE, Skin.DIRT, new double[]{r, g, b});
    }
}
