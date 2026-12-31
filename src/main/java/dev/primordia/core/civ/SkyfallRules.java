package dev.primordia.core.civ;

/**
 * Skyfall (unity-spire-design.md, decisions 6 and 7): after the last banner is raised, a star falls near the Unity
 * Spire at the next nightfall, once a member of the town is near, and leaves a shallow crater with the Star Core.
 */
public final class SkyfallRules {
    private SkyfallRules() {}

    /** Where the star may land: this far from the Spire, on open ground. */
    public static final int MIN = 48, MAX = 96;
    /** If no open ground is found, it lands at the edge of the town's own city, this far out. */
    public static final int FALLBACK_MIN = 16, FALLBACK_MAX = 40;
    /** The crater's radius and depth at its centre. */
    public static final int RADIUS = 6, DEPTH = 3;
    /** A town member must be this close to the Spire for the star to fall. */
    public static final int NEAR = 128;
    /** Raised at night, the star still waits this long (20 seconds), so the leader can step out to watch. */
    public static final int DELAY_TICKS = 400;
    /** The streak across the sky lasts this long. */
    public static final int FALL_TICKS = 60;
    /** Before that it crosses the whole sky, and its sound a second before it. */
    public static final int CROSS_TICKS = 80;
    /** Before that the town comes out to look up, and its lamps burn low. */
    public static final int WAIT_TICKS = 600;
    /** How low: this share of a lamp's light is gone. */
    public static final double DIM = 0.5;
    /** Ticks between two groups that come out. */
    public static final int GROUP_TICKS = 40;
    /** Mobs this close to the landing are knocked back. Nobody is hurt. */
    public static final int SHOCK = 8;

    /** Night by the day clock: from dusk (13000) to dawn (23000). */
    public static boolean night(long dayTime) {
        long t = Math.floorMod(dayTime, 24000L);
        return t >= 13000 && t < 23000;
    }

    /** Whether the star falls now. */
    public static boolean falls(boolean night, boolean memberNear, long gameTime, long notBefore) {
        return night && memberNear && gameTime >= notBefore;
    }

    /** How deep the crater is at an offset from its centre: a bowl, 0 at the rim, -1 outside. */
    public static int depth(int dx, int dz) {
        double d = Math.sqrt(dx * dx + dz * dz);
        if (d > RADIUS) return -1;
        double f = d / RADIUS;
        return (int) Math.round(DEPTH * (1 - f * f));
    }
}
