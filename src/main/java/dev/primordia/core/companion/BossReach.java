package dev.primordia.core.companion;

import dev.primordia.core.companion.MoveRules.Kind;

/**
 * What a wild alpha, giant or apex does about a fighter it has no way to, and about being led off or left to the
 * world to kill. Its hide closes to someone it can't get at, a quake throws them off a narrow perch, and an alpha goes
 * back to its herd. Pure rules; {@code neoforge.entity.ClosedHide}, {@code BossBrain} and {@code AlphaLeash} apply them.
 */
public final class BossReach {
    private BossReach() {}

    /** It looks for a way to each fighter this often (twice a second). */
    public static final int LOOK_TICKS = 10;
    /** With no way to a fighter for this long (3 s), that fighter can't hurt it. */
    public static final int CLOSE_TICKS = 60;
    /** Checks without getting any nearer its target (6 s, {@link BossStuck}) that count as no way, whatever a search says. */
    public static final int NO_WAY_CHECKS = 12;
    /** Someone flying this close, the height of its leap, counts as in reach. */
    public static final double FLIER_REACH = BossStuck.LEAP_UP;
    /** In the air over ground this close below is a jump, not flight. */
    public static final double JUMP = 2;

    /** A quake shakes anyone this near off a column no wider than this, if it is at least this tall. */
    public static final double QUAKE_RANGE = 12;
    public static final int COLUMN_WIDTH = 2, COLUMN_HEIGHT = 2;

    /** The share of fire and lava it feels. */
    public static final double FIRE_SHARE = 0.25;

    /** An alpha goes no further from its herd than this, and is back once it is this near. */
    public static final double LEASH = 32, LEASH_BACK = 8;
    /** A walk back that takes longer than this (30 s) ends with it put there. */
    public static final int LEASH_WALK_TICKS = 600;

    /** Whether its hide is closed to a fighter it has had no way to for this long. */
    public static boolean closed(long ticksWithoutWay) { return ticksWithoutWay >= CLOSE_TICKS; }

    /** Whether a flier is in reach, {@code gap} blocks from its body. */
    public static boolean reachesFlier(double gap) { return gap <= FLIER_REACH; }

    /** Giants, and apexes with legs that can stomp, can shake the ground. */
    public static boolean quakes(boolean giant, boolean apex, boolean stoutLegs) { return giant || apex && stoutLegs; }

    /** Whether there is something solid at an offset from the block someone stands on. */
    public interface Solid {
        boolean at(int x, int y, int z);
    }

    /** Whether the block someone stands on is the top of a narrow column. */
    public static boolean column(Solid s) {
        for (int down = 0; down < COLUMN_HEIGHT; down++)
            if (width(s, down, 1, 0) > COLUMN_WIDTH || width(s, down, 0, 1) > COLUMN_WIDTH) return false;
        return true;
    }

    /** How many solid blocks in a row there are through the middle, up to one more than a column may have. */
    private static int width(Solid s, int down, int dx, int dz) {
        int n = 1;
        for (int side = -1; side <= 1; side += 2)
            for (int i = 1; i <= COLUMN_WIDTH && s.at(dx * side * i, -down, dz * side * i); i++) n++;
        return n;
    }

    /** Whether an alpha has been led too far from its herd. */
    public static boolean tooFar(double fromHerd) { return fromHerd > LEASH; }

    /** Whether a move is a stomp of some kind: a giant's head stays down after either. */
    static boolean stomps(Kind k) { return k == Kind.STOMP || k == Kind.QUAKE; }
}
