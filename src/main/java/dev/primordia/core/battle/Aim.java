package dev.primordia.core.battle;

import javax.annotation.Nullable;

/** Picks the side of a player's blow or guard by the way they last moved the mouse, or else by the way they walk. Told once a tick. */
public final class Aim {
    /** Ticks of looking about that count, and the least degrees in them that mean a side, across and up or down. */
    private static final int LASTS = 3;
    private static final double ACROSS = 2.5, UP = 1.8;
    /** How much more of one way than of the other it takes. */
    private static final double PLAIN = 1.5;

    private final double[] turns = new double[LASTS], tilts = new double[LASTS];
    private int at;

    /** By how many degrees they turned to the right, and looked down, in this tick. */
    public void turned(double right, double down) {
        turns[at] = right;
        tilts[at] = down;
        at = (at + 1) % LASTS;
    }

    /** The side they flicked to just now, as they have it, with so many times the least movement it takes; null for none. */
    @Nullable
    public Side flicked(double times) {
        double x = 0, y = 0;
        for (int i = 0; i < LASTS; i++) {
            x += turns[i];
            y += tilts[i];
        }
        double across = Math.abs(x) / ACROSS, up = Math.abs(y) / UP;
        if (Math.max(across, up) < times || Math.max(across, up) < PLAIN * Math.min(across, up)) return null;
        return across > up ? x > 0 ? Side.RIGHT : Side.LEFT : y > 0 ? Side.LOW : Side.HIGH;
    }

    /** The side they walk or push the stick to; null for none. Forwards is from above, and backwards from below. */
    @Nullable
    public static Side pushed(double right, double ahead, boolean all) {
        if (Math.max(Math.abs(right), Math.abs(ahead)) < 0.3) return null;
        if (Math.abs(right) >= Math.abs(ahead)) return right > 0 ? Side.RIGHT : Side.LEFT;
        return !all ? null : ahead > 0 ? Side.HIGH : Side.LOW;
    }

    /** The side of a blow they don't aim: from the right and the left by turns, or overhead. */
    public static Side next(@Nullable Side last) {
        return last == Side.RIGHT ? Side.LEFT : last == Side.LEFT ? Side.HIGH : Side.RIGHT;
    }
}
