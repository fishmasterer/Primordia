package dev.primordia.core.anim;

/**
 * How strongly something over the whole view is drawn: it comes on as fast as it is told to, and always fades away.
 * An {@link Eased} bar drops at once when it loses, as a hit should; a dark edge that did so would blink out.
 * Time is wall-clock milliseconds from the caller. No Minecraft imports.
 */
public final class Ebb {
    /** How fast it fades: about 90% gone in six tenths of a second. */
    public static final double RATE_PER_SECOND = 4.0;
    /** Closer than this counts as arrived. */
    static final double SNAP = 2e-3;

    private double shown;
    private long last;

    /** Moves to {@code nowMs}, heading for {@code target}, and gives what to draw. */
    public double update(double target, long nowMs) {
        double dt = Math.max(0, Math.min(0.25, (nowMs - last) / 1000.0)); // a long pause (menu, lag) doesn't jump
        last = nowMs;
        if (target >= shown) return shown = target;
        shown = target + (shown - target) * Math.exp(-RATE_PER_SECOND * dt);
        if (shown - target < SNAP) shown = target;
        return shown;
    }

    /** Gone at once, for another world. */
    public void clear() { shown = 0; }
}
