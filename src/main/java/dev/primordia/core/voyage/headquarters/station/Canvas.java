package dev.primordia.core.voyage.headquarters.station;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What a station is drawn on: a box of blocks round its middle, each by its name and state, and the shapes a station is made of.
 * Pure and dependency-free, so that the same plan gives the blocks in the game, the shape seen from afar and a picture of it.
 */
public final class Canvas {
    /** What a wall is made of at a place on it: the angle round the middle in degrees (0 east, 90 south), and the height. Null leaves it as it is. */
    @FunctionalInterface
    public interface Paint {
        String at(double angle, int y);
    }

    /** How far out something reaches at a height, or less than nought for nothing there. */
    @FunctionalInterface
    public interface Profile {
        double at(int y);
    }

    public static final String AIR = "minecraft:air";

    public final int x0, y0, z0, wide, high, deep;
    private final short[] cells;
    private final List<String> kinds = new ArrayList<>(List.of(""));
    private final Map<String, Short> index = new HashMap<>();

    public Canvas(int x0, int y0, int z0, int x1, int y1, int z1) {
        this.x0 = x0;
        this.y0 = y0;
        this.z0 = z0;
        wide = x1 - x0 + 1;
        high = y1 - y0 + 1;
        deep = z1 - z0 + 1;
        cells = new short[wide * high * deep];
    }

    /** How far everything is moved that is built now: see {@link #from}. */
    private int mx, mz;

    /** Builds something somewhere else than where it was drawn. */
    public void from(int x, int z, Runnable build) {
        int wasX = mx, wasZ = mz;
        mx += x;
        mz += z;
        build.run();
        mx = wasX;
        mz = wasZ;
    }

    /** Where a place that is built now ends up. */
    public int x(int x) { return x + mx; }

    public int z(int z) { return z + mz; }

    private int at(int x, int y, int z) {
        int i = x + mx - x0, j = y - y0, k = z + mz - z0;
        return i < 0 || j < 0 || k < 0 || i >= wide || j >= high || k >= deep ? -1 : (i * high + j) * deep + k;
    }

    /** The block at a place, {@link #AIR} for room that was cleared, or "" where the station has nothing to say. */
    public String get(int x, int y, int z) {
        int i = at(x, y, z);
        return i < 0 ? "" : kinds.get(cells[i]);
    }

    /** Whether something stands there. */
    public boolean solid(int x, int y, int z) {
        String b = get(x, y, z);
        return !b.isEmpty() && !b.equals(AIR);
    }

    public void set(int x, int y, int z, String block) {
        int i = at(x, y, z);
        if (i < 0 || block == null) return;
        cells[i] = index.computeIfAbsent(block, b -> {
            kinds.add(b);
            return (short) (kinds.size() - 1);
        });
    }

    /** Only where nothing stands yet. */
    public void add(int x, int y, int z, String block) {
        if (!solid(x, y, z)) set(x, y, z, block);
    }

    public void box(int ax, int ay, int az, int bx, int by, int bz, String block) {
        for (int x = Math.min(ax, bx); x <= Math.max(ax, bx); x++)
            for (int y = Math.min(ay, by); y <= Math.max(ay, by); y++)
                for (int z = Math.min(az, bz); z <= Math.max(az, bz); z++) set(x, y, z, block);
    }

    public void clear(int ax, int ay, int az, int bx, int by, int bz) {
        box(ax, ay, az, bx, by, bz, AIR);
    }

    // ---- round things -----------------------------------------------------------------------------------------

    /** Degrees round a middle, 0 east, 90 south, up to 360. */
    public static double angle(double dx, double dz) {
        double a = Math.toDegrees(Math.atan2(dz, dx));
        return a < 0 ? a + 360 : a;
    }

    /** How far a place is from the middle of an oval, 1 on its edge. */
    public static double oval(double dx, double dz, double a, double b) {
        return Math.sqrt(dx * dx / (a * a) + dz * dz / (b * b));
    }

    /** A flat oval, {@code a} across and {@code b} along from its middle. */
    public void disc(double cx, double cz, double a, double b, int y, String block) {
        for (int x = (int) Math.floor(cx - a); x <= cx + a; x++)
            for (int z = (int) Math.floor(cz - b); z <= cz + b; z++) if (oval(x - cx, z - cz, a + 0.35, b + 0.35) <= 1) set(x, y, z, block);
    }

    /** A flat ring between two shares of an oval. */
    public void ring(double cx, double cz, double a, double b, double width, int y, String block) {
        for (int x = (int) Math.floor(cx - a); x <= cx + a; x++)
            for (int z = (int) Math.floor(cz - b); z <= cz + b; z++)
                if (oval(x - cx, z - cz, a + 0.35, b + 0.35) <= 1 && oval(x - cx, z - cz, a - width + 0.35, b - width + 0.35) > 1) set(x, y, z, block);
    }

    /**
     * A round wall, one block thick or more, that follows a profile from one height to another, closed where the profile steps in:
     * a drum, a bowl or a dome. {@code squash} is how much longer it is along z than across.
     *
     * @param inside what fills it, or null to leave the inside as it is
     */
    public void turned(double cx, double cz, int from, int to, Profile r, double squash, double thick, Paint paint, String inside) {
        for (int y = from; y <= to; y++) {
            double a = r.at(y);
            if (a < 0) continue;
            double in = Math.min(a, Math.min(y > from ? pos(r.at(y - 1), a) : a, y < to ? pos(r.at(y + 1), a) : a)) - thick;
            for (int x = (int) Math.floor(cx - a - 1); x <= cx + a + 1; x++)
                for (int z = (int) Math.floor(cz - a * squash - 1); z <= cz + a * squash + 1; z++) {
                    double dx = x - cx, dz = (z - cz) / squash, d = Math.sqrt(dx * dx + dz * dz);
                    if (d > a + 0.35) continue;
                    if (d > in + 0.35) set(x, y, z, paint.at(angle(dx, dz), y));
                    else if (inside != null) set(x, y, z, inside);
                }
        }
    }

    private static double pos(double r, double or) {
        return r < 0 ? 0 : Math.min(r, or);
    }

    /** A bar from one place to another, {@code r} thick each way, everything by how far along it is (0 to 1). */
    public void line(double ax, double ay, double az, double bx, double by, double bz, double r, java.util.function.DoubleFunction<String> paint) {
        double len = Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az));
        int n = (int) Math.ceil(len * 2);
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n, x = ax + (bx - ax) * t, y = ay + (by - ay) * t, z = az + (bz - az) * t;
            for (int p = (int) Math.floor(x - r + 0.5); p <= Math.floor(x + r + 0.5); p++)
                for (int q = (int) Math.floor(y - r + 0.5); q <= Math.floor(y + r + 0.5); q++)
                    for (int s = (int) Math.floor(z - r + 0.5); s <= Math.floor(z + r + 0.5); s++)
                        if (r < 0.6 || (p - x) * (p - x) + (q - y) * (q - y) + (s - z) * (s - z) <= r * r + 0.3) set(p, q, s, paint.apply(t));
        }
    }

    /** Everything that stands, in order of place. */
    public void each(Seen seen) {
        for (int i = 0; i < cells.length; i++) {
            String b = kinds.get(cells[i]);
            if (!b.isEmpty() && !b.equals(AIR)) seen.block(x0 + i / deep / high, y0 + i / deep % high, z0 + i % deep, b);
        }
    }

    @FunctionalInterface
    public interface Seen {
        void block(int x, int y, int z, String block);
    }
}
