package dev.primordia.core.fx;

/** Draws light, which only adds to what is behind it. Places are the world's, less the view's; {@code k} is how strong, 0 to 1. */
public interface LightPen {
    /** A soft round glow that faces the view. */
    void glow(double x, double y, double z, double r, int rgb, double k);

    /** A small square of light, white-hot in its middle. */
    void spark(double x, double y, double z, double size, int hot, int rgb, double k);

    /** A ring on the ground that stands up a little. */
    void ring(double x, double y, double z, double r, double wide, double high, int rgb, double k);

    /** A straight beam between two places. {@code far} is how strong it is at its second end, of {@code k}. */
    void beam(double ax, double ay, double az, double bx, double by, double bz, double wide, int rgb, double k, double far);

    /** A square of a picture that faces the view, so far right and up from its middle. */
    void pixel(double x, double y, double z, double right, double up, double size, int rgb, double k);
}
