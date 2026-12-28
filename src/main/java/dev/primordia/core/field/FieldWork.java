package dev.primordia.core.field;

/**
 * Something an army lays by hand before the horn (docs/battlefields.md, "Defences"): a row three blocks long.
 *
 * @param side whose it is
 * @param x    its middle block, from the field's middle, and {@code z}
 * @param faces the way its front looks
 */
public record FieldWork(Kind kind, FieldSide side, int x, int z, FieldSide faces) {
    public enum Kind {
        /** Stops a charge that runs onto it, and slows whoever walks through. */ STAKES,
        /** Nobody gets through it, and it takes half of a shot at whoever stands behind. */ BARRICADE
    }

    /** How many blocks a row is long. */
    public static final int LONG = 3;
    /** Chargers a row of stakes stops before it is broken. */
    public static final int STOPS = 3;
    /** The share of its health a charger loses on stakes, what a shot over a barricade does, and how fast one gets through stakes on foot. */
    public static final double HURTS = 0.25, COVER = 0.5, WADES = 0.5;
    /** How far before its zone a side may lay one. */
    public static final int AHEAD = 4;

    /** The way something laid by somebody who looks so faces, as the game counts turns: 0 is south, 90 west. */
    public static FieldSide way(float turn) {
        return FieldSide.values()[Math.floorMod(Math.round(turn / 90) + 2, 4)];
    }

    /** The most a side may lay, all its players together. */
    public static int most(FieldSize size) {
        return switch (size) {
            case SMALL -> 4;
            case MEDIUM -> 6;
            case LARGE -> 8;
        };
    }

    /** Where its {@code part}th block is, 0 to 2, from the left of whoever looks the way it faces. */
    public int x(int part) {
        return x + faces.z * (1 - part);
    }

    public int z(int part) {
        return z - faces.x * (1 - part);
    }

    /** Whether it stands wholly where its side may lay one. */
    public boolean inZone(FieldSize size) {
        for (int i = 0; i < LONG; i++) if (!FieldRules.inZone(side, size, x(i) + 0.5, z(i) + 0.5, AHEAD)) return false;
        return true;
    }
}
