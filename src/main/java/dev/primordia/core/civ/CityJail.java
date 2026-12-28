package dev.primordia.core.civ;

/** The jail of a rival city: a stone house with cells on both sides of a passage, and its jailer's table by the door. */
final class CityJail {
    private CityJail() {}

    /** Where the jailer stands: behind the table, with room to get out beside it. */
    static final int[] JAILER = {11, 1, 9};
    /** Where a prisoner stands in each cell, clear of its straw. */
    static final java.util.List<int[]> CELLS = java.util.List.of(new int[] {2, 1, 2}, new int[] {2, 1, 6}, new int[] {11, 1, 2}, new int[] {11, 1, 6}, new int[] {3, 1, 10});
    private static final int TOP = 5;

    static void build(CityWards.Box b) {
        CityKit k = b.k;
        b.fill(0, 0, 0, 13, 0, 13, k.pave());
        for (int x = 0; x < 14; x++) for (int z = 0; z <= 11; z++) for (int y = 1; y < TOP; y++)
            if (x == 0 || x == 13 || z == 0 || z == 11) b.set(x, y, z, k.ground());
            else b.set(x, y, z, "air");
        b.fill(0, TOP, 0, 13, TOP, 11, k.ground());
        for (int x = 0; x < 14; x++) for (int z = 0; z <= 11; z++)
            if ((x == 0 || x == 13 || z == 0 || z == 11) && (x + z) % 2 == 0) b.set(x, TOP + 1, z, k.ground());
        b.fill(6, 1, 11, 7, 3, 11, "air");
        for (int x : new int[] {5, 8}) b.set(x, 1, 12, "lantern");
        for (int x : new int[] {3, 10}) b.set(x, 3, 11, "iron_bars");
        // Three cells on the left and two on the right, each with straw, a bucket's worth of comfort and a slit of light.
        for (int z : new int[] {4, 8}) {
            b.fill(1, 1, z, 4, TOP - 1, z, k.ground());
            b.fill(9, 1, z, 12, TOP - 1, z, k.ground());
        }
        for (int[] cell : new int[][] {{4, 1, 3}, {4, 5, 7}, {4, 9, 10}, {9, 1, 3}, {9, 5, 7}}) {
            int x = cell[0], back = x == 4 ? 1 : 12;
            b.fill(x, 1, cell[1], x, TOP - 1, cell[2], "iron_bars");
            b.set(back, 1, cell[1], "hay_block");
            b.set(back, 1, cell[2], "cauldron");
            b.set(x == 4 ? 0 : 13, 3, cell[1] + 1, "iron_bars");
        }
        // The jailer's corner: a table with a light and the book of who is held, and what was taken off them.
        b.set(9, 1, 9, k.planks());
        b.set(9, 2, 9, "lantern");
        b.set(12, 1, 10, "barrel[facing=up]");
        b.set(12, 2, 10, "barrel[facing=west]");
        b.set(12, 1, 9, "bookshelf");
        for (int z : new int[] {3, 7}) b.set(6, TOP - 1, z, "lantern[hanging=true]");
    }
}
