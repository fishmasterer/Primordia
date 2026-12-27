package dev.primordia.core.moment;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The stone the ship drops, as it looks from outside: a clump of whole blocks. The view from inside it is a picture, made by {@code tools/art/make_opening.py}. */
public final class FallenStone {
    private FallenStone() {}

    public enum Stuff { DEEPSLATE, BLACKSTONE, PRISMARINE, LANTERN }

    /** The six ways out of a block, in the order of {@link Block#next}: right, left, up, down, back, front. */
    public static final int[][] WAYS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /**
     * One block, by the corner it begins at.
     *
     * @param next which of its six sides another block covers
     */
    public record Block(double x, double y, double z, Stuff stuff, boolean[] next) {}

    /** Round its middle: three blocks across and four high, with corners missing and lanterns showing between. */
    public static final List<Block> CLUMP = clump();

    private static List<Block> clump() {
        Map<List<Integer>, Stuff> at = new HashMap<>();
        List<List<Integer>> missing = List.of(List.of(1, 3, 0), List.of(0, 0, 1), List.of(2, 3, 1)),
                lit = List.of(List.of(1, 1, 1), List.of(1, 2, 1), List.of(1, 1, 2), List.of(0, 2, 1), List.of(2, 2, 0), List.of(1, 0, 0));
        for (int i = 0; i < 3; i++) for (int j = 0; j < 4; j++) for (int k = 0; k < 3; k++) {
            List<Integer> c = List.of(i, j, k);
            if (i != 1 && k != 1 && (j == 0 || j == 3) || missing.contains(c)) continue;
            at.put(c, lit.contains(c) ? Stuff.LANTERN : rock(i, j, k));
        }
        return blocks(at, -1.5, -2, -1.5);
    }

    private static Stuff rock(int i, int j, int k) {
        double h = hash(i, j, k);
        return h < 0.5 ? Stuff.DEEPSLATE : h < 0.75 ? Stuff.BLACKSTONE : Stuff.PRISMARINE;
    }

    /** In a set order, so it looks the same on every start. */
    private static List<Block> blocks(Map<List<Integer>, Stuff> at, double x, double y, double z) {
        List<Block> out = new ArrayList<>();
        at.keySet().stream().sorted(java.util.Comparator.<List<Integer>>comparingInt(c -> c.get(0)).thenComparingInt(c -> c.get(1)).thenComparingInt(c -> c.get(2))).forEach(c -> {
            boolean[] next = new boolean[6];
            for (int w = 0; w < 6; w++) next[w] = at.containsKey(List.of(c.get(0) + WAYS[w][0], c.get(1) + WAYS[w][1], c.get(2) + WAYS[w][2]));
            out.add(new Block(c.get(0) + x, c.get(1) + y, c.get(2) + z, at.get(c), next));
        });
        return List.copyOf(out);
    }

    private static double hash(int a, int b, int c) {
        int n = a * 374761393 + b * 668265263 + c * 982451653;
        n = (n ^ n >>> 13) * 1274126177;
        return ((n ^ n >>> 16) & 0xFFFF) / 65535.0;
    }
}
