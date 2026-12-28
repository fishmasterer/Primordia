package dev.primordia.core.civ.rival.atlas;

/** Lays boxes into a {@link Mesh}, each side in the light that falls on it. */
final class Block {
    /** How much sun reaches a spot, 0 to 1. */
    interface Sun { double at(double x, double y, double z); }

    /** Block pictures go smaller on small things: how many of a picture's widths there are to a column. */
    private double grain = 1;
    private double turn, cx, cz;
    /** Windows and fires shine by themselves. */
    private boolean glows;
    private final Mesh out;
    private Sun sun;

    Block(Mesh out, Sun sun) {
        this.out = out;
        this.sun = sun;
    }

    Block grain(double g) {
        grain = g;
        return this;
    }

    /** Turns what comes next about an upright line. */
    Block turn(double angle, double x, double z) {
        turn = angle;
        cx = x;
        cz = z;
        return this;
    }

    Block glows(boolean on) {
        glows = on;
        return this;
    }

    void box(double x, double y, double z, double w, double h, double d, Skin top, Skin side, double[] tint) {
        box(x, y, z, w, h, d, top, side, tint, tint);
    }

    void box(double x, double y, double z, double w, double h, double d, Skin top, Skin side, double[] tint, double[] upper) {
        double x1 = x + w, y1 = y + h, z1 = z + d;
        side(new double[][]{{x, y1, z}, {x1, y1, z}, {x1, y1, z1}, {x, y1, z1}}, 0, 1, 0, w, d, top, upper);
        side(new double[][]{{x, y1, z1}, {x1, y1, z1}, {x1, y, z1}, {x, y, z1}}, 0, 0, 1, w, h, side, tint);
        side(new double[][]{{x1, y1, z}, {x, y1, z}, {x, y, z}, {x1, y, z}}, 0, 0, -1, w, h, side, tint);
        side(new double[][]{{x1, y1, z1}, {x1, y1, z}, {x1, y, z}, {x1, y, z1}}, 1, 0, 0, d, h, side, tint);
        side(new double[][]{{x, y1, z}, {x, y1, z1}, {x, y, z1}, {x, y, z}}, -1, 0, 0, d, h, side, tint);
    }

    private void side(double[][] p, double nx, double ny, double nz, double across, double down, Skin skin, double[] tint) {
        double c = Math.cos(turn), s = Math.sin(turn), ax = nx * c - nz * s, az = nx * s + nz * c;
        if (turn != 0) for (double[] q : p) {
            double x = q[0] - cx, z = q[2] - cz;
            q[0] = cx + x * c - z * s;
            q[2] = cz + x * s + z * c;
        }
        double towards = ax * Mesh.SUN_X + ny * Mesh.SUN_Y + az * Mesh.SUN_Z, lit = ny > 0 ? 1 : Math.max(0, Math.min(1, towards * 2.2));
        double much = ny > 0 ? 1 : 0.92 + 0.08 * Math.abs(ax);
        int[] rgb = new int[4];
        for (int i = 0; i < 4; i++) {
            if (glows) {
                rgb[i] = Mesh.light(tint, 1, 1);
                continue;
            }
            double reach = lit == 0 || sun == null ? lit : lit * sun.at(p[i][0] + ax * 0.08, p[i][1] + 0.02, p[i][2] + az * 0.08);
            rgb[i] = Mesh.light(tint, reach, much);
        }
        out.face(p, across * grain, down * grain, skin, rgb);
    }
}
