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
            look("flower_forest", "grass_block", 98, "moss_block", "short_grass", 34)),
    /** Hot worlds. */
    HOT(look("savanna_plateau", "coarse_dirt", 60, "red_sand", "dead_bush", 1),
            look("savanna", "grass_block", 75, "coarse_dirt", "short_grass", 22),
            look("sparse_jungle", "grass_block", 98, "podzol", "short_grass", 36)),
    /** Cold worlds. */
    COLD(look("windswept_gravelly_hills", "coarse_dirt", 60, "gravel", "", 0),
            look("taiga", "grass_block", 70, "podzol", "fern", 18),
            look("meadow", "grass_block", 98, "moss_block", "short_grass", 34)),
    /** Worlds with a sky too heavy, and worlds overgrown. */
    LUSH(look("stony_shore", "coarse_dirt", 60, "mud", "", 0),
            look("forest", "grass_block", 80, "podzol", "fern", 20),
            look("flower_forest", "grass_block", 98, "moss_block", "short_grass", 34));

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
        return levels.get(Math.max(1, Math.min(3, level)) - 1);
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
