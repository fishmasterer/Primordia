package dev.primordia.core.voyage.ship;

import java.util.Optional;

/**
 * A ship's class, which its reactor sets: how big it may be built and which modules it takes. The build spaces share a
 * middle column and a floor, so a ship keeps its cells when its class changes. Widths are odd: the mirror needs a middle.
 */
public enum ShipClass {
    A(5, 5, 7), B(5, 6, 9), C(9, 8, 15);

    /** The build space, in cells. */
    public final int wide, high, length;
    /** The first cell across and along. Class A starts at 0, and a wider or longer class a cell before it. */
    public final int x0, z0;

    ShipClass(int wide, int high, int length) {
        this.wide = wide;
        this.high = high;
        this.length = length;
        x0 = (5 - wide) / 2;
        z0 = (7 - length) / 2;
    }

    public boolean holds(int x, int y, int z) {
        return x >= x0 && x < x0 + wide && y >= 0 && y < high && z >= z0 && z < z0 + length;
    }

    /** The most class C took across and along before it grew: what every deck for it has room over. */
    private static final int WAS_WIDE = 7, WAS_LONG = 9;

    /** Whether a cell is one only a class C ship since it grew can have. */
    public static boolean far(int x, int z) {
        int x0 = (5 - WAS_WIDE) / 2, z0 = (7 - WAS_LONG) / 2;
        return x < x0 || x >= x0 + WAS_WIDE || z < z0 || z >= z0 + WAS_LONG;
    }

    public static Optional<ShipClass> byLetter(char c) {
        return c >= 'A' && c <= 'C' ? Optional.of(values()[c - 'A']) : Optional.empty();
    }
}
