package dev.primordia.core.galaxy;

import dev.primordia.core.terrain.TerrainScript;
import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.voyage.Planet;

import java.util.List;

/**
 * Everything a generated planet is made from (docs/runtime-planets.md). The same recipe always makes the same planet,
 * block for block, so a world only has to keep the recipe and the chunks people have changed.
 *
 * @param id        where it is
 * @param name      shown when you arrive
 * @param seed      seeds its ground; the world's own seed plays no part once a planet is rolled
 * @param archetype the kind of world ("cratered_moon"): names the biome and dimension type it borrows
 * @param gravity   1 is the overworld's
 * @param hazards   hazard ids ({@link Hazard})
 * @param seaLevel  the height its fluid stands to
 * @param fluid     the fluid's block id; {@code minecraft:air} for a dry world
 * @param palette   the blocks of its plain ground
 * @param skyColor  0xRRGGBB
 * @param fogColor  0xRRGGBB
 * @param ground    how its plain ground lies, before stamps
 * @param script    its stamps and landing pads; the first pad is where ships arrive
 */
public record PlanetRecipe(PlanetId id, String name, long seed, String archetype, double gravity, List<String> hazards,
                           int seaLevel, String fluid, Palette palette, int skyColor, int fogColor, Ground ground, TerrainScript script) {
    /** Half the width of the charted area, as on the story planets. */
    public static final int EDGE = 1500;

    public PlanetRecipe {
        hazards = List.copyOf(hazards);
        if (gravity <= 0 || gravity > 3) throw new IllegalArgumentException(name + ": gravity " + gravity);
        for (String h : hazards) if (Hazard.byId(h).isEmpty()) throw new IllegalArgumentException(name + ": no hazard called " + h);
        if (script.pads().isEmpty()) throw new IllegalArgumentException(name + ": a planet needs a pad to land on");
    }

    /**
     * The blocks of the plain ground.
     *
     * @param rock    what it is made of all the way down
     * @param surface the top block
     * @param under   the few blocks below the top
     */
    public record Palette(String rock, String surface, String under) {}

    /**
     * The plain ground: a middle height, broad swells and small hills. All in blocks.
     *
     * @param height the middle height, as a y level
     * @param swell  how far the broad swells rise and fall from it
     * @param hills  how far the small hills do
     * @param rough  how rough the surface is in 3D, 0 for smooth; 0.25 is Hush's
     */
    public record Ground(double height, double swell, double hills, double rough) {}

    /** The planet as the rest of the Space stage sees it: gravity, hazards, landing zones and edge. Nothing lives on it yet. */
    public Planet planet() {
        List<List<Integer>> zones = script.pads().stream().map(p -> List.of(p.x(), p.z())).toList();
        return new Planet(name, 1, 0, id.dimension(), true, gravity, hazards, zones, EDGE, "A world no chart shows.", Planet.Life.NONE);
    }
}
