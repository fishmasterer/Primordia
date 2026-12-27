package dev.primordia.core.field;

/** An edge of a battlefield. North is north: a side deploys before the edge it came from. */
public enum FieldSide {
    NORTH(0, -1), EAST(1, 0), SOUTH(0, 1), WEST(-1, 0);

    public final int x, z;

    FieldSide(int x, int z) {
        this.x = x;
        this.z = z;
    }

    public FieldSide across() {
        return values()[(ordinal() + 2) % 4];
    }

    /** The edge a party came from, by where it stood from the meeting place. */
    public static FieldSide from(double dx, double dz) {
        return Math.abs(dx) > Math.abs(dz) ? dx > 0 ? EAST : WEST : dz > 0 ? SOUTH : NORTH;
    }
}
