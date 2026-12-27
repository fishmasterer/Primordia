package dev.primordia.core.civ.vehicle;

/**
 * Where the camera stands to look at what is on a Workshop's pad. Angles are those of the Shipyard's view: {@code yaw} goes
 * round the vehicle, from behind it at 0, and {@code pitch} is how steeply it is looked down on.
 *
 * @param x      the middle of what is looked at, in the world
 * @param facing the way the vehicle's nose points, as a yaw of the game's
 */
public record PadCamera(double x, double y, double z, double facing) {
    /** How tall the view is, in degrees, and the share of its height and width that a vehicle is given. */
    public static final double FOV = 45;
    private static final double HIGH = 0.8, WIDE = 0.86, NEAREST = 2.5;

    /** From the vehicle toward the eye. */
    public double[] out(double yaw, double pitch) {
        double a = Math.toRadians(yaw), b = Math.toRadians(pitch), f = Math.toRadians(-facing);
        double dx = -Math.cos(b) * Math.sin(a), dz = -Math.cos(b) * Math.cos(a);
        return new double[]{dx * Math.cos(f) + dz * Math.sin(f), Math.sin(b), -dx * Math.sin(f) + dz * Math.cos(f)};
    }

    public double[] eye(double yaw, double pitch, double away) {
        double[] d = out(yaw, pitch);
        return new double[]{x + d[0] * away, y + d[1] * away, z + d[2] * away};
    }

    /** The game's own yaw for a camera there that looks at the vehicle; its pitch is {@code pitch}. */
    public double look(double yaw) {
        double[] d = out(yaw, 0);
        return Math.toDegrees(Math.atan2(d[0], -d[2]));
    }

    /** How far off the eye is for something that reaches {@code radius} blocks from its middle to fit a screen {@code aspect} times as wide as high. */
    public static double fit(double radius, double aspect, double zoom) {
        double half = Math.tan(Math.toRadians(FOV) / 2);
        return Math.max(NEAREST, radius / half / Math.min(HIGH, WIDE * aspect) / zoom);
    }
}
