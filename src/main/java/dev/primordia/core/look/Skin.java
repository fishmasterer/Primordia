package dev.primordia.core.look;

/**
 * Where a box's six faces sit in a creature's texture atlas, in pixels: {u0, v0, u1, v1} per face in
 * {@link dev.primordia.core.anim.OrientedBox#FACES} order (-x, +x, -y, +y, -z, +z). The box's axes are the
 * model's: x outward or right, y up, z forward (the model's north face is +z).
 *
 * @param glow whether the glow atlas has pixels for this box (it is drawn a second time, full-bright)
 */
public record Skin(float[] uv, boolean glow) {
    /** A Blockbench box-UV block at (u, v) in the atlas for a cube of w x h x d pixels. */
    public static Skin box(double u, double v, double w, double h, double d, boolean glow) {
        float[] f = new float[24];
        put(f, 0, u + d + w, v + d, d, h);     // west (-x)
        put(f, 1, u, v + d, d, h);             // east (+x)
        put(f, 2, u + d + w, v, w, d);         // down
        put(f, 3, u + d, v, w, d);             // up
        put(f, 4, u + 2 * d + w, v + d, w, h); // south (-z, back)
        put(f, 5, u + d, v + d, w, h);         // north (+z, front)
        return new Skin(f, glow);
    }

    private static void put(float[] f, int face, double x, double y, double w, double h) {
        f[face * 4] = (float) x;
        f[face * 4 + 1] = (float) y;
        f[face * 4 + 2] = (float) (x + w);
        f[face * 4 + 3] = (float) (y + h);
    }

    /** The picture of a length cut out of the box across its z axis, from one side (-1 to 1) to the other. */
    public Skin slice(double from, double to) {
        float[] f = uv.clone();
        double a = (1 + from) / 2, b = (1 + to) / 2;
        cut(f, 0, 0, 1 - b, 1 - a);
        cut(f, 1, 0, a, b);
        cut(f, 2, 1, 1 - b, 1 - a);
        cut(f, 3, 1, a, b);
        return new Skin(f, glow);
    }

    private static void cut(float[] f, int face, int axis, double from, double to) {
        int i = face * 4 + axis;
        float lo = f[i], hi = f[i + 2];
        f[i] = (float) (lo + (hi - lo) * from);
        f[i + 2] = (float) (lo + (hi - lo) * to);
    }

    private static final double EDGE = 0.998;

    /**
     * Texture coordinates (pixels) for a corner of a face, given the corner's side along each box axis
     * (+1 or -1). Matches the painter in tools/art/make_parts.py.
     */
    public float[] corner(int face, int sx, int sy, int sz) {
        // A hair inside the face's edge: right on it, a stray dot of whatever lies beside it in the atlas shows now and then.
        return at(face, sx * EDGE, sy * EDGE, sz * EDGE);
    }

    /** As {@link #corner}, anywhere on the face: how far along each box axis the point is, from -1 to 1. */
    public float[] at(int face, double sx, double sy, double sz) {
        float[] out = new float[2];
        at(face, sx, sy, sz, out);
        return out;
    }

    /** As {@link #corner}, into {@code out}: drawing asks for this at every corner of every box, and must leave nothing behind. */
    public void corner(int face, int sx, int sy, int sz, float[] out) { at(face, sx * EDGE, sy * EDGE, sz * EDGE, out); }

    private void at(int face, double sx, double sy, double sz, float[] out) {
        double fu, fv;
        switch (face) {
            case 5 -> { fu = (1 - sx) / 2.0; fv = (1 - sy) / 2.0; }
            case 4 -> { fu = (1 + sx) / 2.0; fv = (1 - sy) / 2.0; }
            case 1 -> { fu = (1 + sz) / 2.0; fv = (1 - sy) / 2.0; }
            case 0 -> { fu = (1 - sz) / 2.0; fv = (1 - sy) / 2.0; }
            case 3 -> { fu = (1 - sx) / 2.0; fv = (1 + sz) / 2.0; }
            default -> { fu = (1 - sx) / 2.0; fv = (1 - sz) / 2.0; }
        }
        int i = face * 4;
        out[0] = (float) (uv[i] + (uv[i + 2] - uv[i]) * fu);
        out[1] = (float) (uv[i + 1] + (uv[i + 3] - uv[i + 1]) * fv);
    }

    /**
     * Whether a face has no picture: the rim of a fin with no thickness. It must not be drawn, as it would show whatever lies
     * beside its line in the atlas, as dashes round the fin's whole rectangle.
     */
    public boolean bare(int face) {
        int i = face * 4;
        return Math.abs(uv[i + 2] - uv[i]) < 0.01f || Math.abs(uv[i + 3] - uv[i + 1]) < 0.01f;
    }

    /** The same skin with every face shifted by (du, dv) pixels (eye expression frames). */
    public Skin shifted(double du, double dv) {
        float[] f = uv.clone();
        for (int i = 0; i < f.length; i += 2) {
            f[i] += (float) du;
            f[i + 1] += (float) dv;
        }
        return new Skin(f, glow);
    }
}
