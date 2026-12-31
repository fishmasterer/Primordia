package dev.primordia.core.voyage.fight;

import dev.primordia.core.voyage.ship.ShipClass;

/**
 * Boarding an adrift AI ship (boarding design 5.1 and 7, brief B2 step 1): the ways in and how long each is held, the
 * party it lets in, and the plots its rooms are drawn in. Only an adrift AI ship is ever boarded; a player's ship never
 * is, and its plot is never hostile. Pure.
 */
public final class BoardRules {
    private BoardRules() {}

    /** The ways in. */
    public enum Way {
        /** A ship with a Docking collar beside it in the Deep, nearly still. */
        COLLAR(4),
        /** On foot in the Deep or the air, at the prize's door. */
        HAND(8),
        /** Forcing the bay door of a prize that has settled on the ground. */
        BAY(6);

        /** Seconds of holding it open. */
        public final int seconds;

        Way(int seconds) {
            this.seconds = seconds;
        }
    }

    /** A collar joins within this many blocks... */
    public static final double COLLAR_RANGE = 10;
    /** ...while the boarding ship goes under this share of its top speed. */
    public static final double COLLAR_SPEED_SHARE = 0.2;
    /** A use counts as held while it repeats within this many ticks (the game repeats a held use every 4). */
    public static final int HOLD_GAP_TICKS = 10;
    /** Players reach a prize's door from this near. */
    public static final double DOOR_REACH = 6;
    /** At most this many boardings at once by default (the server option {@code boardings}): each is a plot. */
    public static final int MOST_AT_ONCE = 4;
    /** A hostile plot's rooms are cleared this long after its boarding ends. */
    public static final int CLEAR_AFTER_SECONDS = 60;
    /** With nobody of the party inside this long after someone was, it is repelled. */
    public static final int EMPTY_SECONDS = 10;
    /** The same while a ship's collar is joined to it: its crew walk to and fro, and may go back for something. */
    public static final int EMPTY_JOINED_SECONDS = 60;

    /** How long a prize may stand empty before its party is repelled. */
    public static int emptySeconds(boolean collarJoined) {
        return collarJoined ? EMPTY_JOINED_SECONDS : EMPTY_SECONDS;
    }

    /** A boarding lasts at most this long. */
    public static final int MOST_SECONDS = 10 * 60;
    /** The same by the ship's class: a bigger ship takes longer, and nobody runs out of time who keeps at it. */
    public static int mostSeconds(ShipClass c) {
        return switch (c) {
            case A -> MOST_SECONDS;
            case B -> MOST_SECONDS * 3 / 2;
            case C -> MOST_SECONDS * 2;
        };
    }

    /** They are told when so much of it is left. */
    public static final int LAST_SECONDS = 60;
    /** Each boarder may go back in this many times after a fall. */
    public static final int RETURNS = 1;

    /** The same with a medic at work aboard the ship whose collar is joined, or without. */
    public static int returns(boolean medic) {
        return medic ? RETURNS + 1 : RETURNS;
    }

    /** The first plot a boarding may use. Players' ships take plots from 1 up, one each, and never reach it. */
    public static final int FIRST_PLOT = 2_000 * 1000 + 1; // about 2 million blocks out: far past any ship's plot, near enough for a client to draw it true

    /** The plot of a boarding slot, from 0. */
    public static int plot(int slot) {
        if (slot < 0) throw new IllegalArgumentException("Slots start at 0: " + slot);
        return FIRST_PLOT + slot;
    }

    /** Whether a plot is in the range only boardings use. */
    public static boolean hostilePlot(int plot) {
        return plot >= FIRST_PLOT && plot < FIRST_PLOT + 64;
    }

    /** The next plot a player's ship may take after this one: never one of the boardings'. */
    public static int nextShipPlot(int last) {
        int next = last + 1;
        return hostilePlot(next) ? FIRST_PLOT + 64 : next;
    }

    /** Players a boarding party may have, by the prize's class. */
    public static int party(ShipClass c) {
        return switch (c) {
            case A -> 4;
            case B -> 6;
            case C -> 8;
        };
    }

    /** Companions each boarder may bring, and in all. */
    public static final int COMPANIONS_EACH = 2, COMPANIONS_MOST = 4;
    /** A boarder's companions this near cross with them. */
    public static final double COMPANION_REACH = 16;
    /** A doorway aboard: 2 wide and 3 high (the interiors' body rule). */
    public static final double DOOR_WIDE = 2, DOOR_HIGH = 3;

    /** Whether a body can pass a doorway aboard. Players' own bodies always do. */
    public static boolean fitsDoorway(double width, double height) {
        return width <= DOOR_WIDE && height <= DOOR_HIGH;
    }

    /** The way in for a prize: its collar way for a boarding ship beside it, else by its door on the ground or by hand. */
    public static Way way(boolean collar, boolean onGround) {
        return collar ? Way.COLLAR : onGround ? Way.BAY : Way.HAND;
    }

    /**
     * A held use: how many ticks have been held so far, given the last tick it was used and now. A gap longer than
     * {@link #HOLD_GAP_TICKS} starts it again.
     */
    public static int held(int heldSoFar, long lastUse, long now) {
        if (lastUse < 0 || now - lastUse > HOLD_GAP_TICKS) return 0;
        return heldSoFar + (int) (now - lastUse);
    }

    /** Whether a held use has been held long enough for its way. */
    public static boolean opened(Way w, int heldTicks) {
        return heldTicks >= w.seconds * 20;
    }
}
