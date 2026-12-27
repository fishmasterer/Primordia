package dev.primordia.core.moment;

/**
 * Where the ship's opening plays: the Nest (the middle of its block, at the block's floor) and the middle of the pool's
 * surface beside it. The scene is written looking from the Nest over the pool, and turned to face that way in the world:
 * {@code side} is to the right, {@code ahead} toward the pool.
 */
public record Place(double x, double y, double z, double poolX, double water, double poolZ, double bed) {
    private double fx() { return dist() < 0.01 ? 0 : (poolX - x) / dist(); }

    private double fz() { return dist() < 0.01 ? -1 : (poolZ - z) / dist(); }

    public double dist() { return Math.hypot(poolX - x, poolZ - z); }

    /** A point by the Nest, in the world. */
    public double[] at(double side, double up, double ahead) {
        return new double[]{x - fz() * side + fx() * ahead, y + up, z + fx() * side + fz() * ahead};
    }

    /** A direction, in the world. */
    double[] way(double side, double up, double ahead) {
        return new double[]{-fz() * side + fx() * ahead, up, fx() * side + fz() * ahead};
    }

    /** The same Nest with everything round it turned, in radians. */
    public Place turned(double by) {
        double dx = poolX - x, dz = poolZ - z, c = Math.cos(by), s = Math.sin(by);
        return new Place(x, y, z, x + dx * c - dz * s, water, z + dx * s + dz * c, bed);
    }

    /** How far the scene is turned in the world, in radians round the up axis; 0 looks north. */
    public double turn() { return Math.atan2(-fx(), -fz()); }
}
