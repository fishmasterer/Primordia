package dev.primordia.core.civ.rival;

/** The ground a place takes, from its middle: {@code x} blocks to the east and west, {@code z} to the north and south. */
public record Extent(int x, int z) {
    public static Extent square(int half) {
        return new Extent(half, half);
    }

    /** The further of the two: how far any of it is from its middle, along an axis. */
    public int most() {
        return Math.max(x, z);
    }

    public Extent wider(int by) {
        return new Extent(x + by, z + by);
    }

    /** How many blocks outside it a spot is; 0 or less on it. */
    public double out(double dx, double dz) {
        return Math.max(Math.abs(dx) - x, Math.abs(dz) - z);
    }
}
