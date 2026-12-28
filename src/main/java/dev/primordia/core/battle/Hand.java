package dev.primordia.core.battle;

import javax.annotation.Nullable;

/**
 * What a player does with their own hands in a fight by sides. They draw a blow back to a side and hold it as long as they like, and it lands
 * a moment after they let go; or they hold up a guard to a side. Whoever fights them sees which: see {@link Melee}. All times are ticks of
 * the fight.
 */
public final class Hand {
    /** The least ticks a blow is drawn for, and those from letting go until it lands. */
    public static final int LEAST = 8, LANDS = 4;
    /** Drawn back so many times as long as it has to be, a blow does this much more. */
    private static final int LONG = 2;
    public static final double HELD = 1.15;
    /** The most one drawn blow makes up for the quicker clicks of a weapon that is ready sooner than a blow can be drawn. */
    private static final double MAKES_UP = 1.5;
    /** Ticks a guard takes to go over to another side. */
    static final int TURNS = 3;
    /** The share of their health that breaks off a blow they have drawn, ticks before the next can, and ticks before they may draw again. */
    static final double BREAKS = 0.05;
    static final int BREAKS_AGAIN = 30, SHAKEN = 8;

    /** Which side the blow comes from, as they have it; and whether they hold it back, or have let it go. */
    @Nullable private Side side;
    private int from = -1, landsAt = -1, least = LEAST;
    private boolean let;
    private double makes = 1, more = 1;
    /** The one they asked for before they could draw it. */
    @Nullable private Side next;
    private double nextRate;
    private boolean nextLet;
    private int mayAt = Integer.MIN_VALUE, brokenAt = Integer.MIN_VALUE / 2;

    @Nullable private Side guard, was;
    private int turnedAt;

    // What Melee keeps of whoever watches the blow being drawn.
    /** Who that is, whether they mind it, read its side and go along to another; the side they saw last and the one they guard, and when they get there and tire of it. */
    @Nullable Fighter watcher;
    boolean minds, reads, follows;
    @Nullable Side sees, answer;
    int answersAt, tiresAt;
    /** Who was off their balance when it was begun: they have no answer to it. */
    @Nullable Fighter caught;
    /** Until when that counts; and who tires, or has tired, of waiting for a blow. */
    int caughtUntil;
    @Nullable Fighter tired;

    /** Ticks a blow has to be drawn for with a weapon that strikes so often a second. */
    public static int least(double rate) {
        return Math.max(LEAST, (int) Math.round(20 / Math.max(0.1, rate)) - LANDS);
    }

    /** What a blow of that weapon does beside one that was only clicked for. */
    public static double makes(double rate) {
        return Math.max(1, Math.min(MAKES_UP, (LEAST + LANDS) * rate / 20));
    }

    /** They draw a blow back to a side, or bring the one they have drawn over to another, which begins it again. Returns whether anything came of it. */
    public boolean draw(Side to, double rate, int now) {
        if (let || now < mayAt) { // while the last one is still on its way: as soon as it has landed
            next = to;
            nextRate = rate;
            nextLet = false;
            return true;
        }
        if (to == side) return false;
        if (side == null) {
            watcher = caught = null;
            guard = null;
        }
        side = to;
        from = now;
        more = 1;
        rate(rate);
        return true;
    }

    /** How often a second what they strike with now does. A blow goes by what it lands with, not by what it was begun with. */
    public void rate(double rate) {
        if (side == null) return;
        if (landsAt < 0) least = least(rate);
        makes = makes(rate);
    }

    /** They let it go. One that isn't drawn yet goes as soon as it is. */
    public boolean loose() {
        if (next != null) return nextLet = true;
        if (side == null || let) return false;
        return let = true;
    }

    /** They put it away, and nothing comes of it. One that is on its way can't be. */
    public boolean away() {
        next = null;
        if (landsAt >= 0) return false;
        end();
        return true;
    }

    private void end() {
        side = null;
        let = false;
        from = landsAt = -1;
    }

    /** Whether the blow lands in this tick. */
    boolean tick(int now) {
        if (next != null && !let && now >= mayAt) {
            Side to = next;
            next = null;
            draw(to, nextRate, now);
            let = nextLet;
        }
        if (let && landsAt < 0 && now >= from + least) {
            landsAt = now + LANDS;
            more = now >= from + LONG * least ? HELD : 1;
        }
        return landsAt >= 0 && now >= landsAt;
    }

    /** It has landed, or met nobody. */
    public void done() {
        end();
    }

    /** They were hit for that share of their health: whether that broke off the blow they had drawn. */
    boolean felt(double share, int now) {
        if (side == null || landsAt >= 0 || share < BREAKS || now < brokenAt + BREAKS_AGAIN) return false;
        brokenAt = now;
        stopped(now, SHAKEN);
        return true;
    }

    /** Their blow was turned aside, or broken off: they can't draw another for so long. */
    void stopped(int now, int ticks) {
        end();
        mayAt = now + ticks;
    }

    /** They hold up a guard to a side; null for one that goes by itself, or none. */
    public void guard(@Nullable Side to, int now) {
        if (to == guard) return;
        was = guard;
        guard = to;
        turnedAt = now;
    }

    /** The side their guard is held to now, or was a moment ago if it is still on its way. A slow connection is given {@code credit} ticks of that. Null for none. */
    @Nullable
    public Side guard(int now, int credit) {
        return guard != null && was != null && now + credit < turnedAt + TURNS ? was : guard;
    }

    /** The side of the blow they draw, or that is on its way; null for none. */
    @Nullable
    public Side side() {
        return side;
    }

    /** Whether they hold it back still, or it is on its way. */
    public boolean drawn() {
        return side != null && landsAt < 0;
    }

    public boolean lands() {
        return landsAt >= 0;
    }

    /** Ticks it has to be drawn for. */
    public int least() {
        return least;
    }

    /** What the blow does beside one that was only clicked for. */
    public double makes() {
        return makes * more;
    }
}
