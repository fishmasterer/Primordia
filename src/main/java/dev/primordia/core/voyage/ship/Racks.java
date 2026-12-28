package dev.primordia.core.voyage.ship;

import java.util.ArrayList;
import java.util.List;

/**
 * The open locker the hold is shown in: four boards of nine places, its doors to the sides, and under it a drawer with what the player carries,
 * leaning to whoever looks. It hangs before the eye, which is at 0, the same way wherever it is opened. Places are in blocks: to the right, up,
 * and on from the eye. This knows the shape, where everything is on the screen and what is under the pointer; the client paints it.
 */
public final class Racks {
    private Racks() {}

    public static final int ACROSS = 9, ROWS = 4, PLACES = ACROSS * ROWS;
    /** How the drawer's rows go: the pack's three and then the belt. */
    public static final int DRAWER = 36;

    public enum Paint { WOOD, METAL, PLAIN }

    /** A flat piece: its corners in order, three numbers each, where they are on the paint from 0 to 1, and its colour. */
    public record Quad(double[] at, float[] uv, Paint paint, int rgb) {}

    private static final double ON = 2.6, MIDDLE = -0.1, WIDE = 2.62, HIGH = 1.34, DEEP = 0.34;
    private static final double LEFT = -WIDE / 2, FOOT = MIDDLE - HIGH / 2, TOP = MIDDLE + HIGH / 2, BACK = ON + DEEP;
    private static final double COLUMN = WIDE / ACROSS, BOARD = HIGH / ROWS;
    /** How far the eye looks down. */
    private static final double DIP = Math.toRadians(7.65);

    /** How large what stands on a board is, and what lies in the drawer. */
    public static final double THING = 0.205, CARRIED = 0.118;
    /** How far the drawer leans back from upright, in degrees. */
    public static final double LEANS = Math.toDegrees(Math.atan2(0.6, 0.8));

    // ---- how it is seen -------------------------------------------------------------------------------------------

    private static final double SEES = Math.tan(Math.toRadians(27.5));
    /** The rack and its doors, against the height of the picture; and what the words beside it want, in fine pixels. */
    private static final double BROAD = 1.25, WORDS = 86;

    /**
     * How a screen sees it. {@code tan} is half its height at one block from the eye. {@code cramped}: there is no room beside the rack, and the
     * words go over it, for which it stands smaller.
     */
    public record View(double aspect, double tan, boolean cramped) {
        public static View of(double wide, double high) {
            double aspect = wide / Math.max(1, high);
            boolean cramped = (wide - BROAD * high) / 2 < WORDS;
            return new View(aspect, SEES * Math.max(1, BROAD / aspect) * (cramped ? 1.14 : 1), cramped);
        }

        /** Where a place is on the screen, from 0 to 1 to the right and down. */
        public double[] on(double[] p) {
            double k = tan * (p[2] * Math.cos(DIP) - p[1] * Math.sin(DIP));
            return new double[]{0.5 + p[0] / (k * aspect) / 2, 0.5 - (p[1] * Math.cos(DIP) + p[2] * Math.sin(DIP)) / k / 2};
        }
    }

    /** How far the eye looks down, in degrees. */
    public static double dip() {
        return Math.toDegrees(DIP);
    }

    // ---- places ---------------------------------------------------------------------------------------------------

    private static double column(int i) {
        return LEFT + (i % ACROSS + 0.5) * COLUMN;
    }

    private static double board(int i) {
        return TOP - (i / ACROSS + 1) * BOARD;
    }

    /** Where a thing stands on the boards: the middle of its foot. The chosen one is drawn a little to the front. */
    public static double[] thing(int i, boolean chosen) {
        return new double[]{column(i), board(i) + (chosen ? 0.045 : 0.012), ON + (chosen ? -0.02 : 0.09)};
    }

    /** Where its number goes on the screen: under it, on the edge of its board. */
    public static double[] number(View v, int i, boolean chosen) {
        return new double[]{v.on(thing(i, chosen))[0], v.on(new double[]{column(i), board(i) - 0.014, ON - 0.035})[1]};
    }

    private static double[][] front(int i) {
        double x = column(i), y = board(i), h = COLUMN / 2;
        return new double[][]{{x - h, y - 0.03, ON}, {x + h, y - 0.03, ON}, {x + h, y + BOARD - 0.03, ON}, {x - h, y + BOARD - 0.03, ON}};
    }

    private static final double PLACE = 0.158, GAP = 0.03;

    /** A place in the drawer: so far to the right in it, down it, and out of it. */
    private static double[] drawer(double right, double down, double out) {
        return new double[]{-4.5 * PLACE + right, FOOT - 0.09 - 0.8 * down + 0.6 * out, ON - 0.06 - 0.6 * down - 0.8 * out};
    }

    private static double down(int row) {
        return row * PLACE + (row == 3 ? GAP : 0);
    }

    /** The middle of a place in the drawer: 0 to 26 the pack, then the belt. */
    public static double[] carried(int i) {
        return drawer((i % ACROSS + 0.5) * PLACE, down(i / ACROSS) + PLACE / 2, 0.012);
    }

    /** Where the end of its number goes on the screen. */
    public static double[] count(View v, int i) {
        return v.on(drawer((i % ACROSS + 0.93) * PLACE, down(i / ACROSS) + PLACE * 0.93, 0.03));
    }

    private static double[][] cell(int i, double in) {
        double x = i % ACROSS * PLACE, y = down(i / ACROSS);
        return new double[][]{drawer(x + in, y + in, 0.002), drawer(x + PLACE - in, y + in, 0.002), drawer(x + PLACE - in, y + PLACE - in, 0.002), drawer(x + in, y + PLACE - in, 0.002)};
    }

    /** What is at a place on the screen, from 0 to 1 to the right and down: a place on the boards, one in the drawer after those, or -1. */
    public static int under(View v, double x, double y) {
        for (int i = 0; i < DRAWER; i++) if (within(v, cell(i, 0), x, y)) return PLACES + i;
        for (int i = 0; i < PLACES; i++) if (within(v, front(i), x, y)) return i;
        return -1;
    }

    private static boolean within(View v, double[][] corners, double x, double y) {
        int left = 0;
        for (int i = 0; i < 4; i++) {
            double[] a = v.on(corners[i]), b = v.on(corners[(i + 1) % 4]);
            if ((b[0] - a[0]) * (y - a[1]) - (b[1] - a[1]) * (x - a[0]) >= 0) left++;
        }
        return left == 0 || left == 4;
    }

    // ---- what it is made of ---------------------------------------------------------------------------------------

    /** All of it that stays as it is. */
    public static List<Quad> built() {
        List<Quad> out = new ArrayList<>();
        double[] steel = {0.33, 0.31, 0.31};
        box(out, LEFT, FOOT, BACK, -LEFT, TOP, BACK + 0.03, Paint.WOOD, 0.62, 0.46, 0.36);
        for (double x : new double[]{LEFT - 0.07, -LEFT}) box(out, x, FOOT - 0.62, ON - 0.05, x + 0.07, TOP + 0.09, BACK + 0.03, Paint.METAL, steel);
        box(out, LEFT, TOP, ON - 0.05, -LEFT, TOP + 0.09, BACK + 0.03, Paint.METAL, steel);
        for (int r = 0; r <= ROWS; r++) {
            double y = FOOT + r * BOARD;
            box(out, LEFT, y - 0.028, ON - 0.02, -LEFT, y, BACK, Paint.WOOD, 0.74, 0.58, 0.44);
            box(out, LEFT, y - 0.034, ON - 0.035, -LEFT, y + 0.006, ON - 0.02, Paint.WOOD, 0.95, 0.74, 0.55);
            if (r == ROWS) break;
            // A strip of light under the board above, and how it falls on the back.
            box(out, LEFT + 0.01, y + BOARD - 0.05, ON + 0.02, -LEFT - 0.01, y + BOARD - 0.034, ON + 0.045, Paint.PLAIN, 1, 0.86, 0.6);
            double[][] falls = {{0.05, 0.10, 1.35}, {0.10, 0.17, 1.05}, {0.17, 0.25, 0.75}};
            for (double[] f : falls) box(out, LEFT, y + BOARD - f[1], BACK - 0.004, -LEFT, y + BOARD - f[0], BACK - 0.001, Paint.WOOD, 1.05 * f[2], 0.76 * f[2], 0.52 * f[2]);
        }
        double wide = ACROSS * PLACE, high = down(3) + PLACE;
        sheet(out, -0.05, -0.05, wide + 0.05, high + 0.06, 0, Paint.WOOD, 0.5, 0.4, 0.31);
        for (int i = 0; i < DRAWER; i++) {
            double[][] c = cell(i, 0.006);
            boolean belt = i >= 27;
            out.add(new Quad(flat(c), new float[]{0, 0, 1, 0, 1, 1, 0, 1}, Paint.PLAIN, belt ? rgb(0.24, 0.18, 0.13, 1) : rgb(0.17, 0.13, 0.11, 1)));
        }
        sheet(out, -0.075, -0.05, -0.05, high + 0.07, 0.03, Paint.WOOD, 0.75, 0.6, 0.4);
        sheet(out, wide + 0.05, -0.05, wide + 0.075, high + 0.07, 0.03, Paint.WOOD, 0.75, 0.6, 0.4);
        sheet(out, -0.075, high + 0.06, wide + 0.075, high + 0.085, 0.03, Paint.WOOD, 0.95, 0.76, 0.46);
        return out;
    }

    /** Both doors, {@code open} from 0, standing out to the front, to 1, folded back. */
    public static List<Quad> doors(double open) {
        List<Quad> out = new ArrayList<>();
        double turn = Math.toRadians(88 + (-38 - 88) * open), wide = 0.62;
        for (int side : new int[]{-1, 1}) {
            double hinge = side * (WIDE / 2 + 0.07), from = side > 0 ? hinge : hinge - wide;
            List<Quad> door = new ArrayList<>();
            box(door, from, FOOT - 0.02, ON - 0.09, from + wide, TOP + 0.09, ON - 0.05, Paint.METAL, 0.40, 0.37, 0.36);
            for (double y : new double[]{0.12, 0.17, 0.22}) box(door, from + 0.2, TOP - y - 0.03, ON - 0.105, from + 0.44, TOP - y, ON - 0.085, Paint.PLAIN, 0.16, 0.14, 0.14);
            box(door, from + 0.06, FOOT + 0.06, ON - 0.105, from + 0.56, FOOT + 0.75, ON - 0.085, Paint.METAL, 0.46, 0.43, 0.41);
            double grip = side > 0 ? from + 0.52 : from + 0.05;
            box(door, grip, MIDDLE + 0.12, ON - 0.13, grip + 0.05, MIDDLE + 0.24, ON - 0.085, Paint.PLAIN, 0.93, 0.73, 0.38);
            double c = Math.cos(turn), s = Math.sin(turn);
            for (Quad q : door) {
                double[] at = q.at.clone();
                for (int i = 0; i < 12; i += 3) {
                    double x = (at[i] - hinge) * side, z = at[i + 2] - (ON - 0.05);
                    at[i] = hinge + side * (x * c + z * s);
                    at[i + 2] = ON - 0.05 - x * s + z * c;
                }
                out.add(new Quad(at, q.uv, q.paint, q.rgb));
            }
        }
        return out;
    }

    /** The gold frame round a place on the boards. */
    public static List<Quad> chosen(int i) {
        List<Quad> out = new ArrayList<>();
        double x0 = column(i) - COLUMN / 2, x1 = x0 + COLUMN, y = board(i), g = 1.0;
        box(out, x0 + 0.012, y, ON - 0.03, x0 + 0.024, y + BOARD - 0.04, ON - 0.022, Paint.PLAIN, g, 0.8, 0.38);
        box(out, x1 - 0.024, y, ON - 0.03, x1 - 0.012, y + BOARD - 0.04, ON - 0.022, Paint.PLAIN, g, 0.8, 0.38);
        box(out, x0 + 0.012, y + BOARD - 0.05, ON - 0.03, x1 - 0.012, y + BOARD - 0.038, ON - 0.022, Paint.PLAIN, g, 0.8, 0.38);
        box(out, x0 + 0.012, y - 0.036, ON - 0.045, x1 - 0.012, y + 0.008, ON - 0.03, Paint.PLAIN, g, 0.8, 0.38);
        return out;
    }

    /** A light patch over a place in the drawer. */
    public static Quad lit(int i) {
        double[][] c = cell(i, 0.006);
        for (double[] p : c) {
            p[1] += 0.6 * 0.002;
            p[2] -= 0.8 * 0.002;
        }
        return new Quad(flat(c), new float[]{0, 0, 1, 0, 1, 1, 0, 1}, Paint.PLAIN, rgb(0.42, 0.33, 0.22, 1));
    }

    private static void sheet(List<Quad> out, double x0, double y0, double x1, double y1, double up, Paint paint, double r, double g, double b) {
        // No piece is longer than its paint.
        int n = Math.max(1, (int) Math.ceil(x1 - x0));
        for (int i = 0; i < n; i++) {
            double a = x0 + (x1 - x0) * i / n, c = x0 + (x1 - x0) * (i + 1) / n;
            out.add(new Quad(flat(new double[][]{drawer(a, y0, up), drawer(c, y0, up), drawer(c, y1, up), drawer(a, y1, up)}),
                    new float[]{0, 0, (float) (c - a), 0, (float) (c - a), (float) Math.min(1, y1 - y0), 0, (float) Math.min(1, y1 - y0)}, paint, rgb(r, g, b, 1)));
        }
    }

    private static double[] flat(double[][] c) {
        double[] out = new double[12];
        for (int i = 0; i < 12; i++) out[i] = c[i / 3][i % 3];
        return out;
    }

    private static int rgb(double r, double g, double b, double k) {
        return part(r * k) << 16 | part(g * k) << 8 | part(b * k);
    }

    private static int part(double v) {
        return (int) Math.round(255 * Math.clamp(v, 0, 1));
    }

    /** The six sides of a box, each with its shade, in pieces no longer than their paint, which runs one to a block. The back is never seen. */
    private static void box(List<Quad> out, double x0, double y0, double z0, double x1, double y1, double z1, Paint paint, double... c) {
        side(out, new double[]{x0, y1, z0}, new double[]{x1 - x0, 0, 0}, new double[]{0, y0 - y1, 0}, paint, c, 0.86);
        side(out, new double[]{x0, y1, z0}, new double[]{x1 - x0, 0, 0}, new double[]{0, 0, z1 - z0}, paint, c, 1.08);
        side(out, new double[]{x0, y0, z0}, new double[]{x1 - x0, 0, 0}, new double[]{0, 0, z1 - z0}, paint, c, 0.5);
        for (double x : new double[]{x0, x1}) side(out, new double[]{x, y1, z0}, new double[]{0, 0, z1 - z0}, new double[]{0, y0 - y1, 0}, paint, c, 0.66);
    }

    private static void side(List<Quad> out, double[] from, double[] along, double[] across, Paint paint, double[] c, double shade) {
        double u = length(along), v = length(across);
        for (int i = 0; i < Math.max(1, Math.ceil(u)); i++) for (int j = 0; j < Math.max(1, Math.ceil(v)); j++) {
            double u0 = i / u, u1 = Math.min(1, (i + 1) / u), v0 = j / v, v1 = Math.min(1, (j + 1) / v);
            double[][] at = new double[4][3];
            for (int k = 0; k < 3; k++) {
                at[0][k] = from[k] + along[k] * u0 + across[k] * v0;
                at[1][k] = from[k] + along[k] * u1 + across[k] * v0;
                at[2][k] = from[k] + along[k] * u1 + across[k] * v1;
                at[3][k] = from[k] + along[k] * u0 + across[k] * v1;
            }
            float a = (float) ((u1 - u0) * u), b = (float) ((v1 - v0) * v);
            out.add(new Quad(flat(at), new float[]{0, 0, a, 0, a, b, 0, b}, paint, rgb(c[0], c[1], c[2], shade)));
        }
    }

    private static double length(double[] v) {
        return Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    }
}
