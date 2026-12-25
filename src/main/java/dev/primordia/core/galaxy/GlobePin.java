package dev.primordia.core.galaxy;

import java.util.List;
import java.util.Optional;

/**
 * A place of yours on a planet, marked on its globe on the galaxy map and in flight: where on its square of land it is,
 * as a share of how far the land reaches each way, east and south from its middle.
 */
public record GlobePin(Kind kind, double east, double south) {
    /** What is marked, the ones that matter most first. Sent by number: add new ones at the end. */
    public enum Kind { PAD, TOWN, OUTPOST, FIND }

    private static final int STEPS = (1 << 14) - 2;

    /** A place at x and z from the middle of land that reaches {@code half} each way. Empty beyond it: that is over no spot of the globe. */
    public static Optional<GlobePin> at(Kind kind, double x, double z, double half) {
        return Math.max(Math.abs(x), Math.abs(z)) > half ? Optional.empty() : Optional.of(new GlobePin(kind, x / half, z / half));
    }

    /** The way out from the globe's middle over it, as {@link SystemLayout#up}. */
    public double[] up() {
        return SystemLayout.up(east, south, 1);
    }

    /** Whether it is on the side of a globe turned to an eye at {@code from} its middle, in the globe's radii. */
    public boolean faces(double fromX, double fromY, double fromZ) {
        double[] u = up();
        return u[0] * fromX + u[1] * fromY + u[2] * fromZ > 1;
    }

    /** One number for each, to send. */
    public static int[] pack(List<GlobePin> pins) {
        return pins.stream().mapToInt(p -> p.kind.ordinal() << 28 | share(p.east) << 14 | share(p.south)).toArray();
    }

    public static List<GlobePin> unpack(int[] packed) {
        return java.util.Arrays.stream(packed).filter(v -> v >>> 28 < Kind.values().length)
                .mapToObj(v -> new GlobePin(Kind.values()[v >>> 28], (v >>> 14 & 0x3FFF) * 2.0 / STEPS - 1, (v & 0x3FFF) * 2.0 / STEPS - 1)).toList();
    }

    private static int share(double v) {
        return (int) Math.round((Math.max(-1, Math.min(1, v)) + 1) / 2 * STEPS);
    }
}
