package dev.primordia.core.look;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where a body's face glows and in what colour, for the light an apex's eyes throw into the dark. An apex's eyes are painted on
 * its sculpture's glow sheet, so they are found by looking at that sheet, once for each face of a box.
 */
public final class EyeLights {
    /** The most lights a face has. */
    public static final int MOST = 8;
    /** Pixels dimmer than this don't count. */
    private static final int DIM = 90;
    /** Glowing skin this near is one light, and less than this of it is none; blocks and square blocks at scale 1. */
    private static final double NEAR = 0.16, LEAST = 0.002;
    /** The face is this last share of the way to the furthest glowing skin ahead. */
    private static final double FACE = 0.45;

    /** @param size how wide the glowing skin is, blocks at scale 1 */
    public record Light(Vec3 at, double size, int rgb) {}

    /** The glowing pixels of one face of a box: how many, where their middle is from -1 to 1 along its two sides, and their colour; many is 0 for none. */
    private record Lit(double share, double u, double v, double r, double g, double b) {}

    private static final Lit NONE = new Lit(0, 0, 0, 0, 0, 0);

    private final Img glow;
    private final Map<Long, Lit> known = new HashMap<>();

    public EyeLights(Img glow) { this.glow = glow; }

    /** The lights of a posed body's face, the largest first. */
    public List<Light> of(List<OrientedBox> boxes) {
        List<double[]> found = new ArrayList<>(); // x y z area r g b
        double front = 0;
        for (OrientedBox b : boxes) {
            if (b.skin() == null || !b.skin().glow() || b.center().z() < 0) continue;
            for (int f = 0; f < 6; f++) {
                if (b.skin().bare(f)) continue;
                Lit lit = lit(b.skin(), f);
                if (lit.share == 0) continue;
                double area = 4 * lit.share * (f < 2 ? b.hy() * b.hz() : f < 4 ? b.hx() * b.hz() : b.hx() * b.hy());
                Vec3 p = spot(b, f, lit);
                front = Math.max(front, p.z());
                double[] into = null;
                for (double[] o : found) if (p.x() * o[0] >= 0 && p.distanceTo(new Vec3(o[0], o[1], o[2])) < NEAR) { into = o; break; }
                if (into == null) found.add(into = new double[7]);
                double k = area / (into[3] += area);
                double[] is = {p.x(), p.y(), p.z(), 0, lit.r, lit.g, lit.b};
                for (int i = 0; i < 7; i++) if (i != 3) into[i] += (is[i] - into[i]) * k;
            }
        }
        double from = front * FACE;
        return found.stream().filter(o -> o[2] >= from && o[3] >= LEAST).sorted((a, b) -> Double.compare(b[3], a[3])).limit(MOST)
                .map(o -> new Light(new Vec3(o[0], o[1], o[2]), Math.sqrt(o[3]), (int) o[4] << 16 | (int) o[5] << 8 | (int) o[6])).toList();
    }

    /** The middle of what glows on a face. */
    private static Vec3 spot(OrientedBox b, int face, Lit lit) {
        Vec3 out = Vec3.ZERO;
        double all = 0;
        // Each corner counts by how near the lit pixels' middle is to where the picture puts it.
        float[] s = b.skin().uv();
        double u = s[face * 4] + (s[face * 4 + 2] - s[face * 4]) * lit.u, v = s[face * 4 + 1] + (s[face * 4 + 3] - s[face * 4 + 1]) * lit.v;
        float[] at = new float[2];
        double w = Math.max(1e-6, Math.abs(s[face * 4 + 2] - s[face * 4])), h = Math.max(1e-6, Math.abs(s[face * 4 + 3] - s[face * 4 + 1]));
        for (int c : OrientedBox.FACES.get(face)) {
            b.skin().corner(face, (c & 1) != 0 ? 1 : -1, (c & 2) != 0 ? 1 : -1, (c & 4) != 0 ? 1 : -1, at);
            double k = Math.max(0, 1 - Math.abs(at[0] - u) / w) * Math.max(0, 1 - Math.abs(at[1] - v) / h);
            out = out.add(b.corner(c).scale(k));
            all += k;
        }
        return all < 1e-6 ? b.center() : out.scale(1 / all);
    }

    private Lit lit(Skin s, int face) {
        int i = face * 4;
        float[] uv = s.uv();
        int u0 = clamp(Math.min(uv[i], uv[i + 2]), glow.w()), u1 = clamp(Math.ceil(Math.max(uv[i], uv[i + 2])), glow.w());
        int v0 = clamp(Math.min(uv[i + 1], uv[i + 3]), glow.h()), v1 = clamp(Math.ceil(Math.max(uv[i + 1], uv[i + 3])), glow.h());
        if (u1 <= u0 || v1 <= v0) return NONE;
        long key = (long) u0 << 48 | (long) v0 << 32 | (long) u1 << 16 | v1;
        Lit was = known.get(key);
        if (was != null) return flip(was, uv, i);
        double n = 0, su = 0, sv = 0, r = 0, g = 0, b = 0;
        for (int v = v0; v < v1; v++) for (int u = u0; u < u1; u++) {
            int c = glow.get(u, v), cr = c >> 16 & 255, cg = c >> 8 & 255, cb = c & 255;
            if (Math.max(cr, Math.max(cg, cb)) < DIM) continue;
            n++;
            su += u + 0.5 - u0;
            sv += v + 0.5 - v0;
            r += cr;
            g += cg;
            b += cb;
        }
        Lit is = n == 0 ? NONE : new Lit(n / ((u1 - u0) * (double) (v1 - v0)), su / n / (u1 - u0), sv / n / (v1 - v0), r / n, g / n, b / n);
        known.put(key, is);
        return flip(is, uv, i);
    }

    /** Counted from the picture's own first corner, which is the higher one on a mirrored face. */
    private static Lit flip(Lit l, float[] uv, int i) {
        boolean fu = uv[i] > uv[i + 2], fv = uv[i + 1] > uv[i + 3];
        return !fu && !fv ? l : new Lit(l.share, fu ? 1 - l.u : l.u, fv ? 1 - l.v : l.v, l.r, l.g, l.b);
    }

    private static int clamp(double v, int most) { return (int) Math.max(0, Math.min(most, v)); }
}
