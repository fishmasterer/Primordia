package dev.primordia.core.companion;

import java.util.List;

/**
 * An apex's lair as a place to fight in: how wide it is, what stands inside it, and how far outside it the fight may go.
 * Spots are counted from the lair's middle. Pure rules; {@code neoforge.progress.Arenas} builds the Overworld ones,
 * {@code neoforge.progress.PlanetArenas} Selke's and Loft's, and {@code neoforge.entity.LairRing} keeps the fight in.
 */
public final class ArenaRules {
    private ArenaRules() {}

    /** Blocks from the middle of a lair to its ring: room for the longest wind-ups and a charge. */
    public static final int RADIUS = 14;
    /** Blocks the ring stands above the floor: too high to hop, low enough to see over from a hill. */
    public static final int RING_HEIGHT = 2;
    /** Blocks past the ring the fight may go. The apex turns back there, and nobody further out can hurt it. */
    public static final int PAST_RING = 6;

    /** Blocks a badlands pillar stands: taller than any apex can step over, so a charge always crashes. */
    public static final int PILLAR_HEIGHT = 4;
    /** Blocks a jungle trunk stands: above an apex's eyes. */
    public static final int TRUNK_HEIGHT = 6;
    /** Blocks an ice ridge stands: enough to stop a stomp's ring, and to shoot over from a wing's height. */
    public static final int RIDGE_HEIGHT = 2;

    /** The low corner of each pillar or trunk, two blocks square: a loose ring of six, wide enough apart to run between. */
    public static final List<int[]> PILLARS = List.of(new int[]{7, 1}, new int[]{2, 7}, new int[]{-7, 5},
            new int[]{-9, -3}, new int[]{-4, -9}, new int[]{5, -7});

    /** Blocks a fallen pillar in the desert lies high: a step up from the sand, onto rock. */
    public static final int FALLEN_HEIGHT = 1;
    /** How long one lies, and how wide. */
    private static final int FALLEN_LONG = 5, FALLEN_WIDE = 2;

    /** The middle, where the apex wakes, is kept clear this far out. */
    public static final int CLEAR = 4;
    /** One floor block in this many carries a tall fern in the jungle. */
    private static final int FERN_EVERY = 6;
    /** An ice ridge runs across each quarter this many blocks out along both axes together, and stops short of the gaps. */
    private static final int RIDGE_OUT = 11, RIDGE_FROM = 4;

    /** Whether a ridge stands here: two blocks thick on the slant, one across each quarter of the floor. */
    public static boolean ridge(int x, int z) {
        int ax = Math.abs(x), az = Math.abs(z), out = ax + az;
        return ax >= RIDGE_FROM && az >= RIDGE_FROM && (out == RIDGE_OUT || out == RIDGE_OUT + 1);
    }

    /** Whether a pillar or trunk stands here. */
    public static boolean pillar(int x, int z) {
        for (int[] p : PILLARS) if (x >= p[0] && x <= p[0] + 1 && z >= p[1] && z <= p[1] + 1) return true;
        return false;
    }

    /** Whether a fallen pillar lies here: one from each of {@link #PILLARS}, every other one across. */
    public static boolean fallen(int x, int z) {
        for (int i = 0; i < PILLARS.size(); i++) {
            int[] p = PILLARS.get(i);
            int dx = x - p[0], dz = z - p[1];
            if (i % 2 == 0 ? dx >= 0 && dx < FALLEN_WIDE && dz >= -1 && dz < FALLEN_LONG - 1 : dz >= 0 && dz < FALLEN_WIDE && dx >= -1 && dx < FALLEN_LONG - 1) return true;
        }
        return false;
    }

    /** Whether a tall fern grows here. */
    public static boolean fern(int x, int z) {
        int scatter = x * 73428767 ^ z * 912931; // no rows
        return x * x + z * z > CLEAR * CLEAR && !pillar(x, z) && Math.floorMod(scatter ^ scatter >>> 13, FERN_EVERY) == 0;
    }

    // ---- Selke's tide pool ----------------------------------------------------------------------------------

    /** Outside this the pool's floor is dry shore; inside it, water to wade in. */
    public static final int SHORE = 9;
    /** The wading water steps down here, so nothing that falls in the deep is shut in, and inside {@link #DEEP} it is {@link #DEEPEST} blocks deep. */
    public static final int STEP = 6, DEEP = 5, DEEPEST = 3;
    /** The middle of the first quarter's sandbar. The others are the same spot turned by quarters. */
    private static final int BAR_X = 6, BAR_Z = 3;

    /** Whether a sandbar stands here: three blocks square, level with the shore, water on all sides. */
    public static boolean sandbar(int x, int z) {
        for (int i = 0; i < 4; i++) {
            if (Math.abs(x - BAR_X) <= 1 && Math.abs(z - BAR_Z) <= 1) return true;
            int turned = -x;
            x = z;
            z = turned;
        }
        return false;
    }

    /** How many blocks of water stand here, 0 on the shore, a sandbar and the plinth in the middle. */
    public static int depth(int x, int z) {
        int d = x * x + z * z;
        if (d == 0 || d > SHORE * SHORE || sandbar(x, z)) return 0;
        return d <= DEEP * DEEP ? DEEPEST : d <= STEP * STEP ? 2 : 1;
    }

    // ---- the home world's reef ---------------------------------------------------------------------------------

    /** How deep the water is inside the ring of coral, blocks: over the head of anyone who stands on its floor. */
    public static final int REEF_DEEP = 4;
    /** The middle of the first quarter's sandbar in the reef: further apart than in Selke's pool, so there is room to swim round one. */
    private static final int REEF_BAR_X = 8, REEF_BAR_Z = 4;
    /** Outside the ring the reef's side falls away by this much for each block out, and no further out than this. */
    public static final int REEF_FALL = 3, REEF_SIDE = 9;
    /** Water this shallow or this deep is no place for one, from the surface to the seabed. */
    public static final int REEF_LEAST = 4, REEF_MOST = 34;

    /** Whether a sandbar of the reef stands here: three blocks square and level with the water, one in each quarter. */
    public static boolean reefBar(int x, int z) {
        for (int i = 0; i < 4; i++) {
            if (Math.abs(x - REEF_BAR_X) <= 1 && Math.abs(z - REEF_BAR_Z) <= 1) return true;
            int turned = -x;
            x = z;
            z = turned;
        }
        return false;
    }

    // ---- the home world's hall underground ----------------------------------------------------------------------

    /** How high the hall is over the middle of its floor, and at its walls, blocks. */
    public static final int HALL_HIGH = 9, HALL_LOW = 6;
    /** From each gap in its wall a way in runs out until it meets a cave, this far at most, and this high; blocks. */
    public static final int WAY_LONG = 24, WAY_HIGH = 4;
    /** The crack across the floor: as wide as this, so nobody as big as an apex falls in, and this deep. */
    public static final int CRACK_WIDE = 2, CRACK_DEEP = 3;
    private static final int CRACK_Z = -6, CRACK_FROM = -6, CRACK_TO = 3;

    /** How many free blocks stand over the floor here. */
    public static int hall(int x, int z) {
        double out = Math.min(1, Math.hypot(x, z) / RADIUS);
        return (int) Math.round(HALL_LOW + (HALL_HIGH - HALL_LOW) * Math.sqrt(1 - out * out));
    }

    /** How deep the crack is here, 0 for solid floor. It steps up at both ends, so whoever fell in walks out. */
    public static int crack(int x, int z) {
        if (z < CRACK_Z || z >= CRACK_Z + CRACK_WIDE || x < CRACK_FROM || x > CRACK_TO) return 0;
        return Math.min(CRACK_DEEP, 1 + Math.min(x - CRACK_FROM, CRACK_TO - x));
    }

    // ---- Loft's sky shelf -----------------------------------------------------------------------------------

    /** An arch's legs stand this high, with one block of lintel on them: too high for a stomp or to see through. */
    public static final int ARCH_LEGS = 3;
    /** The first quarter's arch runs along x from its low corner: a leg two blocks square, four open, and the other leg. */
    private static final int ARCH_X = 2, ARCH_Z = 6, ARCH_LONG = 8, LEG = 2;

    public enum Arch { NONE, LEG, OPENING }

    /** What of an arch is over this spot. One stands in each quarter, the same turned. */
    public static Arch arch(int x, int z) {
        for (int i = 0; i < 4; i++) {
            int along = x - ARCH_X, across = z - ARCH_Z;
            if (along >= 0 && along < ARCH_LONG && across >= 0 && across < LEG) return along < LEG || along >= ARCH_LONG - LEG ? Arch.LEG : Arch.OPENING;
            int turned = -x;
            x = z;
            z = turned;
        }
        return Arch.NONE;
    }

    /**
     * The catch ledge: this many blocks wide and this many below the edge it runs along, wherever the island ends this
     * near the ring. In Loft's gravity a dive throws a light body 9 to 10 blocks, and one 0.6 wide needs the 11th to land on.
     */
    public static final int LEDGE_WIDE = 11, LEDGE_BELOW = 3, LEDGE_WITHIN = 9;
    /** The ledge's outer rim stands this high, over the top of a throw that starts on the ledge. */
    public static final int LEDGE_RIM = 2;

    /** How far below the edge the ledge lies {@code out} blocks from it. Where there is a {@code stair} it goes down a block at a time. */
    public static int ledgeBelow(int out, boolean stair) { return stair ? Math.min(out, LEDGE_BELOW) : LEDGE_BELOW; }

    /** Whether somewhere this far from the middle of a lair with a ring {@code ring} blocks out is outside the fight. */
    public static boolean outside(double dx, double dz, int ring) {
        double edge = ring + PAST_RING;
        return dx * dx + dz * dz > edge * edge;
    }
}
