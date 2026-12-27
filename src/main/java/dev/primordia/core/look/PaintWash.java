package dev.primordia.core.look;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;

import java.util.List;

/**
 * New paint running over a body from one spot: both skins are the same creature in different colours, and each pixel changes from
 * one to the other as the front reaches the place on the body it is drawn at.
 */
public final class PaintWash {
    public static final double SECONDS = 0.6;
    /** How much of the way across the wet edge is, and how much brighter it is. */
    private static final double EDGE = 0.09, WET = 0.45;

    private final Img from, to, mixed;
    /** When the front reaches each pixel, from 0 to 1. */
    private final float[] when;

    /** @param at where on the body it starts */
    public PaintWash(Img from, Img to, List<OrientedBox> boxes, Vec3 at) {
        if (from.w() != to.w() || from.h() != to.h()) throw new IllegalArgumentException("not the same skin");
        this.from = from;
        this.to = to;
        mixed = new Img(to.w(), to.h());
        when = new float[to.w() * to.h()];
        java.util.Arrays.fill(when, Float.MAX_VALUE);
        for (OrientedBox b : boxes) if (b.skin() != null) for (int f = 0; f < 6; f++) reach(b, f, at);
        float far = 1e-3f;
        for (float d : when) if (d != Float.MAX_VALUE) far = Math.max(far, d);
        for (int i = 0; i < when.length; i++) when[i] = when[i] == Float.MAX_VALUE ? 0 : when[i] / far;
    }

    private void reach(OrientedBox b, int face, Vec3 at) {
        int[] c = OrientedBox.FACES.get(face);
        float[][] uv = new float[3][];
        // Three corners of the side give the place of every pixel on it.
        for (int k = 0; k < 3; k++) uv[k] = b.skin().corner(face, (c[k] & 1) != 0 ? 1 : -1, (c[k] & 2) != 0 ? 1 : -1, (c[k] & 4) != 0 ? 1 : -1);
        Vec3 mid = b.corner(c[1]), one = b.corner(c[0]).sub(mid), two = b.corner(c[2]).sub(mid);
        double ax = uv[0][0] - uv[1][0], ay = uv[0][1] - uv[1][1], bx = uv[2][0] - uv[1][0], by = uv[2][1] - uv[1][1], det = ax * by - ay * bx;
        if (Math.abs(det) < 1e-6) return;
        double u0 = Math.min(uv[1][0], Math.min(uv[0][0], uv[2][0])), u1 = Math.max(uv[1][0], Math.max(uv[0][0], uv[2][0]));
        double v0 = Math.min(uv[1][1], Math.min(uv[0][1], uv[2][1])), v1 = Math.max(uv[1][1], Math.max(uv[0][1], uv[2][1]));
        for (int y = Math.max(0, (int) Math.floor(v0)); y < Math.min(to.h(), Math.ceil(v1)); y++)
            for (int x = Math.max(0, (int) Math.floor(u0)); x < Math.min(to.w(), Math.ceil(u1)); x++) {
                double px = x + 0.5 - uv[1][0], py = y + 0.5 - uv[1][1];
                double s = (px * by - py * bx) / det, t = (ax * py - ay * px) / det;
                float d = (float) mid.add(one.scale(s)).add(two.scale(t)).distanceTo(at);
                int i = y * to.w() + x;
                if (d < when[i]) when[i] = d;
            }
    }

    /** The skin after so many seconds; the same picture is used again for the next. */
    public Img at(double seconds) {
        double t = Math.max(0, Math.min(1, seconds / SECONDS)), front = t * (1 + EDGE * 2);
        for (int i = 0; i < when.length; i++) {
            double past = front - when[i] - 0.03 * grain(i % to.w(), i / to.w());
            int c = past > 0 || t >= 1 ? to.argb()[i] : from.argb()[i];
            if (t < 1 && t > 0 && Math.abs(past) < EDGE && c >>> 24 != 0) c = wet(c, WET * (1 - Math.abs(past) / EDGE));
            mixed.argb()[i] = c;
        }
        return mixed;
    }

    /** How it looks now, kept: what the next wash starts from when this one isn't done. */
    public Img still() { return new Img(mixed.w(), mixed.h(), mixed.argb().clone()); }

    private static int wet(int c, double k) {
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        return c & 0xFF000000 | (int) (r + (255 - r) * k) << 16 | (int) (g + (255 - g) * k) << 8 | (int) (b + (255 - b) * k);
    }

    /** A little unevenness for the front, the same for the same pixel every time. */
    private static double grain(int x, int y) {
        int h = x * 374761393 + y * 668265263;
        h = (h ^ h >>> 13) * 1274126177;
        return ((h ^ h >>> 16) & 255) / 255.0;
    }
}
