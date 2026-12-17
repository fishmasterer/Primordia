package dev.primordia.core.wild;

import dev.primordia.core.genome.Paint;

/**
 * A biome's climate, which biases how its wild species look ("climate coats"). Follows Minecraft 1.21.5, where cows,
 * pigs and chickens take a warm, temperate or cold variant from the biome they spawn in, and Don't Starve, whose
 * Koalefant grows a shaggier winter coat. On 1.21.1 the climate comes from NeoForge's {@code c:is_cold/overworld}
 * and {@code c:is_hot/overworld} biome tags. Temperate species are left exactly as before.
 */
public enum Climate {
    COLD, TEMPERATE, HOT;

    /** Chance that a cold species grows fur, when fur is native to its biome. */
    public static final double FUR_CHANCE = 0.75;

    /**
     * The coat colours for this climate, on top of the natural hide palette. Cold: the same hues, greyer and
     * lighter, like a winter pelt. Hot: hues pulled into sand, ochre and rust, a little lighter. A signal-coloured
     * detail keeps its colour. Temperate: unchanged. Deterministic, so a species keeps
     * its coat.
     */
    public Paint coat(Paint p) {
        if (this == TEMPERATE) return p;
        return new Paint(shift(p.base(), false), shift(p.accent(), false), shift(p.detail(), true), p.pattern());
    }

    private int shift(int rgb, boolean detail) {
        float[] hsb = rgbToHsb(rgb);
        float h = hsb[0], s = hsb[1], b = hsb[2];
        if (this == COLD) {
            s *= detail ? 1f : 0.7f;
            if (!detail) b = b + (1 - b) * 0.25f;
        } else {
            if (detail && s > 0.45f) return rgb; // a signal colour stays loud
            h = 0.03f + h * 0.10f; // red-orange to yellow-ochre
            s = Math.min(1f, s * 0.9f + 0.1f);
            if (!detail) b = b + (1 - b) * 0.15f;
        }
        return WildDesigns.hsb(h, s, b);
    }

    /** Hue, saturation and brightness (each 0 to 1) of an RGB colour. */
    public static float[] rgbToHsb(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, bl = (rgb & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, bl)), min = Math.min(r, Math.min(g, bl)), d = max - min;
        float h;
        if (d == 0) h = 0;
        else if (max == r) h = ((g - bl) / d) / 6f;
        else if (max == g) h = ((bl - r) / d + 2) / 6f;
        else h = ((r - g) / d + 4) / 6f;
        if (h < 0) h += 1;
        return new float[]{h, max == 0 ? 0 : d / max, max};
    }
}
