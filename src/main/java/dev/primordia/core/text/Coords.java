package dev.primordia.core.text;

/** Block coordinates as players read them: "(120, 64, -40)". */
public final class Coords {
    private Coords() {}

    /**
     * "(x, y, z)", or "(x, z)" when the height isn't known yet ({@link Integer#MIN_VALUE}: a rival camp chosen before its
     * chunk loaded). A raw unknown height read as "-2147483648" on the Rivals tab (playtest, 22 Dec 2026).
     */
    public static String of(int x, int y, int z) {
        return y == Integer.MIN_VALUE ? "(" + x + ", " + z + ")" : "(" + x + ", " + y + ", " + z + ")";
    }
}
