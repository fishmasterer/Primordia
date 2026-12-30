package dev.thumbwise.core;

/** When a held attack hits again: once the weapon is back at full strength, and never faster than a hit can count. */
public final class Pace {
    /** Ticks in which what was just hit takes no new hit from the game. */
    public static final int LEAST = 10;

    private boolean armed;
    private long last = Long.MIN_VALUE / 2;

    /** The button went down and the game heard it. {@code taken}: something else made a move of its own of it, so holding it is that move's business. */
    public void press(long tick, boolean taken) {
        armed = !taken;
        last = tick;
    }
    public void release() { armed = false; }
    public boolean armed() { return armed; }

    /** @param strength how far the weapon has recovered, 0 to 1 */
    public boolean due(long tick, float strength) { return armed && strength >= 1 && tick - last >= LEAST; }
}
