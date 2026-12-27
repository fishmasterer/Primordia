package dev.primordia.core.start;

import dev.primordia.core.start.StartValley.Found;
import dev.primordia.core.start.StartValley.Spot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What is put in a start valley (docs/start-valley.md): the great bones, the worn path from the ledge to the shore, and
 * the ground kept clear of trees so the first view stays open. Worked out from the {@link Found} alone, so every chunk
 * can draw its own part. Pure.
 */
public final class StartGround {
    private StartGround() {}

    /** Which way a bone runs, as the game's bone block names it. */
    public enum Axis { X, Y, Z }

    /**
     * One block of the great bones.
     *
     * @param foot whether the bone goes on down from here to the ground, however far that is
     */
    public record Bone(int x, int y, int z, Axis axis, boolean foot) {}

    /** Ribs on each side, blocks between them, and how far the widest pair stands out from the spine. */
    static final int RIBS = 5, APART = 6, WIDE = 11;
    /** How far the bones' lowest blocks are sunk under the ground at their middle. */
    static final int SUNK = 3;

    /**
     * The bones of something far bigger than anything alive: a spine held up by its ribs, seen from the side, with the
     * skull on the ground at one end.
     *
     * @param skullGround the first free block above the ground where {@link #skull} lies
     */
    public static List<Bone> bones(Found f, int skullGround) {
        double[] d = along(f);
        Axis lie = Math.abs(d[0]) > Math.abs(d[1]) ? Axis.X : Axis.Z, out = lie == Axis.X ? Axis.Z : Axis.X;
        int base = f.site().y() - SUNK, half = RIBS / 2 * APART;
        Map<Long, Bone> all = new HashMap<>();
        // The spine, highest over the middle ribs, running down to the ground at the tail.
        for (double i = -half - 5; i <= half + 9; i += 0.5) {
            double h = spine(i, half);
            for (int a = 0; a < 2; a++) for (int b = 0; b < 2; b++) put(all, f, base, i * d[0] - d[1] * a, h + b, i * d[1] + d[0] * a, lie, false);
            if (Math.floorMod((int) Math.floor(i), 3) == 0 && i <= half + 2) put(all, f, base, i * d[0], h + 2, i * d[1], Axis.Y, false);
        }
        for (int n = 0; n < RIBS; n++) for (int side = -1; side <= 1; side += 2) {
            int i = -half + n * APART;
            double h = spine(i, half), wide = WIDE * h / spine(0, half), to = n == 1 && side == 1 ? 0.42 : n == RIBS - 1 && side == -1 ? 0.6 : 1; // two are broken
            for (int s = 0; s <= 80; s++) {
                double t = s / 80.0 * to, w = wide * StrictMath.sin(t * Math.PI * 0.8) * side, y = h * (1 - StrictMath.pow(t, 1.7));
                for (int a = 0; a < 2; a++)
                    put(all, f, base, i * d[0] - d[1] * w + d[0] * a, y, i * d[1] + d[0] * w + d[1] * a, t < 0.25 ? out : Axis.Y, to == 1 && s == 80);
            }
        }
        // The skull, half sunk: a long box, a jaw line, and two eyes you can see through.
        int[] s = skull(f);
        if (Math.abs(skullGround - f.site().y()) <= 9)
            for (int i = -4; i <= 4; i++) for (int w = -2; w <= 2; w++) for (int y = -1; y <= 3; y++) {
                int narrow = i < -1 ? 1 : 2, tall = i < -1 ? 1 : 3;
                if (Math.abs(w) > narrow || y > tall || (y == 3 && Math.abs(w) == 2)) continue;
                if (y >= 1 && y <= 2 && i >= 0 && i <= 1 && Math.abs(w) >= 1) continue; // the eyes
                put(all, 0, 0, 0, s[0] + i * d[0] - w * d[1], skullGround + y, s[1] + i * d[1] + w * d[0], lie, false);
            }
        return List.copyOf(all.values());
    }

    /** Where the skull's middle lies, as {x, z}: past the high end of the spine. */
    public static int[] skull(Found f) {
        double[] d = along(f);
        int far = RIBS / 2 * APART + 12;
        return new int[]{(int) Math.round(f.site().x() - d[0] * far), (int) Math.round(f.site().z() - d[1] * far)};
    }

    /** The way the spine runs: across the view from the start. */
    private static double[] along(Found f) {
        double dx = f.site().x() - f.start().x(), dz = f.site().z() - f.start().z(), far = Math.max(1, Math.hypot(dx, dz));
        return new double[]{-dz / far, dx / far};
    }

    /** The spine's height over the bones' base, by how far along it is. */
    private static double spine(double i, int half) {
        double top = 17 - 5.5 * StrictMath.pow(Math.abs(i + 2) / half, 1.6);
        return i > half ? Math.max(1, top - (i - half) * 0.9) : Math.max(1, top);
    }

    private static void put(Map<Long, Bone> all, Found f, int base, double x, double y, double z, Axis axis, boolean foot) {
        put(all, f.site().x(), base, f.site().z(), x, y, z, axis, foot);
    }

    private static void put(Map<Long, Bone> all, int ox, int oy, int oz, double x, double y, double z, Axis axis, boolean foot) {
        Bone b = new Bone(ox + (int) Math.round(x), oy + (int) Math.round(y), oz + (int) Math.round(z), axis, foot);
        all.merge(((long) b.x & 0x3FFFFFF) << 38 | ((long) b.z & 0x3FFFFFF) << 12 | b.y & 0xFFF, b, (o, n) -> o.foot ? o : n.foot ? n : o);
    }

    // ---- the path ---------------------------------------------------------------------------------------------------

    /** How worn a place on the path is. */
    public enum Worn { NONE, THIN, BARE }

    /** How far from the middle of the path its edge reaches. */
    static final double PATH = 1.9;

    /** How worn the ground is at a place: bare along the middle of the path, broken at its edges. */
    public static Worn worn(Found f, int x, int z) {
        double d = fromPath(f, x, z);
        if (d > PATH) return Worn.NONE;
        long h = (x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL) * 0xBF58476D1CE4E5B9L;
        double odds = ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
        if (d < 0.8) return odds < 0.8 ? Worn.BARE : Worn.THIN;
        return odds < 1.15 - d * 0.55 ? Worn.THIN : Worn.NONE;
    }

    /** Blocks from a place to the middle of the path, its corners rounded off. */
    public static double fromPath(Found f, double x, double z) {
        List<double[]> p = round(f);
        double best = Double.POSITIVE_INFINITY;
        for (int i = 1; i < p.size(); i++) {
            double[] a = p.get(i - 1), b = p.get(i);
            double dx = b[0] - a[0], dz = b[1] - a[1], l = dx * dx + dz * dz;
            double t = l == 0 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * dx + (z - a[1]) * dz) / l));
            best = Math.min(best, Math.hypot(x - a[0] - dx * t, z - a[1] - dz * t));
        }
        return best;
    }

    private static List<double[]> round(Found f) {
        List<double[]> out = new ArrayList<>();
        List<Spot> p = f.path();
        for (int i = 0; i < p.size(); i++) {
            Spot a = p.get(Math.max(0, i - 1)), b = p.get(i), c = p.get(Math.min(p.size() - 1, i + 1));
            out.add(i == 0 || i == p.size() - 1 ? new double[]{b.x(), b.z()} : new double[]{(a.x() + b.x() * 2 + c.x()) / 4.0, (a.z() + b.z() * 2 + c.z()) / 4.0});
        }
        return out;
    }

    // ---- the open view ----------------------------------------------------------------------------------------------

    /** No tree stands this near the start or the Nest spot, so the sky over both is open. */
    public static final int OPEN = 9;
    /** How tall a tree is taken to be. */
    static final int TREE = 10;

    /** Whether a tree with its foot here would hide the first view, or stand on the bones, the path or an open spot. */
    public static boolean treeless(Found f, int x, int y, int z) {
        Spot s = f.start();
        double far = Math.hypot(x - s.x(), z - s.z());
        if (far > StartValley.SITE_FAR + 60) return false;
        if (far < OPEN || Math.hypot(x - f.nest().x(), z - f.nest().z()) < OPEN) return true;
        if (Math.hypot(x - f.site().x(), z - f.site().z()) < RIBS / 2 * APART + 18) return true;
        return hides(s, f.water(), sea(f), 0.42, x, y, z) || hides(s, f.site(), f.site().y() + 3, 0.25, x, y, z) || fromPath(f, x, z) < 3.5;
    }

    /** About where the water's surface is: the beach is a block or two over it. */
    private static int sea(Found f) {
        return f.beach().y();
    }

    /** Whether a tree rises over the line from the eyes to a spot, within an arc to either side of it. */
    private static boolean hides(Spot eye, Spot to, int top, double arc, int x, int y, int z) {
        double away = eye.distance(to), ax = (to.x() - eye.x()) / away, az = (to.z() - eye.z()) / away;
        double on = (x - eye.x()) * ax + (z - eye.z()) * az, off = Math.abs((z - eye.z()) * ax - (x - eye.x()) * az);
        if (on < 0 || on > away || off > 6 + on * arc) return false;
        double line = eye.y() + StartValley.EYE + (top - eye.y() - StartValley.EYE) * on / away;
        return y + TREE > line;
    }

    // ---- the safe start ---------------------------------------------------------------------------------------------

    /** Nothing that hunts appears this near the start, the way down or the Nest spot until the first dusk is over. */
    public static final int SAFE = 48;
    /** The time of day a world with a start valley begins at, in ticks: stars still out, first light a minute off. */
    public static final long BEGINS = 21_600;
    /** When the first dusk is over, on the same clock. */
    public static final long DUSK_OVER = 24_000 + 13_800;

    public static boolean safe(Found f, long dayTime, int x, int z) {
        if (dayTime >= DUSK_OVER) return false;
        if (near(f.start(), x, z) || near(f.nest(), x, z) || near(f.beach(), x, z)) return true;
        for (Spot p : f.path()) if (near(p, x, z)) return true;
        return false;
    }

    private static boolean near(Spot s, int x, int z) {
        return Math.hypot(x - s.x(), z - s.z()) <= SAFE;
    }
}
