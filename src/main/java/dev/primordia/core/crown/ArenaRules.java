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

    // ---- who may come, and who has done it ----------------------------------------------------------------------------

    /** With less of their health than this, nobody goes in. */
    public static final double TOO_HURT = 0.3;
    /** How long everyone stays after a win, to look round and to take what the apex leaves. */
    public static final int WON = 600;
    /** The most of a player's whole health that one blow takes in an arena: nothing there kills somebody who is unhurt. */
    public static final float ONE_BLOW = 0.85f;
    /** How often a player can be got up again in one challenge. The next time they fall, they are out of it. */
    public static final int REVIVES = 1;
    /** The same for each companion: fed back up once, and out of the fight the next time it falls. */
    public static final int PACK_REVIVES = 1;
    /** What beating an apex again pays, once a day for each land. */
    public static final int AGAIN_DNA = 20;
    /** Whoever did this much of an even share of the harm, themselves or through their pack, has beaten it too. */
    public static final double SHARE = 0.25;

    private static final double[] HEALTH = {1, 1.55, 1.7, 2.2};

    /** An apex's health for so many players, by what it has for one. It hits no harder for more. */
    public static double health(int players) {
        return HEALTH[Math.max(1, Math.min(HEALTH.length, players)) - 1];
    }

    /** Whether a player's part in beating it counts: {@code did} of {@code all} the harm done by a group of so many. */
    public static boolean shared(double did, double all, int players) {
        return did > 0 && did >= SHARE * all / Math.max(1, players);
    }
}
