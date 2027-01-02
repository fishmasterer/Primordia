package dev.primordia.core.anim;

import dev.primordia.core.anim.FightPose.Ch;
import dev.primordia.core.skill.Bearing;
import dev.primordia.core.skill.Skill;

/**
 * How practice shows in a body's bearing (docs/skills.md, "Practice shows"): a small posture on top of whatever it does, and how wide or
 * tight its own movements are. A {@link Bearing#STEADY} body, and one whose skill is closed, moves as every body does. Nothing here
 * changes when a movement begins or ends, and nothing but drawing reads it.
 */
public final class Poise {
    private Poise() {}

    /** One for each stage, in the order of {@link Bearing}. */
    private static final FightPose[]
            CLAWS = {FightPose.of(Ch.HEAD, -0.05, Ch.BITE, 0.15),
                    FightPose.NONE,
                    FightPose.of(Ch.HEAD, 0.05, Ch.LEAN, -0.02, Ch.ARMS, 0.06, Ch.ELBOW, 0.06, Ch.BITE, -0.1),
                    FightPose.of(Ch.HEAD, 0.09, Ch.LEAN, -0.035, Ch.ARMS, 0.12, Ch.ELBOW, 0.12, Ch.BITE, -0.2)},
            TAIL = {FightPose.of(Ch.TAIL, -0.08, Ch.LOOSE, 0.25), FightPose.NONE, FightPose.of(Ch.TAIL, 0.1, Ch.LOOSE, -0.2), FightPose.of(Ch.TAIL, 0.18, Ch.LOOSE, -0.4)},
            SHOOTING = {FightPose.of(Ch.FIDGET, 0.3), FightPose.NONE, FightPose.of(Ch.FIDGET, -0.35), FightPose.of(Ch.FIDGET, -0.7)},
            RUNNING = {FightPose.of(Ch.BOB, 0.12), FightPose.NONE, FightPose.of(Ch.BOB, -0.12, Ch.STOOP, 0.4), FightPose.of(Ch.BOB, -0.25, Ch.STOOP, 0.8)},
            EVADING = {FightPose.of(Ch.WEIGHT, 0.15), FightPose.NONE, FightPose.of(Ch.WEIGHT, -0.15, Ch.SINK, 0.02), FightPose.of(Ch.WEIGHT, -0.3, Ch.SINK, 0.04)};

    /** The posture and the widths of all skills in {@code packed} ({@link Bearing#pack}) together. */
    static FightPose of(int packed) {
        FightPose out = FightPose.NONE;
        for (Skill s : Bearing.SHOWN) {
            int at = Bearing.in(packed, s).orElse(Bearing.STEADY).ordinal();
            FightPose[] stages = switch (s) {
                case CLAWS -> CLAWS;
                case TAIL -> TAIL;
                case SHOOTING -> SHOOTING;
                case RUNNING -> RUNNING;
                default -> EVADING;
            };
            out = out.plus(stages[at], 1);
        }
        return out;
    }

    /** A pose of its way of fighting, done wider by a beginner and tighter by who knows it. Which way it turns and how far it goes forward stay. */
    static FightPose fights(FightPose pose, FightPose poise) {
        double tail = 1 + 0.6 * poise.get(Ch.LOOSE), bite = 1 + poise.get(Ch.BITE);
        if (tail == 1 && bite == 1 || pose.get(Ch.ON) <= 0) return pose;
        return pose.with(Ch.CURL, pose.get(Ch.CURL) * tail).with(Ch.TWIST, pose.get(Ch.TWIST) * tail).with(Ch.JAW, pose.get(Ch.JAW) * bite).with(Ch.ROLL, pose.get(Ch.ROLL) * bite);
    }
}
