package dev.primordia.core.voyage.ship;

import java.util.Arrays;
import java.util.function.IntBinaryOperator;

/**
 * Makes blocks of a tile of far land again ({@link Land}): flat tops and upright sides, a block high at the least, as the
 * real ground beside it has. Between two samples the ground goes the straight way, in steps. Water lies flat wherever the
 * ground is below it, so a coast follows the land. Neighbours that look the same become one face.
 */
public final class LandShape {
    private LandShape() {}

    /** The part of a look a face shows: the top block's top or side, that side from far off, the block under it, the one far below, water, or leaves and their trunk. */
    public enum Part { TOP, SIDE, FAR_SIDE, UNDER, DEEP, WATER, LEAVES, TRUNK }

    /** Which way a face looks. */
    public enum Way { UP, DOWN, NORTH, SOUTH, WEST, EAST }

    /** Takes a face: its corners in blocks from the tile's corner and height 0, the lower ones first. It is flat in one of the three. */
    public interface Out {
        void face(Way way, Part part, int look, float x0, float y0, float z0, float x1, float y1, float z1);
    }

    /** How much lower than a block water stands. */
    public static final float DIP = 1 / 9f;
    /** Blocks of the kind under the top one before the deep kind begins. */
    private static final int SOIL = 3;
    private static final int GONE = Integer.MIN_VALUE;

    /** Columns along the side of a square between four samples. The farthest are wide enough with two. */
    public static int split(int ring) {
        return ring < Land.RINGS - 1 ? 4 : 2;
    }

    /** Blocks along the side of a column. */
    public static int wide(int ring) {
        return Land.step(ring) / split(ring);
    }

    /** Blocks between two heights the ground may have. Far off, where a block is a dot, steps are higher, and there are fewer of them. */
    public static int rise(int ring) {
        return 1 << ring;
    }

    /** The columns of a tile, {@code n} along each side, row by row along x. */
    private static final class Columns {
        final int n;
        final int[] top, look;
        final boolean[] wet;

        Columns(int n) {
            this.n = n;
            top = new int[n * n];
            look = new int[n * n];
            wet = new boolean[n * n];
        }
    }

    /** @param gone 1 for a square of the tile, by its place in it, that isn't to be drawn: a finer tile lies there */
    public static void of(Land.Spot at, Land.Tile t, IntBinaryOperator gone, Out out) {
        Columns c = columns(at, t, gone);
        int w = wide(at.ring());
        tops(c, w, out);
        int skirt = Land.step(at.ring()) + 4;
        for (Way way : new Way[]{Way.NORTH, Way.SOUTH, Way.WEST, Way.EAST}) sides(c, w, way, skirt, at.ring() == 0, out);
        trees(at, t, c, w, out);
    }

    /** A number from 0 to 1 that is always the same for a place. */
    public static double chance(int x, int z, int salt) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ salt * 0x165667B19E3779F9L;
        h = (h ^ h >>> 32) * 0xD6E8FEB86659FD93L;
        h = (h ^ h >>> 32) * 0xD6E8FEB86659FD93L;
        return (h >>> 40) / (double) (1 << 24);
    }

    private static double mix(double k, double a, double b) {
        return a + (b - a) * k;
    }

    /** Gentle bumps between -1 and 1, so that far slopes don't step down in ruled lines. */
    private static double bumps(double x, double z) {
        int i = (int) Math.floor(x), k = (int) Math.floor(z);
        double u = x - i, v = z - k;
        u *= u * (3 - 2 * u);
        v *= v * (3 - 2 * v);
        return mix(v, mix(u, chance(i, k, 7), chance(i + 1, k, 7)), mix(u, chance(i, k + 1, 7), chance(i + 1, k + 1, 7))) * 2 - 1;
    }

    private static Columns columns(Land.Spot at, Land.Tile t, IntBinaryOperator gone) {
        int split = split(at.ring()), size = Land.SIDE * split, w = wide(at.ring()), step = Land.step(at.ring()), rise = rise(at.ring());
        Columns c = new Columns(size);
        int[] corner = new int[4];
        for (int k = 0; k < Land.SIDE; k++) for (int i = 0; i < Land.SIDE; i++) {
            int first = k * Land.POINTS + i, low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, level = Land.NOTHING;
            corner[0] = first;
            corner[1] = first + 1;
            corner[2] = first + Land.POINTS;
            corner[3] = first + Land.POINTS + 1;
            for (int n : corner) {
                low = Math.min(low, t.high()[n]);
                high = Math.max(high, t.high()[n]);
                level = Math.max(level, t.water()[n]);
            }
            boolean none = low == Land.NOTHING || gone.applyAsInt(i, k) != 0, dry = false;
            // Water that would have to hang in the air beside lower dry ground is a spring or a fall: it is left out.
            for (int n : corner) if (t.water()[n] == Land.NOTHING) {
                dry = true;
                if (t.high()[n] < level) level = Land.NOTHING;
            }
            for (int b = 0; b < split; b++) for (int a = 0; a < split; a++) {
                int to = (k * split + b) * size + i * split + a;
                if (none) {
                    c.top[to] = GONE;
                    continue;
                }
                int x = at.x0() + i * step + a * w, z = at.z0() + k * step + b * w;
                double u = (a + 0.5 - 0.5 / w) / split, v = (b + 0.5 - 0.5 / w) / split, y;
                if (at.ring() == 0 && high - low > step * 2) y = t.high()[corner[(v < 0.5 ? 0 : 2) + (u < 0.5 ? 0 : 1)]]; // a wall or a cliff, not a ramp
                else {
                    y = mix(v, mix(u, t.high()[corner[0]], t.high()[corner[1]]), mix(u, t.high()[corner[2]], t.high()[corner[3]]));
                    if (at.ring() > 0) y += bumps(x / (step * 0.7), z / (step * 0.7)) * Math.min(at.ring() * 3, 0.2 * (high - low));
                }
                int ground = (int) Math.floor(y + 0.5);
                boolean wet = level != Land.NOTHING && (ground < level || !dry);
                ground = Math.floorDiv(ground + rise / 2, rise) * rise;
                if (level != Land.NOTHING) ground = Math.max(ground, level); // still a shore
                // Where two kinds of ground meet, the line between them is ragged.
                double p = u + chance(x, z, 1) * 0.5 - 0.25, q = v + chance(x, z, 2) * 0.5 - 0.25, near = 9;
                int look = t.look()[first];
                for (int n = 0; n < 4; n++) {
                    double far = Math.abs(p - (n & 1)) + Math.abs(q - (n >> 1));
                    boolean water = t.water()[corner[n]] != Land.NOTHING;
                    if (dry && water != wet) far += 3; // only water looks like water
                    if (far >= near) continue;
                    near = far;
                    look = t.look()[corner[n]];
                }
                c.top[to] = wet ? level : ground;
                c.wet[to] = wet;
                c.look[to] = look;
            }
        }
        return c;
    }

    private static boolean same(Columns c, int a, int b) {
        return c.top[a] == c.top[b] && c.look[a] == c.look[b] && c.wet[a] == c.wet[b];
    }

    private static void tops(Columns c, int w, Out out) {
        int size = c.n;
        boolean[] done = new boolean[size * size];
        for (int b = 0; b < size; b++) for (int a = 0; a < size; a++) {
            int n = b * size + a;
            if (done[n] || c.top[n] == GONE) continue;
            int wide = 1, deep = 1;
            while (a + wide < size && !done[n + wide] && same(c, n, n + wide)) wide++;
            grow:
            while (b + deep < size) {
                for (int i = 0; i < wide; i++) if (done[n + deep * size + i] || !same(c, n, n + deep * size + i)) break grow;
                deep++;
            }
            for (int k = 0; k < deep; k++) Arrays.fill(done, n + k * size, n + k * size + wide, true);
            float y = c.top[n] - (c.wet[n] ? DIP : 0);
            out.face(Way.UP, c.wet[n] ? Part.WATER : Part.TOP, c.look[n], a * w, y, b * w, (a + wide) * w, y, (b + deep) * w);
        }
    }

    /** How low a column's side reaches where it is seen, or its own top where it isn't. */
    private static int foot(Columns c, int n, boolean edge, int beside, int skirt) {
        if (edge || c.top[beside] == GONE) return c.top[n] - skirt; // what lies there may be a little lower
        return c.top[beside] >= c.top[n] ? c.top[n] : c.top[beside] - (c.wet[beside] ? 1 : 0);
    }

    /** @param close whether a side shows the top block, the kind under it and the deep kind. Far off it is all one but for the deep */
    private static void sides(Columns c, int w, Way way, int skirt, boolean close, Out out) {
        int size = c.n;
        boolean along = way == Way.NORTH || way == Way.SOUTH; // along x
        int next = way == Way.NORTH ? -size : way == Way.SOUTH ? size : way == Way.WEST ? -1 : 1, on = along ? 1 : size;
        int last = way == Way.NORTH || way == Way.WEST ? 0 : size - 1;
        for (int row = 0; row < size; row++) for (int i = 0; i < size; ) {
            int n = along ? row * size + i : i * size + row, from = i;
            int foot = c.top[n] == GONE ? 0 : foot(c, n, row == last, n + next, skirt);
            i++;
            if (c.top[n] == GONE || foot >= c.top[n]) continue;
            for (int m = n + on; i < size && same(c, n, m) && foot(c, m, row == last, m + next, skirt) == foot; m += on) i++;
            float edge = (last == 0 ? row : row + 1) * w, lo = from * w, hi = i * w;
            int top = c.top[n], look = c.look[n];
            if (c.wet[n]) wall(out, way, Part.WATER, look, edge, lo, hi, foot, top - DIP);
            else if (!close) {
                wall(out, way, Part.FAR_SIDE, look, edge, lo, hi, Math.max(foot, top - 1 - SOIL), top);
                if (foot < top - 1 - SOIL) wall(out, way, Part.DEEP, look, edge, lo, hi, foot, top - 1 - SOIL);
            } else {
                wall(out, way, Part.SIDE, look, edge, lo, hi, top - 1, top);
                if (foot < top - 1) wall(out, way, Part.UNDER, look, edge, lo, hi, Math.max(foot, top - 1 - SOIL), top - 1);
                if (foot < top - 1 - SOIL) wall(out, way, Part.DEEP, look, edge, lo, hi, foot, top - 1 - SOIL);
            }
        }
    }

    private static void wall(Out out, Way way, Part part, int look, float edge, float lo, float hi, float foot, float top) {
        if (way == Way.NORTH || way == Way.SOUTH) out.face(way, part, look, lo, foot, edge, hi, top, edge);
        else out.face(way, part, look, edge, foot, lo, edge, top, hi);
    }

    // ---- trees ------------------------------------------------------------------------------------------------

    /**
     * Crowns of leaves over the ground. Close by, one stands where a sample met a tree; farther out, where samples lie many trees
     * apart, they are scattered as thickly as the samples round them met any.
     */
    private static void trees(Land.Spot at, Land.Tile t, Columns c, int w, Out out) {
        boolean close = at.ring() == 0;
        int split = split(at.ring()), rise = rise(at.ring()), n = close ? Land.SIDE : c.n, wide = close ? Land.STEP : w;
        int[] top = new int[n * n], foot = new int[n * n], leaf = new int[n * n];
        for (int k = 0; k < n; k++) for (int i = 0; i < n; i++) {
            int to = k * n + i, column = close ? k * split * c.n + i * split : to, x = at.x0() + i * wide, z = at.z0() + k * wide;
            top[to] = GONE;
            if (c.top[column] == GONE || c.wet[column]) continue;
            int from = k * Land.POINTS + i;
            if (!close) {
                int first = k / split * Land.POINTS + i / split;
                double u = (i % split + 0.5) / split, v = (k % split + 0.5) / split, share = 0, best = 0;
                from = first;
                for (int q = 0; q < 4; q++) {
                    int s = first + (q & 1) + (q >> 1) * Land.POINTS;
                    double much = ((q & 1) == 0 ? 1 - u : u) * (q < 2 ? 1 - v : v);
                    if (t.tall()[s] == 0) continue;
                    share += much;
                    if (much <= best) continue;
                    best = much;
                    from = s;
                }
                if (chance(x, z, 3) >= share) continue;
            }
            if (t.tall()[from] == 0) continue;
            int tall = Math.max(3, t.tall()[from] + (int) (chance(x, z, 4) * 3) - 1);
            top[to] = c.top[column] + tall;
            if (!close) top[to] = Math.floorDiv(top[to] + rise, 2 * rise) * 2 * rise; // so that a wood far off has a roof and not a thousand tops
            foot[to] = c.top[column] + (close ? Math.max(1, tall - 4 - tall / 6) : 1);
            leaf[to] = t.leaf()[from];
        }
        float off = close ? -wide / 2f : 0; // round the sample
        for (Way way : new Way[]{Way.NORTH, Way.SOUTH, Way.WEST, Way.EAST}) crowns(out, way, n, wide, off, top, foot, leaf);
        for (int k = 0; k < n; k++) for (int i = 0; i < n; i++) {
            int to = k * n + i;
            if (top[to] == GONE) continue;
            float x0 = i * wide + off, z0 = k * wide + off, x1 = x0 + wide, z1 = z0 + wide;
            if (i == 0 || !roof(top, leaf, to, to - 1)) {
                int run = 1;
                while (i + run < n && roof(top, leaf, to, to + run)) run++;
                out.face(Way.UP, Part.LEAVES, leaf[to], x0, top[to], z0, x0 + run * wide, top[to], z1);
            }
            if (close) out.face(Way.DOWN, Part.LEAVES, leaf[to], x0, foot[to], z0, x1, foot[to], z1);
            if (!close) continue;
            float x = i * wide, z = k * wide, low = Math.min(foot[to], c.top[k * split * c.n + i * split]);
            wall(out, Way.NORTH, Part.TRUNK, leaf[to], z, x, x + 1, low, foot[to]);
            wall(out, Way.SOUTH, Part.TRUNK, leaf[to], z + 1, x, x + 1, low, foot[to]);
            wall(out, Way.WEST, Part.TRUNK, leaf[to], x, z, z + 1, low, foot[to]);
            wall(out, Way.EAST, Part.TRUNK, leaf[to], x + 1, z, z + 1, low, foot[to]);
        }
    }

    private static boolean roof(int[] top, int[] leaf, int a, int b) {
        return top[a] == top[b] && leaf[a] == leaf[b];
    }

    /** The sides of all crowns that look one way, down to the crown beside them. */
    private static void crowns(Out out, Way way, int n, int wide, float off, int[] top, int[] foot, int[] leaf) {
        boolean along = way == Way.NORTH || way == Way.SOUTH;
        int next = way == Way.NORTH ? -n : way == Way.SOUTH ? n : way == Way.WEST ? -1 : 1, on = along ? 1 : n, last = way == Way.NORTH || way == Way.WEST ? 0 : n - 1;
        for (int row = 0; row < n; row++) for (int i = 0; i < n; ) {
            int at = along ? row * n + i : i * n + row, from = i++;
            if (top[at] == GONE) continue;
            int low = Math.max(foot[at], row == last ? GONE : top[at + next]);
            if (low >= top[at]) continue;
            for (int m = at + on; i < n && roof(top, leaf, at, m) && Math.max(foot[m], row == last ? GONE : top[m + next]) == low; m += on) i++;
            wall(out, way, Part.LEAVES, leaf[at], (last == 0 ? row : row + 1) * wide + off, from * wide + off, i * wide + off, low, top[at]);
        }
    }
}
