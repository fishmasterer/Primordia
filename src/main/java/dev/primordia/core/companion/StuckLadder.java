package dev.primordia.core.companion;

/**
 * How an owned creature, tribe member or worker gets itself going again when it wants to go somewhere and isn't
 * getting there. One instance per creature; the entity calls {@link #check} every {@link #CHECK_TICKS} ticks and
 * carries out the {@link Step} it gets back.
 *
 * <p>Pattern from colony mods (MineColonies' pathing stuck handler, written fresh here): don't jump straight to a
 * teleport. Climb a ladder of ever stronger fixes, each a moment after the last failed, and step back down the
 * moment the creature makes progress again. Two things count as stuck:
 * <ul>
 *   <li>standing still while it has somewhere to go (snagged on a fence corner, a door, a gap too narrow for it, a
 *       pit);</li>
 *   <li>moving but getting nowhere: circling a node or pacing a ledge for {@link #CIRCLING_CHECKS} checks without
 *       getting a block nearer its goal <i>or</i> reaching a new node of its path. A long detour round a building
 *       moves along the path, so it is never mistaken for circling (0.24 playtest: creatures walking on flat ground
 *       were teleported).</li>
 * </ul>
 * After the last step it gives up and rests for {@link #REST_CHECKS} checks, so an unreachable goal costs nothing
 * for a while instead of a teleport every few seconds.
 *
 * <p>No Minecraft imports: the entity side ({@code Unstick}) does the steps.
 */
public final class StuckLadder {
    /** What to try now. */
    public enum Step {
        /** Nothing: it is fine, or resting after giving up. */
        NONE,
        /** Aim at the path's next node instead of this one: a new angle often clears a snag on a corner. */
        SKIP_NODE,
        /** Is it in a pit it can't walk out of? If so, scramble out onto open ground. */
        PIT_CHECK,
        /** A small hop to one side (alternating), to come off whatever it is caught on. */
        HOP_ASIDE,
        /** Throw the path away and find a new one from here. */
        REPATH,
        /** Land a few nodes further along its path, or near its goal, on ground its whole body fits. */
        TELEPORT,
        /** Stop trying for now. The ladder rests, then starts again from the bottom. */
        GIVE_UP
    }

    /** The entity checks this often. */
    public static final int CHECK_TICKS = 10;
    /** The check, counted in stalled checks, at which each step is tried. */
    public static final int SKIP_AT = 3, PIT_AT = 5, HOP_AT = 7, REPATH_AT = 10, HOP_AGAIN_AT = 13, TELEPORT_AT = 16, GIVE_UP_AT = 20;
    /** Checks it rests after giving up (20 seconds). */
    public static final int REST_CHECKS = 40;
    /** Moving but no closer for this many checks (15 seconds) counts as stuck. */
    public static final int CIRCLING_CHECKS = 30;
    /** It has to get this much closer to its goal for that to count as progress. */
    public static final double CLOSER = 1.0;

    private long goal;
    private double best = Double.MAX_VALUE;
    private int sinceCloser, stalls, rest;
    private boolean hopLeft;

    /**
     * One check.
     *
     * @param goalKey  something that names where it is going (a packed block position); 0 when it is going nowhere
     * @param distance how far it is from that goal now
     * @param moved    whether it moved, or advanced along its path, since the last check
     */
    public Step check(long goalKey, double distance, boolean moved) {
        return check(goalKey, distance, moved, false);
    }

    /**
     * One check, also told whether it reached a new node of its path since the last check ({@code advanced}): that is
     * progress even when the path winds away from the goal for a while.
     */
    public Step check(long goalKey, double distance, boolean moved, boolean advanced) {
        if (goalKey == 0) {
            clear();
            goal = 0;
            return Step.NONE;
        }
        if (goalKey != goal) { // a new trip: start fresh, resting or not
            clear();
            rest = 0;
            goal = goalKey;
        }
        if (distance <= best - CLOSER) {
            best = distance;
            sinceCloser = 0;
        } else if (advanced) {
            sinceCloser = 0;
        } else {
            sinceCloser++;
        }
        boolean progressing = moved && sinceCloser < CIRCLING_CHECKS;
        if (progressing) {
            stalls = 0;
            return Step.NONE;
        }
        if (rest > 0) {
            rest--;
            return Step.NONE;
        }
        stalls++;
        if (stalls == SKIP_AT) return Step.SKIP_NODE;
        if (stalls == PIT_AT) return Step.PIT_CHECK;
        if (stalls == HOP_AT || stalls == HOP_AGAIN_AT) {
            hopLeft = !hopLeft;
            return Step.HOP_ASIDE;
        }
        if (stalls == REPATH_AT) return Step.REPATH;
        if (stalls == TELEPORT_AT) return Step.TELEPORT;
        if (stalls >= GIVE_UP_AT) {
            clear();
            rest = REST_CHECKS;
            return Step.GIVE_UP;
        }
        return Step.NONE;
    }

    /** It got out some other way (climbed out of a pit, was carried, teleported): start from the bottom again. */
    public void escaped() {
        clear();
    }

    /** Which side the last {@link Step#HOP_ASIDE} meant: left of its heading, or right. */
    public boolean hopLeft() {
        return hopLeft;
    }

    /** Checks in a row it has been stuck. */
    public int stalls() {
        return stalls;
    }

    /** Whether it gave up on this trip and is resting. */
    public boolean resting() {
        return rest > 0;
    }

    private void clear() {
        stalls = 0;
        sinceCloser = 0;
        best = Double.MAX_VALUE;
    }
}
