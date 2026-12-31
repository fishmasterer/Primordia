package dev.primordia.core.anim;

/**
 * How a body on its feet carries its weight, beside the steps it takes: it leans into a turn, sits back as it stops and goes nose down as
 * it sets off, and holds on to what it climbs.
 *
 * @param lean  the lean into a turn, radians, positive to the creature's right
 * @param tilt  how far its back is tipped by starting (below 0, nose down) and stopping (over 0), as rise over run
 * @param climb how much it hangs on a ladder or a vine, 0 to 1
 */
public record Carriage(double lean, double tilt, double climb) {
    public static final Carriage NONE = new Carriage(0, 0, 0);

    /** The furthest a body leans and tips. */
    public static final double MOST_LEAN = 0.24, MOST_TILT = 0.13;
    /** Lean for each unit of speed times turning (rig blocks a second, radians a second), and tilt for each unit of speeding up. */
    private static final double LEANS = 0.016, TILTS = 0.0045;

    /** The carriage from tick to tick. Each part is a spring that swings a little past its mark, which reads as weight. */
    static final class Moves {
        private double lean, prevLean, leaning, tilt, prevTilt, tipping, climb, prevClimb, was;

        /**
         * @param foot  how much the body is on its feet and free to lean, 0 to 1
         * @param ahead how fast it goes the way it faces, rig blocks a second, below 0 backwards
         * @param turn  how fast it turns, radians a second
         * @param climbs how much it hangs on a wall: 1 on a ladder, less on the face of a ledge
         */
        void tick(double foot, double ahead, double turn, double climbs) {
            prevLean = lean;
            prevTilt = tilt;
            prevClimb = climb;
            double faster = (ahead - was) * 20;
            was = ahead;
            leaning += (90 * (foot * most(LEANS * ahead * turn, MOST_LEAN) - lean) - 13 * leaning) / 20;
            lean = most(lean + leaning / 20, MOST_LEAN * 1.2);
            tipping += (110 * (foot * most(-TILTS * faster, MOST_TILT) - tilt) - 12 * tipping) / 20;
            tilt = most(tilt + tipping / 20, MOST_TILT * 1.2);
            climb += (climbs - climb) * (climbs > 0 && climbs < 1 ? 0.45 : 0.3); // up a ledge there is less time
            if (climbs == 0 && climb < 1e-3) climb = 0;
        }

        Carriage at(double pt) {
            return new Carriage(prevLean + (lean - prevLean) * pt, prevTilt + (tilt - prevTilt) * pt, prevClimb + (climb - prevClimb) * pt);
        }

        private static double most(double v, double most) { return Math.max(-most, Math.min(most, v)); }
    }
}
