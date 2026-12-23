package dev.primordia.core.planetgen;

import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.terrain.LandForm;
import dev.primordia.core.terrain.StampField;
import dev.primordia.core.terrain.TerrainScript;

import java.util.List;

/**
 * A planet nobody wrote: what {@link PlanetRoller} makes of a star's number. Everything the world generator needs to
 * build it, and nothing that has to be looked up.
 *
 * @param seed    the number it came from
 * @param kind    what kind of world it is ("Mesa badlands")
 * @param look    which of that kind's looks it has ("Hoodoo forest"); no two near planets share one
 * @param palette the name of its colours
 * @param climate how warm its star keeps it
 * @param air     whether it has air: without it there is no water and nothing alive
 * @param sky     its sky's colour
 * @param fog     its horizon's colour
 * @param rock    the block it is made of underneath
 * @param fluid   what its sea is, or air
 * @param sea     its sea's level, -64 for none
 * @param rough   how much its ground is broken into overhangs
 * @param script  its land, stamps, pads, landmarks, blocks, rocks and plants
 */
public record RolledPlanet(long seed, String kind, String look, String palette, Climate climate, boolean air, int sky, int fog,
                           String rock, String fluid, int sea, double rough, TerrainScript script) {
    /** How warm a planet is, from its star's colour and its place round it. */
    public enum Climate { MOLTEN, HOT, MILD, COLD }

    /**
     * How alike two planets are to someone landing on both, 0 to 1. At {@link #TWIN} they are the same place twice:
     * two planets bent into the same land form ({@link LandForm}) are, whatever their look.
     */
    public double likeness(RolledPlanet o) {
        LandForm.Kind form = form(), other = o.form();
        double same = form != LandForm.Kind.PLAIN && form == other ? TWIN : 0;
        if (kind.equals(o.kind)) same += 0.35;
        if (look.equals(o.look)) same += 0.35;
        if (palette.equals(o.palette)) same += 0.2;
        int d = Math.abs((fog >> 16 & 255) - (o.fog >> 16 & 255)) + Math.abs((fog >> 8 & 255) - (o.fog >> 8 & 255)) + Math.abs((fog & 255) - (o.fog & 255));
        return Math.min(1, same + 0.1 * Math.max(0, 1 - d / 120.0));
    }

    /** The one big shape its ground is bent into; plain for none. */
    public LandForm.Kind form() {
        return script.land() == null ? LandForm.Kind.PLAIN : script.land().form().kind();
    }

    /** A planet's gravity, from its number: lighter on worlds without air. */
    public static double gravity(long seed, boolean air) {
        double u = StampField.unit(StampField.mix(seed ^ 0x510E527FADE682D1L));
        return air ? 0.6 + 0.7 * u : 0.15 + 0.35 * u;
    }

    /** Its gravity. A moon with air is lighter than a planet with air; one without is as light as any airless world. */
    public double gravity(boolean moon) {
        double g = gravity(seed, air);
        return moon && air ? 0.2 + 0.5 * g : g;
    }

    public static final double TWIN = 0.6;

    /**
     * The recipe the world makes and keeps it by. The rock is laid bare to the surface: the script's dressing puts
     * the ground's own blocks on top, and leaves the floors of caves as rock.
     *
     * @param archetype the biome and dimension type it borrows
     */
    public PlanetRecipe recipe(PlanetId id, String name, String archetype) {
        return recipe(id, name, archetype, gravity(false));
    }

    /** The same with the gravity said, for a moon. */
    public PlanetRecipe recipe(PlanetId id, String name, String archetype, double gravity) {
        return new PlanetRecipe(id, name, seed, archetype, gravity, air ? List.of() : List.of("no_air"), sea, fluid, new PlanetRecipe.Palette(rock, rock, rock), sky, fog,
                new PlanetRecipe.Ground(script.land().mid(), 0, 0, rough), script);
    }
}
