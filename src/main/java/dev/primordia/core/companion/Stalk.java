package dev.primordia.core.companion;

import dev.primordia.core.anim.Personality;
import dev.primordia.core.companion.PackPlaces.Place;

/**
 * A pack reading its owner's stalk. While the owner is low and faces something wild, the pack stops, drops low and waits;
 * only the owner's own strike sends it in. This half decides when that begins and ends and where each one waits; pure
 * rules, one of these for each player.
 */
public final class Stalk {
    /** The owner sees what they stalk within this many blocks, and the pack lets it go beyond the second. */
    public static final double RANGE = 24, KEEP = 32;
    /** Ticks the owner keeps it up before the pack takes it for a stalk, and stands before it is over. */
    public static final int BEGINS = 20, STANDS = 40;
    /** Backing off this much further than the nearest they came is walking away, blocks. */
    public static final double WALKS_OFF = 7;
    /** How long after the strike the pack still goes in by its plan. */
    public static final int STRIKE_LASTS = 300;
    /** How far off the line of sight still counts as facing it, degrees. */
    public static final double FACING = 20;

    public enum Phase { NONE, HOLD, STRIKE }

    /**
     * What there is to see now.
     *
     * @param faces    the owner looks at the same wild creature as before, and does nothing else (mine, feed, win one over)
     * @param struck   they have just hit it, or one beside it
     * @param broken   the owner or a packmate was attacked, or a whistle order came
     */
    public record Seen(boolean low, boolean sprints, boolean faces, double distance, boolean there, boolean struck, boolean broken) {}

    private Phase phase = Phase.NONE;
    private int faced, stood, struckFor;
    private double nearest;
    /** After an order or a fight they have to stand up before the pack reads them again. */
    private boolean over;

    public Phase phase() { return phase; }

    /** Ticks since the owner struck. */
    public int struckFor() { return struckFor; }

    /** What they face has changed to another: it starts at that one's own distance. */
    public void turnsTo(double distance) {
        nearest = distance;
        if (phase == Phase.NONE) faced = 0;
    }

    public Phase tick(Seen s, int ticks) {
        if (!s.low()) over = false;
        switch (phase) {
            case NONE -> {
                faced = s.low() && !s.sprints() && s.faces() && s.there() && !over && !s.broken() ? faced + ticks : 0;
                if (faced >= BEGINS) {
                    phase = Phase.HOLD;
                    stood = 0;
                    nearest = s.distance();
                }
            }
            case HOLD -> {
                nearest = Math.min(nearest, s.distance());
                stood = s.low() ? 0 : stood + ticks;
                if (s.struck()) {
                    phase = Phase.STRIKE;
                    struckFor = 0;
                } else if (s.broken()) {
                    end();
                    over = s.low();
                } else if (!s.there() || s.sprints() || stood >= STANDS || s.distance() > KEEP || s.distance() > nearest + WALKS_OFF) end();
            }
            case STRIKE -> {
                struckFor += ticks;
                if (!s.there() || struckFor >= STRIKE_LASTS) end();
            }
        }
        return phase;
    }

    public void end() {
        phase = Phase.NONE;
        faced = stood = struckFor = 0;
    }

    /** A whistle order: the stalk is off until the owner stands up. */
    public void called() {
        end();
        over = true;
    }

    // ---- where each waits ----------------------------------------------------------------------------------------

    /** A ring this wide of the prey is walked round rather than through, blocks; one step round it, degrees. */
    private static final double ROUND = 13, STEP = 45;

    /**
     * Where one waits, relative to the prey, for an owner at {@code (ox, oz)} from it.
     *
     * @param softly padded feet: it creeps closest
     * @param slot   which of the pack it is, so two don't share a spot: even ones go left, odd ones right
     * @param shy    a kind that has knocked it out before
     */
    public static double[] spot(Place place, Personality nature, boolean softly, boolean shy, int slot, double ox, double oz) {
        double far = Math.max(1, Math.hypot(ox, oz)), ux = ox / far, uz = oz / far, side = (slot & 1) == 0 ? 1 : -1;
        int more = slot / 2;
        double off = shy ? 3 : 0;
        // Beside and behind the owner.
        double back, aside;
        switch (place) {
            case FRONT -> { back = off; aside = 2 + more; }
            case RANGE -> { back = 3 + off; aside = 1.5 + more; }
            case FAR -> { back = 8 + off; aside = more; }
            default -> {
                // Round the prey: this many degrees from the owner, this far off.
                double round = switch (place) {
                    case CIRCLE -> 165 - 25 * more;
                    case BEHIND -> 110 - 20 * more;
                    default -> 70 + 18 * more;
                };
                double r = place == Place.CIRCLE ? 13 : place == Place.BEHIND ? 11 : 9;
                if (softly) r = 6;
                if (nature == Personality.PLAYFUL) r *= 0.75;
                if (nature == Personality.SKITTISH) { // nearer its owner, further from the prey
                    round *= 0.65;
                    r *= 1.2;
                }
                r = Math.max(4, r + off);
                return polar(MoveRules.yawToward(ox, oz) + side * round, r);
            }
        }
        if (nature == Personality.PLAYFUL) back -= 1;
        if (nature == Personality.SKITTISH) aside = Math.min(aside, 1.5);
        return new double[] {ox + ux * back - uz * aside * side, oz + uz * back + ux * aside * side};
    }

    private static double[] polar(double yaw, double r) {
        double a = Math.toRadians(yaw);
        return new double[] {-Math.sin(a) * r, Math.cos(a) * r};
    }

    /** The next leg from {@code from} to {@code to}, both relative to the prey: round it in a wide ring, never through it. */
    public static double[] leg(double fromX, double fromZ, double toX, double toZ) {
        double here = MoveRules.yawToward(fromX, fromZ), turn = MoveRules.wrap(MoveRules.yawToward(toX, toZ) - here);
        if (Math.abs(turn) <= STEP + 5) return new double[] {toX, toZ};
        double r = Math.max(ROUND, Math.hypot(toX, toZ));
        return polar(here + Math.signum(turn) * STEP, r);
    }

    /** Whether a mob facing {@code yaw} has its back or side to {@code (dx, dz)} from it. */
    public static boolean looksAway(double yaw, double dx, double dz) {
        return Math.abs(MoveRules.wrap(MoveRules.yawToward(dx, dz) - yaw)) > 80;
    }
}
