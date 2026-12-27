package dev.primordia.core.ground;

import java.util.SplittableRandom;

/** Where feet have worn the land round a wild nest: a bare patch about it, and a winding path from it to water. */
public final class Trail {
    /** How many steps of wear there are, the last nearly bare; and how far to either side of its middle a path goes. */
    public static final int STEPS = 4;
    public static final double HALF = 1.5, PATCH = 5;
    /** The furthest water a herd walks to. */
    public static final int REACH = 40;

    private final double ax, az, dx, dz, length, wave, slow;

    /** A path between two places. {@code seed} bends it its own way, the same each time. */
    public Trail(double ax, double az, double bx, double bz, long seed) {
        this.ax = ax;
        this.az = az;
        length = Math.hypot(bx - ax, bz - az);
        dx = length == 0 ? 0 : (bx - ax) / length;
        dz = length == 0 ? 0 : (bz - az) / length;
        SplittableRandom r = new SplittableRandom(seed);
        wave = r.nextDouble() * Math.PI * 2;
        slow = r.nextDouble() * Math.PI * 2;
    }

    public double length() { return length; }

    /** How far to the side its middle is, {@code s} blocks along. It begins and ends where it should. */
    double bend(double s) {
        double ends = Math.max(0, Math.min(1, Math.min(s, length - s) / 7));
        return ends * (Math.sin(s * 0.27 + wave) * 0.9 + Math.sin(s * 0.11 + slow) * 1.9);
    }

    /** How worn a place is by it, 0 to 1. */
    public double wear(double x, double z) {
        double s = (x - ax) * dx + (z - az) * dz, side = -(x - ax) * dz + (z - az) * dx;
        if (s < -0.5 || s > length + 0.5) return 0;
        double off = Math.abs(side - bend(s)) / HALF;
        return off >= 1 ? 0 : 1 - off * off;
    }

    /** How worn the ground is this far from a nest. */
    public static double patch(double far) { return far >= PATCH ? 0 : Math.min(1, 1.25 * (1 - far / PATCH)); }

    /** The step of a wear, 0 for none to {@link #STEPS}. */
    public static int step(double wear) { return (int) Math.max(0, Math.min(STEPS, Math.ceil(wear * STEPS - 0.25))); }
}
