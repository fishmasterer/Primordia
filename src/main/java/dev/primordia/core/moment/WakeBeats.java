package dev.primordia.core.moment;

/**
 * When and where everything is as the Kindling wakes one of the Gloam's worlds ({@link VoyageBeats.Kind#WOKEN}). The fifth has all of it: the
 * beam, the light that runs round the planet with land and sea behind it, and the other four lit behind. The first four have only its end, where
 * the row of lights grows by one. Places are right, up and away from the viewer, in the planet's radii from its middle.
 */
public final class WakeBeats {
    private WakeBeats() {}

    /** The beam sets out and arrives, the light runs round the planet, and the planet's own light goes up over it. */
    public static final double BEAM = 1, STRUCK = 1.8, ROUND = 5.2, RISES = 5.6;
    /** The row's newest light in the short version, which begins at 7. */
    public static final double ADDS = 7.7;

    /** How far off the eye is, and where the planet stands from the middle of the picture, in its radii. */
    public static final double OFF = 3.4, RIGHT = 0.42, UP = 0.06;

    /** The way out from the planet's middle to where the beam comes down, on the side that faces the ship. */
    public static final double[] STRIKES = unit(-0.42, 0.12, -0.9);
    /** The way its sun is. */
    public static final double[] SUN = unit(-0.55, 0.6, -0.6);
    /** The ship: its place in the picture and how long it is. */
    public static final double[] SHIP = {-1.0, -0.56, -1.5};
    public static final double SHIP_LONG = 0.62;

    /** The other worlds, in the order their lights come: place and size. */
    public static final double[][] ROW = {{-3.3, 1.9, 5, 0.27}, {-2.5, 1.6, 5.6, 0.29}, {-1.75, 2.35, 6.4, 0.23}, {-2.75, 0.65, 5, 0.25}};

    private static double[] unit(double x, double y, double z) {
        double d = Math.sqrt(x * x + y * y + z * z);
        return new double[]{x / d, y / d, z / d};
    }

    /** How far round the planet the light is from where the beam struck, in radians: 0 to half way round, which is all of it. */
    public static double front(double t) {
        double u = Ease.line(STRUCK, ROUND, t);
        return Math.PI * u * (0.7 + 0.3 * u); // slowest where it is seen best
    }

    /** How bright the light's edge is. */
    public static double edge(double t) { return Ease.soft(STRUCK, STRUCK + 0.2, t) * (1 - Ease.soft(ROUND - 0.6, ROUND, t)); }

    /** How strong the Kindling's beam is, and how far along it has come. */
    public static double beam(double t) { return Ease.soft(BEAM, BEAM + 0.2, t) * (1 - Ease.soft(ROUND - 0.4, ROUND + 0.4, t)); }

    public static double along(double t) { return Ease.line(BEAM, STRUCK, t); }

    /** How far up the light over this planet is. */
    public static double own(boolean whole, double t) { return whole ? Ease.out(RISES, RISES + 0.7, t) : Ease.out(ADDS, ADDS + 0.7, t); }
}
