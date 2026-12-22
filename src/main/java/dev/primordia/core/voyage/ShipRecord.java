package dev.primordia.core.voyage;

import dev.primordia.core.voyage.ship.CrewRights;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipStats;

import java.util.Map;
import java.util.UUID;

/**
 * A player's ship as saved data (plan section 6): the ship is the record, and the entity you ride is only its body.
 * A player may own a few, and one of them is out at a time;
 * the others wait in the hangar with no body. Its home is the team's Launch Pad.
 *
 * @param owner      the player whose it is
 * @param generation bumped every time a new body is made; a body from an older generation is a stale copy and
 *                   removes itself when its chunk loads, so there is never more than one
 * @param body       the entity's id, or null while there is none
 * @param wrecked    whether the last body was destroyed (the next one costs {@link ShipCost#rebuild})
 * @param energy     whole units in the tank: what hops cost (called fuel until the tool belt)
 * @param design     what the player built in the Shipyard
 * @param charge     hundredths of a unit on top of {@code energy}, 0 to 99: tools cost less than a unit each
 * @param owed       items held back from refunds since the ship was made again at half price ({@link ShipCost#owed})
 * @param crew       who else may fly it and rebuild it
 * @param plot       where its inside is ({@code core/voyage/ship/Rooms}), or 0 until someone first goes in
 */
public record ShipRecord(UUID owner, int generation, UUID body, boolean wrecked, int energy, ShipLayout design, int charge, Map<String, Integer> owed,
                         CrewRights crew, int plot) {
    public ShipRecord {
        charge = Math.max(0, Math.min(BeltRules.UNIT - 1, charge));
        owed = Map.copyOf(owed);
    }

    /** A first ship: one of the three starters. */
    public static ShipRecord fresh(UUID owner, Hull hull) {
        return fresh(owner, ShipLayout.starter(hull));
    }

    public static ShipRecord fresh(UUID owner, ShipLayout design) {
        return new ShipRecord(owner, 0, null, false, 0, design, 0, Map.of(), CrewRights.MINE, 0);
    }

    /** A new body was made: the next generation, not wrecked. One made from a wreck cost half, and owes the rest. */
    public ShipRecord withBody(UUID id) {
        return new ShipRecord(owner, generation + 1, id, false, energy, design, charge, wrecked ? ShipCost.owed(design) : owed, crew, plot);
    }

    /** The body was destroyed. */
    public ShipRecord wreck() {
        return new ShipRecord(owner, generation, null, true, energy, design, charge, owed, crew, plot);
    }

    /** This record with {@code units} whole units; a part unit stays unless the tank is then full. */
    public ShipRecord withEnergy(int units) {
        int e = Math.max(0, units);
        return new ShipRecord(owner, generation, body, wrecked, e, design, e >= stats().tank() ? 0 : charge, owed, crew, plot);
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
        return new ShipRecord(owner, generation, body, wrecked, c / BeltRules.UNIT, design, c % BeltRules.UNIT, owed, crew, plot);
    }

    /** A new design; energy past what its tank holds is let go. */
    public ShipRecord withDesign(ShipLayout d) {
        return new ShipRecord(owner, generation, body, wrecked, energy, d, charge, owed, crew, plot).withHundredths(hundredths());
    }

    /** This record owing this much. */
    public ShipRecord withOwed(Map<String, Integer> items) {
        return new ShipRecord(owner, generation, body, wrecked, energy, design, charge, items, crew, plot);
    }

    public ShipRecord withCrew(CrewRights rights) {
        return new ShipRecord(owner, generation, body, wrecked, energy, design, charge, owed, rights, plot);
    }

    public ShipRecord withPlot(int n) {
        return new ShipRecord(owner, generation, body, wrecked, energy, design, charge, owed, crew, n);
    }

    /** Put away in the hangar: nothing of it is left in the world. */
    public ShipRecord away() {
        return new ShipRecord(owner, generation, null, wrecked, energy, design, charge, owed, crew, plot);
    }

    public ShipStats stats() {
        return ShipStats.of(design);
    }

    /** Whether a body of this generation is the current one. */
    public boolean current(int bodyGeneration, UUID bodyId) {
        return bodyGeneration == generation && bodyId.equals(body);
    }
}
