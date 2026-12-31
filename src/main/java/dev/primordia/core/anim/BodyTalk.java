package dev.primordia.core.anim;

import dev.primordia.core.anim.FightPose.Ch;
import dev.primordia.core.social.Display;

import java.util.Optional;

/**
 * What a body says without a word while a creature is won over: the moods a wild one shows, the displays that answer them,
 * and the touch of heads at the end ({@code docs/befriending.md}). Each is a pose that moves with time, laid over the walk by
 * {@link RigAnimator}. Sent as a byte and saved nowhere, so append new ones rather than reorder.
 */
public enum BodyTalk {
    NONE,
    /** It has seen you and makes up its mind: head up, tipped to one side and the other. */
    WATCH,
    /** Low to the ground, head turned away, tail tucked. */
    SHY,
    /** A play bow: chest down, tail up and wagging. */
    PLAYFUL,
    /** Reared up tall with everything it has spread. */
    PROUD,
    /** Calls with its head thrown back, then listens for a while. */
    SINGING,
    /** Stands still while its light swells and sinks. */
    GLOWING,
    /** Nose down, sniffing for something to eat. */
    HUNGRY,
    /** Heads together, eyes shut. */
    TOUCH,
    /** The four displays, done once. */
    CALL, DANCE, FLARE, GLOW,
    /** Out of it, while you befriend another: lies down with its lights low. */
    ASIDE,
    /** Up on its hind legs to look over the grass, for as long as it is held ({@link Lookout}). */
    LOOKOUT,
    /** On a stalk with its owner: crouched and still but for a tail that won't be, and flat on the ground. */
    TWITCH, FLAT,
    /** Stock still and drawn up, everything it has pricked: it stares at danger its owner hasn't seen. */
    ALERT;

    /** Ticks a display is held; the touch of heads lasts {@link #TOUCH_TICKS}. */
    public static final int DISPLAY_TICKS = 28, TOUCH_TICKS = 70;
    /** A singer calls for the first of these and listens for the rest, over and over. */
    static final int SONG = 50, SINGS = 28;
    /** Its light swells and sinks once in this many ticks. */
    static final int PULSE = 60;

    public static BodyTalk of(int id) {
        BodyTalk[] v = values();
        return id >= 0 && id < v.length ? v[id] : NONE;
    }

    /** The mood in which a creature wishes for a display. */
    public static BodyTalk mood(Display d) {
        return switch (d) {
            case CALL -> SINGING;
            case DANCE -> PLAYFUL;
            case FLARE -> PROUD;
            case GLOW -> GLOWING;
        };
    }

    /** What a body does when it makes a display. */
    public static BodyTalk doing(Display d) {
        return switch (d) {
            case CALL -> CALL;
            case DANCE -> DANCE;
            case FLARE -> FLARE;
            case GLOW -> GLOW;
        };
    }

    /** The display that answers this mood, if one does. */
    public Optional<Display> answer() {
        return Optional.ofNullable(switch (this) {
            case SINGING -> Display.CALL;
            case PLAYFUL -> Display.DANCE;
            case PROUD -> Display.FLARE;
            case GLOWING -> Display.GLOW;
            default -> null;
        });
    }

    /** Whether an answer lands well now, so long after the mood began: a singer wants to be heard out, a glowing one joined as it brightens. */
    public boolean inTime(long ticks) {
        return switch (this) {
            case SINGING -> Math.floorMod(ticks, SONG) >= SINGS;
            case GLOWING -> Math.floorMod(ticks, PULSE) >= PULSE / 8 && Math.floorMod(ticks, PULSE) < PULSE * 5 / 8;
            default -> true;
        };
    }

    /** How bright a glowing one's light is so long after it began, 0 to 1. */
    public static double light(double ticks) {
        return 0.5 - 0.5 * Math.cos(2 * Math.PI * ticks / PULSE);
    }

    /** The pose so many ticks after it began, for a body on so many legs: one on two of them can't lift its front feet to rear up. */
    public FightPose pose(double ticks, int legs) {
        if (this == LOOKOUT) return Lookout.pose(ticks, legs);
        FightPose p = pose(ticks);
        return legs > 2 || p.get(Ch.FEET) == 0 ? p : p.with(Ch.FEET, 0).with(Ch.LEAN, Math.min(p.get(Ch.LEAN), 0.32)).plus(Ch.HEAD, -0.12);
    }

    /** The pose so many ticks after it began. */
    public FightPose pose(double ticks) {
        double t = ticks / 20, wave = Math.sin(2 * Math.PI * t);
        return switch (this) {
            case NONE, ASIDE -> FightPose.NONE;
            case LOOKOUT -> Lookout.pose(ticks, 4);
            case WATCH -> FightPose.of(Ch.LEAN, 0.06, Ch.HEAD, -0.2, Ch.ROLL, 0.32 * Math.tanh(3 * Math.sin(2 * Math.PI * 0.35 * t)), Ch.FLARE, 0.25, Ch.TAIL, 0.15);
            case ALERT -> FightPose.of(Ch.LEAN, 0.1, Ch.HEAD, -0.12, Ch.REACH, 0.06, Ch.FLARE, 0.7, Ch.TAIL, 0.5);
            case SHY -> FightPose.of(Ch.SINK, 0.6, Ch.REACH, -0.05, Ch.HEAD, 0.35, Ch.YAW, 0.75 - 0.25 * Math.max(0, Math.sin(2 * Math.PI * 0.4 * t)), Ch.TAIL, -0.55, Ch.FLARE, -0.7);
            case PLAYFUL -> {
                double bounce = Math.abs(Math.sin(2 * Math.PI * 1.1 * t));
                yield FightPose.of(Ch.LEAN, -0.34, Ch.SINK, 0.2, Ch.HEAD, -0.35, Ch.TAIL, 0.75, Ch.CURL, 0.9 * Math.sin(2 * Math.PI * 1.8 * t), Ch.HOP, 0.05 * bounce, Ch.JAW, 0.12);
            }
            case PROUD -> FightPose.of(Ch.LEAN, 0.5 + 0.04 * Math.sin(2 * Math.PI * 0.5 * t), Ch.FEET, 0.35, Ch.HEAD, 0.1, Ch.TWIST, 0.12 * Math.sin(2 * Math.PI * 0.5 * t), Ch.TAIL, 0.35, Ch.FLARE, 1, Ch.WIDE, 0.8);
            case SINGING -> Math.floorMod((long) ticks, SONG) < SINGS
                    ? FightPose.of(Ch.LEAN, 0.14, Ch.HEAD, -0.85, Ch.JAW, 0.42 + 0.12 * Math.sin(2 * Math.PI * 3 * t), Ch.TAIL, 0.2, Ch.FLARE, 0.4)
                    : FightPose.of(Ch.HEAD, -0.05, Ch.ROLL, 0.35, Ch.FLARE, 0.2);
            case GLOWING -> {
                double k = light(ticks);
                yield FightPose.of(Ch.LEAN, 0.1 * k, Ch.SINK, 0.15 * (1 - k), Ch.HEAD, 0.25 - 0.45 * k, Ch.FLARE, 0.5 * k, Ch.TAIL, 0.2 * k);
            }
            case HUNGRY -> FightPose.of(Ch.HEAD, 0.55 + 0.08 * Math.sin(2 * Math.PI * 2.4 * t), Ch.SINK, 0.1, Ch.YAW, 0.3 * Math.sin(2 * Math.PI * 0.4 * t), Ch.TAIL, 0.1);
            case TOUCH -> FightPose.of(Ch.REACH, 0.12, Ch.HEAD, 0.28 + 0.03 * wave, Ch.TAIL, 0.35);
            case CALL -> FightPose.of(Ch.LEAN, 0.18, Ch.HEAD, -0.85, Ch.JAW, 0.5 + 0.08 * Math.sin(2 * Math.PI * 4 * t), Ch.TAIL, 0.2);
            case DANCE -> {
                double beat = Math.sin(2 * Math.PI * 1.25 * t);
                yield FightPose.of(Ch.LEAN, 0.22, Ch.FEET, 0.6, Ch.TWIST, 0.5 * beat, Ch.ROLL, 0.35 * beat, Ch.HOP, 0.16 * Math.abs(beat), Ch.TAIL, 0.5, Ch.CURL, -beat, Ch.WIDE, 0.5, Ch.HEAD, -0.15);
            }
            case FLARE -> FightPose.of(Ch.LEAN, 0.62, Ch.FEET, 0.55, Ch.HEAD, -0.05, Ch.JAW, 0.3, Ch.TAIL, 0.4, Ch.FLARE, 1, Ch.WIDE, 0.9);
            case TWITCH -> FightPose.of(Ch.LEAN, -0.08, Ch.SINK, 0.3, Ch.HEAD, 0.1, Ch.TAIL, 0.25, Ch.CURL, 0.7 * Math.sin(2 * Math.PI * 1.5 * t) * Math.max(0, Math.sin(2 * Math.PI * 0.3 * t)));
            case FLAT -> FightPose.of(Ch.SINK, 0.95, Ch.HEAD, 0.12, Ch.TAIL, -0.4, Ch.FLARE, -0.5);
            case GLOW -> FightPose.of(Ch.LEAN, 0.12, Ch.HEAD, -0.3, Ch.FLARE, 0.5, Ch.TAIL, 0.25);
        };
    }
}
