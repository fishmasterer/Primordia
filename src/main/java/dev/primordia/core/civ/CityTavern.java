package dev.primordia.core.civ;

import static dev.primordia.core.civ.CityWards.st;

/** The tavern in the back of a rival city's Playhouse: a counter with casks behind it by the door, and tables across the aisle, all in sight of the stage. */
final class CityTavern {
    private CityTavern() {}

    /** Where its keeper stands: behind the counter, with room to get out at its end. */
    static final int[] KEEPER = {10, 1, 8};

    static void build(CityWards.Box b) {
        CityKit k = b.k;
        CityWards.playhouse(b);
        for (int x = 8; x <= 12; x++) for (int z = 6; z <= 10; z++) b.set(x, 1, z, "air");
        for (int z = 6; z <= 9; z++) b.set(8, 1, z, k.planks());
        b.set(8, 2, 6, "lantern");
        b.set(8, 2, 9, "flower_pot");
        for (int z = 6; z <= 10; z++) b.set(12, 1, z, z % 2 == 0 ? "barrel[facing=west]" : "barrel[facing=up]");
        for (int z : new int[] {7, 8, 9}) b.set(12, 2, z, "barrel[facing=west]");
        // A table between the two benches, so that whoever sits there has somewhere to put a cup down.
        for (int x : new int[] {3, 4}) {
            b.set(x, 1, 8, k.fence());
            b.set(x, 2, 8, k.hi() + "_carpet");
        }
    }
}
