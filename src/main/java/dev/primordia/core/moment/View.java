package dev.primordia.core.moment;

/**
 * What the player's screen shows for one frame of a moment.
 *
 * @param own   how far the player's own view has come back: 0 the moment places it, 1 it is theirs again
 * @param look  whether the mouse turns the view ({@code yaw} and {@code pitch} are ignored then)
 * @param body  whether the player's own body is in the picture (a view from outside it)
 * @param fov   degrees up and down, or 0 to leave the player's own
 * @param shake how hard the picture shakes, in degrees; the screen shake setting scales it
 * @param bars  the black bars above and below, 0 to 1
 */
public record View(double x, double y, double z, double yaw, double pitch, double roll, double fov, double own, boolean look, boolean body,
                   double shake, double bars, double black, double white) {
    /** A view from one point toward another. */
    public static View at(double[] eye, double[] to, double fov) {
        return toward(eye, new double[]{to[0] - eye[0], to[1] - eye[1], to[2] - eye[2]}, fov);
    }

    public static View toward(double[] eye, double[] d, double fov) {
        double flat = Math.hypot(d[0], d[2]);
        return new View(eye[0], eye[1], eye[2], Math.toDegrees(Math.atan2(-d[0], d[2])), -Math.toDegrees(Math.atan2(d[1], flat)), 0, fov, 0, false, false, 0, 1, 0, 0);
    }

    public View roll(double degrees) { return new View(x, y, z, yaw, pitch, degrees, fov, own, look, body, shake, bars, black, white); }

    public View looking() { return new View(x, y, z, yaw, pitch, roll, fov, own, true, body, shake, bars, black, white); }

    public View outside() { return new View(x, y, z, yaw, pitch, roll, fov, own, look, true, shake, bars, black, white); }

    public View shaken(double degrees) { return new View(x, y, z, yaw, pitch, roll, fov, own, look, body, degrees, bars, black, white); }

    public View bars(double k) { return new View(x, y, z, yaw, pitch, roll, fov, own, look, body, shake, k, black, white); }

    public View faded(double toBlack, double toWhite) { return new View(x, y, z, yaw, pitch, roll, fov, own, look, body, shake, bars, toBlack, toWhite); }

    public View own(double k) { return new View(x, y, z, yaw, pitch, roll, fov, k, look, body, shake, bars, black, white); }
}
