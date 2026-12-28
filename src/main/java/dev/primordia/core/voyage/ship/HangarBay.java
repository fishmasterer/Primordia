package dev.primordia.core.voyage.ship;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The hall the Shipyard's screen shows a ship in, and where the eye stands in it. In blocks: the ship's middle stands over 0, 0 with its nose along
 * z, and the floor is at 0. The hall is only ever looked at from inside, so its walls have one side; from beyond them it is seen into.
 */
public final class HangarBay {
    private HangarBay() {}

    /** One face: four corners, anticlockwise from where it is seen, the block whose picture it shows ({@code u, v} for each corner), and its colour at each. */
    public record Quad(float[] at, String block, float[] uv, int[] tint) {}

    /** How tall the view is, in degrees. */
    public static final double FOV = 45;
    /** The way round that a ship is seen from at first: its nose toward the eye, with the open door behind it. */
    public static final float HOME = 145;

    /** How far the painted floor goes across and along from the middle, for ships of a class. */
    public static int across(ShipClass c) {
        return c.wide * 2 + 2;
    }

    public static int along(ShipClass c) {
        return c.length * 2 + 2;
    }

    private static int wall(ShipClass c) {
        return across(c) + 15;
    }

    private static int high(ShipClass c) {
        return Math.max(19, c.high * 2 + 9);
    }

    private static final String[] BLOCKS = {"", "polished_deepslate", "smooth_stone", "deepslate_tiles", "gray_concrete", "cut_copper", "polished_andesite", "yellow_concrete", "black_concrete",
            "spruce_planks", "barrel_side", "stripped_dark_oak_log"};
    private static final int DEEP = 1, STONE = 2, TILES = 3, ROOF = 4, COPPER = 5, ANDESITE = 6, YELLOW = 7, BLACK = 8, PLANKS = 9, BARREL = 10, POST = 11;

    /** The hall for ships of a class. */
    public static List<Quad> of(ShipClass c) {
        List<Quad> out = new ArrayList<>();
        int a = across(c), b = along(c), w = wall(c), z0 = -(b + 14), z1 = b + 24, h = high(c), door = c == ShipClass.C ? 19 : 13, d0 = -(b + 6), d1 = b + 8;
        byte[][][] v = new byte[2 * w + 1][h + 2][z1 - z0 + 1];
        Grid g = new Grid(v, -w, -1, z0);
        g.fill(-w, -1, z0, w, -1, z1, DEEP);
        for (int x = -w; x <= w; x++) for (int z = z0; z <= z1; z++) {
            int r = Math.max(Math.abs(x) - a, Math.abs(z) - b);
            if (r <= 0) g.set(x, -1, z, x % 4 != 0 && z % 4 != 0 ? STONE : ANDESITE);
            else if (r == 1) g.set(x, -1, z, Math.floorMod(Math.floorDiv(x + z, 2), 2) == 1 ? YELLOW : BLACK);
        }
        g.fill(-w, 0, z0, -w, h, z1, TILES);
        g.fill(w, 0, z0, w, h, z1, TILES);
        g.fill(-w, 0, z0, w, h, z0, TILES);
        g.fill(-w, 0, z1, w, h, z1, TILES);
        g.fill(-w, h, z0, w, h, z1, ROOF);
        // The open door, in its frame.
        g.fill(w, 0, d0, w, door, d1, 0);
        for (int z : new int[]{d0 - 1, d1 + 1}) g.fill(w - 1, 0, z, w, door + 1, z, POST);
        g.fill(w - 1, door + 1, d0 - 1, w, door + 1, d1 + 1, COPPER);
        for (int z = z0 + 2; z < z1; z += 9) {
            g.fill(-w, 0, z, -w, h - 1, z, POST);
            g.fill(-w, h - 1, z, w, h - 1, z, POST);
        }
        g.fill(-w, 5, z0 + 1, w, 5, z0 + 1, COPPER);
        g.fill(-w, 11, z0 + 1, w, 11, z0 + 1, COPPER);
        // A gallery along the wall across the hall, with a rail, and stores under it.
        g.fill(-w, 6, z0 + 1, w - 4, 6, z0 + 5, PLANKS);
        for (int x = -w + 4; x < w - 3; x += 6) g.fill(x, 0, z0 + 5, x, 5, z0 + 5, POST);
        for (int x = -w + 4; x < w; x += 9) g.fill(x, 7, z0 + 1, x, h - 1, z0 + 1, POST);
        Random some = new Random(4);
        for (int x = -w + 1; x < w - 5; x++) {
            int n = some.nextInt(5);
            if (n > 0 && x % 6 != 0) g.fill(x, 0, z0 + 2, x, n - 1, z0 + 2, some.nextInt(3) > 0 ? BARREL : PLANKS);
            if (n > 3) g.set(x, 0, z0 + 3, BARREL);
        }
        for (int[] p : new int[][]{{a + 3, -b - 3, 2}, {a + 4, -b - 3, 1}, {a + 3, -b - 4, 1}, {-a - 4, 1 - b, 2}, {-a - 5, 1 - b, 1}, {-a - 4, -b, 1}, {a + 5, 8, 1}, {a + 5, 9, 2}})
            g.fill(p[0], 0, p[1], p[0], p[2] - 1, p[1], BARREL);
        g.faces(out);
        for (int z = z0 + 6; z < z1; z += 9) for (int x : new int[]{-a + 3, 5, a + 6}) {
            // Only their undersides, so that nothing hangs before the eye when it looks down through the roof.
            for (int k = -3; k < 3; k++) {
                face(out, 2, "netherite_block", x + k, h - 0.1f, z - 0.8f, x + k + 1, h, z + 0.8f);
                face(out, 2, "ochre_froglight_side", x + k, h - 0.2f, z - 0.5f, x + k + 1, h, z + 0.5f);
            }
        }
        for (int x = -w + 1; x < w - 5; x++) {
            box(out, "iron_block", x, 7.9f, z0 + 5.4f, x + 1, 8.05f, z0 + 5.6f);
            box(out, "netherite_block", x + 0.42f, 7, z0 + 5.42f, x + 0.58f, 7.9f, z0 + 5.58f);
        }
        // Lamps at the corners of the floor, but for the one the eye stands by.
        for (int[] s : new int[][]{{1, -1}, {-1, -1}, {1, 1}}) {
            float x = s[0] * (a + 2.5f), z = s[1] * (b - 3);
            box(out, "netherite_block", x - 0.7f, 0, z - 0.7f, x + 0.7f, 0.6f, z + 0.7f);
            box(out, "netherite_block", x - 0.3f, 0.6f, z - 0.3f, x + 0.3f, 8, z + 0.3f);
            box(out, "ochre_froglight_side", x - 0.45f, 8, z - 0.45f, x + 0.45f, 9.2f, z + 0.45f);
        }
        outside(out, w, b);
        return List.copyOf(out);
    }

    /** What the door looks out on: dark hills with the evening sky behind them. */
    private static void outside(List<Quad> out, int w, int b) {
        int step = 8, nx = 36, nz = 60, from = -b - 260;
        double[][] top = new double[nx][nz];
        for (int i = 0; i < nx; i++) for (int k = 0; k < nz; k++) {
            double x = i * step, z = k * step, rise = Math.clamp((x - 30) / 110, 0, 1);
            top[i][k] = Math.max(0, Math.round((Math.sin(x * 0.021 + z * 0.013) * 14 + Math.sin(z * 0.031 + 1.3) * 11 + Math.sin(x * 0.07 - z * 0.05) * 5 + 22) * rise * 0.75)) - 7;
        }
        int hill = 0xFFC4A4F0;
        for (int i = 0; i < nx; i++) for (int k = 0; k < nz; k++) {
            float x = w + 1 + i * step, z = from + k * step, y = (float) top[i][k];
            quad(out, "blackstone", 1, hill, x, y, z, x, y, z + step, x + step, y, z + step, x + step, y, z);
            // The sides that can be seen from the hall: toward it, and along it.
            float near = i == 0 ? -9 : (float) top[i - 1][k];
            if (near < y) quad(out, "blackstone", 0.7f, hill, x, y, z, x, near, z, x, near, z + step, x, y, z + step);
            float right = k + 1 == nz ? -9 : (float) top[i][k + 1], left = k == 0 ? -9 : (float) top[i][k - 1];
            if (right < y) quad(out, "blackstone", 0.85f, hill, x, y, z + step, x, right, z + step, x + step, right, z + step, x + step, y, z + step);
            if (left < y) quad(out, "blackstone", 0.85f, hill, x + step, y, z, x + step, left, z, x, left, z, x, y, z);
        }
        int[] sky = {0xFFFFB45C, 0xFFF58A5A, 0xFFB45C6E, 0xFF4A3C6A, 0xFF1C1E40};
        float[] at = {-20, 60, 130, 230, 420};
        float x = w + 330;
        for (int i = 0; i + 1 < at.length; i++) out.add(new Quad(new float[]{x, at[i + 1], -900, x, at[i], -900, x, at[i], 900, x, at[i + 1], 900}, "white_concrete",
                new float[]{0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f}, new int[]{sky[i + 1], sky[i], sky[i], sky[i + 1]}));
    }

    private static void quad(List<Quad> out, String block, float shade, int argb, float... at) {
        int c = shaded(argb, shade);
        out.add(new Quad(at, block, new float[]{0, 0, 0, 1, 1, 1, 1, 0}, new int[]{c, c, c, c}));
    }

    private static int shaded(int argb, float k) {
        return argb & 0xFF000000 | (int) ((argb >> 16 & 255) * k) << 16 | (int) ((argb >> 8 & 255) * k) << 8 | (int) ((argb & 255) * k);
    }

    /** Which corners of a box each face has, anticlockwise from outside with the upper left first; bit 0 is the far x, 1 the far y, 2 the far z. */
    private static final int[][] FACES = {{2, 0, 4, 6}, {7, 5, 1, 3}, {0, 1, 5, 4}, {2, 6, 7, 3}, {3, 1, 0, 2}, {6, 4, 5, 7}};
    private static final int[][] OUT = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};
    private static final float[] SHADE = {0.6f, 0.6f, 0.5f, 1, 0.8f, 0.8f};

    /** The corner before which a face is wound: {@code FACES[f][k]} at that box. */
    private static float[] corners(int f, float x0, float y0, float z0, float x1, float y1, float z1) {
        float[] at = new float[12];
        for (int k = 0; k < 4; k++) {
            int c = FACES[f][k];
            at[k * 3] = (c & 1) == 0 ? x0 : x1;
            at[k * 3 + 1] = (c & 2) == 0 ? y0 : y1;
            at[k * 3 + 2] = (c & 4) == 0 ? z0 : z1;
        }
        return at;
    }

    private static void box(List<Quad> out, String block, float x0, float y0, float z0, float x1, float y1, float z1) {
        for (int f = 0; f < 6; f++) face(out, f, block, x0, y0, z0, x1, y1, z1);
    }

    /** One face of a box. */
    private static void face(List<Quad> out, int f, String block, float x0, float y0, float z0, float x1, float y1, float z1) {
        float[] at = corners(f, x0, y0, z0, x1, y1, z1);
        // As much of the picture as the face is large, so that its dots keep their size.
        float u = Math.min(1, span(at, 0, 9)), v = Math.min(1, span(at, 0, 3));
        int c = shaded(0xFFFFFFFF, block.startsWith("ochre") ? 1 : SHADE[f]); // that shines by itself
        out.add(new Quad(at, block, new float[]{0, 0, 0, v, u, v, u, 0}, new int[]{c, c, c, c}));
    }

    private static float span(float[] at, int a, int b) {
        return Math.abs(at[a] - at[b]) + Math.abs(at[a + 1] - at[b + 1]) + Math.abs(at[a + 2] - at[b + 2]);
    }

    /** Whole blocks: which stands where, 0 for none. */
    private record Grid(byte[][][] v, int x0, int y0, int z0) {
        int at(int x, int y, int z) {
            x -= x0;
            y -= y0;
            z -= z0;
            return x < 0 || y < 0 || z < 0 || x >= v.length || y >= v[0].length || z >= v[0][0].length ? -1 : v[x][y][z];
        }

        void set(int x, int y, int z, int block) {
            v[x - x0][y - y0][z - z0] = (byte) block;
        }

        void fill(int ax, int ay, int az, int bx, int by, int bz, int block) {
            for (int x = ax; x <= bx; x++) for (int y = ay; y <= by; y++) for (int z = az; z <= bz; z++) set(x, y, z, block);
        }

        /** The faces with nothing before them. What lies at the edge of it all has none outward. */
        void faces(List<Quad> out) {
            for (int x = x0; x < x0 + v.length; x++) for (int y = y0; y < y0 + v[0].length; y++) for (int z = z0; z < z0 + v[0][0].length; z++) {
                int b = at(x, y, z);
                if (b == 0) continue;
                for (int f = 0; f < 6; f++) {
                    if (at(x + OUT[f][0], y + OUT[f][1], z + OUT[f][2]) != 0) continue;
                    String name = BLOCKS[b];
                    if (b == BARREL && f == 3) name = "barrel_top";
                    int c = shaded(0xFFFFFFFF, SHADE[f] * (y < 0 ? 0.82f : 1)); // the floor is dimmer, so that the ship stands out
                    out.add(new Quad(corners(f, x, y, z, x + 1, y + 1, z + 1), name, new float[]{0, 0, 0, 1, 1, 1, 1, 0}, new int[]{c, c, c, c}));
                }
            }
        }
    }

    // ---- the eye ----------------------------------------------------------------------------------------------

    /** The part of the screen that nothing stands over, as shares of it: from the left and the top. */
    public record Free(double left, double top, double right, double bottom) {}

    /**
     * How far off the eye stands for a ship to fit where the screen is free, whichever way round it is seen from.
     *
     * @param half how far it reaches from its middle, @param tall how high it is, in blocks
     */
    public static double away(double half, double tall, double aspect, Free f, double zoom) {
        double t = Math.tan(Math.toRadians(FOV) / 2), wide = Math.max(0.2, f.right - f.left), high = Math.max(0.2, f.bottom - f.top);
        double across = half / (t * aspect * wide * 0.94), up = (tall * 0.5 + half * 0.42) / (t * high * 0.9);
        return Math.max(4, (Math.max(across, up) + half * 0.45) / zoom);
    }

    /** How far the middle of the free part lies from the middle of the screen: to the right and up, from -1 to 1. */
    public static double[] shift(Free f) {
        return new double[]{f.left + f.right - 1, 1 - f.top - f.bottom};
    }
}
