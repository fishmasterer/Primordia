package dev.primordia.core.galaxy;

import dev.primordia.core.terrain.Region;

import java.util.ArrayList;
import java.util.List;

/**
 * The colours of a generated planet's air and water, all 0xRRGGBB. Water takes some of the sky's colour, so seas
 * differ from planet to planet as the air does.
 */
public record PlanetSky(int sky, int fog, int water, int waterFog) {
    private static final int WATER = 0x3F76E4, WATER_FOG = 0x050533;

    public static PlanetSky of(PlanetRecipe r) {
        return of(r.skyColor(), r.fogColor(), r.airless());
    }

    /** The planet's own colours, then those of each of its regions in turn. */
    public static List<PlanetSky> all(PlanetRecipe r) {
        List<PlanetSky> out = new ArrayList<>(List.of(of(r)));
        for (Region region : r.script().regions()) out.add(of(region.sky(), region.fog(), r.airless()));
        return out;
    }

    private static PlanetSky of(int sky, int fog, boolean airless) {
        // An airless planet's sky is black, which says nothing about its water.
        int tint = airless ? WATER : sky;
        return new PlanetSky(sky, fog, mix(WATER, tint, 0.4), mix(WATER_FOG, tint, 0.12));
    }

    /** {@code a} with {@code k} of the way to {@code b}. */
    public static int mix(int a, int b, double k) {
        int out = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            int x = a >> shift & 0xFF, y = b >> shift & 0xFF;
            out |= (int) Math.round(x + (y - x) * k) << shift;
        }
        return out;
    }
}
