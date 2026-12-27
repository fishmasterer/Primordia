package dev.primordia.core.fx;

/**
 * Draws an effect's pieces as flat quads in the world. An effect is a plain function of its age, so it looks the same however
 * often it is drawn, and a picture made outside the game is the game's own.
 */
public abstract class FxPen {
    /** What it draws with now. */
    protected Dye dye = Dye.EARTH;
    /** How far out from where the effect is the way is open, for so many ways round from +z towards +x, or null where nothing stops it. */
    protected double[] open;
    /** The view's right and up, for pieces that face it. */
    protected double rx = 1, ry, rz, ux, uy = 1, uz;

    /**
     * Four corners, 3 numbers each: top left, top right, bottom right and bottom left of the part of the frame shown.
     * @param ground it lies on the ground, with its face up
     */
    protected abstract void quad(FxSheet sheet, Dye dye, float[] p, float u0, float v0, float u1, float v1, int argb, boolean ground);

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
        quad(s, dye, p, (float) ((f + u0) / s.frames), (float) v0, (float) ((f + u1) / s.frames), (float) v1, argb, ground);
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

    /** One that stands on the ground and turns to the view, {@code up} of its height out of it. */
    void standing(FxSheet s, double frame, double x, double y, double z, double w, double h, double up, int argb) {
        double far = Math.max(1e-6, Math.hypot(rx, rz)), sx = rx / far * w / 2, sz = rz / far * w / 2, t = Math.max(0, Math.min(1, up));
        framed(s, frame, new float[]{(float) (x - sx), (float) (y + h * t), (float) (z - sz), (float) (x + sx), (float) (y + h * t), (float) (z + sz),
                (float) (x + sx), (float) y, (float) (z + sz), (float) (x - sx), (float) y, (float) (z - sz)}, 0, 0, 1, t, argb, false);
    }

    /**
     * A band all the way round a spot, its sheet wound round it {@code times} times: from this far out and high at the
     * bottom of the sheet to that far out and high at its top. Flat it is a ring on the ground, upright a wall.
     */
    void band(FxSheet s, double frame, double x, double z, double r0, double y0, double r1, double y1, int times, double turn, int argb) {
        arc(s, frame, x, z, r0, y0, r1, y1, times, turn, 2 * Math.PI, argb);
    }

    /** As above, but only {@code wide} radians of it, from {@code from} on. Less than all of it thins out at both ends. */
    void arc(FxSheet s, double frame, double x, double z, double r0, double y0, double r1, double y1, int times, double from, double wide, int argb) {
        double most = Math.max(r0, r1);
        int each = Math.max(2, (int) Math.ceil(Math.max(12, most * 7) * wide / (2 * Math.PI) / times)), n = times * each;
        for (int i = 0; i < n; i++) {
            double a = from + i * wide / n, b = from + (i + 1) * wide / n, u = (double) (i % each) / each;
            if (open != null && open[Math.floorMod((int) Math.round((a + b) / 2 / (2 * Math.PI) * open.length), open.length)] < most) continue;
            double end = wide > 6.28 ? 1 : Math.min(1, Math.min(i + 0.5, n - i - 0.5) / n * 9);
            framed(s, frame, new float[]{(float) (x + Math.sin(a) * r1), (float) y1, (float) (z + Math.cos(a) * r1), (float) (x + Math.sin(b) * r1), (float) y1, (float) (z + Math.cos(b) * r1),
                    (float) (x + Math.sin(b) * r0), (float) y0, (float) (z + Math.cos(b) * r0), (float) (x + Math.sin(a) * r0), (float) y0, (float) (z + Math.cos(a) * r0)},
                    u, 0, u + 1.0 / each, 1, faded(argb, end), y0 == y1);
        }
    }

    static int faded(int argb, double by) { return (int) Math.round((argb >>> 24) * by) << 24 | argb & 0xFFFFFF; }

    /** A sheet laid along the ground from one spot to another, over and over, each time {@code each} blocks long; {@code wide} across. */
    void strip(FxSheet s, double x0, double z0, double x1, double z1, double y, double wide, double each, double skip, int argb) {
        double far = Math.hypot(x1 - x0, z1 - z0);
        if (far < 0.02) return;
        double dx = (x1 - x0) / far, dz = (z1 - z0) / far, hx = dz * wide / 2, hz = -dx * wide / 2;
        for (double at = 0; at < far - 1e-3; ) {
            double u = (at + skip) / each, on = u - Math.floor(u + 1e-9), to = Math.min(far, at + each * (1 - on));
            if (on < 0) on = 0;
            double ax = x0 + dx * at, az = z0 + dz * at, bx = x0 + dx * to, bz = z0 + dz * to;
            framed(s, 0, new float[]{(float) (ax - hx), (float) y, (float) (az - hz), (float) (bx - hx), (float) y, (float) (bz - hz), (float) (bx + hx), (float) y, (float) (bz + hz),
                    (float) (ax + hx), (float) y, (float) (az + hz)}, on, 1, Math.min(1, on + (to - at) / each), 0, argb, true);
            at = to;
        }
    }

    /** A free piece of a sheet of one frame. */
    void piece(FxSheet s, float[] p, double u0, double v0, double u1, double v1, int argb, boolean ground) { framed(s, 0, p, u0, v0, u1, v1, argb, ground); }

    /** The same, of one frame of a sheet that has several. */
    void piece4(FxSheet s, int frame, float[] p, int argb) { framed(s, frame, p, 0, 0, 1, 1, argb, false); }
}
