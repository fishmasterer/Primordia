package dev.primordia.core.crown;

/** The numbers of a challenge in an apex's arena (docs/crowns.md). Spots are in blocks, times in ticks unless they say so. */
public final class ArenaRules {
    private ArenaRules() {}

    /** The height feet stand at on an arena's floor. */
    public static final int FLOOR = 64;
    /** How far apart arenas lie in their world, middle to middle. */
    public static final int APART = 2048;
    /** How long the empty arena world stays open. */
    public static final int GRACE = 600;
    /** How many challenges a server runs at once, unless its settings say otherwise. */
    public static final int USUAL = 4, MOST = 16;
    /** How long an arena may take to make before it is given up, in milliseconds: it is made on other threads, which don't keep to ticks. */
    public static final long PATIENCE = 120_000;
    /** How long someone in mid-air gets to land before they are brought all the same. */
    public static final int LANDING = 60;
    /** From arriving until the fight begins. Nobody is hurt before it. */
    public static final int READY = 60;
    /** How long a challenge may last. */
    public static final int LIMIT = 15 * 60 * 20;
    /** How long someone may stay past the edge before they have left. */
    public static final int OUTSIDE = 600;
    /** How long everyone may look round once it is over. */
    public static final int AFTER = 200;
    /** How long someone who lost waits before they may challenge again. */
    public static final int REST = 2 * 60 * 20;
    /** How near its owner a companion must be to come along. */
    public static final double PACK_NEAR = 32;
    /** The health a companion that fell comes home with, as a share of its own. */
    public static final float FELL = 0.25f;

    /** The most of an apex's health that an arena's own things take off it in one challenge, for the whole group together. */
    public static final double THINGS_CAP = 0.3;

    /** How many companions each player may bring, by how many players come. */
    public static int pack(int players) {
        return players <= 1 ? 3 : players == 2 ? 2 : 1;
    }

    /** Which arena of the row a block belongs to; -1 for none. */
    public static int slot(int blockX, int blockZ) {
        int slot = Math.floorDiv(blockX + APART / 2, APART);
        return slot < 0 || blockZ < -APART / 2 || blockZ >= APART / 2 ? -1 : slot;
    }

    /** The middle of an arena, along x. Along z it is 0. */
    public static int middle(int slot) {
        return slot * APART;
    }

    /** What is left of a blow by one of the arena's things, when they have already done {@code done} to an apex with {@code health} in all. */
    public static double things(double blow, double done, double health) {
        return Math.max(0, Math.min(blow, health * THINGS_CAP - done));
    }
}
