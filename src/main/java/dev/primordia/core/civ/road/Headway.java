package dev.primordia.core.civ.road;

/**
 * Whether somebody on their way gets anywhere. Standing still is not the only way to be stuck: one at the bottom of a ravine walks to
 * and fro below the way out, and goes back there when pushed (0.42.0 playtest). Asked at every look, twice a second. Pure.
 */
public final class Headway {
    /** Looks without a step before it is stuck, looks without getting nearer, and the same for one that ranges far, who may be on a long way round. */
    static final int STILL = 12, NO_NEARER = 60, ROUND = 240;
    /** This much nearer is headway. */
    private static final double NEARER = 3;
    /** A goal that has moved this far is another goal, and one this far from where it last got nearer ranges far. */
    private static final double MOVED = 16;

    private double lastX, lastZ, markX, markZ, goalX, goalZ, best = Double.MAX_VALUE;
    private int still, idle;

    /** One look at somebody at (x, z) who wants to get to (tx, tz). Returns for how many looks they have been stuck, 0 if they aren't. */
    public int look(double x, double z, double tx, double tz) {
        still = Math.hypot(x - lastX, z - lastZ) < 0.5 ? still + 1 : 0;
        lastX = x;
        lastZ = z;
        double far = Math.hypot(tx - x, tz - z);
        if (far <= best - NEARER || Math.hypot(tx - goalX, tz - goalZ) > MOVED) {
            best = far;
            markX = x;
            markZ = z;
            goalX = tx;
            goalZ = tz;
            idle = 0;
        } else idle++;
        int most = Math.hypot(x - markX, z - markZ) > MOVED ? ROUND : NO_NEARER;
        return Math.max(0, Math.max(still - STILL, idle - most) + 1);
    }

    /** It is there, waits, or has been helped along. */
    public void reset() {
        best = Double.MAX_VALUE;
        still = idle = 0;
    }
}
