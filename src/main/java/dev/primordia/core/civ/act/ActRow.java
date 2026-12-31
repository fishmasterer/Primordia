package dev.primordia.core.civ.act;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The row of stones a town picks a grand act from (docs/grand-acts.md, "Picking one"): where each stone is before the Hall, and what stands
 * on it. A place is {how far to the viewer, how far to their right}, for the view of {@code civ.war.YardRanks}. No game classes.
 */
public final class ActRow {
    private ActRow() {}

    /** How many stones there is room for at once: a town's own three acts and a last one. */
    public static final int SHOWN = 4;
    /** How far apart they are, and half the width the view has to show, in blocks. */
    public static final double APART = 3.2, HALF = 6.2;
    /** Bodies larger than this are drawn this large, in blocks. */
    public static final double LARGEST = 1.6;
    /** How many units of a {@link Piece} a block has, how high the stone is in them and half its width. */
    public static final int UNITS = 32, STONE = 26, WIDE = 26;

    /** What a piece is made of. {@code WAY} has the colour of the act's way once it can be used, and is grey before; {@code BAND} is the line round the stone. */
    public enum Stuff { STONE, PLANKS, LOG, IRON, CLOTH, CLOUD, SACK, GOLD, WAY, BAND }

    /** A box: its middle, its size, and how it is turned about that middle, in degrees: round, then over to the viewer, then to the side. */
    public record Piece(Stuff of, double x, double y, double z, double wide, double high, double deep, double yaw, double pitch, double roll) {
        Piece up(double by) { return new Piece(of, x, y + by, z, wide, high, deep, yaw, pitch, roll); }

        /** How far it can reach from its middle. */
        public double reach() { return Math.sqrt(wide * wide + high * high + deep * deep) / 2; }
    }

    // ---- where they are ----------------------------------------------------------------------------------------------

    /** The first act that is shown when this one is chosen: whole rows at a time. */
    public static int first(int chosen, int all) { return all <= SHOWN ? 0 : Math.clamp(chosen, 0, all - 1) / SHOWN * SHOWN; }

    public static List<double[]> spots(int n) {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(new double[]{0, (i - (n - 1) / 2.0) * APART});
        return out;
    }

    /** Where the player stands: between two stones, so that they hide none. */
    public static double[] you(int n) { return new double[]{2.9, n % 2 == 0 ? 0 : APART / 2}; }

    /** The lamps between the stones. */
    public static List<double[]> lamps(int n) {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < n - 1; i++) out.add(new double[]{-1.3, (i + 1 - (n - 1) / 2.0) * APART});
        return out;
    }

    // ---- what stands there -------------------------------------------------------------------------------------------

    /** The stone itself; it goes a little into the ground, which is not always flat. */
    public static List<Piece> stone() {
        return List.of(box(Stuff.STONE, 0, -10, 0, 62, 16, 62), box(Stuff.STONE, 0, 6, 0, 52, 14, 52), box(Stuff.BAND, 0, 20, 0, 53, 4, 53), box(Stuff.STONE, 0, 24, 0, 52, 2, 52));
    }

    /** What stands on the stone of an act, from its top up. Any of the last ones is a star. */
    public static List<Piece> model(GrandAct act) {
        List<Piece> out = new ArrayList<>();
        switch (act) {
            case HARD_HULLS -> { // a cart behind a great shield
                out.add(box(Stuff.PLANKS, 0, 8, -9, 40, 12, 14));
                for (int x : new int[]{-14, 14}) out.add(box(Stuff.LOG, x, 0, -9, 10, 10, 18));
                out.add(box(Stuff.IRON, 0, 6, 8, 34, 30, 3));
                out.add(box(Stuff.IRON, 0, 0, 8, 22, 6, 3));
                out.add(box(Stuff.WAY, 0, 9, 10, 26, 24, 2));
                out.add(box(Stuff.IRON, 0, 15, 11.5, 10, 10, 3));
            }
            case STONEFALL -> { // three stones on their way down to a house
                out.add(box(Stuff.STONE, 8, 0, -4, 24, 13, 20));
                out.add(box(Stuff.PLANKS, 8, 13, -4, 28, 4, 24));
                out.add(box(Stuff.PLANKS, 8, 17, -4, 18, 4, 16));
                double[][] stones = {{-14, 26, 6, 15}, {6, 43, 0, 12}, {-20, 52, -4, 9}};
                for (double[] s : stones) {
                    out.add(new Piece(Stuff.STONE, s[0], s[1], s[2], s[3], s[3], s[3], 30, 25, 15));
                    out.add(new Piece(Stuff.WAY, s[0] - s[3] * 0.55, s[1] + s[3] * 0.75, s[2], s[3] * 0.7, s[3] * 0.7, s[3] * 0.7, 10, 30, 40));
                    out.add(new Piece(Stuff.WAY, s[0] - s[3], s[1] + s[3] * 1.35, s[2], s[3] * 0.4, s[3] * 0.4, s[3] * 0.4, 40, 10, 20));
                }
            }
            case BROKEN_GATES -> {
                out.add(box(Stuff.STONE, -20, 0, 0, 11, 46, 12));
                out.add(box(Stuff.STONE, 20, 0, 0, 11, 34, 12));
                out.add(box(Stuff.STONE, -20, 46, 0, 15, 6, 16));
                out.add(box(Stuff.STONE, -9, 38, 0, 12, 9, 10));
                out.add(new Piece(Stuff.PLANKS, -7, 17, 6, 14, 34, 3, -38, 8, 0));
                out.add(new Piece(Stuff.PLANKS, 9, 8, 10, 14, 30, 3, 14, -58, 12));
                out.add(new Piece(Stuff.WAY, -7, 24, 7.6, 11, 4, 3, -38, 8, 0));
                double[][] lie = {{-1, 14, 7}, {15, 19, 6}, {21, 14, 8}, {-10, 20, 5}};
                for (double[] s : lie) out.add(box(Stuff.STONE, s[0], 0, s[1], s[2], s[2] * 0.8, s[2]));
            }
            case QUIET_DAY -> { // a dove on a bell
                out.add(box(Stuff.LOG, -18, 0, 0, 5, 34, 6));
                out.add(box(Stuff.LOG, 18, 0, 0, 5, 34, 6));
                out.add(box(Stuff.LOG, 0, 34, 0, 46, 5, 8));
                out.add(box(Stuff.GOLD, 0, 9, 0, 20, 5, 20));
                out.add(box(Stuff.GOLD, 0, 14, 0, 15, 14, 15));
                out.add(box(Stuff.IRON, 0, 28, 0, 4, 6, 4));
                out.add(box(Stuff.CLOTH, 0, 39, 0, 16, 10, 9));
                out.add(box(Stuff.CLOTH, 8, 46, 0, 8, 8, 7));
                out.add(box(Stuff.GOLD, 13.5, 48, 0, 4, 3, 3));
                out.add(new Piece(Stuff.CLOTH, -11, 46, 0, 12, 3, 7, 0, 0, -20));
                out.add(new Piece(Stuff.CLOTH, -3, 53, -7, 11, 3, 14, 0, 40, -10));
                out.add(new Piece(Stuff.CLOTH, -3, 53, 7, 11, 3, 14, 0, -40, -10));
                out.add(box(Stuff.WAY, 14, 43, 0, 9, 2, 3));
            }
            case GOOD_WORD -> { // a tree with a heart for a crown
                out.add(box(Stuff.LOG, 0, 0, 0, 6, 18, 6));
                String[] rows = {".##.##.", "#######", "#######", ".#####.", "..###..", "...#..."};
                for (int j = 0; j < rows.length; j++) for (int from = 0; from < 7; from++) { // each run of one row is one box
                    int to = from;
                    while (to < 7 && rows[j].charAt(to) == '#') to++;
                    if (to > from) out.add(box(Stuff.WAY, (from + to - 7) * 4, 56 - j * 8, 0, (to - from) * 8, 8, 10));
                    from = to;
                }
            }
            case DARK_SKY -> { // a black cloud with its lightning over a house
                out.add(box(Stuff.STONE, 0, 0, 0, 20, 10, 16));
                out.add(box(Stuff.PLANKS, 0, 10, 0, 24, 4, 20));
                double[][] cloud = {{0, 40, 0, 46, 12, 28}, {-9, 50, 2, 26, 9, 20}, {12, 50, -2, 18, 6, 16}, {-4, 34, 0, 30, 6, 18}};
                for (double[] c : cloud) out.add(box(Stuff.CLOUD, c[0], c[1], c[2], c[3], c[4], c[5]));
                out.add(new Piece(Stuff.WAY, 6, 29, 6, 4, 13, 3, 0, 0, -28));
                out.add(box(Stuff.WAY, 5, 22.5, 6, 10, 3, 3));
                out.add(new Piece(Stuff.WAY, 5, 18, 6, 3, 11, 3, 0, 0, -28));
            }
            case DEAD_CALM -> { // a boat whose sail hangs
                out.add(new Piece(Stuff.PLANKS, 0, 2, 0, 44, 4, 14, 24, 0, 0));
                out.add(new Piece(Stuff.PLANKS, 0, 6.5, 0, 52, 5, 18, 24, 0, 0));
                out.add(box(Stuff.LOG, 0, 9, 0, 3, 47, 3));
                out.add(new Piece(Stuff.LOG, 0, 51.5, 1, 36, 3, 3, 24, 0, 0));
                double c = Math.cos(Math.toRadians(24)), s = Math.sin(Math.toRadians(24));
                for (int i = 0; i < 6; i++) {
                    double at = -13.5 + i * 5.4, low = 24 + i % 2 * 3, out2 = 3 + i % 2;
                    out.add(new Piece(i % 2 == 0 ? Stuff.CLOTH : Stuff.WAY, at * c + out2 * s, (low + 50) / 2, -at * s + out2 * c, 5.4, 50 - low, 1.4, 24, 0, 0));
                }
            }
            case FAT_PURSE -> { // a purse that runs over
                out.add(box(Stuff.SACK, 0, 0, 0, 34, 24, 28));
                out.add(box(Stuff.SACK, 0, 24, 0, 26, 7, 22));
                out.add(box(Stuff.WAY, 0, 31, 0, 18, 4, 16));
                out.add(box(Stuff.SACK, 0, 35, 0, 26, 7, 22));
                double[][] coins = {{-6, 42, 4}, {5, 42, -2}, {0, 46, 2}, {-20, 0, 14}, {19, 0, 16}, {14, 0, 20}, {-11, 0, 19}, {17, 4, 17}};
                for (double[] c : coins) out.add(new Piece(Stuff.GOLD, c[0], c[1] + 2, c[2], 9, 3, 9, c[0] * 11, 0, 0));
            }
            case GOLDEN_WEEK -> { // a market stall
                for (int x : new int[]{-21, 21}) for (int z : new int[]{-11, 11}) out.add(box(Stuff.LOG, x, 0, z, 4, 40, 4));
                out.add(box(Stuff.PLANKS, 0, 0, 3, 40, 15, 14));
                for (int i = 0; i < 6; i++) out.add(new Piece(i % 2 == 0 ? Stuff.WAY : Stuff.CLOTH, -22.5 + i * 9, 43, 1, 9, 4, 36, 0, 14, 0));
                double[][] lie = {{-13, 9}, {-4, 6}, {5, 10}, {14, 7}};
                for (double[] c : lie) out.add(box(Stuff.GOLD, c[0], 15, 3, 8, c[1], 8));
            }
            default -> {
                out.add(box(Stuff.STONE, 0, 0, 0, 18, 6, 18));
                double[][] turns = {{0, 0, 45}, {0, 45, 0}, {45, 0, 20}};
                for (double[] t : turns) out.add(new Piece(Stuff.WAY, 0, 33, 0, 26, 26, 26, t[0], t[1], t[2]));
            }
        }
        return out.stream().map(p -> p.up(STONE)).toList();
    }

    /** The sparks round the act that is chosen, if it can be used, so many seconds in: {x, y, z} in units of a {@link Piece}, each a small cube. */
    public static List<double[]> sparks(double seconds) {
        Random r = new Random(4);
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < 22; i++) {
            double x = (r.nextDouble() - 0.5) * 80, z = (r.nextDouble() - 0.5) * 30, from = r.nextDouble(), sway = r.nextDouble() * 6.28;
            out.add(new double[]{x + 2 * Math.sin(seconds + sway), STONE + 14 + 66 * ((from + seconds * 0.04) % 1), z});
        }
        return out;
    }

    /** A box on its foot: {@code y} is where it starts. */
    private static Piece box(Stuff of, double x, double y, double z, double wide, double high, double deep) {
        return new Piece(of, x, y + high / 2, z, wide, high, deep, 0, 0, 0);
    }
}
