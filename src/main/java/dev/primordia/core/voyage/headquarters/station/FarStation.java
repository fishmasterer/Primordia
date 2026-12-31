package dev.primordia.core.voyage.headquarters.station;

import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqPlan;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * A headquarters as it is seen from further off than its blocks are: the same plan in cells of two blocks, with only the faces that
 * can be seen from outside, by the column of 16 each is in. So a column can be left out as soon as its own blocks are there.
 */
public final class FarStation {
    private FarStation() {}

    /** Not drawn at all. */
    public static final int NOTHING = -1;
    /** Added to a colour that shines of itself. */
    public static final int LIT = 1 << 24;
    private static final int CELL = 2;

    /** One flat square: its corners, in blocks from the plan's middle, and its colour with its shade in it. */
    public record Face(float[] at, int rgb) {}

    /** A column's place: 16 blocks a step, counted from the column that the plan's corner offset is in. */
    public record Column(int x, int z) {}

    /**
     * @param ox     how far the plan's middle is into its column, 0 to 15
     * @param oz     and the other way
     * @param colour a block's colour, {@link #NOTHING}, or a colour and {@link #LIT}
     */
    public static Map<Column, List<Face>> of(HqPlan plan, int ox, int oz, ToIntFunction<String> colour) {
        Map<String, Integer> known = new HashMap<>();
        int half = plan.blocks().half + 16, wide = 2 * half / CELL + 4;
        int[] low = {Integer.MAX_VALUE}, high = {Integer.MIN_VALUE};
        plan.blocks().forEach((x, y, z, b) -> {
            low[0] = Math.min(low[0], y);
            high[0] = Math.max(high[0], y);
        });
        if (low[0] > high[0]) return Map.of();
        int y0 = Math.floorDiv(low[0], CELL) - 1, tall = Math.floorDiv(high[0], CELL) - y0 + 2, base = Math.floorDiv(-half, CELL) - 1;
        Grid g = new Grid(wide, tall);
        // How many blocks a cell has, their colours added up, and the same of those that shine.
        int[][] sum = new int[8][g.size()];
        plan.blocks().forEach((x, y, z, b) -> {
            int c = known.computeIfAbsent(b, colour::applyAsInt);
            if (c == NOTHING) return;
            int i = g.at(Math.floorDiv(x + ox, CELL) - base, Math.floorDiv(y, CELL) - y0, Math.floorDiv(z + oz, CELL) - base), o = (c & LIT) != 0 ? 4 : 0;
            sum[o][i]++;
            sum[o + 1][i] += c >> 16 & 255;
            sum[o + 2][i] += c >> 8 & 255;
            sum[o + 3][i] += c & 255;
        });
        BitSet solid = new BitSet(g.size()), shut = new BitSet(g.size());
        for (int i = 0; i < g.size(); i++) if (sum[0][i] + sum[4][i] >= 2 || sum[4][i] > 0) solid.set(i);
        // Nobody sees into the rooms from there, though some have an open door.
        for (HqPlan.Room r : plan.places()) if (r.place() != HqPlace.DOCK) {
            HqPlan.Box b = r.box();
            for (int x = b.x0(); x <= b.x1(); x++) for (int y = b.y0(); y <= b.y1(); y++) for (int z = b.z0(); z <= b.z1(); z++)
                shut.set(g.at(Math.floorDiv(x + ox, CELL) - base, Math.floorDiv(y, CELL) - y0, Math.floorDiv(z + oz, CELL) - base));
        }
        BitSet out = outside(g, solid, shut);
        Map<Column, List<Face>> faces = new HashMap<>();
        for (int y = 0; y < tall; y++) for (int z = 0; z < wide; z++) for (int x = 0; x < wide; x++) {
            int i = g.at(x, y, z);
            if (!solid.get(i)) continue;
            for (int f = 0; f < 6; f++) {
                int[] d = WAYS[f];
                if (!g.holds(x + d[0], y + d[1], z + d[2]) || !out.get(g.at(x + d[0], y + d[1], z + d[2]))) continue;
                int wx = (x + base) * CELL, wz = (z + base) * CELL;
                faces.computeIfAbsent(new Column(Math.floorDiv(wx, 16), Math.floorDiv(wz, 16)), k -> new ArrayList<>())
                        .add(new Face(square(wx - ox, (y + y0) * CELL, wz - oz, f), paint(sum, i, SHADE[f])));
            }
        }
        return faces;
    }

    private record Grid(int wide, int tall) {
        int size() { return wide * tall * wide; }

        int at(int x, int y, int z) { return (y * wide + z) * wide + x; }

        boolean holds(int x, int y, int z) { return x >= 0 && y >= 0 && z >= 0 && x < wide && y < tall && z < wide; }
    }

    static final int[][] WAYS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    /** How much light each side has, as the game's own blocks have it. */
    static final float[] SHADE = {0.6f, 0.6f, 1, 0.5f, 0.8f, 0.8f};
    private static final double DIM = 0.88;

    /** Every cell that open space reaches. */
    private static BitSet outside(Grid g, BitSet solid, BitSet shut) {
        BitSet out = new BitSet(g.size());
        int[] next = new int[g.size()];
        int n = 0;
        out.set(0);
        next[n++] = 0;
        while (n > 0) {
            int i = next[--n], x = i % g.wide, z = i / g.wide % g.wide, y = i / g.wide / g.wide;
            for (int[] d : WAYS) {
                if (!g.holds(x + d[0], y + d[1], z + d[2])) continue;
                int j = g.at(x + d[0], y + d[1], z + d[2]);
                if (out.get(j) || solid.get(j) || shut.get(j)) continue;
                out.set(j);
                next[n++] = j;
            }
        }
        return out;
    }

    private static int paint(int[][] sum, int i, float shade) {
        int n = sum[0][i], lit = sum[4][i];
        // A light shows from far off, however small it is in its cell.
        double k = lit == 0 ? 0 : Math.min(1, 0.3 + 0.1 * lit);
        int rgb = 0;
        for (int c = 1; c <= 3; c++) {
            double dull = n == 0 ? 0 : sum[c][i] / (double) n * shade * DIM, bright = lit == 0 ? 0 : sum[4 + c][i] / (double) lit;
            rgb = rgb << 8 | (int) Math.min(255, dull * (n == 0 ? 0 : 1 - k) + bright * (n == 0 ? 1 : k));
        }
        return rgb;
    }

    /** One side of a cell, its corners going round as seen from outside. */
    private static float[] square(int x, int y, int z, int f) {
        return side(x, y, z, x + CELL, y + CELL, z + CELL, f);
    }

    /** One side of a box, in the order of {@link #WAYS}, its corners going round as seen from outside. */
    public static float[] side(double x0, double y0, double z0, double x1, double y1, double z1, int f) {
        float a = (float) x0, b = (float) y0, c = (float) z0, d = (float) x1, e = (float) y1, g = (float) z1;
        return switch (f) {
            case 0 -> new float[]{d, b, g, d, b, c, d, e, c, d, e, g};
            case 1 -> new float[]{a, b, c, a, b, g, a, e, g, a, e, c};
            case 2 -> new float[]{a, e, g, d, e, g, d, e, c, a, e, c};
            case 3 -> new float[]{a, b, c, d, b, c, d, b, g, a, b, g};
            case 4 -> new float[]{a, b, g, d, b, g, d, e, g, a, e, g};
            default -> new float[]{d, b, c, a, b, c, a, e, c, d, e, c};
        };
    }

    /** How much light a side has. */
    public static float shade(int f) {
        return SHADE[f];
    }
}
