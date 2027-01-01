package dev.primordia.core.wild;

import dev.primordia.core.genome.Paint;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The kind of country a home-world biome is, which says what its wild species tend to be: which kinds of animal
 * (mammal, reptile, bird, amphibian, insect) are likely there, and the coats they wear. Snow has pale furred mammals
 * and birds and nothing cold-blooded, a desert sandy reptiles and insects, a swamp muddy amphibians.
 *
 * <p>It weights the draw and never fixes it: every species is still generated from the world's seed, a biome's
 * species still take different body plans, and each has one of several coats, a shade its own. Worlds begun before
 * lands (see {@code WildLooks}) pass none, and keep the species they had.
 */
public enum Land {
    /** Plains, savanna and meadow: tawny grazers and runners, mammals and birds. */
    GRASS(0.2, new double[]{4, 1, 3, 0, 1}, new int[][]{{0xC29A5B, 0xF3E7C8, 0x5E3A1E}, {0x9C7A4A, 0xEBDDB8, 0x2E2218}, {0xD9B66A, 0xF6EDCF, 0x7A4A22},
            {0xB5693A, 0xF1DDB8, 0xF4EEDF}, {0x8C8A5A, 0xE6E0B8, 0x3E3A22}, {0xE2D3A8, 0xF7F1DE, 0x2B2622}}),
    /** Forest and taiga: bark, chestnut and moss; mammals and birds, some insects. */
    FOREST(0.3, new double[]{3, 1, 3, 1, 2}, new int[][]{{0x7A5234, 0xE8D6B0, 0x3A2416}, {0x5A4630, 0xCDB894, 0xF4EEDF}, {0x55683A, 0xDAD9A8, 0x2E3420},
            {0x8A4B2E, 0xEAD9B8, 0x2B2622}, {0x6E6A66, 0xDCD6CC, 0x2E2B2A}, {0xA3542A, 0xF1DDB8, 0xF4EEDF}}),
    /** Dark forest: near-black, deep green and plum; more insects, fewer birds. */
    DARK(0.3, new double[]{3, 1, 1, 1, 3}, new int[][]{{0x2E2A2C, 0x8E8478, 0xC9B13A}, {0x3B302A, 0xB89F84, 0x17120F}, {0x2C3A2E, 0x8E9A78, 0x141C16},
            {0x463A4E, 0xB4A8B8, 0x1C1620}, {0x4A4A4E, 0xC4C0B8, 0x8A2A1E}, {0x52382A, 0xC0A078, 0x1E1410}}),
    /** Desert and badlands: sand, ochre and rust; reptiles and insects, no amphibians. */
    DESERT(0.4, new double[]{1, 5, 1, 0, 3}, new int[][]{{0xD6BE88, 0xF5ECCF, 0x7A5A3A}, {0xC79A52, 0xF2E3BC, 0x5E3A1E}, {0xB9744A, 0xF0D6AE, 0x3A2416},
            {0xE4D8BC, 0xF8F3E4, 0x8A6A44}, {0xA8884E, 0xEADBB0, 0x2E2218}, {0xC4583A, 0xF1CFA0, 0x2B2622}}),
    /** Jungle: every kind, in strong greens with one bright marking. */
    JUNGLE(0.35, new double[]{1, 3, 3, 3, 3}, new int[][]{{0x3E8A3A, 0xE6E3A0, 0xE8A030}, {0x2F7A6A, 0xD8E6C0, 0xE8503A}, {0x6FA32E, 0xF0EAA8, 0x2A2A24},
            {0x2B5A3A, 0xB8D08A, 0x3AB8E0}, {0xC8962A, 0xF4E6B0, 0x2A2420}, {0x7A3A8A, 0xE0C8E0, 0xF0C83A}}),
    /** Snow and ice: white, cream, slate and winter brown; furred mammals and birds only. */
    SNOW(0.15, new double[]{5, 0, 3, 0, 0}, new int[][]{{0xECEEF0, 0xFFFFFF, 0x2E2B2A}, {0xE6DDC8, 0xF8F4EA, 0x7A5A3A}, {0x8C96A0, 0xE8ECF0, 0x2E3640},
            {0xB8A68C, 0xF4EEE0, 0x4A3424}, {0xD4D8DC, 0xF4F5F6, 0x5A6470}, {0x6E7884, 0xDCE2E8, 0xF4F5F6}}),
    /** Swamp and mangrove: mud, olive and black with yellow; amphibians, reptiles and insects. */
    SWAMP(0.35, new double[]{1, 3, 1, 5, 3}, new int[][]{{0x55602E, 0xC8C88A, 0x2A2A1E}, {0x3E4A32, 0xA8B080, 0xE8C83A}, {0x4E4232, 0xB0A078, 0x1E1A14},
            {0x2B2A28, 0xE0A22E, 0xE87A1E}, {0x6A7A3A, 0xD8D8A0, 0x3E4424}, {0x3A5048, 0xB8C8B0, 0x8A2A1E}}),
    /** Beach and river bank: pale sand, shell pink and sea grey; birds, insects and amphibians. */
    SHORE(0.5, new double[]{1, 2, 3, 2, 3}, new int[][]{{0xE0CFA8, 0xF8F2E0, 0x8A6A44}, {0xD8A890, 0xF6E4D8, 0x7A3A2A}, {0xC8CCD0, 0xF4F5F6, 0x2E3640},
            {0x7A9AA8, 0xE4ECEC, 0xE87A1E}, {0xB8A078, 0xF0E6C8, 0x3A2416}, {0xE8E4DC, 0xFFFFFF, 0xB23A2A}}),
    /** Hills and mountains: slate, stone and brown; sturdy mammals and birds. */
    HILLS(0.2, new double[]{4, 1, 3, 0, 1}, new int[][]{{0x7C7F84, 0xDCDCD8, 0x2E2B2A}, {0x8A7A66, 0xE0D4C0, 0x3A2A1E}, {0x5E6670, 0xC8CED4, 0xF4F5F6},
            {0xA89A84, 0xEEE6D6, 0x4A3A2A}, {0x6A5A4A, 0xC8B8A0, 0x1E1814}, {0xB8B4AC, 0xF0EEE8, 0x4A5560}});

    /** The kinds of animal, in the order of a land's weights. */
    public static final List<String> KINDS = List.of("mammal", "reptile", "bird", "amphibian", "insect");

    private final double small;
    private final double[] kinds;
    private final int[][] coats;

    Land(double small, double[] kinds, int[][] coats) {
        this.small = small;
        this.kinds = kinds;
        this.coats = coats;
    }

    /** How likely a kind of animal is here, against the others: 0 is never, where there is a choice. */
    public double likes(String kind) {
        int i = KINDS.indexOf(kind);
        return i < 0 ? 0 : kinds[i];
    }

    /** How well a body plan suits this land: the better liked of the kinds its sculpted bodies are. */
    public double likes(BodyPlan plan) { return likes(plan, WildPool.FIRST); }

    /** The same, by the bodies the plan has in a world whose species are drawn from {@code era}. */
    public double likes(BodyPlan plan, WildPool era) {
        double best = 0;
        for (String kit : WildDesigns.kitsOf(plan, era)) best = Math.max(best, likes(WildDesigns.kindOf(kit)));
        return best;
    }

    /** The share of a land's species that are small ones: many on a shore or in a desert, few in the snow. None is bigger than before lands. */
    public double small() { return small; }

    /** How many coats a land has. */
    public int coats() { return coats.length; }

    /**
     * One of the land's coats, a shade lighter or darker by {@code shade} (0 to 1), so two species that drew the same
     * coat still differ. The markings keep their colour.
     */
    public Paint coat(int pick, double shade, String pattern) {
        int[] c = coats[Math.floorMod(pick, coats.length)];
        float by = (float) (shade - 0.5) * 0.16f;
        return new Paint(shaded(c[0], by), shaded(c[1], by / 2), c[2], pattern);
    }

    private static int shaded(int rgb, float by) {
        float[] h = Climate.rgbToHsb(rgb);
        return WildDesigns.hsb(h[0], h[1], Math.max(0.05f, Math.min(1f, h[2] + by)));
    }

    /**
     * The land of an overworld biome, by its id and tags, or none for the sea, caves and anything unknown, whose species
     * are made as before. Snow comes first: a snowy taiga is snow before it is forest.
     */
    public static Optional<Land> of(String biomeId, Predicate<String> hasTag) {
        if (hasTag.test("minecraft:is_ocean") || hasTag.test("minecraft:is_deep_ocean")) return Optional.empty();
        if (hasTag.test("c:is_snowy") || SNOWY.contains(biomeId)) return Optional.of(SNOW);
        if (hasTag.test("c:is_desert") || hasTag.test("minecraft:is_badlands") || biomeId.equals("minecraft:desert")) return Optional.of(DESERT);
        if (hasTag.test("minecraft:is_jungle")) return Optional.of(JUNGLE);
        if (hasTag.test("c:is_swamp") || biomeId.equals("minecraft:swamp") || biomeId.equals("minecraft:mangrove_swamp")) return Optional.of(SWAMP);
        if (biomeId.equals("minecraft:dark_forest")) return Optional.of(DARK);
        if (hasTag.test("minecraft:is_beach") || hasTag.test("minecraft:is_river")) return Optional.of(SHORE);
        if (hasTag.test("minecraft:is_forest") || hasTag.test("minecraft:is_taiga")) return Optional.of(FOREST);
        if (hasTag.test("minecraft:is_hill") || hasTag.test("minecraft:is_mountain") || hasTag.test("c:is_windswept")) return Optional.of(HILLS);
        if (hasTag.test("minecraft:is_savanna") || hasTag.test("c:is_plains") || GRASSY.contains(biomeId)) return Optional.of(GRASS);
        return Optional.empty();
    }

    private static final java.util.Set<String> SNOWY = java.util.Set.of("minecraft:snowy_plains", "minecraft:ice_spikes", "minecraft:snowy_taiga",
            "minecraft:snowy_slopes", "minecraft:grove", "minecraft:frozen_peaks", "minecraft:jagged_peaks", "minecraft:snowy_beach", "minecraft:frozen_river");
    private static final java.util.Set<String> GRASSY = java.util.Set.of("minecraft:plains", "minecraft:sunflower_plains", "minecraft:meadow");
}
