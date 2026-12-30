package dev.primordia.core.voyage;

/** Where things lie on the compass strip a captain sees on foot (docs/small-finds.md, "The compass"). Pure. */
public final class Bearings {
    private Bearings() {}

    /** How much of the round the strip shows, in degrees. */
    public static final double SPAN = 200;
    /** How far a pulse of the lens reaches, how far the nearest unfound find shows with none, and how long a pulse lasts. */
    public static final int PULSE_RANGE = 150, HINT_RANGE = 300, PULSE_TICKS = 1200;
    /** The most marks on the strip from one pulse. */
    public static final int MOST = 24;
    /** Nearer the middle than this, a mark says what it is. */
    public static final double NAMED = 9;

    /** What a mark is, in the order they are drawn: later ones over earlier. */
    public enum Mark {
        UNKNOWN, POD, FIND, CAMP, WRECK, NEST, HOME, BEACON, SHIP, GOAL;

        public final String id = name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Degrees right of where a player looks that a thing lies, -180 to 180. Yaw is the game's: 0 is south, 90 west. */
    public static double off(double dx, double dz, double yaw) {
        double to = Math.toDegrees(Math.atan2(-dx, dz));
        return wrap(to - yaw);
    }

    public static double wrap(double deg) {
        double d = (deg + 180) % 360;
        return (d < 0 ? d + 360 : d) - 180;
    }

    /** Whether something so far off to the side is on the strip. */
    public static boolean shown(double off) {
        return Math.abs(off) <= SPAN / 2;
    }

    /** Pixels from the strip's middle. */
    public static int at(double off, int width) {
        return (int) Math.round(off / SPAN * width);
    }
}
