package dev.primordia.core.tidepool;

/**
 * The sea as a creature sees it once it has left the Tide Pool: far and clear near the surface, bluer, dimmer and closer
 * the deeper it dives, and never black to a body that swims. Only for the client: no rule reads any of it.
 */
public final class OpenSea {
    private OpenSea() {}

    /** Blocks under the surface to which daylight comes down whole, those where the least is left, and that least. */
    private static final double BRIGHT = 10, DEEP = 60, LEAST = 0.35;
    /** Blocks a swimmer sees: by day near the surface, and where no light comes at all. */
    private static final double FAR = 112, NEAR = 44;
    /** What a body with no fin or gill has of that. */
    private static final double UNUSED = 0.6;

    /** How far up the surface is looked for, in blocks: past this the water counts as a cave's. */
    public static final int LOOK_UP = 72;
    /** The surface is drawn this far round the eyes, as far as a creature ever sees in water; past the near water in cells of so many blocks. */
    public static final int SURFACE = (int) FAR, CELL = 8;
    /** How solid the game's own water is drawn, of 1, so that a creature sees through its surface from both sides. */
    public static final double THIN = 0.55;
    /** The share of the way between air and water the view goes in a tick, as the eyes go under or come up. */
    public static final double DIP = 0.1;
    /** The longest shaft of sun, in blocks. */
    public static final double SHAFT = 26;

    /** How much daylight reaches this far down through open water, 1 at the top to {@link #LEAST}. */
    public static double daylight(double deep) {
        double t = unit((deep - BRIGHT) / (DEEP - BRIGHT));
        return 1 - (1 - LEAST) * t * t * (3 - 2 * t);
    }

    /** Blocks to where nothing shows any more. {@code day} and {@code open} from 0 to 1, as in {@link PoolLight#water}. */
    public static double murk(double day, double open, boolean swims) {
        double light = unit(open) * (0.45 + 0.55 * unit(day));
        return (NEAR + (FAR - NEAR) * light) * (swims ? 1 : UNUSED);
    }

    /** How much brighter than the game's own light the eyes see things in the water, 0 to 1. */
    public static double sight(double day, double open, boolean swims) {
        return (0.26 + 0.34 * unit(day) * unit(open)) * (swims ? 1 : 0.4);
    }

    /** How clearly the world above shows through the surface from below, 0 to 1, looking up this steeply: not at all along it, as under real water. */
    public static double seen(double up) {
        double t = unit((up - 0.08) / 0.42);
        return t * t * (3 - 2 * t);
    }

    /** How solid the water's own colour lies on the surface from below, where the world above shows this clearly. */
    public static double veil(double seen) {
        return 0.62 - 0.52 * unit(seen);
    }

    /** How strong the ripples on the surface are from below, where the world above shows this clearly. */
    public static double ripples(double seen) {
        return 0.8 - 0.4 * unit(seen);
    }

    /** How solid the sea's colour lies on the surface from above, and how strong the ripples are there: the same water from both sides. */
    public static final double TINT = 0.32, GLINT = 0.38;

    /** What is left of the surface this far off, 0 to 1, where it is drawn out to {@code reach}: it goes slowly, so no edge shows. */
    public static double fade(double distance, double reach) {
        double t = unit((reach - distance) / (reach * 0.35));
        return t * t * (3 - 2 * t);
    }

    /**
     * How much of the water's view the eyes have, 0 to 1, when they have been going under or coming up for this share of the
     * way. At the surface it is half: from above, the water already hid that much of what is in it.
     */
    public static double dipped(double way, boolean under) {
        return under ? 0.5 + 0.5 * unit(way) : 0.5 * unit(way);
    }

    /** How far one sees while the view changes between air and water: {@code under} from 0 to 1. Even steps to the eye, not in blocks. */
    public static double between(double air, double water, double under) {
        return Math.exp(Math.log(Math.max(1, air)) * (1 - unit(under)) + Math.log(Math.max(1, water)) * unit(under));
    }

    private static double unit(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
