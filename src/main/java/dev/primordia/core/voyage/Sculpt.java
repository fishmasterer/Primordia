package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Shaping a planet's ground from the ship: the Shaper's brush and the River line's channel. Heights here are the y of a
 * column's top block of ground. Pure; the game side is {@code neoforge.voyage.Sculpting}, and the client draws its ghosts from the same rules.
 */
public final class Sculpt {
    private Sculpt() {}

    /** The Shaper's brush, by the pilot's rank. */
    public static final int SMALLEST = 3, LARGEST = 9;
    /** The most columns one player changes in a second, and so in one tick. */
    public static final int COLUMNS_A_SECOND = 200, COLUMNS_A_TICK = COLUMNS_A_SECOND / 20;
    /** Columns changed for each hundredth of a unit of energy. */
    public static final int COLUMNS_A_HUNDREDTH = 10;
    /** Blocks between another team's colony and the nearest ground a ship may shape. */
    public static final int COLONY_CLEAR = 48;
    /** How near somebody else's ground no new water may stand, and no new lava: both run on by themselves. */
    public static final int WATER_CLEAR = 8, LAVA_CLEAR = 12;
    /** A column with no ground, or one that isn't loaded. */
    public static final int NONE = Integer.MIN_VALUE;

    /** How the Shaper works the ground, in the order the scroll wheel goes through them. */
    public enum Mode {
        RAISE, LOWER, LEVEL, SMOOTH;

        /** The mode a client named by number. */
        public static Mode of(int i) {
            return i >= 0 && i < values().length ? values()[i] : RAISE;
        }
    }

    /** Why a column stays as it is, from the reason a player most needs to hear to the least. */
    public enum Refusal { OFF, HOME, CLAIMED, COLONY, STRUCTURE, BUILT, FLOOD, OCCUPIED, HOLLOW }

    /** The height of the ground at a column, or {@link #NONE}. */
    @FunctionalInterface
    public interface Ground {
        int at(int x, int z);
    }

    // ---- the Shaper -------------------------------------------------------------------------------------------

    /** How far the brush reaches at a rank. */
    public static int radius(int rank) {
        return Math.max(SMALLEST, Math.min(LARGEST, rank));
    }

    /** The columns of a disc round the middle, as {dx, dz}, nearest first. */
    public static List<int[]> disc(int radius) {
        List<int[]> out = new ArrayList<>();
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) if (inside(x, z, radius)) out.add(new int[]{x, z});
        out.sort(Comparator.comparingInt(c -> c[0] * c[0] + c[1] * c[1]));
        return out;
    }

    /** The squares of a grid whose middles are within the disc round (x, z), as the lowest corner of each, nearest first. */
    public static List<int[]> cells(int x, int z, int radius, int size) {
        List<int[]> out = new ArrayList<>();
        for (int cx = Math.floorDiv(x - radius, size); cx <= Math.floorDiv(x + radius, size); cx++)
            for (int cz = Math.floorDiv(z - radius, size); cz <= Math.floorDiv(z + radius, size); cz++)
                if (inside(cx * size + size / 2 - x, cz * size + size / 2 - z, radius)) out.add(new int[]{cx * size, cz * size});
        out.sort(Comparator.comparingInt(c -> (c[0] + size / 2 - x) * (c[0] + size / 2 - x) + (c[1] + size / 2 - z) * (c[1] + size / 2 - z)));
        return out;
    }

    private static boolean inside(int dx, int dz, int radius) {
        return dx * dx + dz * dz <= radius * radius + radius;
    }

    /**
     * How one pass over the disc changes one column: up a block, down one, or 0. Raising and lowering work the rim less
     * often than the middle, so they leave a hill or a bowl and not a pillar or a pit.
     *
     * @param dx     from the middle of the disc
     * @param pass   which pass this is, from 0
     * @param level  the height {@link Mode#LEVEL} brings everything to
     * @param ground heights by the same offsets
     */
    public static int change(Mode mode, int dx, int dz, int radius, int pass, int level, Ground ground) {
        int y = ground.at(dx, dz);
        if (y == NONE) return 0;
        return switch (mode) {
            case RAISE -> pass % every(dx, dz, radius) == 0 ? 1 : 0;
            case LOWER -> pass % every(dx, dz, radius) == 0 ? -1 : 0;
            case LEVEL -> Integer.signum(level - y);
            case SMOOTH -> smooth(dx, dz, y, ground);
        };
    }

    private static int every(int dx, int dz, int radius) {
        double d = Math.sqrt(dx * dx + dz * dz) / radius;
        return d <= 0.5 ? 1 : d <= 0.8 ? 2 : 3;
    }

    /** A step towards the mean of the ground around, unless it is within half a block of it already. */
    private static int smooth(int dx, int dz, int y, Ground ground) {
        int sum = 0, n = 0;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            int there = ground.at(dx + x, dz + z);
            if (there == NONE) continue;
            sum += there - y;
            n++;
        }
        return 2 * Math.abs(sum) > n ? Integer.signum(sum) : 0;
    }

    // ---- the River line ---------------------------------------------------------------------------------------

    /** The shortest and longest channel, in blocks, and the deepest cut one may make through a hill. */
    public static final int RIVER_MIN = 4, RIVER_MAX = 64, RIVER_CUT = 12;
    /** Blocks of water in it. */
    public static final int RIVER_DEPTH = 2;

    /** Why a channel can't be dug from its first point to its second. */
    public enum NoRiver { SHORT, LONG, HILL, NO_GROUND }

    /** One column of a channel: water stands from {@code bed + 1} up to {@code water}, with open air above. */
    public record Cut(int x, int z, int bed, int water) {}

    /** A channel, or why there is none. The cuts go from its mouth up to its head. */
    public record River(List<Cut> cuts, boolean spring, Optional<NoRiver> no) {
        private static River none(NoRiver why) {
            return new River(List.of(), false, Optional.of(why));
        }
    }

    /** Blocks from the middle of a channel to its bank, by the pilot's rank. */
    public static int riverHalf(int rank) {
        return rank >= 6 ? 2 : 1;
    }

    /**
     * The channel between two points. If the ground at either end is at the sea or under it, the sea fills it, all at the
     * sea's height. If not, a spring at the higher end does, and its water steps down with the land and never up. Water
     * never stands above the lowest ground beside it, so it stays in its banks.
     *
     * @param sea the y of the top block of the sea, or {@link #NONE} on a world without one
     */
    public static River river(int ax, int az, int bx, int bz, int half, int sea, Ground ground) {
        double length = Math.sqrt((double) (bx - ax) * (bx - ax) + (double) (bz - az) * (bz - az));
        if (length < RIVER_MIN) return River.none(NoRiver.SHORT);
        if (length > RIVER_MAX) return River.none(NoRiver.LONG);
        int steps = Math.max(Math.abs(bx - ax), Math.abs(bz - az));
        List<int[]> path = new ArrayList<>();
        for (int i = 0; i <= steps; i++) {
            int x = ax + (int) Math.round((bx - ax) * i / (double) steps), z = az + (int) Math.round((bz - az) * i / (double) steps);
            int bank = Integer.MAX_VALUE;
            for (int[] c : disc(half + 1)) {
                int y = ground.at(x + c[0], z + c[1]);
                if (y == NONE) return River.none(NoRiver.NO_GROUND);
                bank = Math.min(bank, y);
            }
            path.add(new int[]{x, z, bank});
        }
        boolean fromSea = sea != NONE && Math.min(path.getFirst()[2], path.getLast()[2]) <= sea;
        if (path.getFirst()[2] < path.getLast()[2]) path = path.reversed(); // from the head down
        Map<Long, Cut> cuts = new HashMap<>();
        List<Long> order = new ArrayList<>();
        int water = fromSea ? sea : path.getFirst()[2];
        for (int[] at : path) {
            if (!fromSea) water = Math.min(water, at[2]);
            for (int[] c : disc(half)) {
                int x = at[0] + c[0], z = at[1] + c[1], y = ground.at(x, z);
                if (y - water > RIVER_CUT) return River.none(NoRiver.HILL);
                long key = (long) x << 32 | z & 0xffffffffL;
                Cut had = cuts.get(key);
                if (had == null) order.add(key);
                // Where the ground is lower than the bed already, under the sea, it stays as it is.
                if (had == null || water < had.water) cuts.put(key, new Cut(x, z, Math.min(y, water - RIVER_DEPTH), water));
            }
        }
        return new River(order.reversed().stream().map(cuts::get).toList(), !fromSea, Optional.empty());
    }

    // ---- what it costs ----------------------------------------------------------------------------------------

    /** Hundredths of a unit of energy for changing {@code columns} more after {@code before}: every tenth column costs one, the first of each ten. */
    public static int energy(int before, int columns) {
        return units(before + columns) - units(before);
    }

    private static int units(int columns) {
        return (columns + COLUMNS_A_HUNDREDTH - 1) / COLUMNS_A_HUNDREDTH;
    }

    /**
     * What one player has changed lately, over every ship and tool, so the limit is the player's. Work that comes in lumps
     * may run over a tick's share, and the ticks after pay for it.
     */
    public static final class Allowance {
        private long tick = Long.MIN_VALUE;
        private int used;

        /** How many columns are left at this tick. */
        public int left(long now) {
            if (now != tick) {
                used = (int) Math.max(0, used - COLUMNS_A_TICK * Math.max(0, Math.min(1000, tick == Long.MIN_VALUE ? 1000 : now - tick)));
                tick = now;
            }
            return COLUMNS_A_TICK - used;
        }

        public void spend(int columns) {
            used += columns;
        }
    }
}
