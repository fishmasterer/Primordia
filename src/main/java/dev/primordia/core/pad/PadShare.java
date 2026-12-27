package dev.primordia.core.pad;

/**
 * Which controller a window listens to. With one window open, any: whichever was used last, as Controlify has it. With more,
 * each window keeps the controller first used in it and is deaf to the rest, in front or not.
 */
public final class PadShare {
    /** How often to look for other windows, in ticks. */
    public static final int LOOK = 20;
    /** A window that isn't in front waits this many ticks for the one that is to take a controller first. */
    public static final int WAIT = 10;
    /** Both sticks held in this long lets a controller go, from a window that isn't in front. */
    public static final int LET_GO = 40;

    private final PadSeats seats;
    private boolean split;
    private int age, held, waited;
    private long waitedAt = Long.MIN_VALUE;
    private String waitedFor;

    public PadShare(PadSeats seats) {
        this.seats = seats;
        split = seats.others();
    }

    /** Whether other windows are open, so controllers are shared out. */
    public boolean split() {
        return split;
    }

    /** The controller this window keeps, or null. */
    public String mine() {
        return seats.mine();
    }

    /**
     * Once a tick, before the controllers are read.
     *
     * @param using the controller in use in this window, or null while it is on keyboard and mouse
     * @return whether the window still may use it
     */
    public boolean tick(String using) {
        if (++age % LOOK == 0) split = seats.others();
        if (using == null || using.equals(seats.mine())) return true;
        if (split && seats.mine() != null) return false;
        return seats.claim(using) || !split;
    }

    /**
     * Whether this window may turn to a controller.
     *
     * @param pressed whether something on it is pressed now, and it isn't just the first one found
     * @param mineHere whether the controller this window keeps is still connected
     * @param front whether this window is the one in front
     */
    public boolean mayUse(String id, boolean pressed, boolean mineHere, boolean front) {
        if (!split || id.equals(seats.mine())) return true;
        if (!pressed || seats.mine() != null && mineHere) return false;
        if (!front) {
            waited = id.equals(waitedFor) && age - waitedAt <= 1 ? waited + (age == waitedAt ? 0 : 1) : 0;
            waitedFor = id;
            waitedAt = age;
            if (waited < WAIT) return false;
        }
        return seats.claim(id);
    }

    /** Both sticks of this window's controller held in or not, once a tick. True when it has just been let go. */
    public boolean letGo(boolean bothSticks, boolean front) {
        held = split && bothSticks && !front && seats.mine() != null ? held + 1 : 0;
        if (held < LET_GO) return false;
        held = 0;
        waitedFor = null;
        seats.release();
        return true;
    }
}
