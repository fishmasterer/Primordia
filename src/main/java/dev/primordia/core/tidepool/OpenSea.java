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
    /** The surface overhead is drawn this far round the eyes, in cells of so many blocks beyond the near water. */
    public static final int SURFACE = 64, CELL = 4;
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

    private static double unit(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
