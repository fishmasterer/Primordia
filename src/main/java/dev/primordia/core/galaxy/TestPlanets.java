package dev.primordia.core.galaxy;

import dev.primordia.core.terrain.TerrainScript;
import dev.primordia.core.terrain.TerrainScript.Kind;
import dev.primordia.core.terrain.TerrainScript.Layer;
import dev.primordia.core.terrain.TerrainScript.Pad;
import dev.primordia.core.terrain.TerrainScript.Paint;
import dev.primordia.core.terrain.TerrainScript.Zone;

import java.util.List;

/** The one hand-written recipe that proves planets can be made while the game runs. Rolled planets come later. */
public final class TestPlanets {
    private TestPlanets() {}

    /** A cratered moon: Hush's kinds of stamp with other numbers. Wider basins, more craters, taller spires, no rilles. */
    public static final PlanetRecipe MOON = moon(new PlanetId("test", 0), 20261222L);

    /** The same moon at another address and on another seed: the same kind of ground, laid out differently. */
    public static PlanetRecipe moon(PlanetId id, long seed) {
        return new PlanetRecipe(id, "Test Moon", seed, "cratered_moon", 0.3, List.of("no_air"), -64, "minecraft:air",
                new PlanetRecipe.Palette("minecraft:andesite", "minecraft:tuff", "minecraft:smooth_basalt"), 0x000000, 0x101018,
                new PlanetRecipe.Ground(76, 22, 5, 0.25),
                new TerrainScript(List.of(
                        new Layer("basins", Kind.CRATER, 640, 0.6, 110, 230, 1.4, 0.18, 38, 0.08, 0, 1, 0, List.of(
                                new Paint(Zone.FLOOR, "minecraft:smooth_basalt", 3, 0.9),
                                new Paint(Zone.RIM, "minecraft:diorite", 2, 0.7)), null),
                        new Layer("craters", Kind.CRATER, 144, 0.75, 16, 58, 2.0, 0.34, 18, 0.06, 0, 1, 0, List.of(
                                new Paint(Zone.FLOOR, "minecraft:smooth_basalt", 2, 0.8),
                                new Paint(Zone.RIM, "minecraft:calcite", 2, 0.85),
                                new Paint(Zone.SKIRT, "minecraft:calcite", 1, 0.45)), null),
                        new Layer("spires", Kind.SPIRE, 40, 0.6, 7, 13, 1.3, 4.2, 58, 0, 0, 0.2, 300, List.of(
                                new Paint(Zone.TOP, "minecraft:diorite", 60, 1.0)), null)),
                        List.of(new Pad(0, 0, 16, 28, 40))));
    }
}
