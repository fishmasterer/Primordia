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
 *   <li>Gains that come <b>in a steady run</b> (a hut going up block by block, a hatch timer synced each second) are
 *       timed: the bar then moves at the speed the run is going, arriving about when the next update comes, so it
 *       glides instead of jumping and waiting. A lone gain eases as usual. (Pattern from Jade's progress tracker.)</li>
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
    /** Gains further apart than this are not a run: each eases on its own. */
    public static final long RUN_GAP_MS = 3000;
    /** A run never moves the bar slower than this (fraction of the bar per second), so a stalled run still lands. */
    static final double MIN_RUN_SPEED = 0.02;
    /** Closer than this counts as arrived. */
    static final double SNAP = 1e-3;

    private double target, shown, trail;
    private long last = Long.MIN_VALUE, holdUntil, flashAt = Long.MIN_VALUE;
    private boolean started;
    /** When the last gain came, the run's measured gap between gains (0 = no run), and the bar's speed in a run. */
    private long lastGainAt = Long.MIN_VALUE;
    private double runGapMs, runSpeed;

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
                runSpeed = 0;
                lastGainAt = Long.MIN_VALUE;
            } else { // a gain: the trail leads, the bar fills into it
                trail = newTarget;
                long gap = nowMs - lastGainAt;
                if (lastGainAt != Long.MIN_VALUE && gap > 0 && gap <= RUN_GAP_MS) {
                    runGapMs = runGapMs == 0 ? gap : (runGapMs + gap) / 2; // smoothed: one late packet doesn't stall it
                    runSpeed = Math.max(MIN_RUN_SPEED, (newTarget - shown) / (runGapMs / 1000.0));
                } else {
                    runGapMs = 0;
                    runSpeed = 0;
                }
                lastGainAt = nowMs;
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
        if (runSpeed > 0 && shown < target) shown = Math.min(target, shown + runSpeed * dt); // in a run: steady speed
        else shown = approach(shown, target, k);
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

    /** True while the bar is moving at a steady run's speed rather than easing. */
    public boolean inRun() {
        return runSpeed > 0;
    }

    /**
     * A slow pulse for previews ("this is what you'd gain"), 0 to 1: rises, holds at full, falls, rests at nothing,
     * over {@link #PULSE_MS}. The same clock for every preview, so they pulse together. (Pattern from AppleSkin.)
     */
    public static double pulse(long nowMs) {
        double phase = Math.floorMod(nowMs, PULSE_MS) / (double) PULSE_MS; // 0..1
        double wave = 2.0 * (1 - Math.abs(2 * phase - 1)) - 0.5; // -0.5 .. 1.5, triangle
        return Math.max(0, Math.min(1, wave));
    }

    /** One full preview pulse. */
    public static final long PULSE_MS = 1600;

    /** The milestone glow, 1 at the flash fading to 0 over {@link #FLASH_MS}. */
    public double glow(long nowMs) {
        long age = nowMs - flashAt;
        if (flashAt == Long.MIN_VALUE || age < 0 || age >= FLASH_MS) return 0;
        return 1 - age / (double) FLASH_MS;
    }
}
