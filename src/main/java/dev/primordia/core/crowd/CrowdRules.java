package dev.primordia.core.crowd;

/**
 * How much thought a member of a crowd gets, by how near a player is. The approach is that of big crowds elsewhere
 * (Assassin's Creed Unity's few full minds among many simple ones, and the entity activation range of Minecraft
 * servers): everybody is there to be seen, and only what is near enough to notice costs anything.
 */
public final class CrowdRules {
    private CrowdRules() {}

    /** Past this from every player, somebody who stands still is run only one tick in {@link #FAR_EVERY}. Walkers always run. */
    public static final int FAR = 32, FAR_EVERY = 4;
    /** Crowds push each other apart one tick in this many. */
    public static final int PUSH_EVERY = 4;
    /** The most who come into the world in one pass, so a full city doesn't arrive in one long tick. */
    public static final int ARRIVE = 16;
    /** Passes between looks at the ground: doors opened, walls broken, things built. */
    public static final int GRID_TICKS = 1200;
    /** Ways kept for one place at once. */
    public static final int FIELDS = 160;

    public static boolean far(double distanceSq) {
        return distanceSq > (double) FAR * FAR;
    }

    /** Whether a standing member far from every player sits this tick out. */
    public static boolean rests(boolean far, boolean still, long tick, int id) {
        return far && still && Math.floorMod(tick + id, FAR_EVERY) != 0;
    }

    /**
     * Where the {@code n}th of a gathering stands round its middle: a spiral that fills evenly, so ten and eighty both
     * make a ring of listeners instead of a heap. {@code inner} blocks are left clear.
     */
    public static int[] gathered(int n, double inner) {
        double angle = n * 2.399963229728653, far = inner + 1.05 * Math.sqrt(n);
        return new int[] {(int) Math.round(Math.cos(angle) * far), (int) Math.round(Math.sin(angle) * far)};
    }

    /** A steady number from two others, for choices that must come out the same every time. */
    public static int mix(int a, int b) {
        int h = a * 0x9E3779B1 + b * 0x85EBCA77;
        h = (h ^ (h >>> 15)) * 0xC2B2AE3D;
        return (h ^ (h >>> 13)) & 0x7FFFFFFF;
    }
}
