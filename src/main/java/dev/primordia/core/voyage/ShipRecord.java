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
 * @param energy     whole units in the tank: what hops cost (called fuel until the tool belt)
 * @param design     what the player built at the Ship Editor; its hull is {@code hull}
 * @param charge     hundredths of a unit on top of {@code energy}, 0 to 99: tools cost less than a unit each
 */
public record ShipRecord(UUID owner, Hull hull, int generation, UUID body, boolean wrecked, int energy, ShipDesign design, int charge) {
    public ShipRecord {
        design = design == null ? ShipDesign.starter(hull) : design;
        hull = design.hull();
        charge = Math.max(0, Math.min(BeltRules.UNIT - 1, charge));
    }

    public ShipRecord(UUID owner, Hull hull, int generation, UUID body, boolean wrecked, int energy, ShipDesign design) {
        this(owner, hull, generation, body, wrecked, energy, design, 0);
    }

    /** A record from before the Ship Editor: the hull as the pad makes it. */
    public ShipRecord(UUID owner, Hull hull, int generation, UUID body, boolean wrecked, int energy) {
        this(owner, hull, generation, body, wrecked, energy, null, 0);
    }

    public static ShipRecord fresh(UUID owner, Hull hull) {
        return new ShipRecord(owner, hull, 0, null, false, 0);
    }

    /** A new body was made: the next generation, not wrecked. */
    public ShipRecord withBody(UUID id) {
        return new ShipRecord(owner, hull, generation + 1, id, false, energy, design, charge);
    }

    /** The body was destroyed. */
    public ShipRecord wreck() {
        return new ShipRecord(owner, hull, generation, null, true, energy, design, charge);
    }

    public ShipRecord withHull(Hull h) {
        return new ShipRecord(owner, h, generation, body, wrecked, energy, design.withHull(h), charge);
    }

    /** This record with {@code units} whole units; a part unit stays unless the tank is then full. */
    public ShipRecord withEnergy(int units) {
        int e = Math.max(0, units);
        return new ShipRecord(owner, hull, generation, body, wrecked, e, design, e >= stats().tank() ? 0 : charge);
    }

    /** The old names of {@link #energy} and {@link #withEnergy}, kept while the other Galaxy tracks still call them. */
    public int fuel() {
        return energy;
    }

    public ShipRecord withFuel(int units) {
        return withEnergy(units);
    }

    /** Everything in the tank, in hundredths of a unit. */
    public int hundredths() {
        return energy * BeltRules.UNIT + charge;
    }

    /** What a full tank holds, in hundredths of a unit. */
    public int full() {
        return stats().tank() * BeltRules.UNIT;
    }

    /** This record with this much in the tank, in hundredths: never under nothing, never over a full tank. */
    public ShipRecord withHundredths(int h) {
        int c = Math.max(0, Math.min(full(), h));
        return new ShipRecord(owner, hull, generation, body, wrecked, c / BeltRules.UNIT, design, c % BeltRules.UNIT);
    }

    /** A new design; energy past what its tank holds is let go. */
    public ShipRecord withDesign(ShipDesign d) {
        return new ShipRecord(owner, d.hull(), generation, body, wrecked, energy, d, charge).withHundredths(hundredths());
    }

    public ShipRules.Stats stats() {
        return ShipRules.stats(design);
    }

    /** Whether a body of this generation is the current one. */
    public boolean current(int bodyGeneration, UUID bodyId) {
        return bodyGeneration == generation && bodyId.equals(body);
    }
}
