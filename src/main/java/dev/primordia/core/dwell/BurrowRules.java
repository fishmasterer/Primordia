package dev.primordia.core.dwell;

/**
 * Burrowing: a body with claws that dig pushes a tunnel through soft ground, a block at a time and as wide as itself.
 * Pure; what may be dug, and where, is {@code dwell.Burrowing}.
 */
public final class BurrowRules {
    private BurrowRules() {}

    /** Ticks for a block of tunnel. */
    public static final int BLOCK_TICKS = 10;
    /** It stops this far short of anything built. */
    public static final int CLEAR_OF_BUILT = 3;
    /** The pack that follows this near gets through too, as long as it is no wider and no taller than this. */
    public static final double PACK_NEAR = 12, WIDEST = 1.9, TALLEST = 2.9;
    /** Looking further up or down than {@code SLOPE} degrees digs a step up or down, and further down than {@code STRAIGHT} straight down. */
    public static final double SLOPE = 30, STRAIGHT = 65;

    /** Which way it digs: a step along {@code dx} or {@code dz}, and {@code dy} up or down with it. */
    public record Way(int dx, int dy, int dz) {}

    /** The way for whoever looks along {@code yaw} and {@code pitch}, in degrees. */
    public static Way way(double yaw, double pitch) {
        if (pitch > STRAIGHT) return new Way(0, -1, 0);
        int dy = pitch > SLOPE ? -1 : pitch < -SLOPE ? 1 : 0;
        return switch (Math.floorMod((int) Math.round(yaw / 90), 4)) {
            case 0 -> new Way(0, dy, 1);
            case 1 -> new Way(-1, dy, 0);
            case 2 -> new Way(0, dy, -1);
            default -> new Way(1, dy, 0);
        };
    }
}
