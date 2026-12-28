package dev.primordia.core.ground;

/** The faces of a plant that leans, cut into blades that each bend over from the root. */
public final class PlantBend {
    private PlantBend() {}

    /**
     * How far aside and how high a stem of length 1 is at each part of its way up, for each angle of its top. It bends most near
     * the root and less and less above: a body that stands in it has room, and the top still droops.
     */
    private static final int ANGLES = 32, PARTS = 16;
    private static final double WIDEST = 1.6;
    private static final double[][] ASIDE = new double[ANGLES + 1][PARTS + 1], RISE = new double[ANGLES + 1][PARTS + 1];

    static {
        int fine = 16;
        for (int a = 0; a <= ANGLES; a++) {
            double x = 0, y = 0;
            for (int i = 0; i < PARTS * fine; i++) {
                double left = 1 - (i + 0.5) / (PARTS * fine), angle = WIDEST * a / ANGLES * (1 - left * left * left * left);
                x += Math.sin(angle) / (PARTS * fine);
                y += Math.cos(angle) / (PARTS * fine);
                if ((i + 1) % fine == 0) {
                    ASIDE[a][(i + 1) / fine] = x;
                    RISE[a][(i + 1) / fine] = y;
                }
            }
        }
    }

    public interface Out {
        void corner(double x, double y, double z, double u, double v);
    }

    /**
     * One face, given out as {@code across} times {@code up} smaller ones that face the same way.
     *
     * @param face its four corners, each x, y, z, u and v; x and z in the plant's block, and y from that block's floor
     * @param floor how high the block of this face is over the plant's root: 1 for the upper half of a tall one
     * @param tall how many blocks high the whole plant is, so that both halves of a tall one bend as one
     */
    public static void face(double[] face, PlantLean lean, double partial, int across, int up, double floor, double tall, Out out) {
        // The face begins with the side that goes up or down.
        int s = Math.abs(face[6] - face[1]) >= Math.abs(face[11] - face[6]) ? 0 : 1;
        double apart = lean.kind().apart;
        double[] at = new double[5], left = new double[2], right = new double[2], own = new double[2], a = new double[2], b = new double[2];
        double[][] one = new double[up + 1][5], two = new double[up + 1][5];
        lean(lean, face, s, 0, partial, right);
        for (int i = 0; i < across; i++) {
            double from = (double) i / across, to = (i + 1.0) / across;
            left[0] = right[0];
            left[1] = right[1];
            lean(lean, face, s, to, partial, right);
            // Each blade gives a little more or less than its neighbour, and another way. By its place, so that the back of a
            // face and the other half of the plant do the same.
            point(face, s, (from + to) / 2, 0.5, at);
            long place = Math.round(at[0] * 32) * 4099 + Math.round(at[2] * 32);
            double more = 1 + 0.25 * apart * PlantLean.noise(lean.seed(), place), turn = 0.45 * apart * PlantLean.noise(lean.seed() + 1, place);
            lean(lean, face, s, (from + to) / 2, partial, own);
            double ox = (own[0] - own[1] * turn) * more, oz = (own[1] + own[0] * turn) * more;
            for (int k = 0; k < 2; k++) {
                double o = k == 0 ? ox : oz;
                a[k] = left[k] + (o - left[k]) * apart;
                b[k] = right[k] + (o - right[k]) * apart;
            }
            for (int j = 0; j <= up; j++) {
                corner(face, s, from, (double) j / up, a, floor, tall, one[j]);
                corner(face, s, to, (double) j / up, b, floor, tall, two[j]);
            }
            for (int j = 0; j < up; j++) {
                give(one[j], out);
                give(one[j + 1], out);
                give(two[j + 1], out);
                give(two[j], out);
            }
        }
    }

    private static void give(double[] c, Out out) { out.corner(c[0], c[1], c[2], c[3], c[4]); }

    /** The place on the face, moved to where the lean takes it. */
    private static void corner(double[] face, int s, double i, double j, double[] lean, double floor, double tall, double[] at) {
        point(face, s, i, j, at);
        double h = at[1] + floor, angle = Math.sqrt(lean[0] * lean[0] + lean[1] * lean[1]);
        if (h <= 0 || angle < 1e-4) return;
        double side = tall * of(ASIDE, angle, h / tall) / angle;
        at[0] += lean[0] * side;
        at[1] = tall * of(RISE, angle, h / tall) - floor;
        at[2] += lean[1] * side;
    }

    private static double of(double[][] table, double angle, double up) {
        double a = Math.min(angle / WIDEST, 1) * ANGLES, b = Math.min(up, 1) * PARTS;
        int i = Math.min((int) a, ANGLES - 1), j = Math.min((int) b, PARTS - 1);
        a -= i;
        b -= j;
        return (1 - a) * ((1 - b) * table[i][j] + b * table[i][j + 1]) + a * ((1 - b) * table[i + 1][j] + b * table[i + 1][j + 1]);
    }

    private static void lean(PlantLean lean, double[] face, int s, double i, double partial, double[] to) {
        double[] at = new double[5];
        point(face, s, i, 0.5, at);
        to[0] = lean.x(at[0], at[2], partial);
        to[1] = lean.z(at[0], at[2], partial);
        // Between a stem pushed one way and one pushed the other nothing is left standing up in the middle of the body.
        double far = lean.far(at[0], at[2], partial), len = Math.sqrt(to[0] * to[0] + to[1] * to[1]);
        if (far < 1e-6) return;
        double more = 1.12 * far / (len + 0.12 * far);
        to[0] *= more;
        to[1] *= more;
    }

    /** A place on the face, {@code i} of the way across and {@code j} of the way along its first side. */
    private static void point(double[] f, int s, double i, double j, double[] at) {
        int a = s * 5, b = (s + 1) % 4 * 5, c = (s + 2) % 4 * 5, d = (s + 3) % 4 * 5;
        for (int k = 0; k < 5; k++) at[k] = (1 - i) * ((1 - j) * f[a + k] + j * f[b + k]) + i * ((1 - j) * f[d + k] + j * f[c + k]);
    }
}
