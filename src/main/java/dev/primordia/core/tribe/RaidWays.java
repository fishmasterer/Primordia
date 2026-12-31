package dev.primordia.core.tribe;

/** How each kind of rival comes raiding, and what it learns from being beaten at a drum (docs/drum-posts.md, "Rivals who learn"). */
public final class RaidWays {
    private RaidWays() {}

    /** Beaten off at a drum this many times running, a rival's next raid tries another way in. */
    public static final int BEATEN = 2;
    /** Warning before a raid that comes another way, whatever the camp has to see it with, ticks. */
    public static final int WARNING = 60 * 20;
    /** How long a frightened rival's raiders stop when a drum sounds near them, once a raid, ticks. */
    public static final int STOPS = 10 * 20;

    /** How often a raid that could hold a line does: the hungry like to go round it for the food, the proud never do. */
    public static double holds(RivalKind kind) {
        return switch (kind) {
            case HUNGRY -> 0.8;
            case PROUD -> 0;
            default -> 0.5;
        };
    }

    /** How far round the camp this raid comes from the rival's own side, in radians: an eighth to a quarter of a turn either way, or 0. */
    public static double turn(RivalKind kind, int beaten, double roll) {
        if (beaten < BEATEN || kind == RivalKind.PROUD) return 0;
        double r = Math.max(0, Math.min(1, roll)) * 2 - 1;
        return Math.copySign(Math.PI / 4 + Math.abs(r) * Math.PI / 4, r);
    }

    /** Raids beaten off at a drum running, after one that ended so. One that came another way starts the count again. */
    public static int beaten(int before, boolean beatenAtDrum, boolean turned) {
        return beatenAtDrum && !turned ? Math.min(BEATEN, before + 1) : 0;
    }
}
