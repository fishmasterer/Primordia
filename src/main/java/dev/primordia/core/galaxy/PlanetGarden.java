package dev.primordia.core.galaxy;

import dev.primordia.core.terrain.Dressing;
import dev.primordia.core.terrain.Region;
import dev.primordia.core.terrain.TerrainScript;

import java.util.ArrayList;
import java.util.List;

/**
 * A garden world's plants (docs/generated-planets.md, "Life in grades"): three times as many of everything its look
 * grows, and two that no other planet has, both of use in a colony's food web. Written into the recipe as the planet
 * is dealt, so a planet somebody has landed on keeps the plants it had.
 */
public final class PlanetGarden {
    private PlanetGarden() {}

    static final int TIMES = 3;
    /** The small plant and the bush that grow wild on garden worlds alone. No look has either. */
    public static final String FLOWER = "minecraft:orange_tulip", BUSH = "minecraft:pitcher_plant";
    /** Soil for them, on whatever ground the look has. */
    static final String SOIL = "minecraft:moss_block";
    static final double SOIL_SHARE = 0.2;

    public static PlanetRecipe grow(PlanetRecipe planet) {
        TerrainScript s = planet.script();
        if (s.dressing() == null) return planet;
        List<Region> regions = s.regions().stream().map(r -> new Region(r.name(), r.where(), grown(r.dressing()), r.swaps(), r.sky(), r.fog())).toList();
        return planet.withScript(new TerrainScript(s.layers(), s.pads(), s.set(), s.land(), grown(s.dressing()), regions));
    }

    /** What is added comes last, so that every patch and plant the look has lies where it would have. */
    private static Dressing grown(Dressing d) {
        List<Dressing.Thing> things = new ArrayList<>();
        for (Dressing.Thing t : d.things())
            things.add(t.shape().lifeless() ? t : new Dressing.Thing(t.name(), t.shape(), t.body(), t.accent(), Math.min(24, t.count() * TIMES), t.min(), t.max(), t.field(), t.scale(), t.wet()));
        things.add(new Dressing.Thing("garden flowers", Dressing.Shape.COVER, FLOWER, "", 10, 1, 1, 0.6, 30, false));
        things.add(new Dressing.Thing("garden bushes", Dressing.Shape.COVER, BUSH, "", 7, 1, 1, 0.5, 36, false));
        List<Dressing.Patch> patches = new ArrayList<>(d.patches());
        patches.add(new Dressing.Patch(SOIL, "", SOIL_SHARE, 24));
        return new Dressing(d.top(), d.under(), d.bed(), d.sea(), patches, d.steep(), d.slope(), d.bands(), things);
    }
}
