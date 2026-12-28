package dev.primordia.core.arena;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Puts an apex lair map together (docs/lair-maps.md): a painted hide of the lair's land, with the real ground round the lair drawn on it.
 * What it is made from is one picture for each land, drawn by {@code tools/art/make_lair_maps.py}, which says where each piece is in it.
 * All colours are ARGB.
 */
public final class LairMapArt {
    private LairMapArt() {}

    /** The whole hide's width, and where on it the {@link #LAND} by {@link #LAND} pixels of the map itself begin. */
    public static final int SIZE = 160, LAND = 128, MARGIN = 16;
    /** The picture of a land. */
    public static final int WIDE = 384, HIGH = 180;
    private static final int SIGN_W = 14, SIGN_H = 10, SIGNS_ACROSS = 27, GROUND_X = 320;
    /** Between two rows of drawings, and between two in a row. */
    private static final int ROW = 7, STEP = 11;
    /** Alpha of the hide where land may be painted. Its rim has one less. */
    private static final int OPEN = 255;

    /** The little drawings, in the order they stand in the picture. */
    public enum Sign {
        JUNGLE_TREE, PALM, OAK, BIRCH, RED_TREE, SPRUCE, SNOW_SPRUCE, ACACIA, BLOSSOM_TREE, MANGROVE, CACTUS, BUTTE, SPIRE, DUNE, TUFT, GRASS,
        FLOWERS, WHEAT, REEDS, PEAK, CRAG, SNOW_CRAG, RIDGE, ICE_SPIKE, MUSHROOM, CORAL, KELP, TUBES
    }

    /** The kinds of ground a map tells apart, in the order of their paints in the picture, and what is drawn on each. */
    public enum Ground {
        WATER(0), REEF(0.45, Sign.CORAL, Sign.KELP, Sign.TUBES), BEACH(0.12, Sign.PALM, Sign.TUFT), PLAINS(0.6, Sign.GRASS, Sign.FLOWERS, Sign.WHEAT, Sign.OAK),
        FOREST(0.9, Sign.OAK, Sign.OAK, Sign.BIRCH, Sign.RED_TREE), JUNGLE(0.92, Sign.JUNGLE_TREE, Sign.JUNGLE_TREE, Sign.PALM), TAIGA(0.9, Sign.SPRUCE),
        SAVANNA(0.7, Sign.ACACIA, Sign.GRASS, Sign.TUFT), DESERT(0.5, Sign.DUNE, Sign.CACTUS, Sign.DUNE, Sign.TUFT), BADLANDS(0.8, Sign.BUTTE, Sign.SPIRE, Sign.TUFT),
        SWAMP(0.8, Sign.REEDS, Sign.MANGROVE, Sign.REEDS), SNOW(0.4, Sign.SNOW_CRAG, Sign.SNOW_SPRUCE, Sign.TUFT), SNOW_WOOD(0.88, Sign.SNOW_SPRUCE),
        ICE(0.4, Sign.ICE_SPIKE), HILLS(0.8, Sign.CRAG, Sign.RIDGE, Sign.SPRUCE), PEAKS(0.85, Sign.PEAK, Sign.SNOW_CRAG, Sign.PEAK, Sign.SNOW_SPRUCE),
        BLOSSOM(0.85, Sign.BLOSSOM_TREE), MUSHROOM(0.7, Sign.MUSHROOM);

        /** How much of its room is drawn on. */
        final double full;
        final Sign[] signs;

        Ground(double full, Sign... signs) {
            this.full = full;
            this.signs = signs;
        }

        public boolean wet() { return this == WATER || this == REEF; }
    }

    private record Spot(int x, int y, Sign sign) {}

    /**
     * The map as it is drawn, {@link #SIZE} by {@link #SIZE}.
     *
     * @param art    the picture of the lair's land, {@link #WIDE} by {@link #HIGH}
     * @param ground what each of the {@link #LAND} by {@link #LAND} pixels is, row by row from the north-west
     * @param seed   where the little drawings stand: the same map always looks the same
     */
    public static int[] compose(int[] art, Ground[] ground, long seed) {
        int[] out = new int[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++) System.arraycopy(art, y * WIDE, out, y * SIZE, SIZE);
        Ground[] at = new Ground[SIZE * SIZE];
        for (int i = 0; i < at.length; i++) if (out[i] >>> 24 == OPEN) at[i] = ground[edge(i / SIZE) * LAND + edge(i % SIZE)];
        int[] shore = fromShore(at);
        for (int i = 0; i < at.length; i++) if (at[i] != null) {
            int x = i % SIZE, y = i / SIZE;
            double v = at[i].wet() ? Math.min(shore[i] / 6.0, 0.99) : cloud(x, y, 20 + at[i].ordinal());
            int tone = Math.clamp((int) Math.floor(v * 3 + (CHECK[(y & 3) * 4 + (x & 3)] / 16.0 - 0.5) * 0.7), 0, 2);
            out[i] = over(paint(art, at[i], tone), out[i]);
        }
        waves(art, at, shore, out);
        for (Spot s : spots(art, at, seed)) draw(art, s, out);
        for (int i = 0; i < out.length; i++) {
            int top = art[i / SIZE * WIDE + SIZE + i % SIZE];
            out[i] = out[i] >>> 24 != 0 ? over(top, out[i]) | 0xFF000000 : top;
        }
        return out;
    }

    /** The land runs on over the hide's own edge a little way. */
    private static int edge(int p) { return Math.clamp(p - MARGIN, 0, LAND - 1); }

    private static int paint(int[] art, Ground g, int column) { return art[g.ordinal() * WIDE + GROUND_X + column]; }

    // ---- water ---------------------------------------------------------------------------------------------------

    /** How far each pixel of water is from its shore, up to 6. Land is 0. */
    private static int[] fromShore(Ground[] at) {
        int[] d = new int[at.length];
        for (int i = 0; i < at.length; i++) d[i] = wet(at, i) ? 6 : 0;
        for (int round = 1; round < 6; round++) for (int i = 0; i < at.length; i++) {
            if (d[i] < round) continue;
            for (int n : around(i)) if (n < 0 || at[n] != null && d[n] < round) d[i] = Math.min(d[i], round);
        }
        return d;
    }

    private static boolean wet(Ground[] at, int i) { return i >= 0 && at[i] != null && at[i].wet(); }

    private static int[] around(int i) {
        int x = i % SIZE;
        return new int[]{x > 0 ? i - 1 : -1, x < SIZE - 1 ? i + 1 : -1, i >= SIZE ? i - SIZE : -1, i < SIZE * (SIZE - 1) ? i + SIZE : -1};
    }

    /** The line along every shore, and short waves where there is room. */
    private static void waves(int[] art, Ground[] at, int[] shore, int[] out) {
        int line = paint(art, Ground.WATER, 3), wave = paint(art, Ground.WATER, 4);
        for (int i = 0; i < at.length; i++) {
            if (at[i] == null || at[i].wet()) continue;
            for (int n : around(i)) if (wet(at, n)) out[i] = line;
        }
        for (int y = MARGIN + 4; y < MARGIN + LAND - 2; y += 6) for (int x = MARGIN + 3 + y / 6 % 2 * 6; x < MARGIN + LAND - 6; x += 12) {
            int i = y * SIZE + x;
            if (at[i] != Ground.WATER || at[i + 3] != Ground.WATER || Math.min(shore[i], shore[i + 3]) < 3 || Math.min(shore[i - SIZE + 1], shore[i - SIZE + 2]) < 2) continue;
            out[i] = out[i + 3] = out[i - SIZE + 1] = out[i - SIZE + 2] = wave;
        }
    }

    // ---- the little drawings -------------------------------------------------------------------------------------

    /** Where they stand, back to front: in loose rows, off the shores, and clear of whatever lies over the land. */
    private static List<Spot> spots(int[] art, Ground[] at, long seed) {
        List<Spot> out = new ArrayList<>();
        java.util.Random r = new java.util.Random(seed);
        int row = 0;
        for (int y = MARGIN + 7; y < MARGIN + LAND; y += ROW, row++) for (int x = MARGIN + 5 + row % 2 * STEP / 2; x < MARGIN + LAND - 4; x += STEP) {
            int px = x + r.nextInt(7) - 3, py = y + r.nextInt(5) - 2;
            double full = r.nextDouble();
            int which = r.nextInt(1 << 16);
            Ground g = at[py * SIZE + px];
            if (g == null || full >= g.full || !clear(art, at, g, px, py)) continue;
            out.add(new Spot(px, py, g.signs[which % g.signs.length]));
        }
        out.sort(java.util.Comparator.comparingInt(Spot::y));
        return out;
    }

    /** Whether a drawing standing here covers no shore, no rim and nothing that lies over the land. */
    private static boolean clear(int[] art, Ground[] at, Ground g, int px, int py) {
        for (int y = py - 7; y <= py + 1; y++) for (int x = px - 5; x <= px + 5; x++) {
            Ground here = y < SIZE ? at[y * SIZE + x] : null;
            if (here == null || art[y * WIDE + SIZE + x] >>> 24 != 0) return false;
            if (here.wet() != g.wet() && y >= py - 2) return false;
        }
        return true;
    }

    private static void draw(int[] art, Spot s, int[] out) {
        int n = s.sign().ordinal(), sx = n % SIGNS_ACROSS * SIGN_W, sy = SIZE + n / SIGNS_ACROSS * SIGN_H;
        for (int j = 0; j < SIGN_H; j++) for (int i = 0; i < SIGN_W; i++) {
            int x = s.x() - SIGN_W / 2 + i, y = s.y() - SIGN_H + 1 + j, c = art[(sy + j) * WIDE + sx + i];
            if (c >>> 24 != 0 && x >= 0 && x < SIZE && y >= 0 && y < SIZE && out[y * SIZE + x] >>> 24 == 255) out[y * SIZE + x] = c;
        }
    }

    // ---- the ground as it was sampled ----------------------------------------------------------------------------

    /** Twice as fine, with its corners rounded off: the world is looked at every other pixel only. {@code rough} is {@code n} by {@code n}. */
    public static Ground[] finer(Ground[] rough, int n) {
        Ground[] out = new Ground[n * n * 4];
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            Ground c = rough[y * n + x], up = y > 0 ? rough[(y - 1) * n + x] : c, down = y < n - 1 ? rough[(y + 1) * n + x] : c;
            Ground left = x > 0 ? rough[y * n + x - 1] : c, right = x < n - 1 ? rough[y * n + x + 1] : c;
            int i = y * 2 * n * 2 + x * 2;
            boolean corner = up != down && left != right;
            out[i] = corner && left == up ? left : c;
            out[i + 1] = corner && up == right ? right : c;
            out[i + n * 2] = corner && left == down ? left : c;
            out[i + n * 2 + 1] = corner && down == right ? right : c;
        }
        return out;
    }

    // ---- paint ---------------------------------------------------------------------------------------------------

    private static final int[] CHECK = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};

    /** {@code top} laid over {@code under}, which keeps its own alpha. */
    static int over(int top, int under) {
        int a = top >>> 24;
        if (a == 255) return under & 0xFF000000 | top & 0xFFFFFF;
        int out = under & 0xFF000000;
        for (int s = 0; s <= 16; s += 8) out |= ((top >> s & 255) * a + (under >> s & 255) * (255 - a) + 127) / 255 << s;
        return out;
    }

    /** Soft patches, 0 to 1. */
    private static double cloud(int x, int y, int seed) { return (soft(x * 0.11, y * 0.11, seed) * 2 + soft(x * 0.22, y * 0.22, seed + 50)) / 3; }

    private static double soft(double x, double y, int seed) {
        int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
        double fx = x - xi, fy = y - yi;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        return (dot(xi, yi, seed) * (1 - fx) + dot(xi + 1, yi, seed) * fx) * (1 - fy) + (dot(xi, yi + 1, seed) * (1 - fx) + dot(xi + 1, yi + 1, seed) * fx) * fy;
    }

    private static double dot(int x, int y, int seed) {
        int n = x * 374761393 + y * 668265263 + seed * 982451653;
        n = (n ^ n >>> 13) * 1274126177;
        return ((n ^ n >>> 16) & 0xffff) / 65535.0;
    }

    /** A map with nothing on it but one kind of ground. */
    public static Ground[] all(Ground g) {
        Ground[] out = new Ground[LAND * LAND];
        Arrays.fill(out, g);
        return out;
    }
}
