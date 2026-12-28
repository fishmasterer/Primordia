package dev.primordia.core.arena;

import dev.primordia.core.companion.ArenaRules;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * What makes the ring of an Overworld lair an apex's home: tall ribs, spikes or dead trees that stand round it, rubble banked against
 * the ring, a bed in the middle, claw marks in the floor and a few things that glow. Spots are counted from the middle of the lair,
 * with y 0 the floor's own blocks. It is laid over a ring that stands, new or old ({@code neoforge.progress.Dens}).
 *
 * <p>The ring's four gaps stay open and the ring's bones stay on top of their columns: a lair is found again by them.
 */
public final class LairDen {
    private LairDen() {}

    /** What a block of it is made of. Each land has its own block for each. */
    public enum Part {
        /** What the ring is known by. */ BONE,
        /** The land's own stone or wood, for what stands. */ MAIN, OTHER,
        /** Leaves, ice or hay on it. */ TUFT,
        /** Something that glows, low down. */ LIGHT,
        /** The floor where it has been clawed, and where it lies. */ TORN, BED;

        /** Whether it takes a floor block's place. The rest only fill what is empty. */
        public boolean floor() { return this == TORN || this == BED; }
    }

    /** What stands round it. */
    public enum Form { RIBS, SPIKES, DEAD_TREES }

    public record Spot(int x, int y, int z) {}

    /** How far out anything of it reaches. */
    public static final int REACH = ArenaRules.RADIUS + 4;
    /** The highest of it over the floor. */
    public static final int HIGH = 13;
    /** Nothing of it hangs lower than this over the floor inside the ring, so the apex walks under it. */
    public static final int CLEAR_UNDER = 6;
    /** How far out it lies when it rests. */
    public static final int BED = 3;

    /** Between two gaps three things stand, the middle one the tallest. */
    private static final double[] AT = {21, 45, 69};
    private static final int[] TALL = {8, 12, 9};

    public static Form form(LairAura land) {
        return switch (land) {
            case PLAINS, DESERT, COAST, SAVANNA -> Form.RIBS;
            case SNOWY, HILLS, BADLANDS -> Form.SPIKES;
            default -> Form.DEAD_TREES;
        };
    }

    /** Whether this land's lair is laid out by this. The sea's reef and the caves' hall are built whole, and only their floors take marks. */
    public static boolean stands(LairAura land) { return land != LairAura.REEF && land != LairAura.CAVES; }

    public static Map<Spot, Part> plan(LairAura land, long seed) {
        Map<Spot, Part> out = new HashMap<>();
        Random r = new Random(seed * 31 + land.ordinal());
        floor(out, r);
        if (!stands(land)) return out;
        bank(out, r);
        for (int q = 0; q < 4; q++) for (int i = 0; i < AT.length; i++) {
            double a = Math.toRadians(q * 90 + AT[i] + (r.nextDouble() - 0.5) * 6);
            int tall = TALL[i] + r.nextInt(2);
            switch (form(land)) {
                case RIBS -> rib(out, a, tall, i == 1 ? 1.0 : 0.75);
                case SPIKES -> spike(out, r, a, tall, i == 1 ? 2.2 : 1.7);
                case DEAD_TREES -> tree(out, r, a, tall);
            }
            if (i != 1) light(out, a);
        }
        ringBones(out);
        return out;
    }

    // ---- what stands ----------------------------------------------------------------------------------------------

    /** One curved rib: out from its foot, then up and in over the ring. */
    private static void rib(Map<Spot, Part> out, double a, int tall, double thick) {
        for (double t = 0; t <= 1; t += 0.02) {
            double far = ArenaRules.RADIUS + 0.9 + 2.1 * Math.sin(Math.min(1, t * 1.5) * Math.PI) - 5.0 * Math.max(0, t - 0.55) / 0.45 * Math.max(0, t - 0.55) / 0.45;
            ball(out, Math.cos(a) * far, t * tall, Math.sin(a) * far, thick * (1 - 0.62 * t), t < 0.16 ? Part.MAIN : Part.BONE);
        }
    }

    /** A spike of stone or ice that leans out, with smaller ones at its foot. */
    private static void spike(Map<Spot, Part> out, Random r, double a, int tall, double thick) {
        for (int k = 0; k < 3; k++) {
            double at = a + (k == 0 ? 0 : k == 1 ? 0.13 : -0.13), high = k == 0 ? tall : tall * (0.35 + r.nextDouble() * 0.2), wide = k == 0 ? thick : thick * 0.6;
            for (double t = 0; t <= 1; t += 0.02) {
                double far = ArenaRules.RADIUS + 1 + t * high * 0.16;
                ball(out, Math.cos(at) * far, t * high, Math.sin(at) * far, wide * (1 - t) + 0.3, (int) (t * high) % 4 == 3 ? Part.OTHER : t > 0.86 ? Part.TUFT : Part.MAIN);
            }
        }
    }

    /** A dead tree with bare boughs reaching in over the ring, and a little hanging from them. */
    private static void tree(Map<Spot, Part> out, Random r, double a, int tall) {
        double cx = Math.cos(a), cz = Math.sin(a);
        for (double t = 0; t <= 1; t += 0.02) {
            double far = ArenaRules.RADIUS + 1.2 + Math.sin(t * 3) * 0.9;
            ball(out, cx * far, t * tall, cz * far, 1.25 * (1 - t) + 0.45, Part.MAIN);
        }
        for (int k = -1; k <= 1; k += 2) for (double t = 0; t <= 1; t += 0.2) // roots, along the ring
            ball(out, Math.cos(a + k * t * 0.2) * (ArenaRules.RADIUS + 1), 2.2 * (1 - t), Math.sin(a + k * t * 0.2) * (ArenaRules.RADIUS + 1), 0.5, Part.OTHER);
        for (int b = 0; b < 4; b++) {
            double from = tall * (0.62 + b * 0.12), way = (b - 1.5) * 0.75 + (r.nextDouble() - 0.5) * 0.4 + Math.PI, longs = 3 + r.nextDouble() * 2;
            double x = 0, y = from, z = 0;
            for (double t = 0; t <= 1; t += 0.06) {
                x = cx * (ArenaRules.RADIUS + 1.4) + Math.cos(a + way) * longs * t;
                z = cz * (ArenaRules.RADIUS + 1.4) + Math.sin(a + way) * longs * t;
                y = Math.min(HIGH - 1, from + t * 2.2);
                ball(out, x, y, z, 0.45, Part.MAIN);
            }
            Spot end = new Spot((int) Math.round(x), (int) Math.round(y) - 1, (int) Math.round(z));
            int hangs = 1 + r.nextInt(2);
            if (!gap(end.x, end.z)) for (int d = 0; d < hangs && end.y - d >= CLEAR_UNDER; d++) out.putIfAbsent(new Spot(end.x, end.y - d, end.z), Part.TUFT);
        }
    }

    private static void ball(Map<Spot, Part> out, double x, double y, double z, double r, Part part) {
        int n = (int) Math.ceil(r);
        for (int dx = -n; dx <= n; dx++) for (int dy = -n; dy <= n; dy++) for (int dz = -n; dz <= n; dz++) {
            int bx = (int) Math.round(x) + dx, by = (int) Math.round(y) + dy + 1, bz = (int) Math.round(z) + dz;
            double ex = bx - x, ey = by - 1 - y, ez = bz - z;
            if (by < 1 || by > HIGH || ex * ex + ey * ey + ez * ez > Math.max(0.5, r * r) || gap(bx, bz)) continue;
            if (Math.hypot(bx, bz) <= ArenaRules.RADIUS - 1 && by < CLEAR_UNDER) continue;
            out.putIfAbsent(new Spot(bx, by, bz), part);
        }
    }

    /** The way in: as wide as the ring's gaps, all the way out. */
    private static boolean gap(int x, int z) { return Math.abs(x) <= 2 || Math.abs(z) <= 2; }

    // ---- low down --------------------------------------------------------------------------------------------------

    /** Rubble against the outside of the ring, and the ring's own top broken up. */
    private static void bank(Map<Spot, Part> out, Random r) {
        int n = REACH;
        for (int x = -n; x <= n; x++) for (int z = -n; z <= n; z++) {
            double d = Math.hypot(x, z);
            if (d <= ArenaRules.RADIUS - 1 || d > ArenaRules.RADIUS + 2.6 || gap(x, z)) continue;
            double rough = r.nextDouble();
            int high = d <= ArenaRules.RADIUS + 0.5 ? ArenaRules.RING_HEIGHT + (rough < 0.4 ? 1 : 0) : d <= ArenaRules.RADIUS + 1.5 ? (rough < 0.7 ? 2 : 1) : rough < 0.4 ? 1 : 0;
            for (int y = 1; y <= high; y++) out.put(new Spot(x, y, z), rough * 7 % 1 < 0.3 ? Part.OTHER : Part.MAIN);
        }
    }

    /** At a standing thing's foot, inside the ring. */
    private static void light(Map<Spot, Part> out, double a) {
        int x = (int) Math.round(Math.cos(a) * (ArenaRules.RADIUS - 1.6)), z = (int) Math.round(Math.sin(a) * (ArenaRules.RADIUS - 1.6));
        if (!gap(x, z)) out.put(new Spot(x, 1, z), Part.LIGHT);
    }

    /** The bed, and claw marks: three furrows side by side, in curves across the floor. */
    private static void floor(Map<Spot, Part> out, Random r) {
        for (int x = -BED - 1; x <= BED + 1; x++) for (int z = -BED - 1; z <= BED + 1; z++)
            if (Math.hypot(x, z) <= BED + r.nextDouble()) out.put(new Spot(x, 0, z), Part.BED);
        for (int k = 0; k < 5; k++) {
            double a = k * 1.26 + r.nextDouble() * 0.5, far = 6 + r.nextDouble() * 2.5, bend = (r.nextDouble() - 0.5) * 0.24, way = a + Math.PI / 2 + (r.nextDouble() - 0.5) * 1.2;
            double x = Math.cos(a) * far, z = Math.sin(a) * far;
            for (double t = 0; t < 6; t += 0.4) {
                way += bend * 0.4;
                x += Math.cos(way) * 0.4;
                z += Math.sin(way) * 0.4;
                for (int f = -1; f <= 1; f++) {
                    int bx = (int) Math.round(x - Math.sin(way) * f * 2.6), bz = (int) Math.round(z + Math.cos(way) * f * 2.6);
                    if (Math.hypot(bx, bz) < ArenaRules.RADIUS - 1.5) out.putIfAbsent(new Spot(bx, 0, bz), Part.TORN);
                }
            }
        }
    }

    /** Every bone of the ring stays the top of its column. */
    private static void ringBones(Map<Spot, Part> out) {
        int r = ArenaRules.RADIUS;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            double d = Math.hypot(x, z);
            if (d <= r - 1 || d > r + 0.5 || gap(x, z) || !bone(x, z)) continue;
            int top = HIGH;
            for (; top > ArenaRules.RING_HEIGHT; top--) {
                Part is = out.get(new Spot(x, top, z));
                if (is != null && is != Part.TUFT) break;
                out.remove(new Spot(x, top, z));
            }
            out.put(new Spot(x, top, z), Part.BONE);
        }
    }

    /** Whether the ring of a lair has a bone at this spot. */
    public static boolean bone(int x, int z) { return Math.floorMod(x * 7 + z * 3, 4) == 0; }
}
