package dev.primordia.core.voyage;

/**
 * What a planet's water gauge does to the planet ({@link Climate}): how often it rains, how dry its grass looks, when a
 * colony on the shore floods, and how high the sea stands in land that is made from now on. Nothing here moves a block
 * that is there already: the coast somebody has seen stays, and the coast nobody has seen yet follows the gauge. Pure.
 */
public final class WaterRules {
    private WaterRules() {}

    // ---- rain -------------------------------------------------------------------------------------------------

    /** Above this it rains often, and under {@link #NO_RAIN} never. Between them a planet has the weather it would have had. */
    public static final int RAINS = 70, NO_RAIN = 25;
    /** Too little air to hold a cloud. */
    private static final int CLOUDLESS = 20;
    /** How long it stays wet or dry at a time, in ticks. */
    public static final int SPELL = 4000;

    /**
     * Whether it rains on a story planet now. A generated one has storms of its own ({@code PlanetWeather}).
     *
     * @param world whether it rains by the world's own weather
     * @param seed  the planet's
     * @param time  the world's clock, in ticks
     */
    public static boolean raining(Climate c, boolean world, long seed, long time) {
        if (c.water() < NO_RAIN || c.air() < CLOUDLESS) return false;
        if (c.water() <= RAINS) return world;
        return world || Math.floorMod(SpiceRules.mix(seed + Math.floorDiv(time, SPELL)), 100L) < often(c.water());
    }

    /** How often it rains on a planet over {@link #RAINS}, out of 100: half the time, and up to four parts in five. */
    public static int often(int water) {
        return 50 + (water - RAINS);
    }

    // ---- looks ------------------------------------------------------------------------------------------------

    /** How far grass and leaves have dried, 0 to 1. */
    public static double dry(int water) {
        return Math.max(0, Math.min(0.75, (40 - water) / 40.0));
    }

    private static final int BLUE = 0x2F6FC4, CLOUD = 0xE4EEF6, DUST = 0xC9A46A;

    /** A planet's {land, sea} from far away, as its water has changed them: bluer and cloudier, or dustier. */
    public static int[] fromAfar(int land, int sea, int water, int waterStart) {
        double by = Math.max(-1, Math.min(1, (water - waterStart) / 50.0));
        if (by >= 0) return new int[]{mix(land, CLOUD, by * 0.35), mix(sea, BLUE, by * 0.8)};
        return new int[]{mix(land, DUST, -by * 0.5), mix(sea, DUST, -by * 0.7)};
    }

    /** Colour a on its way to b, 0 to 1. */
    public static int mix(int a, int b, double k) {
        int out = 0;
        for (int s = 16; s >= 0; s -= 8) out |= (int) Math.round((a >> s & 255) * (1 - k) + (b >> s & 255) * k) << s;
        return out;
    }

    // ---- floods -----------------------------------------------------------------------------------------------

    /** Above this, colonies on the shore are flooded. */
    public static final int FLOOD = 85;
    /** How far above the sea a colony's heart may stand and still flood. */
    public static final int SHORE = 3;

    /** @param sea the y of the sea's surface by the colony, or null where there is none */
    public static boolean floods(int water, int coreY, Integer sea) {
        return sea != null && water > FLOOD && Math.abs(coreY - sea) <= SHORE;
    }

    /** What a flooded colony makes: a quarter less. */
    public static int flooded(int made) {
        return made - (int) Math.round(made / 4.0);
    }

    // ---- the sea in new land ----------------------------------------------------------------------------------

    /** The most the sea may stand above or below where the planet was made with it, and how much water a block takes. */
    public static final int MOST = 6, PER_BLOCK = 8;
    /** How many columns of a new chunk keep the sea of a lower neighbour: water runs seven blocks, so it never reaches the old land. */
    public static final int LIP = 8;
    /** How far off older land still bears on a new chunk, in chunks. */
    public static final int NEAR = 2 * MOST;

    /**
     * How far the sea has moved from where the planet was made with it. A planet nobody has touched has the coast it
     * was designed with, however wet or dry it is by nature.
     */
    public static int shift(int water, int waterStart) {
        return Math.max(-MOST, Math.min(MOST, blocks(water) - blocks(waterStart)));
    }

    private static int blocks(int water) {
        return (water - Climate.BEST) / PER_BLOCK;
    }

    /** What is known of the chunks round a new one. */
    public interface Around {
        int UNMADE = Integer.MIN_VALUE;

        /** The shift of the chunk this many chunks away, or {@link #UNMADE}. */
        int at(int dx, int dz);
    }

    /**
     * The shift a new chunk gets: what the gauge asks for, but never more than a block a chunk away from land that is
     * there already, so the sea comes up to an old coast in steps and not in a wall.
     */
    public static int settle(int want, Around around) {
        int low = -MOST, high = MOST;
        for (int dx = -NEAR; dx <= NEAR; dx++) for (int dz = -NEAR; dz <= NEAR; dz++) {
            int there = dx == 0 && dz == 0 ? Around.UNMADE : around.at(dx, dz);
            if (there == Around.UNMADE) continue;
            int far = Math.max(Math.abs(dx), Math.abs(dz));
            low = Math.max(low, there - far);
            high = Math.min(high, there + far);
        }
        // Between two old coasts too far apart to join in steps, the lower wins: that can't flood either.
        return Math.min(high, Math.max(low, want));
    }

    /** The eight neighbours of a chunk, as {dx, dz}: bit i of a lip is number i. */
    static final int[][] SIDES = {{-1, -1}, {0, -1}, {1, -1}, {-1, 0}, {1, 0}, {-1, 1}, {0, 1}, {1, 1}};

    /** Which neighbours stood lower than a chunk when it was made. By {@link #settle} each is one block lower. */
    public static int lips(int shift, Around around) {
        int out = 0;
        for (int i = 0; i < SIDES.length; i++) {
            int there = around.at(SIDES[i][0], SIDES[i][1]);
            if (there != Around.UNMADE && there < shift) out |= 1 << i;
        }
        return out;
    }

    /** Whether a column (0 to 15 each way) lies along one of a chunk's lips, where the sea stands one block lower. */
    public static boolean onLip(int lips, int x, int z) {
        if (lips == 0) return false;
        for (int i = 0; i < SIDES.length; i++) {
            if ((lips & 1 << i) == 0) continue;
            int dx = SIDES[i][0], dz = SIDES[i][1];
            boolean across = dx == 0 || (dx < 0 ? x < LIP : x >= 16 - LIP), along = dz == 0 || (dz < 0 ? z < LIP : z >= 16 - LIP);
            if (across && along) return true;
        }
        return false;
    }
}
