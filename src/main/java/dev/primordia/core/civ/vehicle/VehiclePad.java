package dev.primordia.core.civ.vehicle;

import java.util.ArrayList;
import java.util.List;

/**
 * The pad before a Vehicle Workshop (docs/vehicles.md, "The pad"): the marked space where its vehicles are built, changed and
 * mended. Pure: the Workshop, what is drawn of it and the tests all ask this.
 *
 * @param x  the Workshop's block, and
 * @param dx the way it faces: one of the two is 1 or -1 and the other 0
 */
public record VehiclePad(int x, int y, int z, int dx, int dz) {
    /** Blocks across, along (away from the Workshop) and up: the largest vehicle with a walkway round it. */
    public static final int WIDE = 9, LONG = 11, HIGH = 7;
    /** How far from its pad a trial goes, in blocks, and how long it lasts, in seconds. */
    public static final int TRIAL_RANGE = 48, TRIAL_SECONDS = 60;
    /** Blocks a second on foot: a vehicle called home takes as long as a walk there. */
    public static final double WALK = 4.317;
    /** The least a tow takes, and what one from another world takes, in seconds. */
    private static final int LEAST_TOW = 10, FAR_TOW = 300;

    public VehiclePad {
        if (Math.abs(dx) + Math.abs(dz) != 1) throw new IllegalArgumentException("A pad lies along x or z: " + dx + ", " + dz);
    }

    /** A column of the pad. */
    public record Column(int x, int z) {}

    /** The column {@code out} blocks before the Workshop and {@code aside} to the side of its middle. */
    public Column at(int out, int aside) {
        return new Column(x + dx * out - dz * aside, z + dz * out + dx * aside);
    }

    /** Every column, the nearest to the Workshop first. */
    public List<Column> columns() {
        List<Column> all = new ArrayList<>(WIDE * LONG);
        for (int out = 1; out <= LONG; out++) for (int aside = -WIDE / 2; aside <= WIDE / 2; aside++) all.add(at(out, aside));
        return all;
    }

    /** Its middle column, where a vehicle stands. */
    public Column middle() {
        return at(LONG / 2 + 1, 0);
    }

    /** How far out and how far aside a place is, counted from the middle of the Workshop. */
    private double out(double px, double pz) {
        return (px - x - 0.5) * dx + (pz - z - 0.5) * dz;
    }

    private double aside(double px, double pz) {
        return (pz - z - 0.5) * dx - (px - x - 0.5) * dz;
    }

    /** Whether a vehicle whose middle is here stands on it. */
    public boolean holds(double px, double py, double pz) {
        double out = out(px, pz);
        return out >= 0.5 && out <= LONG + 0.5 && Math.abs(aside(px, pz)) <= WIDE / 2.0 && py >= y - 2 && py <= y + HIGH;
    }

    /** Whether a block touches it: on it or right beside it, no lower than its ground and no higher than a chest on another. */
    public boolean touches(int bx, int by, int bz) {
        double out = out(bx + 0.5, bz + 0.5);
        return out > -0.5 && out < LONG + 1.5 && Math.abs(aside(bx + 0.5, bz + 0.5)) < WIDE / 2.0 + 1 && by >= y - 1 && by <= y + 2;
    }

    /** How far a place is from its middle, level. */
    public double from(double px, double pz) {
        Column m = middle();
        return Math.hypot(px - m.x() - 0.5, pz - m.z() - 0.5);
    }

    /** Ticks until a vehicle called from this far stands on its pad; a negative distance is one in another world. */
    public static int towTicks(double blocks) {
        return 20 * (blocks < 0 ? FAR_TOW : (int) Math.max(LEAST_TOW, Math.ceil(blocks / WALK)));
    }
}
