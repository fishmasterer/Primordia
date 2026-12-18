package dev.primordia.core.voyage;

import java.util.UUID;

/**
 * A player's ship as saved data (plan section 6): the ship is the record, and the entity you ride is only its body.
 * One record per player. Its home is the team's Launch Pad.
 *
 * @param owner      the player who flies it
 * @param hull       which prefab hull
 * @param generation bumped every time a new body is made; a body from an older generation is a stale copy and
 *                   removes itself when its chunk loads, so there is never more than one
 * @param body       the entity's id, or null while there is none
 * @param wrecked    whether the last body was destroyed (the next one costs {@link Hull#rebuildCost()})
 * @param fuel       units in the tank (spent by jumps from the next release on)
 */
public record ShipRecord(UUID owner, Hull hull, int generation, UUID body, boolean wrecked, int fuel) {
    public static ShipRecord fresh(UUID owner, Hull hull) {
        return new ShipRecord(owner, hull, 0, null, false, 0);
    }

    /** A new body was made: the next generation, not wrecked. */
    public ShipRecord withBody(UUID id) {
        return new ShipRecord(owner, hull, generation + 1, id, false, fuel);
    }

    /** The body was destroyed. */
    public ShipRecord wreck() {
        return new ShipRecord(owner, hull, generation, null, true, fuel);
    }

    public ShipRecord withHull(Hull h) {
        return new ShipRecord(owner, h, generation, body, wrecked, fuel);
    }

    public ShipRecord withFuel(int f) {
        return new ShipRecord(owner, hull, generation, body, wrecked, Math.max(0, f));
    }

    /** Whether a body of this generation is the current one. */
    public boolean current(int bodyGeneration, UUID bodyId) {
        return bodyGeneration == generation && bodyId.equals(body);
    }
}
