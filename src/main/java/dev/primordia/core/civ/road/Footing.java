package dev.primordia.core.civ.road;

import java.util.Optional;

/**
 * Where a party on its way may be put down. The height the game knows for a column is where the open sky ends, and over a ravine or a
 * cave without a roof that is its floor: whoever is put there can't get out again. Pure.
 */
public final class Footing {
    private Footing() {}

    /** The lie of the land. */
    public interface Ground {
        /** What {@link #y} says of a column nobody has loaded. */
        int UNKNOWN = Integer.MIN_VALUE;

        /** The first free block above the ground. */
        int y(int x, int z);

        /** Whether that ground is water or lava. */
        boolean wet(int x, int z);

        /** The highest step up that whoever goes there takes, and whether it is ground to climb where that is more than a block. */
        default int up() {
            return STEEP;
        }

        default boolean bank(int x, int z) {
            return true;
        }

        /** Whether one goes from ground this high to the column at (x, z), which is {@code h} high. */
        default boolean goes(int from, int h, int x, int z) {
            return Math.abs(h - from) <= STEEP && h - from <= up() && (h - from <= 1 || bank(x, z));
        }
    }

    /** A column. */
    public record Spot(int x, int z) {}

    /** Walls this much higher, no farther off than {@link #WIDE}, shut a column in; and a step up of more than {@link #STEEP} is a wall and no slope. */
    static final int DEEP = 10, WIDE = 24;
    public static final int STEEP = 3;
    /** On this many of eight sides. A ravine is open at both its ends. */
    static final int SIDES = 5;
    private static final int[][] WAYS = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};

    /** Whether a column is at the bottom of a hole: sheer walls on most of its sides. A valley, which one can walk out of, is none. */
    public static boolean hole(Ground g, int x, int z) {
        int y = g.y(x, z), shut = 0;
        if (y == Ground.UNKNOWN) return false;
        for (int i = 0; i < WAYS.length && shut < SIDES && shut + WAYS.length - i >= SIDES; i++) if (walled(g, x, y, z, WAYS[i])) shut++;
        return shut >= SIDES;
    }

    private static boolean walled(Ground g, int x, int y, int z, int[] way) {
        int last = y, high = 0;
        boolean sheer = false;
        for (int i = 1; i <= WIDE; i++) {
            int h = g.y(x + way[0] * i, z + way[1] * i);
            if (h == Ground.UNKNOWN) return false;
            sheer |= h - last > STEEP;
            last = h;
            high = h - y >= DEEP ? high + 1 : 0; // a lone trunk is no wall
            if (sheer && high >= 2) return true;
        }
        return false;
    }

    /** Whether a column is on a cliff: more than two of the eight a couple of blocks off are far above or below it. */
    public static boolean cliff(Ground g, int x, int z) {
        int y = g.y(x, z), off = 0;
        for (int[] way : WAYS) {
            int h = g.y(x + way[0] * 2, z + way[1] * 2);
            if (h != Ground.UNKNOWN && Math.abs(h - y) > STEEP) off++;
        }
        return off > 2;
    }

    /** One that could be walked this far off is no roof, and how far behind a rim, such as a parapet, the drop is looked for. */
    static final int ISLAND = 32;
    private static final int RIM = 4;

    /**
     * Whether nobody could walk here from the land around, or back: a roof, or a rock with sheer sides. Its ground, by steps of a block, ends on
     * every side, and on a quarter of its rim or more in a drop. A yard with walls round it ends on every side too, but nowhere in a drop.
     */
    public static boolean perched(Ground g, int x, int z) {
        int wide = 2 * ISLAND + 1, drops = 0, walls = 0;
        if (g.y(x, z) == Ground.UNKNOWN) return false;
        java.util.BitSet seen = new java.util.BitSet(wide * wide);
        java.util.ArrayDeque<int[]> open = new java.util.ArrayDeque<>();
        open.push(new int[]{0, 0, g.y(x, z)});
        seen.set(ISLAND * wide + ISLAND);
        while (!open.isEmpty()) { // the last one found first: over open land that is a straight line out
            int[] at = open.pop();
            for (int i = 0; i < WAYS.length; i += 2) {
                int[] way = WAYS[i];
                int dx = at[0] + way[0], dz = at[1] + way[1], h = g.y(x + dx, z + dz);
                if (h == Ground.UNKNOWN || Math.max(Math.abs(dx), Math.abs(dz)) >= ISLAND) return false;
                if (Math.abs(h - at[2]) > 1) {
                    if (falls(g, x + dx, z + dz, way, at[2])) drops++;
                    else walls++;
                    continue;
                }
                int k = (dx + ISLAND) * wide + dz + ISLAND;
                if (seen.get(k)) continue;
                seen.set(k);
                open.push(new int[]{dx, dz, h});
            }
        }
        return drops * 4 >= drops + walls;
    }

    private static boolean falls(Ground g, int x, int z, int[] way, int y) {
        for (int i = 0; i < RIM; i++) {
            int h = g.y(x + way[0] * i, z + way[1] * i);
            if (h != Ground.UNKNOWN && y - h > STEEP) return true;
        }
        return false;
    }

    /** Whether a drop is close by on more than two sides, as on top of a city's wall. */
    private static boolean narrow(Ground g, int x, int z) {
        int y = g.y(x, z), off = 0;
        for (int[] way : WAYS) {
            int h = g.y(x + way[0] * 3, z + way[1] * 3);
            if (h != Ground.UNKNOWN && y - h > STEEP) off++;
        }
        return off > 2;
    }

    /**
     * Whether one who follows a player can be put down here: dry, on no roof and no wall, and in no hole but one they are in already, at the height
     * {@code level}. A street between high houses is as good as a hole.
     */
    public static boolean street(Ground g, int x, int z, int level) {
        int y = g.y(x, z);
        return y != Ground.UNKNOWN && !g.wet(x, z) && !narrow(g, x, z) && !perched(g, x, z) && (Math.abs(y - level) <= STEEP || !hole(g, x, z));
    }

    /** The nearest such place to (x, z), no farther off than {@code within}. If all there is is between high walls, one of those. */
    public static Optional<Spot> street(Ground g, double x, double z, int within, int level) {
        Spot shut = null;
        for (int r = 0; r <= within; r += 2) for (int i = 0; i < 16; i++) {
            double a = Math.PI * 2 * i / 16;
            Spot s = new Spot((int) Math.floor(x + Math.cos(a) * r), (int) Math.floor(z + Math.sin(a) * r));
            if (street(g, s.x, s.z, level)) return Optional.of(s);
            if (shut == null && street(g, s.x, s.z, g.y(s.x, s.z))) shut = s;
            if (r == 0) break;
        }
        return Optional.ofNullable(shut);
    }

    /** Whether one could walk the straight line from one place to another: no drop, wall or water on it, as far as it is known. */
    public static boolean walkable(Ground g, double x, double z, double tx, double tz) {
        double far = Math.hypot(tx - x, tz - z);
        int last = Ground.UNKNOWN;
        for (double go = 0; go <= far; go++) {
            int cx = (int) Math.floor(x + (tx - x) * go / Math.max(1, far)), cz = (int) Math.floor(z + (tz - z) * go / Math.max(1, far)), h = g.y(cx, cz);
            if (h == Ground.UNKNOWN) return true;
            if (last != Ground.UNKNOWN && !g.goes(last, h, cx, cz) || g.wet(cx, cz)) return false;
            last = h;
        }
        return true;
    }

    /** Ways to run, in turns off the straight one. */
    private static final double[] TURNS = {0, Math.PI / 4, -Math.PI / 4, Math.PI / 2, -Math.PI / 2};

    /** Where one who runs from (x, z) towards (tx, tz) runs instead when a cliff or water is that way: as little aside as will do, and there if every way is bad. */
    public static double[] run(Ground g, double x, double z, double tx, double tz) {
        for (double turn : TURNS) {
            double cos = Math.cos(turn), sin = Math.sin(turn), nx = x + (tx - x) * cos - (tz - z) * sin, nz = z + (tx - x) * sin + (tz - z) * cos;
            if (walkable(g, x, z, nx, nz)) return new double[]{nx, nz};
        }
        return new double[]{tx, tz};
    }

    /** Whether a party can be put down here: known, dry, on no cliff and in no hole. */
    public static boolean firm(Ground g, int x, int z) {
        return g.y(x, z) != Ground.UNKNOWN && !g.wet(x, z) && !cliff(g, x, z) && !hole(g, x, z);
    }

    /** The first firm ground on the straight way to a place, at least {@code from} and at most {@code to} blocks along it. */
    public static Optional<Spot> along(Ground g, double x, double z, double tx, double tz, double from, double to) {
        double far = Math.hypot(tx - x, tz - z);
        for (double go = from; go <= Math.min(to, far); go += 2) {
            Spot s = new Spot((int) Math.floor(x + (tx - x) * go / far), (int) Math.floor(z + (tz - z) * go / far));
            if (firm(g, s.x, s.z)) return Optional.of(s);
        }
        return Optional.empty();
    }

    /** The firm ground nearest to a place, on any side of it. */
    public static Optional<Spot> near(Ground g, double x, double z, int within) {
        for (int r = 0; r <= within; r += 4) for (int i = 0; i < 16; i++) {
            double a = Math.PI * 2 * i / 16;
            Spot s = new Spot((int) Math.floor(x + Math.cos(a) * r), (int) Math.floor(z + Math.sin(a) * r));
            if (firm(g, s.x, s.z)) return Optional.of(s);
            if (r == 0) break;
        }
        return Optional.empty();
    }
}
