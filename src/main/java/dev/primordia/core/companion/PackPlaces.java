package dev.primordia.core.companion;

import dev.primordia.core.companion.Might.Word;

/**
 * Where each pack creature stands in a fight with an alpha, a giant or an apex, by the fighting word on its card. Against
 * anything smaller the pack fights as it always did. Pure rules; {@code PlaceGoal} walks them there.
 */
public final class PackPlaces {
    private PackPlaces() {}

    public enum Place {
        /** Bruiser: in front of the boss, between it and the owner. */
        FRONT,
        /** Striker (and Swimmer): at its side or rear, as {@link PackTactics#goesRound} has it. */
        FLANK,
        /** Runner: circles, and darts in while the boss is open. */
        CIRCLE,
        /** Flier: well behind it, and glides in while the boss is open. */
        BEHIND,
        /** Shooter: keeps its own distance ({@code ShooterGoal}), to one side of a Bruiser's back. */
        RANGE,
        /** Healer: far out, and out of the boss's sight if it can be. */
        FAR
    }

    /** A Runner circles this far from the boss's edge, and a Flier waits this far behind it, blocks. */
    public static final double CIRCLE_MIN = 4, CIRCLE_MAX = 6, BEHIND = 5;
    /** A Healer stands this far from the boss's middle. */
    public static final double FAR = 10;
    /** Someone hurt who is this far from the boss's middle is one a Healer goes to, and it stands this near them, blocks. */
    public static final double PATIENT_FROM = 6, PATIENT_NEAR = 4;
    /** A Bruiser this many degrees or fewer off the line from the boss to the owner is in place, and one that has come within the second stays. */
    public static final double FRONT_OFF = 45, FRONT_IN = 20;
    /** Once it goes in at an open boss it has this long to bite, unless the boss winds up first. */
    public static final int DART_TICKS = 40;
    /** How far round a Runner heads at a time, degrees. */
    public static final double CIRCLE_STEP = 40;
    /** A Shooter stands this far round from the Bruiser as seen from the boss, so it is behind it with a clear line; beyond the second it moves. */
    public static final double SHOOTER_OFF = 30, SHOOTER_MAX = 60;

    public static Place of(Word word, boolean healer) {
        if (healer) return Place.FAR;
        return switch (word) {
            case BRUISER -> Place.FRONT;
            case STRIKER, SWIMMER -> Place.FLANK;
            case RUNNER -> Place.CIRCLE;
            case FLIER -> Place.BEHIND;
            case SHOOTER -> Place.RANGE;
        };
    }

    /** Whether it leaves its place to bite: these two wait for the boss to be open. */
    public static boolean waitsForOpening(Place p) { return p == Place.CIRCLE || p == Place.BEHIND; }

    /** Degrees between two directions from the boss, 0 to 180. */
    public static double apart(double ax, double az, double bx, double bz) {
        return Math.abs(MoveRules.wrap(MoveRules.yawToward(ax, az) - MoveRules.yawToward(bx, bz)));
    }

    private static double[] on(double yawDeg, double distance) {
        double a = Math.toRadians(yawDeg);
        return new double[] {-Math.sin(a) * distance, Math.cos(a) * distance};
    }

    /** In front: on the line from the boss to the owner, {@code gap} from its middle. Relative to the boss, as all of these. */
    public static double[] front(double ownerX, double ownerZ, double gap) {
        return on(MoveRules.yawToward(ownerX, ownerZ), gap);
    }

    public static double[] behind(double bossYaw, double distance) { return on(bossYaw + 180, distance); }

    /** The next spot on a circle, from where it stands now; {@code left} is the way round. */
    public static double[] circle(double dx, double dz, double distance, boolean left) {
        return on(MoveRules.yawToward(dx, dz) + (left ? -CIRCLE_STEP : CIRCLE_STEP), distance);
    }

    /** Where a Shooter stands for a Bruiser at {@code (bx, bz)}, on the side of it that it is already nearer; null if it is well placed. */
    public static double[] shooter(double dx, double dz, double bx, double bz, double distance) {
        double off = MoveRules.wrap(MoveRules.yawToward(dx, dz) - MoveRules.yawToward(bx, bz));
        if (Math.abs(off) <= SHOOTER_MAX) return null;
        return on(MoveRules.yawToward(bx, bz) + (off < 0 ? -SHOOTER_OFF : SHOOTER_OFF), distance);
    }
}
