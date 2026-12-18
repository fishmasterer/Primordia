package dev.primordia.core.wild;

import dev.primordia.core.genome.Paint;

/**
 * A biome's climate, which biases how its wild species look ("climate coats"). Follows Minecraft 1.21.5, where cows,
 * pigs and chickens take a warm, temperate or cold variant from the biome they spawn in, and Don't Starve, whose
 * Koalefant grows a shaggier winter coat. On 1.21.1 the climate comes from NeoForge's {@code c:is_cold/overworld}
 * and {@code c:is_hot/overworld} biome tags. Temperate species are left exactly as before.
 */
public enum Climate {
    COLD, TEMPERATE, HOT,
    // The five Nether biomes (Nether integration, step 1). Each has its own coat and a short list of body plans.
    /** Nether wastes: netherrack red-brown with an ash-grey belly, plain four-legged generalists. */
    NETHER_WASTES(0x7A3B2E, 0x9C9893, -1, new String[]{"grazer", "stalker", "brute", "runner"}),
    /** Crimson forest: maroon with pale wart spots, heavy low tusked grazers and the hunters that follow them. */
    CRIMSON(0x6E1E2A, 0xD9B8A8, -1, new String[]{"tank", "brute", "grazer", "stalker"}),
    /** Warped forest: teal with dark stripes, tall, thin, long-legged and skittish. */
    WARPED(0x1F7A74, 0x103C3A, -1, new String[]{"strider", "longneck", "runner", "stalker"}),
    /** Soul sand valley: bone-pale with one soul-blue detail, bony slow walkers and gliders. */
    SOUL_SAND(0xD8D0BC, 0xB0A68E, 0x4FD6E0, new String[]{"longneck", "strider", "runner", "crawler"}),
    /** Basalt deltas: charcoal with one magma-orange detail, small, armoured and many-legged. */
    BASALT(0x34343A, 0x4E4E55, 0xF07A1A, new String[]{"skitter", "crawler", "critter", "hopper"}),
    /** Hush (Voyage): moon-grey stone with one cold lantern-blue detail; tall striders, hoppers and low crawlers. */
    HUSH(0x9A9CA6, 0x5E606C, 0x7FE8FF, new String[]{"strider", "hopper", "crawler", "longneck", "skitter"}),
    /** Selke (Voyage): deep-sea indigo with a pale belly and one sea-green detail; swimmers and low reef crawlers. */
    SELKE(0x24305E, 0xB9C6D8, 0x5CF2B8, new String[]{"swimmer", "stalker", "crawler"}),
    /** Scald (Voyage): cooled-lava black with rust flanks and one ember detail; low, armoured, many-legged, a few brutes. */
    SCALD(0x2B2628, 0x7A3A22, 0xFF8A1E, new String[]{"skitter", "crawler", "brute", "runner"}),
    /** Brumal (Voyage): snow-white with slate-blue shading and one ice-blue detail; huge, heavy herd beasts. */
    BRUMAL(0xE4E8EE, 0x8C9AAE, 0x9AD8FF, new String[]{"tank", "grazer", "brute", "longneck"}),
    /** Verdance (Voyage): leaf-litter green-brown with a pale gill belly and one spore-green detail; low creepers and stalkers. */
    VERDANCE(0x2E3A26, 0xC8BE9A, 0xB4F04A, new String[]{"crawler", "skitter", "stalker", "grazer", "longneck", "runner"}),
    /** Loft (Voyage): sky blue-grey with cream membrane and one dawn-pink detail; light hoppers, runners and gliders. */
    LOFT(0x7C94B4, 0xF0E4D0, 0xFF9AC0, new String[]{"hopper", "critter", "runner", "strider", "longneck"});

    /** Nether coats: a fixed base and accent (and detail, or -1 to keep the species' own), and the biome's plans. */
    private final int base, accent, detail;
    private final String[] plans;

    Climate() {
        this(-1, -1, -1, null);
    }

    Climate(int base, int accent, int detail, String[] plans) {
        this.base = base;
        this.accent = accent;
        this.detail = detail;
        this.plans = plans;
    }

    /** A climate with a fixed coat and its own few body plans: the five Nether biomes and the planets. */
    public boolean isNether() { return plans != null; }

    /** A planet's climate: its species also wear the planet's own part family ({@code Planet.Life}). */
    public boolean isAlien() { return this == HUSH || this == SELKE || this == SCALD || this == BRUMAL || this == VERDANCE || this == LOFT; }

    /** Names of the body plans this climate's species use ({@link BodyPlan#ALL}), or none to use them all. */
    public java.util.List<String> plans() { return plans == null ? java.util.List.of() : java.util.List.of(plans); }

    /** How far a Nether coat keeps the species' own colour, so neighbouring species are not identical. */
    static final float NETHER_KEEP = 0.18f;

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
        if (isNether()) {
            return new Paint(mix(base, p.base(), NETHER_KEEP), mix(accent, p.accent(), NETHER_KEEP),
                    detail < 0 ? HOT.shift(p.detail(), true) : mix(detail, p.detail(), NETHER_KEEP / 2), p.pattern());
        }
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

    /** {@code a} with a share {@code t} of {@code b} mixed in. */
    static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return (r << 16) | (g << 8) | bl;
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
