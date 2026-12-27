package dev.primordia.core.ground;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;

import java.util.Arrays;
import java.util.List;

/**
 * The shadow of a body on level ground, as pixels on the world's own grid, so that they line up with the blocks' textures. A
 * body's boxes are thrown on the ground along the light; the ground's blocks then each take their piece ({@link #column}), moved
 * along the light by how much higher or lower that block is, so a shadow bends over steps as it should. One mask is made for
 * each body drawn, so an instance is used over and over and makes no garbage. Not for more than one thread.
 */
public final class ShadowMask {
    /** The most pixels across a mask is: a bigger body gets bigger pixels. */
    public static final int MOST = 160;

    /** Takes a body's corners, which are in its own space, to blocks from the world position the mask is made around. */
    public interface Place { void at(double x, double y, double z, double[] out); }

    /** Takes one rectangle of shadow, in blocks from the same position. */
    public interface Rect { void put(double x0, double z0, double x1, double z1); }

    private int res = 16, w, h, x0, z0;
    private boolean[] on = new boolean[MOST * MOST];
    private double slantX, slantZ;
    private double[] px = new double[1024], pz = new double[1024];
    private final double[] out = new double[3];
    private final double[] lo = new double[MOST + 2], hi = new double[MOST + 2];
    private int[] runs = new int[64], next = new int[64];

    /** A box's twelve edges, as the numbers of their corners. */
    private static final int[] EDGES = {0, 1, 2, 3, 4, 5, 6, 7, 0, 2, 1, 3, 4, 6, 5, 7, 0, 4, 1, 5, 2, 6, 3, 7};

    /** Pixels to a block. */
    public int res() { return res; }

    /** The mask's edges, in blocks: where any shadow is, on ground at the height the mask was made for. */
    public double west() { return (double) x0 / res; }
    public double north() { return (double) z0 / res; }
    public double east() { return (double) (x0 + w) / res; }
    public double south() { return (double) (z0 + h) / res; }

    /** As {@link #cast(List, Place, double, double, double, SunSlant, int)}, with pixels as big as the blocks' own. */
    public boolean cast(List<OrientedBox> boxes, Place place, double fractionX, double fractionZ, double ground, SunSlant sun) {
        return cast(boxes, place, fractionX, fractionZ, ground, sun, 16);
    }

    /**
     * Throws {@code boxes} on the ground.
     *
     * @param fractionX, fractionZ where the position the boxes are placed around lies within its block, so that pixels follow the grid
     * @param ground               the ground's height from that position
     * @param finest               the most pixels to a block, a power of two: far away, fewer look the same and cost less
     * @return false if there is nothing to draw
     */
    public boolean cast(List<OrientedBox> boxes, Place place, double fractionX, double fractionZ, double ground, SunSlant sun, int finest) {
        slantX = sun.dx();
        slantZ = sun.dz();
        int n = boxes.size() * 8;
        if (n == 0) return false;
        if (px.length < n) {
            px = new double[n * 2];
            pz = new double[n * 2];
        }
        double minX = Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        int i = 0;
        for (OrientedBox b : boxes) {
            Vec3 c = b.center(), ax = b.ax(), ay = b.ay(), az = b.az();
            for (int k = 0; k < 8; k++) {
                double sx = (k & 1) != 0 ? b.hx() : -b.hx(), sy = (k & 2) != 0 ? b.hy() : -b.hy(), sz = (k & 4) != 0 ? b.hz() : -b.hz();
                place.at(c.x() + ax.x() * sx + ay.x() * sy + az.x() * sz, c.y() + ax.y() * sx + ay.y() * sy + az.y() * sz,
                        c.z() + ax.z() * sx + ay.z() * sy + az.z() * sz, out);
                double up = Math.max(0, out[1] - ground);
                double x = px[i] = out[0] + fractionX + slantX * up, z = pz[i++] = out[2] + fractionZ + slantZ * up;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minZ = Math.min(minZ, z);
                maxZ = Math.max(maxZ, z);
            }
        }
        res = finest;
        while (res > 1 && Math.max(maxX - minX, maxZ - minZ) * res > MOST - 4) res /= 2;
        if (!(Math.max(maxX - minX, maxZ - minZ) * res <= MOST - 4)) return false;
        x0 = (int) Math.floor(minX * res) - 1;
        z0 = (int) Math.floor(minZ * res) - 1;
        w = (int) Math.ceil(maxX * res) + 1 - x0;
        h = (int) Math.ceil(maxZ * res) + 1 - z0;
        Arrays.fill(on, 0, w * h, false);
        for (int b = 0; b < n; b += 8) fill(b);
        return true;
    }

    /** One box: what it throws is convex, so each row of pixels is filled between the outermost edges that cross it. */
    private void fill(int b) {
        double top = Double.MAX_VALUE, bottom = -Double.MAX_VALUE;
        for (int k = 0; k < 8; k++) {
            double z = pz[b + k] * res - z0;
            top = Math.min(top, z);
            bottom = Math.max(bottom, z);
        }
        int r0 = Math.max(0, (int) Math.ceil(top - 0.5)), r1 = Math.min(h - 1, (int) Math.floor(bottom - 0.5));
        if (r1 < r0) return;
        for (int r = r0; r <= r1; r++) {
            lo[r] = Double.MAX_VALUE;
            hi[r] = -Double.MAX_VALUE;
        }
        for (int e = 0; e < EDGES.length; e += 2) {
            double ax = px[b + EDGES[e]] * res - x0, az = pz[b + EDGES[e]] * res - z0, bx = px[b + EDGES[e + 1]] * res - x0, bz = pz[b + EDGES[e + 1]] * res - z0;
            if (az > bz) {
                double t = az;
                az = bz;
                bz = t;
                t = ax;
                ax = bx;
                bx = t;
            }
            if (bz - az < 1e-9) continue;
            int from = Math.max(r0, (int) Math.ceil(az - 0.5)), to = Math.min(r1, (int) Math.floor(bz - 0.5));
            double step = (bx - ax) / (bz - az), x = ax + (from + 0.5 - az) * step;
            for (int r = from; r <= to; r++, x += step) {
                if (x < lo[r]) lo[r] = x;
                if (x > hi[r]) hi[r] = x;
            }
        }
        for (int r = r0; r <= r1; r++) {
            if (hi[r] < lo[r]) continue;
            int a = Math.max(0, (int) Math.round(lo[r])), z = Math.min(w, Math.max(a + 1, (int) Math.round(hi[r])));
            if (a < z) Arrays.fill(on, r * w + a, r * w + z, true);
        }
    }

    private boolean at(int x, int z) {
        x -= x0;
        z -= z0;
        return x >= 0 && z >= 0 && x < w && z < h && on[z * w + x];
    }

    /**
     * The shadow on the top of one block, as few rectangles.
     *
     * @param bx, bz the block, counted from the one the mask was made around
     * @param up     how much higher its top is than the ground the mask was made for (less than 0: lower)
     */
    public void column(int bx, int bz, double up, Rect to) {
        int mx = (int) Math.round(slantX * up * res), mz = (int) Math.round(slantZ * up * res);
        int fromX = bx * res, fromZ = bz * res, open = 0;
        if (fromX + mx >= x0 + w || fromX + mx + res <= x0 || fromZ + mz >= z0 + h || fromZ + mz + res <= z0) return;
        for (int z = 0; z <= res; z++) {
            int count = 0;
            if (z < res) for (int x = 0; x < res; ) {
                if (!at(fromX + x + mx, fromZ + z + mz)) {
                    x++;
                    continue;
                }
                int start = x;
                while (x < res && at(fromX + x + mx, fromZ + z + mz)) x++;
                next[count++] = start;
                next[count++] = x;
                next[count++] = z;
            }
            // A run just like one in the row above goes on; the others end there.
            for (int o = 0; o < open; o += 3) {
                boolean on = false;
                for (int c = 0; c < count && !on; c += 3) if (next[c] == runs[o] && next[c + 1] == runs[o + 1]) {
                    next[c + 2] = runs[o + 2];
                    on = true;
                }
                if (!on) to.put((double) (fromX + runs[o]) / res, (double) (fromZ + runs[o + 2]) / res, (double) (fromX + runs[o + 1]) / res, (double) (fromZ + z) / res);
            }
            int[] t = runs;
            runs = next;
            next = t;
            open = count;
        }
    }
}
