package dev.primordia.core.galaxy;

/**
 * The colours of a generated planet's air and water, all 0xRRGGBB. Water takes some of the sky's colour, so seas
 * differ from planet to planet as the air does.
 */
public record PlanetSky(int sky, int fog, int water, int waterFog) {
    private static final int WATER = 0x3F76E4, WATER_FOG = 0x050533;

    public static PlanetSky of(PlanetRecipe r) {
        // An airless planet's sky is black, which says nothing about its water.
        int tint = r.airless() ? WATER : r.skyColor();
        return new PlanetSky(r.skyColor(), r.fogColor(), mix(WATER, tint, 0.4), mix(WATER_FOG, tint, 0.12));
    }

    static int mix(int a, int b, double k) {
        int out = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            int x = a >> shift & 0xFF, y = b >> shift & 0xFF;
            out |= (int) Math.round(x + (y - x) * k) << shift;
        }
        return out;
    }
}
