package dev.primordia.neoforge.voyage;

import net.minecraft.world.phys.Vec3;

import java.util.List;

/** An entity that players on foot walk on and into while it moves ({@link dev.primordia.core.voyage.ship.HullWalk}): a ship, or a vehicle with decks. */
public interface Decked {
    /** Its solid boxes, in blocks from its own place, with its front at +z. Empty for one nobody walks on. */
    List<double[]> hull();

    /** Whether its boxes hold anyone now. */
    boolean firm();

    /** How far a place in the world is from it, squared. */
    double distanceToHull(Vec3 from);
}
