package dev.primordia.core.civ;

import static dev.primordia.core.civ.CityWards.st;

/** The back street of a rival city: a walled yard full of other people's crates, and at the back of it the den of the gang that keeps it. */
public final class CityBackStreet {
    private CityBackStreet() {}

    /** Where the gang's leader stands: behind the table in the den. */
    static final int[] LEADER = {6, 1, 2};
    /** Clear spots in the yard, for whoever comes looking for trouble there. */
    private static final int[][] YARD = {{6, 11}, {4, 10}, {9, 10}, {5, 8}, {8, 8}};

    /** Where trouble walks in, as offsets from the city's centre. */
    public static int[][] yard(CityGrid.Ward w) {
        CityWards.Box b = CityWards.Box.of(null, null, w.x0(), w.z0(), CityGrid.WARD, w.turn());
        int[][] out = new int[YARD.length][];
        for (int i = 0; i < out.length; i++) out[i] = new int[] {b.wx(YARD[i][0], YARD[i][1]), b.wz(YARD[i][0], YARD[i][1])};
        return out;
    }

    static void build(CityWards.Box b) {
        CityKit k = b.k;
        b.fill(0, 0, 0, 13, 0, 13, k.pave());
        for (int[] at : new int[][] {{3, 9}, {4, 9}, {7, 12}, {10, 8}, {9, 11}, {6, 7}}) b.set(at[0], 0, at[1], "coarse_dirt");
        for (int x = 0; x < 14; x++) for (int z = 0; z < 14; z++) for (int y = 1; y <= 6; y++) b.set(x, y, z, "air");
        // The yard's wall, with a gap onto the street.
        for (int z = 7; z <= 13; z++) for (int x : new int[] {0, 13}) b.fill(x, 1, z, x, 3, z, k.ground());
        for (int x = 1; x <= 12; x++) if (x < 5 || x > 8) b.fill(x, 1, 13, x, 3, 13, k.ground());
        for (int x : new int[] {5, 8}) b.set(x, 3, 13, st(k.wood(), x == 5 ? "west" : "east", true));
        // The den: low, with one way in, a light on the table and stolen goods along the walls.
        for (int x = 0; x < 14; x++) for (int z = 0; z <= 6; z++) if (x == 0 || x == 13 || z == 0 || z == 6) b.fill(x, 1, z, x, 4, z, k.wall());
        b.fill(1, 0, 1, 12, 0, 5, k.floor());
        b.fill(0, 5, 0, 13, 5, 6, k.planks());
        b.fill(6, 1, 6, 7, 3, 6, "air");
        for (int x : new int[] {3, 10}) b.set(x, 2, 6, "iron_bars");
        for (int x = 5; x <= 8; x++) b.set(x, 1, 3, k.planks());
        b.set(5, 2, 3, "lantern");
        b.set(8, 2, 3, "flower_pot");
        for (int x = 1; x <= 3; x++) b.set(x, 1, 1, "barrel[facing=up]");
        b.set(1, 2, 1, "barrel[facing=south]");
        b.set(1, 1, 2, "barrel[facing=east]");
        for (int x = 10; x <= 12; x++) b.set(x, 1, 1, "bookshelf");
        b.set(12, 2, 1, "bookshelf");
        b.fill(11, 1, 4, 12, 1, 5, "hay_block");
        b.fill(6, 1, 1, 7, 1, 1, k.hi() + "_carpet");
        // In the yard: crates, a woodpile and washing nobody has claimed.
        b.set(1, 1, 7, "barrel[facing=up]");
        b.set(2, 1, 7, "barrel[facing=south]");
        b.set(1, 2, 7, "barrel[facing=east]");
        b.set(1, 1, 8, "hay_block");
        b.set(12, 1, 12, "barrel[facing=up]");
        b.set(11, 1, 12, "barrel[facing=west]");
        b.set(12, 2, 12, "lantern");
        for (int z = 7; z <= 9; z++) b.set(12, 1, z, k.planks());
        for (int x : new int[] {1, 12}) b.fill(x, 1, 10, x, 4, 10, k.fence());
        for (int x = 2; x <= 11; x++) b.set(x, 4, 10, k.fence());
        for (int x : new int[] {3, 4, 9, 10}) b.set(x, 5, 10, k.hi() + "_carpet");
    }
}
