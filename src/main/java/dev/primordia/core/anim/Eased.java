package dev.primordia.core.anim;

/**
 * A HUD value that moves instead of jumping, with a trail that shows what just changed. Every bar on Primordia's
 * HUD (DNA, rapport, goal progress, a pack member's health and bond) draws through one of these, so they all move
 * the same way.
 *
 * <p>Pattern from Create's chasing values and from party HUDs in creature-collector mods (written fresh here):
 * <ul>
 *   <li>A <b>gain</b> shows at once as a pale segment out to the new value (the trail), and the bar fills up into it.</li>
 *   <li>A <b>loss</b> drops the bar at once, and a pale segment where the lost part was holds for
 *       {@link #HOLD_MS} and then drains away, so a hit you didn't see coming still reads.</li>
 *   <li>{@link #flash} starts a short glow for a milestone (a level reached, a goal done), read with {@link #glow}.</li>
 * </ul>
 * Time is wall-clock milliseconds from the caller, so the HUD moves smoothly at any frame rate and tests can step
 * it. No Minecraft imports.
 */
public final class Eased {
    /** How fast the bar closes the gap: about 90% of the way in a quarter second. */
    public static final double RATE_PER_SECOND = 9.0;
    /** How long a loss's trail holds before it drains. */
    public static final long HOLD_MS = 400;
    /** How long a {@link #flash} glows. */
    public static final long FLASH_MS = 700;
    /** Closer than this counts as arrived. */
    static final double SNAP = 1e-3;

    private double target, shown, trail;
    private long last = Long.MIN_VALUE, holdUntil, flashAt = Long.MIN_VALUE;
    private boolean started;

    /** Sets where the value is heading, then moves it to {@code nowMs}. The first call snaps: nothing to animate. */
    public Eased update(double newTarget, long nowMs) {
        if (!started) {
            started = true;
            target = shown = trail = newTarget;
            last = nowMs;
            return this;
        }
        if (newTarget != target) {
            if (newTarget < target) { // a loss: drop now, hold the trail where the bar was
                trail = Math.max(trail, shown);
                shown = newTarget;
                holdUntil = nowMs + HOLD_MS;
            } else { // a gain: the trail leads, the bar fills into it
                trail = newTarget;
            }
            target = newTarget;
        }
        step(nowMs);
        return this;
    }

    private void step(long nowMs) {
        double dt = Math.max(0, Math.min(0.25, (nowMs - last) / 1000.0)); // a long pause (menu, lag) doesn't jump
        last = nowMs;
        double k = 1 - Math.exp(-RATE_PER_SECOND * dt);
        shown = approach(shown, target, k);
        if (trail < target) trail = target; // a gain's trail never sits behind the bar
        if (trail > target && nowMs >= holdUntil) trail = approach(trail, target, k);
    }

    private static double approach(double from, double to, double k) {
        double next = from + (to - from) * k;
        return Math.abs(to - next) < SNAP ? to : next;
    }

    /** Starts a milestone glow now. */
    public void flash(long nowMs) {
        flashAt = nowMs;
    }

    /** Where the bar is drawn to now. */
    public double shown() {
        return shown;
    }

    /** The far end of the pale segment: above {@link #shown} while gaining, where the bar was while losing. */
    public double trail() {
        return trail;
    }

    /** Where the value is heading. */
    public double target() {
        return target;
    }

    /** True while anything is still moving. */
    public boolean moving() {
        return shown != target || trail != target;
    }

    /** The milestone glow, 1 at the flash fading to 0 over {@link #FLASH_MS}. */
    public double glow(long nowMs) {
        long age = nowMs - flashAt;
        if (flashAt == Long.MIN_VALUE || age < 0 || age >= FLASH_MS) return 0;
        return 1 - age / (double) FLASH_MS;
    }
}
