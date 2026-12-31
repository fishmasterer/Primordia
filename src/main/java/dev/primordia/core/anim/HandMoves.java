package dev.primordia.core.anim;

import dev.primordia.core.anim.FightPose.Ch;

import static dev.primordia.core.anim.Clip.Ease.*;

/**
 * How a body uses what it holds, and reaches for the block it works on (docs/holding.md): keyed clips laid over the walk by {@link RigAnimator}.
 * A body without arms does it with its head, its neck and its whole weight.
 */
public final class HandMoves {
    private HandMoves() {}

    /**
     * Mining with a pickaxe: gathers itself, heaves it up over the shoulder with its whole front, hangs there a moment, and lets it fall. The
     * body goes first, then the upper arm, the elbow, and the wrist last. It jars, is worked loose, and comes up again. The other arm only balances.
     *
     * @param pitch how far down what it mines is, degrees
     */
    public static Clip pick(boolean arms, double pitch) {
        double p = Math.max(-1, Math.min(1, pitch / 60)), down = Math.max(0, p), up = Math.max(0, -p);
        double far = arms ? 0.14 : 0.26;
        Clip c = new Clip("pick", 0, 16, 11);
        // The body: down to gather, up and back, then all of it into the blow.
        c.key(0, SOFT, Ch.LEAN, -0.03, Ch.SINK, 0.06, Ch.REACH, 0, Ch.TWIST, 0, Ch.HEAD, 0.05, Ch.LEVEL, 0.8, Ch.YAW, 0, Ch.TAIL, 0, Ch.ROLL, 0)
                .key(2, SOFT, Ch.SINK, 0.2, Ch.LEAN, -0.14).key(3, SOFT, Ch.REACH, 0.02)
                .key(6.5, LAND, Ch.SINK, 0, Ch.LEAN, 0.3 + 0.1 * up).key(7, SOFT, Ch.REACH, -0.08, Ch.TWIST, 0.22, Ch.TAIL, -0.25)
                .key(9.3, HIT, Ch.LEAN, -0.3 - 0.1 * down + 0.25 * up, Ch.SINK, 0.24 + 0.15 * down, Ch.REACH, far).key(9.5, HIT, Ch.TWIST, -0.2)
                .key(10.3, LAND, Ch.LEAN, -0.18 - 0.1 * down + 0.25 * up).key(11, LAND, Ch.TAIL, 0.3)
                .key(12, SOFT, Ch.LEAN, -0.25 - 0.1 * down + 0.2 * up, Ch.SINK, 0.2 + 0.1 * down, Ch.REACH, 0.8 * far).key(13.8, SOFT, Ch.REACH, -0.04)
                .key(16, SOFT, Ch.LEAN, -0.03, Ch.SINK, 0.06, Ch.REACH, 0, Ch.TWIST, 0, Ch.TAIL, 0);
        if (!arms) { // The head and the neck are the arm: thrown up and tipped back, then the point is driven down past the chin.
            return c.key(0, SOFT, Ch.OWN, 1, Ch.TOOL, 0.35).key(2.5, SOFT, Ch.HEAD, 0.25)
                    .key(7, LAND, Ch.HEAD, -0.75 - 0.2 * up, Ch.YAW, 0.35, Ch.ROLL, -0.45, Ch.TOOL, 0.1)
                    .key(9.6, HIT, Ch.HEAD, 0.4 + 0.3 * down - 0.6 * up, Ch.YAW, -0.08, Ch.ROLL, 0.3, Ch.TOOL, 1.15)
                    .key(10.4, LAND, Ch.HEAD, 0.25 + 0.3 * down - 0.6 * up).key(11.2, SOFT, Ch.HEAD, 0.36 + 0.3 * down - 0.6 * up, Ch.ROLL, 0.18)
                    .key(12.3, SOFT, Ch.ROLL, 0.36, Ch.YAW, -0.12, Ch.TOOL, 1.05).key(13.6, SOFT, Ch.TOOL, 0.3)
                    .key(16, SOFT, Ch.HEAD, 0.05, Ch.YAW, 0, Ch.ROLL, 0, Ch.TOOL, 0.35);
        }
        return c.key(0, SOFT, Ch.OWN, 1, Ch.ARM, 0.15, Ch.BEND, 0.1, Ch.OUT, 0, Ch.IN, 0, Ch.TOOL, 0.25, Ch.ARM_LEFT, 0, Ch.BEND_LEFT, 0, Ch.OUT_LEFT, 0)
                .key(1.5, SOFT, Ch.ARM, 0).key(2, SOFT, Ch.BEND, 0.2, Ch.TOOL, 0.3)
                .key(6.8, LAND, Ch.ARM, 2.1 + 0.3 * up).key(7.4, SOFT, Ch.BEND, 0.35, Ch.TOOL, -0.35, Ch.OUT, 0.15).key(7, SOFT, Ch.HEAD, 0.1 + 0.2 * down)
                .key(8.2, SOFT, Ch.TOOL, -0.6)
                .key(9.4, HIT, Ch.ARM, 0.75 - 0.35 * down + 0.6 * up).key(9.5, HIT, Ch.BEND, -0.85, Ch.OUT, -0.05, Ch.HEAD, 0.25 + 0.2 * down).key(9.6, HIT, Ch.TOOL, 1.05)
                .key(10.4, LAND, Ch.ARM, 0.92 - 0.35 * down + 0.6 * up, Ch.BEND, -0.65, Ch.TOOL, 0.8, Ch.HEAD, 0.08 + 0.2 * down)
                .key(11.6, SOFT, Ch.ARM, 0.8 - 0.35 * down + 0.6 * up, Ch.TOOL, 1.1).key(12.6, SOFT, Ch.TOOL, 0.85, Ch.BEND, -0.6)
                .key(16, SOFT, Ch.ARM, 0.15, Ch.BEND, 0.1, Ch.OUT, 0, Ch.TOOL, 0.25, Ch.HEAD, 0.05)
                // The free arm: a little out as the weight goes up, and back behind it as it falls.
                .key(7.5, SOFT, Ch.ARM_LEFT, 0.12, Ch.OUT_LEFT, 0.2).key(10.5, SOFT, Ch.ARM_LEFT, -0.35, Ch.OUT_LEFT, 0.3, Ch.BEND_LEFT, 0.15).key(16, SOFT, Ch.ARM_LEFT, 0, Ch.OUT_LEFT, 0, Ch.BEND_LEFT, 0);
    }

    /** How a body stands while it eats what is in its hand. */
    public static final FightPose EATS = FightPose.of(Ch.SINK, 0.05, Ch.LEVEL, 0.5);

    /**
     * Eating: small and quick. The hand comes up to the mouth and the head dips to meet it, a snap, a tug, and it chews with the hand held a
     * little off. One bite every eight ticks. In the jaws of a body without arms it is tossed up and snapped at.
     *
     * @param mouth the arm at its mouth, and how far the head dips ({@link dev.primordia.core.look.Grasp#toMouth}); null without arms
     */
    public static Clip eat(double[] mouth) {
        Clip c = new Clip("eat", 6, 14, 0);
        c.key(0, SOFT, Ch.SINK, 0, Ch.LEVEL, 0).key(4, SOFT, Ch.SINK, 0.05, Ch.LEVEL, 0.5);
        if (mouth == null) return c.key(0, SOFT, Ch.OWN, 1, Ch.HEAD, 0, Ch.JAW, 0, Ch.ROLL, 0, Ch.YAW, 0, Ch.LEAN, 0)
                .key(3, SOFT, Ch.HEAD, 0.25, Ch.LEAN, -0.04).key(3.6, SOFT, Ch.TOOL, 0).key(3.8, SOFT, Ch.JAW, 0).key(4.8, LAND, Ch.TOOL, 0.6).key(5.9, HIT, Ch.TOOL, 0)
                .key(5.2, LAND, Ch.HEAD, -0.45, Ch.LEAN, 0.04, Ch.JAW, 0.5).key(6.3, HIT, Ch.JAW, 0.05).key(6.8, LAND, Ch.HEAD, -0.2)
                .key(6, SOFT, Ch.ROLL, 0, Ch.YAW, 0).key(8, SOFT, Ch.ROLL, 0.16, Ch.JAW, 0.2, Ch.YAW, 0.1).key(9.2, SOFT, Ch.JAW, 0.03).key(10.2, SOFT, Ch.JAW, 0.18, Ch.ROLL, 0.1).key(11.4, SOFT, Ch.JAW, 0.02, Ch.HEAD, 0.2, Ch.LEAN, -0.03).key(11.8, SOFT, Ch.TOOL, 0).key(12.8, LAND, Ch.TOOL, 0.6).key(13.9, HIT, Ch.TOOL, 0)
                .key(13.2, LAND, Ch.HEAD, -0.45, Ch.JAW, 0.5, Ch.LEAN, 0.04, Ch.ROLL, 0, Ch.YAW, 0).key(14, HIT, Ch.JAW, 0.33).key(14, LAND, Ch.HEAD, -0.23);
        double a = mouth[0], o = mouth[1], b = mouth[2], i = mouth[3], h = mouth[4];
        h = Math.max(h, 0.14);
        double a2 = a - 0.22, b2 = b - 0.1, h2 = h * 0.35 - 0.06;
        return c.key(0, SOFT, Ch.OWN, 0, Ch.ARM, 0, Ch.OUT, 0, Ch.BEND, 0, Ch.IN, 0, Ch.HEAD, 0, Ch.JAW, 0, Ch.YAW, 0, Ch.ROLL, 0).key(2, SOFT, Ch.OWN, 1)
                .key(4.6, SOFT, Ch.ARM, a, Ch.OUT, o).key(5.2, SOFT, Ch.BEND, b, Ch.IN, i).key(3.6, SOFT, Ch.JAW, 0, Ch.HEAD, h * 0.3)
                .key(5.2, SOFT, Ch.JAW, 0.5, Ch.HEAD, h).key(6, HIT, Ch.JAW, 0).key(6.4, SOFT, Ch.HEAD, h, Ch.ARM, a, Ch.BEND, b, Ch.YAW, 0)
                .key(7.6, LAND, Ch.HEAD, h2, Ch.YAW, 0.12, Ch.ROLL, 0.08).key(8.4, LAND, Ch.ARM, a2, Ch.BEND, b2)
                .key(8.2, SOFT, Ch.JAW, 0.2).key(9.2, SOFT, Ch.JAW, 0.02).key(10.2, SOFT, Ch.JAW, 0.17, Ch.HEAD, h2 + 0.05).key(11.2, SOFT, Ch.JAW, 0.02, Ch.HEAD, h2, Ch.ARM, a2)
                .key(13, SOFT, Ch.ARM, a, Ch.BEND, b, Ch.YAW, 0, Ch.ROLL, 0).key(13.2, SOFT, Ch.JAW, 0.5, Ch.HEAD, h).key(14, HIT, Ch.JAW, 0);
    }

    /** The free arm and the body at ease, which every one of these begins from. */
    private static Clip begin(String name, double from, double end, double leave) {
        return new Clip(name, from, end, leave).key(0, SOFT, Ch.OWN, 1, Ch.LEAN, 0, Ch.SINK, 0, Ch.REACH, 0, Ch.TWIST, 0, Ch.HEAD, 0, Ch.YAW, 0, Ch.ROLL, 0, Ch.TAIL, 0, Ch.TOOL, 0, Ch.AIM, 0,
                Ch.ARM, 0, Ch.OUT, 0, Ch.BEND, 0, Ch.IN, 0, Ch.ARM_LEFT, 0, Ch.OUT_LEFT, 0, Ch.BEND_LEFT, 0, Ch.IN_LEFT, 0);
    }

    /** And comes back to. */
    private static Clip rest(Clip c, double at) {
        return c.key(at, SOFT, Ch.LEAN, 0, Ch.SINK, 0, Ch.REACH, 0, Ch.TWIST, 0, Ch.HEAD, 0, Ch.YAW, 0, Ch.ROLL, 0, Ch.TAIL, 0, Ch.TOOL, 0, Ch.AIM, 0,
                Ch.ARM, 0, Ch.OUT, 0, Ch.BEND, 0, Ch.IN, 0, Ch.ARM_LEFT, 0, Ch.OUT_LEFT, 0, Ch.BEND_LEFT, 0, Ch.IN_LEFT, 0);
    }

    /** Felling with an axe: round from the side with the turn of the whole body, a bite, and a tug to free the blade. */
    public static Clip axe(boolean arms) {
        Clip c = begin("axe", 0, 15, 10);
        c.key(5.5, SOFT, Ch.TWIST, 0.4, Ch.SINK, 0.08, Ch.LEAN, 0.1, Ch.TAIL, -0.2).key(6.5, SOFT, Ch.REACH, -0.05)
                .key(8.2, HIT, Ch.TWIST, -0.35, Ch.LEAN, -0.08, Ch.SINK, 0.16).key(8.4, HIT, Ch.REACH, arms ? 0.1 : 0.22).key(10, LAND, Ch.TAIL, 0.3)
                .key(9.6, LAND, Ch.TWIST, -0.27).key(11, SOFT, Ch.TWIST, -0.3, Ch.REACH, 0.06);
        if (!arms) return rest(c.key(6, LAND, Ch.YAW, 0.75, Ch.ROLL, 0.3, Ch.HEAD, -0.15, Ch.TOOL, -0.3).key(8.4, HIT, Ch.YAW, -0.4, Ch.ROLL, -0.25, Ch.HEAD, 0.15, Ch.TOOL, 1.2)
                .key(9.4, LAND, Ch.YAW, -0.3).key(10.6, SOFT, Ch.ROLL, 0.1, Ch.TOOL, 1.1, Ch.HEAD, 0.15).key(11.6, SOFT, Ch.ROLL, -0.1, Ch.TOOL, 1), 15);
        return rest(c.key(5.8, LAND, Ch.ARM, 1.2, Ch.OUT, 0.9).key(6.4, SOFT, Ch.BEND, 0.35, Ch.IN, -0.5, Ch.TOOL, -0.4).key(6, SOFT, Ch.YAW, 0.1)
                .key(8.2, HIT, Ch.ARM, 0.95, Ch.OUT, 0).key(8.4, HIT, Ch.BEND, -0.75, Ch.IN, 0.75, Ch.YAW, -0.08).key(8.5, HIT, Ch.TOOL, 1.15)
                .key(9.4, LAND, Ch.IN, 0.6, Ch.TOOL, 1).key(10.6, SOFT, Ch.TOOL, 1.15, Ch.BEND, -0.7).key(11.6, SOFT, Ch.TOOL, 0.9, Ch.ARM, 0.85)
                .key(6.5, SOFT, Ch.ARM_LEFT, 0.35, Ch.OUT_LEFT, 0.1).key(9.4, SOFT, Ch.ARM_LEFT, -0.45, Ch.OUT_LEFT, 0.35, Ch.BEND_LEFT, 0.2), 15);
    }

    /** Digging with a shovel: the blade is driven in low with the weight behind it, levered up, and its load thrown aside. */
    public static Clip shovel(boolean arms) {
        Clip c = begin("shovel", 0, 19, 8);
        c.key(4, SOFT, Ch.LEAN, 0.1, Ch.SINK, 0.05, Ch.REACH, -0.06).key(6.6, HIT, Ch.LEAN, -0.35, Ch.SINK, 0.3, Ch.REACH, arms ? 0.14 : 0.2).key(8.5, SOFT, Ch.LEAN, -0.38, Ch.SINK, 0.34)
                .key(12, SOFT, Ch.LEAN, 0.08, Ch.SINK, 0.12, Ch.REACH, 0).key(11.5, SOFT, Ch.TWIST, 0).key(13.8, HIT, Ch.TWIST, 0.35).key(14.5, SOFT, Ch.LEAN, 0.05, Ch.TAIL, 0.2);
        if (!arms) return rest(c.key(4, SOFT, Ch.HEAD, -0.25, Ch.TOOL, 0.9).key(6.6, HIT, Ch.HEAD, 0.6, Ch.TOOL, 1.3).key(8.5, SOFT, Ch.HEAD, 0.65).key(11.6, SOFT, Ch.HEAD, -0.2, Ch.YAW, 0, Ch.ROLL, 0)
                .key(14, HIT, Ch.YAW, 0.7, Ch.ROLL, 0.5, Ch.TOOL, 0.8).key(15.2, SOFT, Ch.YAW, 0.6), 19);
        return rest(c.key(4, SOFT, Ch.ARM, 0.1, Ch.BEND, 0.45, Ch.TOOL, 1.5, Ch.HEAD, 0.15).key(6.6, HIT, Ch.ARM, 0.55, Ch.BEND, -0.75, Ch.TOOL, 1.75, Ch.HEAD, 0.3)
                .key(8.5, SOFT, Ch.ARM, 0.5, Ch.TOOL, 1.6, Ch.HEAD, 0.3).key(11.8, SOFT, Ch.ARM, 1.05, Ch.BEND, -0.2, Ch.TOOL, 0.75, Ch.IN, 0, Ch.OUT, 0, Ch.HEAD, 0, Ch.YAW, 0)
                .key(13.9, HIT, Ch.IN, -0.9, Ch.OUT, 0.5, Ch.TOOL, 1.1, Ch.YAW, 0.3).key(15.2, LAND, Ch.IN, -0.7)
                .key(4, SOFT, Ch.ARM_LEFT, 0.2).key(7, SOFT, Ch.ARM_LEFT, -0.4, Ch.OUT_LEFT, 0.3).key(12, SOFT, Ch.ARM_LEFT, 0.2, Ch.OUT_LEFT, 0.15), 19);
    }

    /**
     * One blow with a blade, over as fast as the game's: down across from its own side, or back up from the other.
     *
     * @param back the second of two, which goes back the way the first came
     */
    public static Clip slash(boolean arms, boolean back) {
        double s = back ? -1 : 1;
        Clip c = begin(back ? "slash back" : "slash", 0, 11, 6.5);
        c.key(1.6, LAND, Ch.TWIST, 0.35 * s, Ch.LEAN, 0.1, Ch.REACH, -0.04).key(3.6, HIT, Ch.TWIST, -0.35 * s, Ch.LEAN, -0.12, Ch.SINK, 0.1, Ch.REACH, 0.2)
                .key(6, SOFT, Ch.TWIST, -0.25 * s, Ch.REACH, 0.12).key(5, LAND, Ch.TAIL, 0.3);
        if (!arms) return rest(c.key(1.6, LAND, Ch.YAW, 0.75 * s, Ch.ROLL, 0.35 * s, Ch.HEAD, -0.2, Ch.TOOL, back ? 0.9 : -0.2).key(3.8, HIT, Ch.YAW, -0.6 * s, Ch.ROLL, -0.35 * s, Ch.HEAD, 0.15, Ch.TOOL, back ? 0.2 : 1.1)
                .key(6.4, LAND, Ch.YAW, -0.45 * s), 11);
        if (back) c.key(1.6, LAND, Ch.ARM, 0.9, Ch.OUT, -0.35, Ch.IN, 1.0, Ch.BEND, 0.3, Ch.TOOL, 0.5).key(3.6, HIT, Ch.ARM, 1.45, Ch.OUT, 0.75, Ch.BEND, -0.75).key(3.9, HIT, Ch.IN, -0.5, Ch.TOOL, 0.9)
                .key(6.4, LAND, Ch.ARM, 1.5, Ch.OUT, 0.95, Ch.IN, -0.6, Ch.TOOL, 0.5);
        else c.key(1.8, LAND, Ch.ARM, 2.0, Ch.OUT, 0.55, Ch.IN, -0.3, Ch.BEND, 0.4, Ch.TOOL, -0.5).key(3.6, HIT, Ch.ARM, 0.95, Ch.OUT, 0, Ch.BEND, -0.8).key(3.9, HIT, Ch.IN, 0.7, Ch.TOOL, 1.2)
                .key(6.4, LAND, Ch.ARM, 0.5, Ch.OUT, -0.15, Ch.IN, 1.0, Ch.TOOL, 1.4);
        return rest(c.key(2, SOFT, Ch.ARM_LEFT, 0.4).key(4.2, SOFT, Ch.ARM_LEFT, -0.5, Ch.OUT_LEFT, 0.35, Ch.BEND_LEFT, 0.3), 11);
    }

    /** Setting a block down, or working something with a hand: out, a press, and back. */
    public static Clip place(boolean arms) {
        Clip c = begin("place", 0, 9, 5);
        c.key(2.6, LAND, Ch.REACH, 0.12, Ch.LEAN, -0.08).key(3.6, SOFT, Ch.SINK, 0.1, Ch.LEAN, -0.13).key(5, SOFT, Ch.REACH, 0.08);
        if (!arms) return rest(c.key(1.2, SOFT, Ch.HEAD, -0.15).key(3.6, HIT, Ch.HEAD, 0.4).key(5, SOFT, Ch.HEAD, 0.3), 9);
        return rest(c.key(2.8, LAND, Ch.ARM, 1.15, Ch.BEND, -0.75, Ch.OUT, -0.1).key(3.8, SOFT, Ch.ARM, 0.85, Ch.HEAD, 0.12).key(5, SOFT, Ch.ARM, 0.9).key(3.5, SOFT, Ch.ARM_LEFT, -0.2, Ch.OUT_LEFT, 0.1), 9);
    }

    /** Throwing what is in the hand: back over the shoulder, and off the end of a long arm. */
    public static Clip toss(boolean arms) { return thrown("toss", arms, 0, -0.6, 0.8); }

    /** Letting a spear go that was held to throw: the wrist turns as the forearm comes over, so that its points stay ahead the whole way. */
    public static Clip hurl(boolean arms) { return thrown("hurl", arms, -2.8, -2.8, -4.8); }

    private static Clip thrown(String name, boolean arms, double first, double back, double away) {
        Clip c = begin(name, 0, 12, 7).key(0, SOFT, Ch.TOOL, arms ? first : 0);
        c.key(2, LAND, Ch.TWIST, 0.3, Ch.LEAN, 0.16, Ch.REACH, -0.06).key(4, HIT, Ch.TWIST, -0.3, Ch.LEAN, -0.16, Ch.REACH, 0.16).key(7, SOFT, Ch.LEAN, -0.1, Ch.REACH, 0.1).key(5.5, LAND, Ch.TAIL, 0.35);
        if (!arms) return rest(c.key(2, LAND, Ch.HEAD, 0.35, Ch.YAW, 0.3).key(4, HIT, Ch.HEAD, -0.55, Ch.YAW, -0.1).key(6.5, SOFT, Ch.HEAD, -0.3), 12);
        return rest(c.key(2.2, LAND, Ch.ARM, 2.3, Ch.OUT, 0.4, Ch.BEND, 0.6, Ch.TOOL, back).key(4, HIT, Ch.ARM, 1.35, Ch.OUT, 0.05).key(4.3, HIT, Ch.BEND, -0.85, Ch.TOOL, away).key(7, LAND, Ch.ARM, 0.6, Ch.IN, 0.3)
                .key(2.2, SOFT, Ch.ARM_LEFT, 0.9, Ch.BEND_LEFT, -0.4).key(4.6, SOFT, Ch.ARM_LEFT, -0.4, Ch.BEND_LEFT, 0.2, Ch.OUT_LEFT, 0.25), 12);
    }

    /** A spear held back over the shoulder for as long as it is aimed: the other arm points where it will go. */
    public static Clip poise(boolean arms) {
        Clip c = begin("poise", 40, 80, 0);
        c.key(5, LAND, Ch.TWIST, 0.3, Ch.LEAN, 0.12, Ch.SINK, 0.12, Ch.REACH, -0.08).key(40, SOFT, Ch.SINK, 0.12).key(60, SOFT, Ch.SINK, 0.16).key(80, SOFT, Ch.SINK, 0.12);
        if (!arms) return c.key(5, LAND, Ch.YAW, 0.35, Ch.HEAD, -0.1, Ch.TOOL, 1.2, Ch.ROLL, 0.1);
        return c.key(6, LAND, Ch.ARM, 2.0, Ch.OUT, 0.45, Ch.BEND, 0.55, Ch.YAW, -0.1).key(5, SOFT, Ch.TOOL, -2.8).key(6, LAND, Ch.ARM_LEFT, 1.15, Ch.BEND_LEFT, -0.7);
    }

    /** Drawing a bow: the one arm out straight with it, and the other hand takes the string back to the cheek, slower as it gets harder. */
    public static Clip draw(boolean arms) {
        Clip c = begin("draw", 40, 80, 0);
        c.key(5, LAND, Ch.TWIST, -0.22, Ch.SINK, 0.08).key(20, LAND, Ch.LEAN, 0.06, Ch.REACH, -0.05).key(40, SOFT, Ch.SINK, 0.08).key(60, SOFT, Ch.SINK, 0.11).key(80, SOFT, Ch.SINK, 0.08).key(4, SOFT, Ch.AIM, 1);
        if (!arms) return c.key(5, LAND, Ch.HEAD, -0.08, Ch.TOOL, 0.15).key(20, LAND, Ch.HEAD, -0.2, Ch.ROLL, 0.12);
        return c.key(4.5, LAND, Ch.ARM, 1.5, Ch.BEND, -1.35, Ch.IN, 0, Ch.OUT, -0.1)
                .key(4.5, SOFT, Ch.ARM_LEFT, 1.35, Ch.BEND_LEFT, -0.3, Ch.IN_LEFT, 1.0).key(6, SOFT, Ch.ARM_LEFT, 1.35, Ch.BEND_LEFT, -0.3, Ch.IN_LEFT, 1.0, Ch.OUT_LEFT, 0)
                .key(21, LAND, Ch.ARM_LEFT, 1.15, Ch.BEND_LEFT, 0.9, Ch.IN_LEFT, 1.1, Ch.OUT_LEFT, 0.7, Ch.ROLL, -0.1);
    }

    /** The string let go: the hand flies back and the body rocks with it. */
    public static Clip loose(boolean arms) {
        Clip c = new Clip("loose", 0, 10, 5);
        c.key(0, SOFT, Ch.OWN, 1, Ch.AIM, 1, Ch.TWIST, -0.22, Ch.LEAN, 0.06, Ch.REACH, -0.05, Ch.HEAD, 0).key(1.2, LAND, Ch.LEAN, 0.16, Ch.REACH, -0.1, Ch.HEAD, -0.12);
        if (arms) c.key(0, SOFT, Ch.ARM, 1.5, Ch.BEND, -1.35, Ch.OUT, -0.1, Ch.ARM_LEFT, 1.15, Ch.BEND_LEFT, 0.9, Ch.OUT_LEFT, 0.7, Ch.IN_LEFT, 1.1)
                .key(1.2, LAND, Ch.ARM, 1.65, Ch.ARM_LEFT, 0.4, Ch.BEND_LEFT, 0.4, Ch.OUT_LEFT, 1.0, Ch.IN_LEFT, 0).key(5, SOFT, Ch.ARM, 1.45, Ch.BEND, -1.3);
        return rest(c.key(5, SOFT, Ch.AIM, 0.8), 10);
    }

    /** Winding a crossbow: it is held down before the body, and the other hand hauls the string up to the catch. */
    public static Clip wind(boolean arms, double ticks) {
        Clip c = begin("wind", 0, Math.max(30, ticks * 2), 0);
        c.key(5, SOFT, Ch.SINK, 0.18, Ch.LEAN, -0.14, Ch.HEAD, 0.3).key(ticks, LAND, Ch.SINK, 0.06, Ch.LEAN, 0.05).key(ticks + 2, OVER, Ch.HEAD, 0.15);
        if (!arms) return c.key(5, SOFT, Ch.TOOL, 0.6).key(ticks, LAND, Ch.TOOL, 0).key(ticks * 0.5, SOFT, Ch.ROLL, 0.25).key(ticks, SOFT, Ch.ROLL, -0.1);
        return c.key(4, SOFT, Ch.ARM, 0.7, Ch.BEND, -0.4, Ch.IN, 0.6).key(4.5, SOFT, Ch.ARM_LEFT, 0.9, Ch.BEND_LEFT, -0.6, Ch.IN_LEFT, 1.0)
                .key(ticks, LAND, Ch.ARM_LEFT, 0.3, Ch.BEND_LEFT, 0.8, Ch.OUT_LEFT, 0.5, Ch.IN_LEFT, 0.9);
    }

    /** A wound crossbow held ready, the other hand under it. */
    public static Clip level(boolean arms) {
        Clip c = begin("level", 40, 80, 0);
        c.key(4, SOFT, Ch.TWIST, -0.08, Ch.SINK, 0.05, Ch.AIM, 1).key(40, SOFT, Ch.SINK, 0.05).key(60, SOFT, Ch.SINK, 0.08).key(80, SOFT, Ch.SINK, 0.05);
        if (!arms) return c;
        return c.key(4, LAND, Ch.ARM, 0.95, Ch.BEND, -0.4, Ch.IN, 0.45).key(5, SOFT, Ch.ARM_LEFT, 1.05, Ch.BEND_LEFT, -0.45, Ch.IN_LEFT, 1.0);
    }

    /** Behind a shield: low, that side ahead, and the arm across the chest. A body without arms turns the flank it is slung at. */
    public static Clip guard(boolean arms) {
        Clip c = begin("guard", 40, 80, 0);
        c.key(3, LAND, Ch.SINK, 0.2, Ch.REACH, -0.05, Ch.AIM, 1).key(40, SOFT, Ch.SINK, 0.2).key(60, SOFT, Ch.SINK, 0.23).key(80, SOFT, Ch.SINK, 0.2);
        if (!arms) return c.key(0, SOFT, Ch.SPIN, 0).key(4, LAND, Ch.SPIN, 60, Ch.YAW, -0.7, Ch.HEAD, 0.1);
        return c.key(3, LAND, Ch.ARM, 0.85, Ch.BEND, 0.15, Ch.IN, 0.55, Ch.TWIST, -0.25, Ch.HEAD, 0.12).key(4, SOFT, Ch.ARM_LEFT, -0.3, Ch.OUT_LEFT, 0.15, Ch.BEND_LEFT, 0.4);
    }

    /** Drinking: the head goes back with the bottle and gulps go down. */
    public static Clip drink(double[] mouth) {
        Clip c = begin("drink", 9, 17, 0);
        c.key(0, SOFT, Ch.JAW, 0).key(5, SOFT, Ch.JAW, 0.22, Ch.SINK, 0.05, Ch.LEVEL, 0.5);
        if (mouth == null) return c.key(2.5, SOFT, Ch.HEAD, 0.2, Ch.LEAN, -0.03).key(8, SOFT, Ch.HEAD, -0.75, Ch.LEAN, 0.14, Ch.TOOL, 0)
                .key(9, SOFT, Ch.HEAD, -0.7, Ch.JAW, 0.22).key(11, HIT, Ch.JAW, 0.06, Ch.HEAD, -0.82).key(13, SOFT, Ch.JAW, 0.22, Ch.HEAD, -0.7).key(15, HIT, Ch.JAW, 0.06, Ch.HEAD, -0.82).key(17, SOFT, Ch.JAW, 0.22, Ch.HEAD, -0.7);
        double a = mouth[0], o = mouth[1], b = mouth[2], i = mouth[3], h = mouth[4];
        return c.key(5, SOFT, Ch.ARM, a, Ch.OUT, o, Ch.HEAD, h).key(5.6, SOFT, Ch.BEND, b, Ch.IN, i, Ch.TOOL, 0.1)
                .key(9, SOFT, Ch.JAW, 0.22, Ch.HEAD, h - 0.4, Ch.ARM, a + 0.3, Ch.LEAN, 0.1, Ch.TOOL, -0.25, Ch.BEND, b)
                .key(11, HIT, Ch.JAW, 0.08, Ch.HEAD, h - 0.48).key(13, SOFT, Ch.JAW, 0.22, Ch.HEAD, h - 0.4).key(15, HIT, Ch.JAW, 0.08, Ch.HEAD, h - 0.48).key(17, SOFT, Ch.JAW, 0.22, Ch.HEAD, h - 0.4);
    }

    /** Something held to the face and kept there: a spyglass, a horn. */
    public static Clip raise(double[] mouth) {
        Clip c = begin("raise", 40, 80, 0);
        c.key(5, SOFT, Ch.SINK, 0.05, Ch.LEVEL, 0.5).key(6, SOFT, Ch.LEAN, 0.05).key(40, SOFT, Ch.LEAN, 0.05).key(60, SOFT, Ch.LEAN, 0.08).key(80, SOFT, Ch.LEAN, 0.05);
        if (mouth == null) return c.key(5, SOFT, Ch.HEAD, -0.15);
        return c.key(5, LAND, Ch.ARM, mouth[0], Ch.OUT, mouth[1], Ch.HEAD, mouth[4]).key(6, SOFT, Ch.BEND, mouth[2], Ch.IN, mouth[3]);
    }
}
