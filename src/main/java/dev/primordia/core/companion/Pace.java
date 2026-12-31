package dev.primordia.core.companion;

/**
 * How fast a body really went, for whoever is told just before it moves. By then the game has already set its old position to where it stands
 * ({@code ClientLevel.tickNonPassenger}, then the keys are read, then it moves), so a position less the old one is always nothing there.
 * This remembers where it stood the last time instead.
 */
public final class Pace {
    /** Further than this in a tick, blocks, it was put there. */
    static final double PUT = 3;

    private double x = Double.NaN, z, dx, dz;

    /** Told once a tick, before the body moves. */
    public void tick(double x, double z) {
        dx = Double.isNaN(this.x) ? 0 : x - this.x;
        dz = Double.isNaN(this.x) ? 0 : z - this.z;
        if (Math.hypot(dx, dz) > PUT) dx = dz = 0;
        this.x = x;
        this.z = z;
    }

    /** Blocks a tick over the ground. */
    public double speed() { return Math.hypot(dx, dz); }

    /** Which way, radians: 0 is +z and a quarter turn +x. */
    public double way() { return Math.atan2(dx, dz); }
}
