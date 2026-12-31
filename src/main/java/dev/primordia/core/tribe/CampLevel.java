package dev.primordia.core.tribe;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The ground of a camp its kin have levelled, as heights over the ground under its Totem. A small circle round the Totem and
 * the fire is level, and so is the ground under each hut and a block round it, at the height the hut stands. From each of
 * them the ground goes a block up or down at most for each block out, until it meets the hill; between the fire and a hut's
 * door it climbs evenly. The hill further out stays.
 *
 * <p>Pure; {@code neoforge.tribe.CampLeveller} has the kin dig it. Coordinates are blocks from the Totem.
 */
public final class CampLevel {
    private CampLevel() {}

    /** How far from the line between the Totem and the fire the ground is level. */
    public static final int LEVEL = 5;
    /** How far past what is level the ground is eased into the hill. */
    public static final int EASE = 6;
    /** Ground further than this from where it should be is a cliff or a ravine: it stays. */
    public static final int DEEPEST = 6;
    private static final double TRAIL = 1.3;
    /** Names the circle round the Totem and the fire, wherever the fire is: one that moves later doesn't have it dug again. */
    private static final long CIRCLE = 1;

    /**
     * Something that stands level: the ground under a hut, or under the fire.
     *
     * @param h     its ground, over the ground under the Totem
     * @param doorX the block before its door, which a trail from the fire leads to
     */
    public record Pad(int x0, int z0, int x1, int z1, int h, int doorX, int doorZ) {
        /** Names this pad at this place and height, so that what was levelled once isn't levelled again. */
        long key() {
            long k = 17;
            for (int v : new int[] {x0, z0, x1, z1, h}) k = k * 1_000_003 + v;
            return k;
        }

        public boolean covers(int x, int z) {
            return x >= x0 && x <= x1 && z >= z0 && z <= z1;
        }

        /** Blocks out from its level ground; 0 on it. */
        int out(int x, int z) {
            double dx = Math.max(0, Math.max(x0 - x, x - x1)), dz = Math.max(0, Math.max(z0 - z, z - z1));
            return Math.max(0, (int) Math.floor(Math.hypot(dx, dz)) - 1);
        }
    }

    /** @param fire where the fire is and how high, or null while there is none */
    public record Plan(Pad fire, List<Pad> huts) {
        public Plan {
            huts = List.copyOf(huts);
        }

        private int fireX() { return fire == null ? 0 : fire.x0; }

        private int fireZ() { return fire == null ? 0 : fire.z0; }

        /** All that is level here, by name. */
        public List<Long> keys() {
            List<Long> out = new ArrayList<>(List.of(CIRCLE));
            for (Pad p : huts) out.add(p.key());
            return out;
        }

        /** Blocks out from the level circle; 0 in it. */
        private int out(int x, int z) {
            return Math.max(0, (int) Math.floor(line(0, 0, fireX(), fireZ(), x, z)[0]) - LEVEL);
        }

        /** The height of a column, from the land as it lies there. */
        public int at(int x, int z, int land) {
            for (Pad p : huts) if (p.covers(x, z)) return p.h;
            int h = out(x, z) == 0 ? 0 : land;
            if (out(x, z) > 0) for (Pad p : huts) {
                double[] t = line(fireX(), fireZ(), p.doorX, p.doorZ, x, z);
                int from = fire == null ? 0 : fire.h;
                if (t[0] <= TRAIL) h = (int) Math.round(from + (p.h - from) * t[1]);
            }
            // The nearest has the last word.
            List<int[]> by = new ArrayList<>();
            if (out(x, z) > 0) by.add(new int[] {out(x, z), 0});
            if (fire != null) by.add(new int[] {fire.out(x, z), fire.h});
            for (Pad p : huts) by.add(new int[] {p.out(x, z), p.h});
            by.sort(Comparator.comparingInt(b -> -b[0]));
            for (int[] b : by) if (b[0] <= EASE) h = Math.max(b[1] - b[0], Math.min(b[1] + b[0], h));
            return h;
        }

        /** The columns there may be something to do at, the middle first: those near what isn't among {@code done} yet. */
        public List<int[]> cells(java.util.function.LongPredicate done) {
            boolean all = !done.test(CIRCLE);
            List<Pad> open = huts.stream().filter(p -> !done.test(p.key())).toList();
            if (!all && open.isEmpty()) return List.of();
            int reach = (int) Math.ceil(Math.hypot(fireX(), fireZ())) + LEVEL + EASE + 1;
            for (Pad p : open) for (int v : new int[] {p.x0, p.z0, p.x1, p.z1}) reach = Math.max(reach, Math.abs(v) + EASE + 2);
            List<int[]> out = new ArrayList<>();
            for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) {
                int cx = x, cz = z;
                if (all && out(x, z) <= EASE || open.stream().anyMatch(p -> p.out(cx, cz) <= EASE || out(cx, cz) > 0 && line(fireX(), fireZ(), p.doorX, p.doorZ, cx, cz)[0] <= TRAIL)) out.add(new int[] {x, z});
            }
            out.sort(Comparator.comparingInt(c -> c[0] * c[0] + c[1] * c[1]));
            return out;
        }
    }

    /** How far a point is from a line between two others, and how far along it the nearest place is, 0 to 1. */
    private static double[] line(int ax, int az, int bx, int bz, int x, int z) {
        double dx = bx - ax, dz = bz - az, len = dx * dx + dz * dz;
        double t = len == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / len));
        return new double[] {Math.hypot(ax + dx * t - x, az + dz * t - z), t};
    }
}
