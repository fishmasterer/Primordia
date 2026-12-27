package dev.primordia.core.fx;

/**
 * Draws an effect's pieces in the world, all of them solid and cut from the game's own blocks. An effect is a plain function of its age, so it looks the same however
 * often it is drawn, and a picture made outside the game is the game's own.
 */
public abstract class FxPen {
    /** What it draws with now. */
    protected Dye dye = Dye.EARTH;
    /** How far out from where the effect is the way is open, for so many ways round from +z towards +x, or null where nothing stops it. */
    protected double[] open;
    /** The view's right and up, for pieces that face it. */
    protected double rx = 1, ry, rz, ux, uy = 1, uz;

    /** Where in the world the view is, so that what lines up with the blocks of the world can. */
    protected double wx, wz;

    /** The ground in one column: how high its top is over (or under) the spot asked about, and what block's texture it has. */
    public record Ground(double up, String block) {}

    /** The ground at a column of the world near this height, or null where there is none to see. Here it is level, and made of what the effect is. */
    protected Ground ground(int column, int row, double y) { return new Ground(0, dye.tone(0)); }

    /**
     * One side of a solid piece, with a block's own texture.
     * @param block its texture in the game, as "block/dirt"
     * @param p     four corners, 3 numbers each: top left, bottom left, bottom right and top right of the part of the texture shown, as seen from outside
     */
    protected abstract void side(String block, float[] p, float u0, float v0, float u1, float v1, int argb, boolean bright);

    /** A cube cut out of a block: a pixel of it is as large as a pixel of the block, and its sides are lit as a block's are. */
    void cube(String block, double x, double y, double z, double size, double yaw, double pitch, int cut, boolean bright) { box(block, x, y, z, size, size, size, yaw, pitch, cut, 1, bright); }

    /** The same, of any width, height and depth round its middle. {@code tone} darkens it. */
    void box(String block, double x, double y, double z, double w, double h, double d, double yaw, double pitch, int cut, double tone, boolean bright) {
        if (Math.min(w, Math.min(h, d)) < 0.012) return;
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        double[] a = {cy * w / 2, 0, -sy * w / 2}, b = {sy * sp * h / 2, cp * h / 2, cy * sp * h / 2}, c = {sy * cp * d / 2, -sp * d / 2, cy * cp * d / 2};
        side(block, x, y, z, b, a, c, w, d, cut, tone, bright);
        side(block, x, y, z, minus(b), a, minus(c), w, d, cut, tone, bright);
        side(block, x, y, z, c, a, minus(b), w, h, cut, tone, bright);
        side(block, x, y, z, minus(c), minus(a), minus(b), w, h, cut, tone, bright);
        side(block, x, y, z, a, minus(c), minus(b), d, h, cut, tone, bright);
        side(block, x, y, z, minus(a), c, minus(b), d, h, cut, tone, bright);
    }

    private static double[] minus(double[] v) { return new double[]{-v[0], -v[1], -v[2]}; }

    /** The side towards {@code n}, its texture running along {@code r} and down along {@code q}. */
    private void side(String block, double x, double y, double z, double[] n, double[] r, double[] q, double w, double h, int cut, double tone, boolean bright) {
        double l = n[0] * n[0] + n[1] * n[1] + n[2] * n[2], k = bright ? 1 : (0.6 * n[0] * n[0] + (n[1] > 0 ? 1 : 0.5) * n[1] * n[1] + 0.8 * n[2] * n[2]) / l;
        float[] p = new float[12];
        for (int i = 0; i < 4; i++) {
            int e = i > 1 ? 1 : -1, f = i == 1 || i == 2 ? 1 : -1;
            p[3 * i] = (float) (x + n[0] + e * r[0] + f * q[0]);
            p[3 * i + 1] = (float) (y + n[1] + e * r[1] + f * q[1]);
            p[3 * i + 2] = (float) (z + n[2] + e * r[2] + f * q[2]);
        }
        float pw = Math.max(1, Math.min(16, Math.round(w * 16))), ph = Math.max(1, Math.min(16, Math.round(h * 16)));
        int u = Math.floorMod(cut * 7, 17 - (int) pw), v = Math.floorMod(cut * 5, 17 - (int) ph);
        float tall = 16f * Dye.frames(block);
        side(block, p, u / 16f, v / tall, (u + pw) / 16f, (v + ph) / tall, tint(k * tone, k * tone, k * tone, 1), bright);
    }

    public void view(double rx, double ry, double rz, double ux, double uy, double uz) {
        this.rx = rx;
        this.ry = ry;
        this.rz = rz;
        this.ux = ux;
        this.uy = uy;
        this.uz = uz;
    }

    static int tint(double r, double g, double b, double a) { return part(a) << 24 | part(r) << 16 | part(g) << 8 | part(b); }

    private static int part(double v) { return (int) Math.round(255 * Math.max(0, Math.min(1, v))); }
}
