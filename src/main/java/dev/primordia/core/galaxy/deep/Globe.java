package dev.primordia.core.galaxy.deep;

/** The surface of a ball: what is at each spot, by the way to it from the ball's middle, as a unit. */
public interface Globe {
    Spot at(double[] way);

    /** How far out the ball reaches that way, as a share of its radius: 1 all over for one that is round. */
    default double shape(double[] way) {
        return 1;
    }

    /**
     * One spot.
     *
     * @param height in steps
     * @param rise   the same unrounded, 0 at the shore or the lowest land to 1 on the peaks
     * @param shines whether it shines by itself, as lava does
     * @param lamps  the colour of the lit windows there at night, or -1 for none
     */
    record Spot(int height, double rise, int rgb, boolean shines, int lamps) {
        Spot(int height, double rise, int rgb, boolean shines) {
            this(height, rise, rgb, shines, -1);
        }
    }
}
