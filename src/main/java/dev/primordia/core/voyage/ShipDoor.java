package dev.primordia.core.voyage;

import java.util.Locale;

/**
 * The bay door of a ship as a doorway anyone walks through upright: how large it is, and when it stands open. One rule says so for
 * the door's look, for what the display beside it reads, and for who may walk through, so that the three never disagree.
 */
public final class ShipDoor {
    private ShipDoor() {}

    /** How wide and high the doorway is, in blocks: the same outside on the hull and inside in the wall. */
    public static final double WIDE = 2, HIGH = 2.6;
    /** A ship that moves less than this in a tick, in blocks, stands still. */
    public static final double STILL = 0.003;

    /** Whether a ship's door stands open, or why it is shut. The first reason that holds is the one given. */
    public enum State {
        OPEN,
        /** It has no bay door, or it is no ship of a player's. */
        NONE, SPACE, DOCKED,
        /** The dry dock is at work on it. */
        WORK, CRIPPLED, FLYING,
        /** On the ground, but not at rest: it turns, creeps or has only just touched down. */
        MOVING,
        /** Its ramp is on its way down. */
        RAMP;

        /** What the display beside the door reads. */
        public String key() {
            return "voyage.door." + name().toLowerCase(Locale.ROOT);
        }

        public boolean open() {
            return this == OPEN;
        }
    }

    /**
     * @param door   whether it has a bay door at all and is a player's ship
     * @param ground whether it stands on the ground this tick, and has for long enough to count as landed
     * @param still  whether it neither moves nor turns
     * @param ramp   how far its ramp is up, 0 for all the way down
     */
    public static State state(boolean door, boolean space, boolean docked, boolean work, boolean crippled, boolean ground, boolean still, double ramp) {
        if (!door) return State.NONE;
        if (space) return State.SPACE;
        if (docked) return State.DOCKED;
        if (work) return State.WORK;
        if (crippled) return State.CRIPPLED;
        if (!ground) return State.FLYING;
        if (!still) return State.MOVING;
        return ramp > 0 ? State.RAMP : State.OPEN;
    }
}
