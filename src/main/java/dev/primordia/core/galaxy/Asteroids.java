package dev.primordia.core.galaxy;

import java.util.Optional;

/**
 * The lumps of a belt ({@link SystemLayout.Belt}): at most one a chunk, whole within it, so any chunk can be made
 * without its neighbours and always comes out the same.
 */
public final class Asteroids {
    private Asteroids() {}

    /** The share of a belt's chunks with a lump in them. */
    static final double SHARE = 0.4;

    public enum Kind { STONE, ORE, ICE }

    /** A lump: its middle in blocks, half its width (1.5 to 6), what it is of, and its own number. */
    public record Lump(int x, int y, int z, double radius, Kind kind, long seed) {
        /** Whether it fills a block: a ball, squashed and knobbly. */
        public boolean fills(int bx, int by, int bz) {
            double sx = 1 + 0.35 * SystemLayout.unit(SystemLayout.mix(seed + 1)), sy = 1 + 0.35 * SystemLayout.unit(SystemLayout.mix(seed + 2));
            double dx = (bx - x) * sx, dy = (by - y) * sy, dz = bz - z;
            double knob = 0.85 + 0.15 * SystemLayout.unit(at(bx, by, bz));
            return dx * dx + dy * dy + dz * dz <= radius * radius * knob;
        }

        /** A number for one of its blocks, to choose what it is made of. */
        public long at(int bx, int by, int bz) {
            return SystemLayout.mix(seed + bx * 341873128712L + by * 42317861L + bz * 132897987541L);
        }
    }

    /** The lump in a chunk, if its star has a belt there. */
    public static Optional<Lump> in(SystemLayout s, int chunkX, int chunkZ) {
        if (s.belt().isEmpty()) return Optional.empty();
        SystemLayout.Belt belt = s.belt().get();
        double out = Math.hypot(chunkX * 16 + 8 - s.sun().x(), chunkZ * 16 + 8 - s.sun().z());
        if (Math.abs(out - belt.radius()) > belt.half()) return Optional.empty();
        long n = SystemLayout.mix(s.sun().seed() + chunkX * 341873128712L + chunkZ * 132897987541L);
        if (SystemLayout.unit(n) >= SHARE) return Optional.empty();
        double small = SystemLayout.unit(SystemLayout.mix(n + 1)), radius = 1.5 + 4.5 * small * small; // most are small
        int room = (int) Math.ceil(radius), span = 16 - 2 * room;
        double k = SystemLayout.unit(SystemLayout.mix(n + 5));
        return Optional.of(new Lump(chunkX * 16 + room + (int) (SystemLayout.unit(SystemLayout.mix(n + 2)) * span),
                (int) ((SystemLayout.unit(SystemLayout.mix(n + 3)) * 2 - 1) * belt.tall()),
                chunkZ * 16 + room + (int) (SystemLayout.unit(SystemLayout.mix(n + 4)) * span),
                radius, k < 0.5 ? Kind.STONE : k < 0.8 ? Kind.ORE : Kind.ICE, n));
    }
}
