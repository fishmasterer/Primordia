package dev.primordia.core.anim;

import dev.primordia.core.anim.FightPose.Ch;

/**
 * How a body uses what it holds, and reaches for the block it works on (docs/holding.md): a pose laid over the walk by {@link RigAnimator}.
 * A body without arms does it with its head, its neck and its whole weight. The blow itself, the arms going out and the jaws shutting, is
 * {@link BodyMesher#armAngles}'s; this is what tells a pickaxe from a shovel.
 */
public final class HandMoves {
    private HandMoves() {}

    /** What is done for as long as the key is held. */
    public enum Use { NONE, DRINK, BOW, CROSSBOW, SHIELD, THROW, LOOK }

    /** What a swing of the hand is for. */
    public enum Swing { NONE, HAND, PICK, AXE, SHOVEL, BLADE, PLACE }

    /**
     * @param drawn how far a bow or a crossbow is drawn, or a throw wound up, 0 to 1
     * @param ticks how long it has been going on
     * @param pitch how far down it looks, degrees
     * @param arms  whether it has any
     * @param other whether it is the other hand's
     */
    public static FightPose use(Use u, double drawn, double ticks, double pitch, boolean arms, boolean other) {
        double k = Math.max(0, Math.min(1, drawn)), side = other ? 1 : -1 /* a sway is towards the left hand */, up = arms ? -Math.toRadians(pitch) * 0.8 : 0;
        return switch (u) {
            case NONE -> FightPose.NONE;
            case DRINK -> {
                double gulp = 0.05 * Math.sin(ticks * Math.PI / 2);
                yield arms ? FightPose.of(Ch.LEAN, 0.06, Ch.HEAD, -0.4 + gulp, Ch.ARMS, 0.65, Ch.SWAY, 0.65 * side, Ch.ELBOW, 0.75, Ch.JAW, 0.15)
                        : FightPose.of(Ch.LEAN, 0.12, Ch.HEAD, -0.6 + gulp, Ch.JAW, 0.2 + gulp);
            }
            case BOW, CROSSBOW -> arms ? FightPose.of(Ch.LEAN, 0.05, Ch.TWIST, -0.12 * k * side, Ch.ARMS, 0.5 + up, Ch.SWAY, (0.5 + 0.2 * k) * side, Ch.ELBOW, -0.4, Ch.AIM, 1, Ch.SINK, 0.06)
                    : FightPose.of(Ch.LEAN, 0.06 * k, Ch.REACH, -0.1 * k, Ch.SINK, 0.1 * k, Ch.HEAD, -0.08 * k, Ch.AIM, 1);
            // Without arms the shield hangs at the left flank, and that side is turned to the blow.
            case SHIELD -> arms ? FightPose.of(Ch.SINK, 0.16, Ch.LEAN, -0.05, Ch.ARMS, 0.35, Ch.SWAY, 0.4 * side, Ch.ELBOW, 0.35, Ch.AIM, 1)
                    : FightPose.of(Ch.SINK, 0.18, Ch.SPIN, 68, Ch.AIM, 1);
            case THROW -> arms ? FightPose.of(Ch.LEAN, 0.12 * k, Ch.TWIST, 0.2 * k * side, Ch.ARMS, 0.7 + up, Ch.SWAY, 1.1 * k * side, Ch.ELBOW, 0.5 * k, Ch.TOOL, 0.9 + Math.toRadians(pitch) * 0.5)
                    : FightPose.of(Ch.LEAN, 0.12 * k, Ch.REACH, -0.16 * k, Ch.YAW, -0.5 * k, Ch.SINK, 0.1 * k);
            case LOOK -> arms ? FightPose.of(Ch.HEAD, -0.05, Ch.ARMS, 0.65 + up, Ch.SWAY, 0.65 * side, Ch.ELBOW, 0.7)
                    : FightPose.of(Ch.HEAD, -0.12, Ch.LEAN, 0.05);
        };
    }

    /**
     * One swing.
     *
     * @param t     how far through it, 0 to 1
     * @param pitch how far down it looks at what it swings at, degrees
     * @param odd   every other swing: bare hands take turns
     */
    public static FightPose swing(Swing s, double t, double pitch, boolean arms, boolean odd) {
        if (s == Swing.NONE) return FightPose.NONE;
        double lift = t < 0.4 ? Math.sin(Math.PI * t / 0.4) : 0, fall = t > 0.25 ? Math.sin(Math.PI * (t - 0.25) / 0.75) : 0, p = Math.max(-1, Math.min(1, pitch / 90));
        double down = Math.max(0, p), up = Math.max(0, -p);
        // To what is at its feet it bends, and to what is over it it rears.
        FightPose aim = FightPose.of(Ch.LEAN, 0.24 * up - 0.3 * down, Ch.SINK, 0.32 * down, Ch.REACH, 0.06 * down, Ch.ARMS, arms ? 0.8 * up - 0.45 * down : 0,
                Ch.ELBOW, arms ? -0.4 * down : 0, Ch.TAIL, 0.35 * down);
        FightPose own = switch (s) {
            case PICK -> FightPose.of(Ch.LEAN, 0.08 * lift - 0.08 * fall, Ch.ARMS, 0.7 * lift - 0.2 * fall, Ch.TOOL, -0.5 * lift + 1.25 * fall);
            case AXE -> FightPose.of(Ch.TWIST, 0.28 * lift - 0.22 * fall, Ch.SWAY, -0.7 * lift, Ch.TOOL, -0.3 * lift + 1.3 * fall, Ch.YAW, 0.25 * lift);
            case SHOVEL -> FightPose.of(Ch.LEAN, -0.12 * fall, Ch.SINK, 0.1 * fall, Ch.REACH, 0.1 * fall, Ch.ARMS, -0.35, Ch.TOOL, 1.3 + 0.7 * down + 0.3 * fall - 0.4 * lift);
            case BLADE -> FightPose.of(Ch.TWIST, 0.2 * lift - 0.16 * fall, Ch.SWAY, -0.5 * lift, Ch.TOOL, -0.35 * lift + 1.15 * fall);
            case HAND -> arms ? FightPose.of(Ch.SWAY, (odd ? 0.65 : -0.65) * fall, Ch.TWIST, (odd ? -0.12 : 0.12) * fall) : FightPose.of(Ch.REACH, 0.08 * fall, Ch.YAW, (odd ? 0.18 : -0.18) * fall);
            default -> FightPose.of(Ch.REACH, 0.1 * fall, Ch.LEAN, -0.05 * fall);
        };
        return aim.plus(own, 1);
    }
}
