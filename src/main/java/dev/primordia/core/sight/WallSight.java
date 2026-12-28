package dev.primordia.core.sight;

/**
 * Whether a body's place is wholly behind solid blocks from where the camera is, so that it need not be drawn (town at 35 frames a
 * second, Dec 2026: of 62 bodies drawn, many stood inside houses and behind hills). Lines go from the camera to points all over the
 * surface of a box about the body, less than a block apart; the body is hidden only if every line is stopped by a full, opaque block.
 * A line that goes through anything else (air, glass, leaves, a fence, a slab) sees the body.
 *
 * <p>It errs towards drawing. A camera inside a block or inside the box sees the body; so does a body that is mostly in blocks
 * itself (a burrower), and one whose lines could not all be followed within what a frame may spend ({@link Spend}).
 *
 * <p>What stopped each line is remembered ({@link Memory}): while that block is still there and still in the way, the line need not
 * be walked again. So asking again each frame about a body that stays hidden costs little.
 */
public final class WallSight {
    private WallSight() {}

    /** The world's full, opaque blocks. */
    public interface Solid {
        boolean at(int x, int y, int z);
    }

    /** How many blocks lines may still be walked through: shared by all the bodies asked about in one frame. */
    public static final class Spend {
        public int steps;

        public Spend(int steps) { this.steps = steps; }
    }

    /** What one body's lines found the last time. */
    public static final class Memory {
        private int nx, ny, nz;
        private int[] stop; // for each point, the block that stopped its line (x, y, z), if `stopped`
        private boolean[] stopped;
        private int passed = -1;

        private void fit(int nx, int ny, int nz) {
            if (stop != null && nx == this.nx && ny == this.ny && nz == this.nz) return;
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
            stop = new int[3 * nx * ny * nz];
            stopped = new boolean[nx * ny * nz];
            passed = -1;
        }
    }

    /** Points on the box are no further apart than this, so that a gap of one block shows at least one of them from most sides. */
    static final double APART = 0.6;
    static final int MOST = 7;

    static int points(double length) {
        return Math.max(3, Math.min(MOST, (int) Math.ceil(length / APART) + 1));
    }

    /**
     * @param cx camera
     * @return whether nothing of the box can be seen from the camera
     */
    public static boolean hidden(Solid world, double cx, double cy, double cz, double minX, double minY, double minZ,
                                 double maxX, double maxY, double maxZ, Memory mem, Spend spend) {
        if (cx >= minX && cx <= maxX && cy >= minY && cy <= maxY && cz >= minZ && cz <= maxZ) return false;
        if (world.at(floor(cx), floor(cy), floor(cz))) return false;
        int nx = points(maxX - minX), ny = points(maxY - minY), nz = points(maxZ - minZ);
        mem.fit(nx, ny, nz);
        int total = 0, open = 0;
        // The line that got through last time most likely still does.
        if (mem.passed >= 0) {
            int i = mem.passed / (ny * nz), j = mem.passed / nz % ny, k = mem.passed % nz;
            double px = at(minX, maxX, i, nx), py = at(minY, maxY, j, ny), pz = at(minZ, maxZ, k, nz);
            if (!world.at(floor(px), floor(py), floor(pz)) && walk(world, cx, cy, cz, px, py, pz, mem, mem.passed, spend) != STOPPED) return false;
            mem.passed = -1;
        }
        for (int i = 0; i < nx; i++) {
            double px = at(minX, maxX, i, nx);
            for (int j = 0; j < ny; j++) {
                double py = at(minY, maxY, j, ny);
                for (int k = 0; k < nz; k++) {
                    if (i > 0 && i < nx - 1 && j > 0 && j < ny - 1 && k > 0 && k < nz - 1) continue; // inside the box
                    total++;
                    double pz = at(minZ, maxZ, k, nz);
                    if (world.at(floor(px), floor(py), floor(pz))) continue; // a point in a block is seen by nobody
                    open++;
                    int idx = (i * ny + j) * nz + k;
                    if (mem.stopped[idx]) {
                        int bx = mem.stop[3 * idx], by = mem.stop[3 * idx + 1], bz = mem.stop[3 * idx + 2];
                        if (crosses(cx, cy, cz, px, py, pz, bx, by, bz) && world.at(bx, by, bz)) continue;
                        mem.stopped[idx] = false;
                    }
                    int end = walk(world, cx, cy, cz, px, py, pz, mem, idx, spend);
                    if (end == STOPPED) continue;
                    if (end == THROUGH) mem.passed = idx;
                    return false; // seen, or not known
                }
            }
        }
        return open * 2 >= total;
    }

    private static double at(double min, double max, int i, int n) {
        return min + (max - min) * i / (n - 1);
    }

    private static int floor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }

    private static final int THROUGH = 0, STOPPED = 1, UNKNOWN = 2;

    /** Goes block by block from the camera to a point. Neither end's own block is asked about: both are known to be open. */
    private static int walk(Solid world, double ax, double ay, double az, double bx, double by, double bz, Memory mem, int idx, Spend spend) {
        int x = floor(ax), y = floor(ay), z = floor(az);
        int ex = floor(bx), ey = floor(by), ez = floor(bz);
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        // How far along the line (0 at the camera, 1 at the point) the next block begins on each axis, and from one to the next.
        double tx = dx == 0 ? Double.POSITIVE_INFINITY : ((dx > 0 ? x + 1 - ax : ax - x) / Math.abs(dx));
        double ty = dy == 0 ? Double.POSITIVE_INFINITY : ((dy > 0 ? y + 1 - ay : ay - y) / Math.abs(dy));
        double tz = dz == 0 ? Double.POSITIVE_INFINITY : ((dz > 0 ? z + 1 - az : az - z) / Math.abs(dz));
        double ux = dx == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dx), uy = dy == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dy),
                uz = dz == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dz);
        int left = Math.abs(ex - x) + Math.abs(ey - y) + Math.abs(ez - z); // it can't be more blocks than this
        while (left-- > 0) {
            if (tx <= ty && tx <= tz) {
                if (tx > 1) return THROUGH;
                x += sx;
                tx += ux;
            } else if (ty <= tz) {
                if (ty > 1) return THROUGH;
                y += sy;
                ty += uy;
            } else {
                if (tz > 1) return THROUGH;
                z += sz;
                tz += uz;
            }
            if (x == ex && y == ey && z == ez) return THROUGH;
            if (--spend.steps < 0) return UNKNOWN;
            if (world.at(x, y, z)) {
                mem.stop[3 * idx] = x;
                mem.stop[3 * idx + 1] = y;
                mem.stop[3 * idx + 2] = z;
                mem.stopped[idx] = true;
                return STOPPED;
            }
        }
        return THROUGH;
    }

    /** Whether the line from a to b goes through the block at (x, y, z), by more than a touch of its edge. */
    static boolean crosses(double ax, double ay, double az, double bx, double by, double bz, int x, int y, int z) {
        double t0 = 0, t1 = 1;
        for (int i = 0; i < 3; i++) {
            double a = i == 0 ? ax : i == 1 ? ay : az, d = (i == 0 ? bx : i == 1 ? by : bz) - a;
            int lo = i == 0 ? x : i == 1 ? y : z;
            if (d == 0) {
                if (a <= lo || a >= lo + 1) return false;
                continue;
            }
            double u = (lo - a) / d, v = (lo + 1 - a) / d;
            if (u > v) {
                double w = u;
                u = v;
                v = w;
            }
            if (u > t0) t0 = u;
            if (v < t1) t1 = v;
            if (t1 - t0 < 1e-9) return false;
        }
        return true;
    }
}
