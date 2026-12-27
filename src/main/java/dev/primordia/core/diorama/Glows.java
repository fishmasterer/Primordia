package dev.primordia.core.diorama;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.look.Img;

import java.util.ArrayList;
import java.util.List;

/** Finds the lights on a body: its glowing boxes, those close together taken as one. */
public final class Glows {
    private Glows() {}

    static final int MOST = 6;
    private static final double NEAR = 0.35;

    public static List<StageLight.Glow> of(List<OrientedBox> boxes, Img glow) {
        List<double[]> found = new ArrayList<>(); // x y z r g b weight
        for (OrientedBox b : boxes) {
            if (b.skin() == null || !b.skin().glow()) continue;
            double[] c = colour(b, glow);
            if (c == null) continue;
            Vec3 p = b.center();
            double[] into = null;
            for (double[] f : found) if (p.distanceTo(new Vec3(f[0], f[1], f[2])) < NEAR) { into = f; break; }
            if (into == null) {
                found.add(new double[]{p.x(), p.y(), p.z(), c[0], c[1], c[2], 1});
                continue;
            }
            double w = into[6]++;
            double[] now = {p.x(), p.y(), p.z(), c[0], c[1], c[2]};
            for (int i = 0; i < 6; i++) into[i] = (into[i] * w + now[i]) / (w + 1);
        }
        found.sort((a, b) -> Double.compare(b[3] + b[4] + b[5], a[3] + a[4] + a[5]));
        List<StageLight.Glow> out = new ArrayList<>();
        for (double[] f : found.subList(0, Math.min(MOST, found.size()))) out.add(new StageLight.Glow(new Vec3(f[0], f[1], f[2]), f[3], f[4], f[5]));
        return out;
    }

    /** The mean colour of a box's glowing texels, stronger the more of it glows; null when next to nothing does. */
    private static double[] colour(OrientedBox b, Img glow) {
        double[] sum = new double[3];
        int lit = 0, all = 0;
        for (int f = 0; f < 6; f++) for (int i = 0; i < 9; i++) {
            float[] uv = b.skin().at(f, (i % 3 - 1) * 0.6, (i / 3 - 1) * 0.6, (i % 3 - 1) * 0.6);
            int x = Math.max(0, Math.min(glow.w() - 1, (int) uv[0])), y = Math.max(0, Math.min(glow.h() - 1, (int) uv[1]));
            int c = glow.get(x, y);
            all++;
            if (((c >> 16 & 255) + (c >> 8 & 255) + (c & 255)) < 60) continue;
            lit++;
            sum[0] += (c >> 16 & 255) / 255.0;
            sum[1] += (c >> 8 & 255) / 255.0;
            sum[2] += (c & 255) / 255.0;
        }
        if (lit * 12 < all) return null;
        double k = Math.sqrt(lit / (double) all) / lit;
        return new double[]{sum[0] * k, sum[1] * k, sum[2] * k};
    }
}
