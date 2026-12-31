package dev.primordia.core.moment;

/**
 * The times of the space stage's big moments (docs/space-moments.md), as {@link CityBeats} has a town's. Each has a whole version, for the
 * first time, and a short one, which is its end.
 */
public final class VoyageBeats {
    private VoyageBeats() {}

    /** A kind of moment. A new one goes last: its place is what is sent. */
    public enum Kind {
        /** A player's first planet: the ship comes down, they step out, their card comes. */
        LANDING(7, 7, 5.5, -1, 0),
        /** A colony is founded: the kit, the ring and the first plots from above, the card. */
        COLONY(7, 3, 5, 2.5, 64),
        /** A world comes to life: the ring rolls out, then the ground among its colonists. */
        LIFE(9, 3, 5, 0.6, 96),
        /** A star is won: where it was decided, then its ring from above ({@link StarBeats}, which has its ring). */
        STAR(8, 3, 5.7, -1, 0),
        /** An empire gives up a star or more of its own accord: only a card. */
        CEDED(5, 5, 0, -1, 0),
        /** An empire that has only heard of a town meets it ({@link GreetBeats}): it plays over play and has no card. */
        GREET(11, 11, 0, -1, 0),
        /** A town lights the Kiln ({@link KilnBeats}): the hearth, the fires and the column, then the galaxy from above. */
        KILN(14, 6, 12, KilnBeats.LEANS, 48),
        /** The Kindling wakes one of the Gloam's worlds ({@link WakeBeats}). The whole of it is for the last of the five; its light runs round the planet, seen from above. */
        WOKEN(10, 3, 7, -1, 0),
        /** The way through the Gloam's space ({@link CrossBeats}): it plays over play and has no card. */
        CROSSING(CrossBeats.LENGTH, CrossBeats.LENGTH, 0, -1, 0),
        /** An empire is won at its headquarters ({@link HomeBeats}). The short one is what somebody elsewhere sees: all but the leader's hall. */
        HOME(12, 12 - HomeBeats.OVER, 9, -1, 0),
        /** The Gloam raid a colony ({@link RaidBeats}): it plays over play for as long as the fight, so these are only the dark's coming and the card of the first. */
        RAID(8, 8, 0, -1, 0);

        /** Seconds of the whole and of the short one, and in the whole one when its card comes and its ring sets out; -1 for none. */
        public final double length, brief, card, turns;
        /** How far its ring runs, in blocks. */
        public final double far;

        Kind(double length, double brief, double card, double turns, double far) {
            this.length = length;
            this.brief = brief;
            this.card = card;
            this.turns = turns;
            this.far = far;
        }

        /** The second it begins at: the short one is the last of the whole. */
        public double from(boolean first) { return first ? 0 : length - brief; }

        /** When its card comes, never before the short one has begun. */
        public double cardAt(boolean first) { return Math.max(card, from(first) + (first ? 0 : 0.6)); }

        /** Its ring round a place, over before it ends. Not for a kind that has none. */
        public LightRing ring(double x, double y, double z, boolean first) {
            double at = Math.max(turns, from(first) + (first ? 0 : LightRing.LEADS));
            return new LightRing(x, y, z, far, at, Math.min(LightRing.seconds(far), length - 0.4 - at));
        }
    }

    /** How far the ring runs when a planet rises to a level short of Living, with the player at the controls; 0 for Barren. */
    public static int risesFar(int level) { return level <= 0 ? 0 : level == 1 ? 48 : 96; }

    /**
     * Whether a player is at rest, so that a moment may take their view: on the ground or in water, or held up by a ship or by flight of their own
     * and all but still. One who falls, or moves through the air, isn't.
     *
     * @param speed how far they move a tick, squared
     */
    public static boolean rests(boolean stands, boolean held, double speed) { return stands || held && speed < 0.0025; }
}
