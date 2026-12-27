package dev.primordia.core.dwell;

import dev.primordia.core.civ.rival.CoastRules;

import java.util.Arrays;
import java.util.OptionalInt;

/**
 * Where a camp or a city could stand on the sea's bed or inside the rock, judged by the world's noise before any of it
 * is loaded, as {@link dev.primordia.core.civ.rival.DryLand} judges dry land. Each answers with the height of the floor
 * it would stand on. A city's numbers are first guesses: none has been built yet.
 */
public final class DwellSites {
    private DwellSites() {}

    /**
     * What a place needs.
     *
     * @param half  blocks from its middle to its edge
     * @param room  blocks its buildings and the way over them take up; a landmark may stand higher where there is more
     * @param steep how far the seabed may rise and fall across it
     * @param caves how many of the places looked at in the rock must be open cave already, so that there is a way to it
     */
    public record Need(int half, int room, int steep, int caves) {
        /** A tribe's camp, as wide as one on land and as high as its great shell or its hall. */
        public static final Need CAMP = new Need(18, 12, 10, 3);

        /** A city, {@code half} out from its middle when full grown. */
        public static Need city(int half) { return new Need(half, 16, 14, 0); }
    }

    /** The world's rock by its noise. Lava and water in caves count as open. */
    public interface Rock {
        boolean solid(int x, int y, int z);
    }

    /** Columns looked at along each side of a place: on the seabed each is ground to build on, over a hollow only its roof. Reading one from noise is slow. */
    private static final int COLUMNS = 5, ROOF_COLUMNS = 3;
    /** Water left between a place's highest point and the surface, so boats pass over it. */
    public static final int OVER = 4;
    /** Deeper than this it is dark and far to swim to. */
    public static final int DEEPEST = 48;
    /** Rock left between a place's roof and the ground, or the bed of the water, above it. */
    public static final int ROOF = 8;
    /** Heights tried for a place in the rock, this far apart. */
    public static final int LEVELS = 8;

    /**
     * The floor of a place on the seabed round {@code x, z}: under open water deep enough for it everywhere, on ground
     * that isn't too steep. Empty if it doesn't fit.
     */
    public static OptionalInt seabed(CoastRules.Land land, int x, int z, Need need) {
        int sea = land.seaLevel();
        if (!land.sea(x, z) || !deep(land.ground(x, z), sea, need)) return OptionalInt.empty(); // most places by far, and the biome is quick to read
        int[] beds = new int[COLUMNS * COLUMNS];
        for (int i = 0; i < beds.length; i++) {
            beds[i] = land.ground(x + along(i % COLUMNS, COLUMNS, need.half()), z + along(i / COLUMNS, COLUMNS, need.half()));
            if (!deep(beds[i], sea, need)) return OptionalInt.empty();
        }
        Arrays.sort(beds);
        return beds[beds.length - 1] - beds[0] > need.steep() ? OptionalInt.empty() : OptionalInt.of(beds[beds.length / 2]);
    }

    private static boolean deep(int bed, int sea, Need need) {
        return sea - bed >= need.room() + OVER && sea - bed <= DEEPEST;
    }

    /**
     * The floor of a place in the rock round {@code x, z}, between {@code lowest} and the ground: the height with the
     * most open cave to stand in, the highest of equals. The rest is to be dug out, so a place with no cave fits too.
     * Empty where the ground is too low over it, or there is less cave than it needs.
     */
    public static OptionalInt inRock(CoastRules.Land land, Rock rock, int x, int z, int lowest, Need need) {
        int highest = Integer.MAX_VALUE;
        for (int i = 0; i < ROOF_COLUMNS * ROOF_COLUMNS; i++) {
            highest = Math.min(highest, land.ground(x + along(i % ROOF_COLUMNS, ROOF_COLUMNS, need.half()), z + along(i / ROOF_COLUMNS, ROOF_COLUMNS, need.half())) - ROOF - need.room());
            if (highest < lowest) return OptionalInt.empty();
        }
        int best = highest, most = -1;
        for (int y = highest; y >= lowest; y -= LEVELS) {
            int open = open(rock, x, y, z, need);
            if (open > most) {
                most = open;
                best = y;
            }
        }
        return most < need.caves() ? OptionalInt.empty() : OptionalInt.of(best);
    }

    /** How many of the places looked at in a hollow with its floor at {@code y} are open already. */
    static int open(Rock rock, int x, int y, int z, Need need) {
        int open = 0;
        for (int i = 0; i < COLUMNS * COLUMNS; i += 2) for (int up = 2; up < need.room(); up += 6)
            if (!rock.solid(x + along(i % COLUMNS, COLUMNS, need.half()), y + up, z + along(i / COLUMNS, COLUMNS, need.half()))) open++;
        return open;
    }

    private static int along(int i, int columns, int half) {
        return half * (2 * i - columns + 1) / (columns - 1);
    }
}
