package dev.primordia.core.moment;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The stone the ship drops: a clump of whole blocks, as it looks from outside ({@link #CLUMP}) and to whoever falls in it ({@link #ROUND}). */
public final class FallenStone {
    private FallenStone() {}

    public enum Stuff { DEEPSLATE, BLACKSTONE, PRISMARINE, LANTERN }

    /** The six ways out of a block, in the order of {@link Block#next}: right, left, up, down, back, front. */
    public static final int[][] WAYS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /**
     * One block, by the corner it begins at.
     *
     * @param next which of its six sides another block covers
     * @param late when it goes as the stone breaks, 0 for the first and 1 for the last
     */
    public record Block(double x, double y, double z, Stuff stuff, boolean[] next, double late) {}

    /** From outside, round its middle: three blocks across and four high, with corners missing and lanterns showing between. */
    public static final List<Block> CLUMP = clump();

    /** How far before the eye the wall of {@link #ROUND} is, in blocks. */
    public static final double AWAY = 2.4;
    /** From inside: a wall before the eye with a hole in its middle, and nearer blocks round its edge. {@code z} is back toward the eye, which is at 0. */
    public static final List<Block> ROUND = round();

    /** How far a block of {@link #ROUND} has gone, 0 to 1, when the stone is this far broken open. */
    public static double gone(Block b, double open) { return Ease.clamp((open - b.late * 0.45) / 0.55); }

    /** How cracked a block of {@link #ROUND} looks at a film second, in the game's own ten steps, or -1 for not at all. */
    public static int cracked(Block b, double t) {
        double k = (t - Opening.SPLASH) / (Opening.CRACK - Opening.SPLASH) * 1.4 - b.late * 0.4;
        return k <= 0 ? -1 : (int) Math.min(9, k * 10);
    }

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

    private static List<Block> round() {
        Map<List<Integer>, Stuff> at = new HashMap<>();
        for (int i = -9; i <= 9; i++) for (int j = -6; j <= 6; j++) {
            double r = Math.hypot(i / 1.42, j);
            if (r <= 2.05 && !(i == -2 && j == 1)) continue;
            at.put(List.of(i, j, 0), r < 5 && hash(i, j, 9) > 0.93 ? Stuff.LANTERN : rock(i, j, 3));
            if (r > 3.1 + 0.9 * hash(i, j, 5)) at.put(List.of(i, j, 1), rock(i, j, 4));
        }
        return blocks(at, -0.5, -0.5, -AWAY - 1);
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
            out.add(new Block(c.get(0) + x, c.get(1) + y, c.get(2) + z, at.get(c), next, hash(c.get(0), c.get(1), 7)));
        });
        return List.copyOf(out);
    }

    private static double hash(int a, int b, int c) {
        int n = a * 374761393 + b * 668265263 + c * 982451653;
        n = (n ^ n >>> 13) * 1274126177;
        return ((n ^ n >>> 16) & 0xFFFF) / 65535.0;
    }
}
