package dev.primordia.core.civ.rival.atlas;

import java.util.Arrays;

/**
 * Four-cornered faces with a block's picture on each, in the light of the Atlas's own sun, which stands high in the
 * south-west. Pure: the screen puts them on the graphics card.
 */
public final class Mesh {
    /** Towards the sun: this far east, up and south. */
    static final double SUN_X = -0.62, SUN_Y = 0.78, SUN_Z = 0.42;
    /** Sunlight and shade on a white thing, as shares of the brightest there is, which is {@link #BRIGHT} times a picture's own colours. */
    private static final double[] LIT = {1, 0.94, 0.83}, SHADE = {0.44, 0.48, 0.59};
    public static final float BRIGHT = 1.16f;

    /** Of each face: x, y, z, and blocks across and down its picture, for four corners. */
    private float[] at = new float[20 * 64];
    /** Of each face: the colour of its four corners, and its skin's place in {@link Skin}. */
    private int[] looks = new int[5 * 64];
    private int faces;
    private float low = Float.MAX_VALUE, high = -Float.MAX_VALUE;

    public int faces() { return faces; }

    /** One of a face's twenty numbers: five for each corner. */
    public float at(int face, int n) { return at[face * 20 + n]; }

    public int rgb(int face, int corner) { return looks[face * 5 + corner]; }

    public Skin skin(int face) { return SKINS[looks[face * 5 + 4]]; }

    public float low() { return low; }

    public float high() { return high; }

    private static final Skin[] SKINS = Skin.values();

    /** Adds a face. {@code across}, {@code down}: how many blocks wide and tall it is; its corners run round it from the top left. */
    void face(double[][] p, double across, double down, Skin skin, int[] rgb) {
        if ((faces + 1) * 20 > at.length) {
            at = Arrays.copyOf(at, at.length * 2);
            looks = Arrays.copyOf(looks, looks.length * 2);
        }
        int a = faces * 20, l = faces * 5;
        for (int i = 0; i < 4; i++) {
            at[a++] = (float) p[i][0];
            at[a++] = (float) p[i][1];
            at[a++] = (float) p[i][2];
            at[a++] = (float) (i == 1 || i == 2 ? across : 0);
            at[a++] = (float) (i >= 2 ? down : 0);
            looks[l + i] = rgb[i];
            low = Math.min(low, (float) p[i][1]);
            high = Math.max(high, (float) p[i][1]);
        }
        looks[l + 4] = skin.ordinal();
        faces++;
    }

    /**
     * A colour in the light.
     *
     * @param sun  how much of the sun reaches it, 0 to 1
     * @param much how much light there is of what does
     */
    static int light(double[] tint, double sun, double much) {
        int out = 0;
        for (int i = 0; i < 3; i++) {
            double c = tint[i] * (SHADE[i] + (LIT[i] - SHADE[i]) * sun) * much;
            out = out << 8 | (int) Math.round(255 * Math.max(0, Math.min(1, c)));
        }
        return out;
    }

    static double[] tint(int rgb) {
        return new double[]{(rgb >> 16 & 255) / 255.0, (rgb >> 8 & 255) / 255.0, (rgb & 255) / 255.0};
    }

    static double[] times(double[] c, double k) {
        return new double[]{c[0] * k, c[1] * k, c[2] * k};
    }

    // ---- chance that is always the same for a place ----------------------------------------------------------------

    static double chance(int x, int z, int salt) {
        int h = x * 374761393 + z * 668265263 + salt * 1274126177;
        h = (h ^ h >>> 13) * 1274126177;
        return ((h ^ h >>> 16) & 0xFFFFFFFFL) / 4294967296.0;
    }

    static double noise(double x, double z, double wide, int salt) {
        x /= wide;
        z /= wide;
        int i = (int) Math.floor(x), j = (int) Math.floor(z);
        double u = x - i, v = z - j;
        u = u * u * (3 - 2 * u);
        v = v * v * (3 - 2 * v);
        double a = chance(i, j, salt), b = chance(i + 1, j, salt), c = chance(i, j + 1, salt), d = chance(i + 1, j + 1, salt);
        return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v;
    }

    static double rough(double x, double z, double wide, int salt) {
        return noise(x, z, wide, salt) * 0.6 + noise(x, z, wide / 2, salt + 1) * 0.28 + noise(x, z, wide / 4, salt + 2) * 0.12;
    }
}
