package dev.primordia.core.fx;

/**
 * Draws an effect's pieces as flat quads in the world. An effect is a plain function of its age, so it looks the same however
 * often it is drawn, and a picture made outside the game is the game's own.
 */
public abstract class FxPen {
    /** The view's right and up, for pieces that face it. */
    protected double rx = 1, ry, rz, ux, uy = 1, uz;

    /**
     * Four corners, 3 numbers each: top left, top right, bottom right and bottom left of the part of the frame shown.
     * @param ground it lies on the ground, with its face up
     */
    protected abstract void quad(FxSheet sheet, float[] p, float u0, float v0, float u1, float v1, int argb, boolean ground);

    public void view(double rx, double ry, double rz, double ux, double uy, double uz) {
        this.rx = rx;
        this.ry = ry;
        this.rz = rz;
        this.ux = ux;
        this.uy = uy;
        this.uz = uz;
    }

    /** White, this opaque. */
    static int alpha(double a) { return tint(1, 1, 1, a); }

    static int tint(double r, double g, double b, double a) { return part(a) << 24 | part(r) << 16 | part(g) << 8 | part(b); }

    private static int part(double v) { return (int) Math.round(255 * Math.max(0, Math.min(1, v))); }

    private static int frame(FxSheet s, double frame) { return Math.max(0, Math.min(s.frames - 1, (int) Math.floor(frame))); }

    private void framed(FxSheet s, double frame, float[] p, double u0, double v0, double u1, double v1, int argb, boolean ground) {
        if (argb >>> 24 < 8) return;
        int f = frame(s, frame);
        quad(s, p, (float) ((f + u0) / s.frames), (float) v0, (float) ((f + u1) / s.frames), (float) v1, argb, ground);
    }

    /** One that faces the view, {@code w} by {@code h} blocks round its middle. */
    void facing(FxSheet s, double frame, double x, double y, double z, double w, double h, double roll, int argb) {
        double c = Math.cos(roll) / 2, q = Math.sin(roll) / 2;
        double ax = (rx * c + ux * q) * w, ay = (ry * c + uy * q) * w, az = (rz * c + uz * q) * w;
        double bx = (ux * c - rx * q) * h, by = (uy * c - ry * q) * h, bz = (uz * c - rz * q) * h;
        framed(s, frame, new float[]{(float) (x - ax + bx), (float) (y - ay + by), (float) (z - az + bz), (float) (x + ax + bx), (float) (y + ay + by), (float) (z + az + bz),
                (float) (x + ax - bx), (float) (y + ay - by), (float) (z + az - bz), (float) (x - ax - bx), (float) (y - ay - by), (float) (z - az - bz)}, 0, 0, 1, 1, argb, false);
    }

    /** One that lies on the ground, its top towards {@code yaw} (radians, 0 is +z). */
    void lying(FxSheet s, double frame, double x, double y, double z, double w, double l, double yaw, int argb) {
        double fx = Math.sin(yaw) * l / 2, fz = Math.cos(yaw) * l / 2, sx = Math.cos(yaw) * w / 2, sz = -Math.sin(yaw) * w / 2;
        framed(s, frame, new float[]{(float) (x + fx - sx), (float) y, (float) (z + fz - sz), (float) (x + fx + sx), (float) y, (float) (z + fz + sz),
                (float) (x - fx + sx), (float) y, (float) (z - fz + sz), (float) (x - fx - sx), (float) y, (float) (z - fz - sz)}, 0, 0, 1, 1, argb, true);
    }

    /**
     * A band all the way round a spot, its sheet wound round it {@code times} times: from this far out and high at the
     * bottom of the sheet to that far out and high at its top. Flat it is a ring on the ground, upright a wall.
     */
    void band(FxSheet s, double frame, double x, double z, double r0, double y0, double r1, double y1, int times, double turn, int argb) {
        int each = Math.max(2, (int) Math.ceil(Math.max(12, Math.max(r0, r1) * 7) / times));
        for (int i = 0; i < times * each; i++) {
            double a = turn + i * 2 * Math.PI / (times * each), b = turn + (i + 1) * 2 * Math.PI / (times * each);
            double u = (double) (i % each) / each;
            framed(s, frame, new float[]{(float) (x + Math.sin(a) * r1), (float) y1, (float) (z + Math.cos(a) * r1), (float) (x + Math.sin(b) * r1), (float) y1, (float) (z + Math.cos(b) * r1),
                    (float) (x + Math.sin(b) * r0), (float) y0, (float) (z + Math.cos(b) * r0), (float) (x + Math.sin(a) * r0), (float) y0, (float) (z + Math.cos(a) * r0)}, u, 0, u + 1.0 / each, 1, argb, y0 == y1);
        }
    }

    /** A free piece of a sheet of one frame. */
    void piece(FxSheet s, float[] p, double u0, double v0, double u1, double v1, int argb, boolean ground) { framed(s, 0, p, u0, v0, u1, v1, argb, ground); }
}
