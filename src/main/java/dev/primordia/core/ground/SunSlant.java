package dev.primordia.core.ground;

/**
 * Which way a body's shadow falls and how dark it is, from the hour and how open the sky is above it. Under the open sky the
 * shadow leans away from the sun, or from the moon at night. Under leaves, a roof or rain clouds it draws in under the body
 * and grows faint, and in a cave only that faint shade is left.
 *
 * @param dx, dz how far the shadow moves over the ground for each block of height
 * @param alpha  how dark it is, 0 to 1
 */
public record SunSlant(double dx, double dz, double alpha) {
    /** The longest a shadow gets: this many blocks for each block of height. */
    public static final double LONGEST = 1.6;
    /** The sun's path leans this much to the south, so that a body seen at noon still has a shape on the ground. */
    public static final double TILT = 0.28;
    /** How dark: under the sun, under the moon, and with no light from one side. */
    static final double SUN = 0.46, MOON = 0.30, SHADE = 0.24;
    /** The sun or moon gives a shadow a direction once it is this high (the sine of its height), and fully at {@link #HIGH}. */
    static final double LOW = 0.06, HIGH = 0.30;

    /**
     * @param sunAngle where the sun is, in radians: 0 at noon, a quarter turn at sunset (the level's own sun angle)
     * @param open     0 under a roof or thick cloud to 1 under the open sky
     */
    public static SunSlant of(double sunAngle, double open) {
        // The sun goes from east (+x) at dawn over the top to west (-x).
        double x = -Math.sin(sunAngle), y = Math.cos(sunAngle);
        boolean moon = y < 0;
        if (moon) {
            x = -x;
            y = -y;
        }
        double side = smooth((y - LOW) / (HIGH - LOW)) * Math.max(0, Math.min(1, open));
        double sx = -x / Math.max(y, 1e-3), sz = -TILT / Math.max(y, 0.35);
        double len = Math.hypot(sx, sz), k = (len > LONGEST ? LONGEST / len : 1) * side;
        return new SunSlant(sx * k, sz * k, SHADE + ((moon ? MOON : SUN) - SHADE) * side);
    }

    static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }
}
