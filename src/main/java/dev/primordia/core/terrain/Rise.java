package dev.primordia.core.terrain;

import java.util.List;
import java.util.Locale;

/**
 * One piece of land that hangs over land (docs/planet-depth.md). Listed in a planet's recipe, as its finds are. Whether a
 * block is in it is worked out from its numbers alone, so every chunk it lies in makes its own part of the same piece.
 *
 * @param x      its middle
 * @param base   the lowest the ground lies under it
 * @param top    about how high it reaches
 * @param radius half its width; for an arch, half the way between its feet
 * @param turn   which way an arch runs, in radians
 */
public record Rise(Kind kind, int x, int z, int base, int top, int radius, double turn, long seed) {
    public enum Kind {
        /** Ground afloat, with a ragged underside. */
        ISLE,
        /** A bow of stone with both feet in the ground. */
        ARCH,
        /** A broad cap on a narrow stem. */
        TABLE;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Kind byId(String id) {
            return valueOf(id.toUpperCase(Locale.ROOT));
        }
    }

    /** The widest and the highest one may be. */
    public static final int WIDEST = 48, ROOF = 286;
    /** How far under the lowest ground beneath it an arch's feet and a table's stem go. */
    private static final int ROOTS = 8;

    public Rise {
        java.util.Objects.requireNonNull(kind);
        if (radius < 4 || radius > WIDEST) throw new IllegalArgumentException("A rise can't be " + radius + " wide");
        if (top <= base || top > ROOF || base < -56) throw new IllegalArgumentException("A rise can't lie from " + base + " to " + top);
    }

    /** How far from its middle any block of it can be. */
    public int reach() {
        return kind == Kind.ARCH ? radius + 9 : radius + 3;
    }

    /** No block of it is lower than this, or higher than {@link #roof}. */
    public int foot() {
        return kind == Kind.ISLE ? top - thick() - 6 : base - ROOTS;
    }

    public int roof() {
        return top + 6;
    }

    /** How deep an isle hangs under its own top at its middle, about. */
    private int thick() {
        return 6 + radius * 3 / 5;
    }

    public boolean covers(double px, double pz) {
        double dx = px - x, dz = pz - z;
        return dx * dx + dz * dz <= (double) reach() * reach();
    }

    /** Whether it has a top to stand things on: trees, plants, small finds. */
    public boolean ground() {
        return kind != Kind.ARCH;
    }

    /** Whether a block is part of it. */
    public boolean solid(int px, int py, int pz) {
        if (py < foot() || py > roof() || !covers(px, pz)) return false;
        double dx = px - x, dz = pz - z;
        return switch (kind) {
            case ISLE -> isle(dx, dz, px, py, pz);
            case ARCH -> arch(dx, dz, px, py, pz);
            case TABLE -> table(dx, dz, px, py, pz);
        };
    }

    private boolean isle(double dx, double dz, int px, int py, int pz) {
        double far = Math.sqrt(dx * dx + dz * dz) / (radius * (0.8 + 0.25 * noise(seed, px, 0, pz, 11)));
        if (far >= 1) return false;
        double crown = top + 3 * (1 - far * far) + 2.5 * noise(seed + 1, px, 0, pz, 13) - 2.5;
        if (py > crown) return false;
        // Hangs deepest in the middle, in lumps and a few long points.
        double hang = thick() * (1 - far * far) * (0.45 + 0.55 * noise(seed + 2, px, 0, pz, 9)) + 4 * Math.max(0, noise(seed + 3, px, 0, pz, 4) - 0.55);
        return py >= top - 2 - hang;
    }

    private boolean arch(double dx, double dz, int px, int py, int pz) {
        double cos = StrictMath.cos(turn), sin = StrictMath.sin(turn), along = dx * cos + dz * sin, across = dz * cos - dx * sin;
        double tall = top - base - 2, up = py - base, thick = 3.4 + 1.6 * noise(seed, px, py, pz, 7), off;
        if (up <= 0) off = Math.abs(along) - radius;
        else {
            double e = Math.sqrt(along * along / ((double) radius * radius) + up * up / (tall * tall));
            // How far from the bow's line: the ellipse's own distance, near enough beside it.
            double slope = Math.sqrt(along * along / ((double) radius * radius * radius * radius) + up * up / (tall * tall * tall * tall));
            off = slope < 1e-9 ? 1e9 : e * (e - 1) / slope;
        }
        thick += 2.2 * Math.max(0, 1 - up / (0.45 * tall)); // broad at the feet
        return off * off + across * across * 0.8 < thick * thick;
    }

    private boolean table(double dx, double dz, int px, int py, int pz) {
        double far = Math.sqrt(dx * dx + dz * dz), under = top - 4 - radius * 0.22;
        double wide = radius * (0.82 + 0.22 * noise(seed, px, 0, pz, 9));
        if (py > under) {
            if (py > top + 1.5 * noise(seed + 1, px, 0, pz, 8)) return false;
            double t = Math.min(1, (py - under) / 5); // the cap's lip slopes in to the stem
            return far < wide * (0.55 + 0.45 * Math.sqrt(t));
        }
        double h = Math.max(0, (py - base) / Math.max(1.0, under - base)), waist = 0.24 + 0.2 * (1 - h) * (1 - h) + 0.31 * h * h * h * h * h * h;
        return far < radius * waist * (0.85 + 0.3 * noise(seed + 2, px, py, pz, 6));
    }

    // ---- a planet's all together -----------------------------------------------------------------------------------

    /** Those that may lie in a chunk. */
    public static List<Rise> in(List<Rise> all, int chunkX, int chunkZ) {
        if (all.isEmpty()) return List.of();
        int x0 = chunkX << 4, z0 = chunkZ << 4;
        return all.stream().filter(r -> {
            double dx = Math.max(0, Math.max(x0 - r.x, r.x - x0 - 15)), dz = Math.max(0, Math.max(z0 - r.z, r.z - z0 - 15));
            return dx * dx + dz * dz <= (double) r.reach() * r.reach();
        }).toList();
    }

    /** Whether a block near one belongs to the open ground beneath it, which is walked on: over the rock there, and no part of a rise. */
    public static boolean beneath(List<Rise> near, int px, int py, int pz) {
        for (Rise r : near) if (r.covers(px, pz)) {
            if (py < r.base - 12) continue;
            boolean in = false;
            for (Rise o : near) in |= o.solid(px, py, pz);
            return !in;
        }
        return false;
    }

    // ---- noise -----------------------------------------------------------------------------------------------------

    private static double at(long seed, int x, int y, int z) {
        return (StampField.mix(seed ^ StampField.mix(x * 0x9E3779B97F4A7C15L ^ StampField.mix(y * 0xC2B2AE3D27D4EB4FL ^ StampField.mix(z * 0x165667B19E3779F9L + 3)))) >>> 11) * 0x1.0p-53;
    }

    /** Smooth noise from 0 to 1, its lumps {@code scale} blocks wide. */
    static double noise(long seed, int x, int y, int z, int scale) {
        int cx = Math.floorDiv(x, scale), cy = Math.floorDiv(y, scale), cz = Math.floorDiv(z, scale);
        double fx = ease((x - cx * scale) / (double) scale), fy = ease((y - cy * scale) / (double) scale), fz = ease((z - cz * scale) / (double) scale), v = 0;
        for (int i = 0; i < (fy == 0 ? 4 : 8); i++) {
            int ix = i & 1, iz = i >> 1 & 1, iy = i >> 2;
            v += at(seed, cx + ix, cy + iy, cz + iz) * (ix == 0 ? 1 - fx : fx) * (iy == 0 ? 1 - fy : fy) * (iz == 0 ? 1 - fz : fz);
        }
        return v;
    }

    private static double ease(double t) {
        return t * t * (3 - 2 * t);
    }
}
