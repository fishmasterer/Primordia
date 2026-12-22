package dev.primordia.core.voyage;

import java.util.List;
import java.util.Map;

/**
 * What a planet's ground and air become at each level, by the kind of world it is. What lies where follows from the
 * planet's seed and the spot alone, so the same planet always turns the same way, and turns back the same. Pure.
 */
public enum TerraLook {
    /** Airless moons and dead worlds. */
    DUST(look("windswept_hills", "coarse_dirt", 70, "gravel", "", 0),
            look("plains", "grass_block", 80, "coarse_dirt", "short_grass", 18),
            look("flower_forest", "grass_block", 98, "moss_block", "short_grass", 34),
            look("windswept_forest", "coarse_dirt", 60, "rooted_dirt", "", 0),
            look("forest", "grass_block", 70, "moss_block", "fern", 18),
            look("old_growth_birch_forest", "grass_block", 74, "moss_block", "fern", 36),
            look("windswept_gravelly_hills", "coarse_dirt", 78, "gravel", "", 0),
            look("meadow", "grass_block", 74, "podzol", "short_grass", 10),
            look("cherry_grove", "grass_block", 88, "podzol", "short_grass", 24)),
    /** Hot worlds. */
    HOT(look("savanna_plateau", "coarse_dirt", 60, "red_sand", "dead_bush", 1),
            look("savanna", "grass_block", 75, "coarse_dirt", "short_grass", 22),
            look("sparse_jungle", "grass_block", 98, "podzol", "short_grass", 36),
            look("windswept_savanna", "coarse_dirt", 65, "packed_mud", "dead_bush", 2),
            look("savanna_plateau", "grass_block", 66, "podzol", "fern", 14),
            look("jungle", "grass_block", 74, "moss_block", "fern", 40),
            look("desert", "coarse_dirt", 72, "red_sand", "dead_bush", 1),
            look("plains", "grass_block", 70, "coarse_dirt", "short_grass", 14),
            look("sunflower_plains", "grass_block", 88, "coarse_dirt", "short_grass", 46)),
    /** Cold worlds. */
    COLD(look("windswept_gravelly_hills", "coarse_dirt", 60, "gravel", "", 0),
            look("taiga", "grass_block", 70, "podzol", "fern", 18),
            look("meadow", "grass_block", 98, "moss_block", "short_grass", 34),
            look("old_growth_pine_taiga", "coarse_dirt", 60, "podzol", "", 0),
            look("old_growth_spruce_taiga", "grass_block", 62, "podzol", "fern", 24),
            look("forest", "grass_block", 74, "podzol", "fern", 40),
            look("stony_shore", "coarse_dirt", 70, "rooted_dirt", "", 0),
            look("plains", "grass_block", 76, "gravel", "short_grass", 14),
            look("cherry_grove", "grass_block", 88, "moss_block", "short_grass", 26)),
    /** Worlds with a sky too heavy, and worlds overgrown. */
    LUSH(look("stony_shore", "coarse_dirt", 60, "mud", "", 0),
            look("forest", "grass_block", 80, "podzol", "fern", 20),
            look("flower_forest", "grass_block", 98, "moss_block", "short_grass", 34),
            look("mangrove_swamp", "coarse_dirt", 60, "mud", "", 0),
            look("dark_forest", "grass_block", 64, "moss_block", "fern", 24),
            look("jungle", "grass_block", 72, "moss_block", "fern", 42),
            look("beach", "coarse_dirt", 72, "rooted_dirt", "", 0),
            look("birch_forest", "grass_block", 76, "podzol", "short_grass", 16),
            look("cherry_grove", "grass_block", 88, "podzol", "short_grass", 28));

    /**
     * @param biome      its air
     * @param ground     the usual ground
     * @param share      out of 100, how much of it
     * @param rest       the rest of the ground
     * @param cover      what grows by itself on the ground, or ""
     * @param coverShare out of 100, how often
     */
    public record Look(String biome, String ground, int share, String rest, String cover, int coverShare) {
        public String groundAt(int roll) {
            return roll < share ? ground : rest;
        }

        /** What grows here by itself, or "". */
        public String coverAt(int roll) {
            return roll < coverShare ? cover : "";
        }
    }

    private static Look look(String biome, String ground, int share, String rest, String cover, int coverShare) {
        return new Look("minecraft:" + biome, "minecraft:" + ground, share, "minecraft:" + rest, cover.isEmpty() ? "" : "minecraft:" + cover, coverShare);
    }

    private final List<Look> levels;

    TerraLook(Look... levels) {
        this.levels = List.of(levels);
    }

    /** The look of a level from 1 to 3. */
    public Look at(int level) {
        return at(level, 0);
    }

    /**
     * The look of a level in one region of a generated planet (0 is the planet's own ground), so a living planet still
     * has different parts. Only grass, ferns and dead bushes grow by themselves: a flower would fill a place in the
     * food web that is a colony's to fill.
     */
    public Look at(int level, int region) {
        return levels.get(Math.max(0, Math.min(2, region)) * 3 + Math.max(1, Math.min(3, level)) - 1);
    }

    /** Every air this look has at a level and below, each once, the lowest level's first: a new level adds to the end. */
    public List<String> allowed(int level) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        for (int l = 1; l <= Math.min(3, level); l++) for (int region = 0; region <= 2; region++) out.add(at(l, region).biome());
        return List.copyOf(out);
    }

    /** What a generated planet turns into, by what kind of world it is; empty for a kind that has no say. */
    public static java.util.Optional<TerraLook> ofKind(String kind) {
        return java.util.Optional.ofNullable(switch (kind) {
            case "Volcano world", "Dune sea", "Mesa badlands" -> HOT;
            case "Broken ice shelf" -> COLD;
            case "Archipelago", "Sinkhole karst", "Strange highlands" -> LUSH;
            case "Cratered moon", "Anomaly" -> DUST;
            default -> null;
        });
    }

    private static final Map<String, TerraLook> STORY = Map.of("scald", HOT, "brumal", COLD, "selke", LUSH, "verdance", LUSH);

    public static TerraLook of(String planetId, Climate climate) {
        TerraLook story = STORY.get(Spice.bare(planetId));
        if (story != null) return story;
        if (climate.heatStart() >= 70) return HOT;
        if (climate.airStart() >= 70) return LUSH;
        if (climate.heatStart() <= 12) return COLD;
        return DUST;
    }

    /** A number from 0 to 99 for a spot, and for one use of it. */
    public static int roll(long seed, int x, int z, int use) {
        return (int) Math.floorMod(SpiceRules.mix(seed + x * 341873128712L + z * 132897987541L + use * 42317861L), 100L);
    }
}
