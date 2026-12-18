package dev.primordia.core.genome;

/**
 * Colour variation inside one species, so a herd doesn't look like copies: every herd wears one of a few natural
 * morphs (warm, cool, dusky, olive, and now and then a dark melanistic one), and each animal in it is a little
 * lighter or darker. The species' paint stays the same (it's the species' identity); the morph is a tint multiplied
 * over it when drawn, so it can only shade a colour, never brighten it.
 *
 * <p>A variant packs the herd's morph (bits 8 to 15) and the individual's shade (bits 0 to 7); -1 means none.
 */
public final class ColourMorph {
    private ColourMorph() {}

    public static final int NONE = -1;

    /** Red, green and blue multipliers of each morph; the first is the plain species colour. */
    static final float[][] MORPHS = {
            {1.00f, 1.00f, 1.00f}, // plain
            {1.00f, 0.88f, 0.74f}, // warm
            {0.80f, 0.88f, 1.00f}, // cool
            {0.80f, 0.78f, 0.76f}, // dusky
            {0.86f, 0.96f, 0.74f}, // olive
            {0.52f, 0.50f, 0.54f}, // melanistic (rare)
    };

    /** Chance in 1000 of the rare dark morph. */
    static final int MELANISTIC_PER_MILLE = 30;

    /** A variant for one animal: the herd's morph from {@code herdSeed}, its own shade from {@code ownSeed}. */
    public static int roll(long herdSeed, long ownSeed) {
        long h = mix(herdSeed);
        int morph = Math.floorMod(h, 1000) < MELANISTIC_PER_MILLE ? MORPHS.length - 1
                : (int) Math.floorMod(h >>> 16, (long) (MORPHS.length - 1));
        int shade = (int) Math.floorMod(mix(ownSeed), 256L);
        return morph << 8 | shade;
    }

    public static int morph(int variant) { return variant < 0 ? 0 : Math.min(MORPHS.length - 1, (variant >> 8) & 0xFF); }

    /** The ARGB tint to multiply over the species colours: the morph, darkened by up to 12% for the individual. */
    public static int tint(int variant) {
        if (variant < 0) return 0xFFFFFFFF;
        float[] m = MORPHS[morph(variant)];
        float shade = 1.0f - 0.12f * ((variant & 0xFF) / 255f);
        return 0xFF000000 | channel(m[0] * shade) << 16 | channel(m[1] * shade) << 8 | channel(m[2] * shade);
    }

    /** {@code argb} multiplied by {@code tint}, alpha kept. */
    public static int apply(int argb, int tint) {
        if (tint == 0xFFFFFFFF) return argb;
        int r = ((argb >> 16) & 0xFF) * ((tint >> 16) & 0xFF) / 255, g = ((argb >> 8) & 0xFF) * ((tint >> 8) & 0xFF) / 255,
                b = (argb & 0xFF) * (tint & 0xFF) / 255;
        return (argb & 0xFF000000) | r << 16 | g << 8 | b;
    }

    private static int channel(float f) { return Math.max(0, Math.min(255, Math.round(f * 255))); }

    private static long mix(long z) {
        z = (z ^ (z >>> 33)) * 0xFF51AFD7ED558CCDL;
        z = (z ^ (z >>> 33)) * 0xC4CEB9FE1A85EC53L;
        return z ^ (z >>> 33);
    }
}
