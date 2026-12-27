package dev.primordia.core.diorama;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;

import java.util.Arrays;
import java.util.List;

/**
 * The shadow boxes throw on level ground, as a picture of 16 pixels a block centred on the origin, so its edge steps with the
 * ground's own pixels. Boxes are laid flat along the light and filled in, and the edge is softened once.
 */
public final class GroundShadow {
    public static final int PX = 16;
    private final int size;
    private float[] dark, soft;

    /** @param radius how many blocks out from the middle the picture reaches */
    public GroundShadow(int radius) {
        size = radius * 2 * PX;
        dark = new float[size * size];
        soft = new float[size * size];
    }

    public int size() { return size; }

    /** How dark a pixel is, 0 to 1. */
    public float at(int x, int y) { return dark[y * size + x]; }

    /** How dark a place on the ground is, 0 to 1. */
    public float at(double x, double z) {
        int i = (int) Math.floor(x * PX) + size / 2, j = (int) Math.floor(z * PX) + size / 2;
        return i < 0 || j < 0 || i >= size || j >= size ? 0 : at(i, j);
    }

    /** @param sun which way the light comes from; it must come from above */
    public void cast(List<OrientedBox> boxes, Vec3 sun) {
        Arrays.fill(dark, 0);
        double sx = sun.x() / sun.y(), sz = sun.z() / sun.y();
        double[] px = new double[4], pz = new double[4];
        for (OrientedBox b : boxes) {
            double[] x = new double[8], z = new double[8];
            boolean under = true;
            for (int i = 0; i < 8; i++) {
                Vec3 c = b.corner(i);
                double y = Math.max(0, c.y());
                under &= c.y() < 0;
                x[i] = (c.x() - sx * y) * PX + size / 2.0;
                z[i] = (c.z() - sz * y) * PX + size / 2.0;
            }
            if (under) continue;
            for (int[] f : OrientedBox.FACES) {
                for (int k = 0; k < 4; k++) {
                    px[k] = x[f[k]];
                    pz[k] = z[f[k]];
                }
                fill(px, pz);
            }
        }
        soften();
    }

    /** Fills a flat four-cornered face, whichever way round it goes: every pixel whose middle is inside. */
    private void fill(double[] x, double[] z) {
        double z0 = Math.min(Math.min(z[0], z[1]), Math.min(z[2], z[3])), z1 = Math.max(Math.max(z[0], z[1]), Math.max(z[2], z[3]));
        for (int j = Math.max(0, (int) Math.ceil(z0 - 0.5)); j <= Math.min(size - 1, (int) Math.floor(z1 - 0.5)); j++) {
            double at = j + 0.5, lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            for (int a = 0; a < 4; a++) {
                int b = (a + 1) & 3;
                if (z[a] > at == z[b] > at) continue;
                double hit = x[a] + (at - z[a]) / (z[b] - z[a]) * (x[b] - x[a]);
                lo = Math.min(lo, hit);
                hi = Math.max(hi, hit);
            }
            int from = Math.max(0, (int) Math.ceil(lo - 0.5)), to = Math.min(size - 1, (int) Math.floor(hi - 0.5));
            if (from <= to) Arrays.fill(dark, j * size + from, j * size + to + 1, 1);
        }
    }

    private void soften() {
        for (int pass = 0; pass < 2; pass++) {
            int step = pass == 0 ? 1 : size;
            for (int i = 0; i < dark.length; i++) {
                int at = pass == 0 ? i % size : i / size;
                float a = at > 0 ? dark[i - step] : 0, b = at < size - 1 ? dark[i + step] : 0;
                soft[i] = (a + 2 * dark[i] + b) / 4;
            }
            float[] t = dark;
            dark = soft;
            soft = t;
        }
    }
}
