package dev.primordia.core.civ.vehicle;

/**
 * How a driver gets round what is in its way: it backs off, goes along it, and tries again. It keeps to one side, further
 * along each time, and only then tries the other. (It used to turn aside with its nose still against the wall, where it
 * only crept, and to change sides at every try.) Pure; every number here is ours.
 */
public final class Detour {
    /** Seconds it backs off for, at this many degrees from where it wants to go. */
    static final double BACK = 2, BACK_TURN = 140;
    /** Then it goes along at this angle, for this long at the first try and that much longer at each after it. */
    static final double ALONG_TURN = 75, ALONG = 1.5;
    /** Tries on one side before the other. */
    static final int TRIES = 4;
    /** Seconds without meeting anything before the next thing in its way is a new one. */
    static final double PAST = 8;

    private double back, along, clear;
    private int side = 1, tries, round = 1;

    /** Another {@code seconds} have gone by. Returns how many degrees aside of its goal it heads now, 0 for straight at it. */
    public double turn(boolean blocked, double seconds) {
        if (back > 0) back -= seconds;
        else if (along > 0) along -= seconds;
        if (back <= 0 && along <= 0) {
            if (blocked) {
                clear = 0;
                if (++tries > TRIES) {
                    tries = 1;
                    round++;
                    side = -side;
                }
                back = BACK;
                along = ALONG * tries * round;
            } else if ((clear += seconds) >= PAST) reset();
        }
        return back > 0 ? side * BACK_TURN : along > 0 ? side * ALONG_TURN : 0;
    }

    /** It is where it should be: the next thing in its way is a new one. */
    public void reset() {
        back = along = clear = tries = 0;
        round = 1;
    }
}
