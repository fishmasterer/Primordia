package dev.primordia.core.voyage.ship;

/**
 * How a ship's flight feels in its rooms, which are a world of their own: where the ship is between two of the server's
 * messages, how loud its engines are in there, how hard it shakes, and how the picture goes dark at a door. Looks and
 * sounds only.
 */
public final class RideRules {
    private RideRules() {}

    /** Ticks between two messages of where the ship is. */
    public static final int EVERY = 4;
    /** Ticks without a message after which nothing is known of the ship any more. */
    public static final int STALE = 40;
    /** A step longer than this is a jump, a warp or a recall: it isn't smoothed. */
    public static final double JUMP = 64;
    /** Ticks a door takes to go dark, and to clear again. */
    public static final int FADE = 6;

    /** Where a ship is and which way it points. */
    public record Place(double x, double y, double z, float yaw) {}

    /** A place on the way from one to the next, turning the short way round; {@code k} from 0 to 1. */
    public static Place between(Place from, Place to, double k) {
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        if (k >= 1 || dx * dx + dy * dy + dz * dz > JUMP * JUMP) return to;
        k = Math.max(0, k);
        float turn = to.yaw - from.yaw;
        turn -= 360f * Math.round(turn / 360f);
        return new Place(from.x + dx * k, from.y + dy * k, from.z + dz * k, (float) (from.yaw + turn * k));
    }

    // ---- leaning ----------------------------------------------------------------------------------------------

    /** How far the ship leans, seen from inside, in degrees: its nose up, and its right side down. */
    public record Lean(double nose, double bank) {
        public static final Lean NONE = new Lean(0, 0);

        /** On the way to another, by a share of what is left. */
        public Lean toward(Lean to, double k) {
            return new Lean(nose + (to.nose - nose) * k, bank + (to.bank - bank) * k);
        }
    }

    /** The share of the way to where it should lean that it goes each tick. */
    public static final double LEAN = 0.12;

    /**
     * How a ship leans that turns by this many degrees a tick, to its right, and goes this far up and along in one. It is
     * what those outside see, but gentler: the whole view tips with it.
     */
    public static Lean lean(double turn, double up, double along) {
        double nose = Math.toDegrees(Math.atan2(up, Math.max(0.3, along))) * 0.3;
        return new Lean(Math.max(-12, Math.min(12, nose)), Math.max(-14, Math.min(14, turn * 2.2)));
    }

    // ---- sound ------------------------------------------------------------------------------------------------

    /** How loud the engines are inside, 0 to 1, for a thrust of 0 (nobody at the helm) to 1. */
    public static double hum(double thrust) {
        return thrust <= 0 ? 0.12 : 0.2 + 0.45 * clamp(thrust);
    }

    /** How high they sound. */
    public static double pitch(double thrust, boolean boost, double warp) {
        return 0.55 + 0.45 * clamp(thrust) + (boost ? 0.12 : 0) + 0.5 * clamp(warp);
    }

    /** How loud the wind is along the hull, 0 to 1, at a speed in blocks a second. There is none in space. */
    public static double wind(double speed, boolean air) {
        return air ? 0.7 * clamp((speed - 6) / 24) : 0;
    }

    // ---- shaking ----------------------------------------------------------------------------------------------

    /** How hard the ship shakes by itself, 0 to 1: a little on a boost under way, and more and more as a warp charges. */
    public static double rumble(boolean boost, double thrust, double warp) {
        return Math.max(boost && thrust > 0.3 ? 0.07 : 0, warp <= 0 ? 0 : 0.05 + 0.2 * clamp(warp));
    }

    /** How hard a hit is felt, 0 to 1, by the share of the whole hull it took. */
    public static double jolt(double share) {
        return share <= 0 ? 0 : Math.min(1, 0.25 + 3 * share);
    }

    /** Ticks the lamps flicker after a hit. */
    public static final int FLICKER = 10;

    /** How dark it is this many ticks after a hit, 0 to 1: two blinks, the second fainter. */
    public static double dark(double age, double jolt) {
        if (age < 0 || age >= FLICKER || jolt <= 0) return 0;
        double part = age / FLICKER * 2, blink = Math.sin(Math.PI * (part % 1));
        return 0.5 * clamp(jolt) * blink * (part < 1 ? 1 : 0.5);
    }

    // ---- the door ---------------------------------------------------------------------------------------------

    /**
     * How dark the screen is at a door, 0 to 1.
     *
     * @param out ticks since it began to go dark
     * @param in  ticks since it began to clear, or less than 0 while whoever goes through isn't there yet
     */
    public static double shade(double out, double in) {
        return in >= 0 ? clamp(1 - in / FADE) : clamp(out / FADE);
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
