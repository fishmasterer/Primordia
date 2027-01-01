package dev.primordia.core.death;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.Opening;

/**
 * When what happens in a creature's last scene (docs/death-scene.md), in seconds from its death: the blow, the fall, the hide that
 * goes, and the words. The world goes on all the while, and nobody ever has to wait for the buttons.
 *
 * @param moves    how long the view takes to rise out of the eyes, or 0 if it stays
 * @param goes     when the hide begins to go
 * @param gone     when only bones are left
 * @param words    when the words come
 * @param buttons  when the buttons can be pressed
 */
public record LastScene(double moves, double goes, double gone, double words, double buttons) {
    public static final LastScene FULL = new LastScene(1.7, 2.3, 3.3, 1.3, 1),
            /** For who died a moment ago, or wants the staged moments short. */
            SHORT = new LastScene(0.7, 1.0, 1.7, 0.3, 0.5),
            STILL = new LastScene(0, 1.0, 1.7, 0.1, 0.5);
    /** Dying again within this many seconds of the last time is a short scene: whoever is in trouble wants to get on. */
    public static final int AGAIN = 180;

    public static LastScene of(Opening.Length wanted, double sinceLast) {
        if (wanted == Opening.Length.OFF) return STILL;
        return wanted == Opening.Length.SHORT || sinceLast < AGAIN ? SHORT : FULL;
    }

    /** How grey the world is, 0 to 1. */
    public double grey(double t) { return 0.74 * Ease.soft(0.1, Math.max(0.6, goes), t); }

    /** How far the hide has gone, 0 to 1. */
    public double left(double t) { return Ease.line(goes, gone, t); }

    /** How far the body's own bar has come from its place over the hotbar to its place under the name. */
    public double rises(double t) { return Ease.soft(words, words + 0.7, t); }

    /** The words come one line after another. */
    public double line(double t, int n) { return Ease.soft(words + 0.15 + 0.22 * n, words + 0.6 + 0.22 * n, t); }

    /** Where the view stands over a body lying at the origin, {@code far} blocks off: it goes round slowly and a little higher all the time. */
    public static Vec3 orbit(double t, double way, double far) {
        double a = way + 0.05 * t, up = Math.toRadians(19 + 9 * Ease.soft(0, 14, t));
        return new Vec3(Math.cos(a) * Math.cos(up) * far, Math.sin(up) * far, Math.sin(a) * Math.cos(up) * far);
    }

    /** How far off a body of this length is seen whole, over the words. */
    public static double far(double length) { return Math.clamp(1.3 + 0.95 * length, 2.3, 12); }

    /** How far under the body the view is aimed, in shares of {@link #far}: the words are below, so the body lies above the middle. */
    public static final double UNDER = 0.5;

    /** Yaw and pitch, in Minecraft's degrees, to look from one place at another. */
    public static double[] look(Vec3 from, Vec3 at) {
        Vec3 d = at.sub(from);
        return new double[]{Math.toDegrees(Math.atan2(-d.x(), d.z())), Math.toDegrees(-Math.atan2(d.y(), Math.hypot(d.x(), d.z())))};
    }

    /** From one angle towards another, the short way round. */
    public static double turn(double from, double to, double k) {
        double d = ((to - from) % 360 + 540) % 360 - 180;
        return from + d * k;
    }

    /** How the shell breaks as the player hatches again: 0 whole, 1 a first hole, 2 one to look through; then it is gone. */
    public static int shell(double t) { return t < 0.55 ? 0 : t < 1.05 ? 1 : 2; }

    /** When the shell is gone, and how near it has come to the eyes by then. */
    public static final double HATCHED = 2.0;

    public static double near(double t) { return 1.02 + 0.03 * Math.sin(t * 9) * (1 - Ease.clamp(t)) + 1.9 * Ease.in(1.2, HATCHED, t); }

    public static double shown(double t) { return 1 - Ease.soft(1.45, HATCHED, t); }
}
