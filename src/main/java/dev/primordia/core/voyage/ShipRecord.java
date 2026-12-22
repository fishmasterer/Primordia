package dev.primordia.core.voyage;

import dev.primordia.core.voyage.ship.CrewRights;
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
 * @param crippled   whether its hull was shot away and no dock has mended enough of it yet. Its body knows; this is for when it has none
 * @param energy     whole units in the tank: what hops cost (called fuel until the tool belt)
 * @param design     what the player built in the Shipyard
 * @param charge     hundredths of a unit on top of {@code energy}, 0 to 99: tools cost less than a unit each
 * @param owed       items held back from refunds, because nobody paid for them in items (a ship bought whole, or a claimed hulk)
 * @param crew       who else may fly it and rebuild it
 * @param towed      the day it was last towed home, or -1
 * @param plot       where its inside is ({@code core/voyage/ship/Rooms}), or 0 until someone first goes in
 */
public record ShipRecord(UUID owner, int generation, UUID body, boolean crippled, int energy, ShipLayout design, int charge, Map<String, Integer> owed,
                         CrewRights crew, int plot, long towed) {
    public ShipRecord {
        charge = Math.max(0, Math.min(BeltRules.UNIT - 1, charge));
        owed = Map.copyOf(owed);
    }

    /** A first ship: one of the three starters. */
    public static ShipRecord fresh(UUID owner, Hull hull) {
        return fresh(owner, ShipLayout.starter(hull));
    }

    public static ShipRecord fresh(UUID owner, ShipLayout design) {
        return new ShipRecord(owner, 0, null, false, 0, design, 0, Map.of(), CrewRights.MINE, 0, -1);
    }

    /** A new body was made: the next generation, as whole or as crippled as the last. */
    public ShipRecord withBody(UUID id) {
        return new ShipRecord(owner, generation + 1, id, crippled, energy, design, charge, owed, crew, plot, towed);
    }

    /** Its hull was shot away, or a dock has mended enough of it. */
    public ShipRecord withCrippled(boolean is) {
        return new ShipRecord(owner, generation, body, is, energy, design, charge, owed, crew, plot, towed);
    }

    /** It was towed home on this day. */
    public ShipRecord withTowed(long day) {
        return new ShipRecord(owner, generation, body, crippled, energy, design, charge, owed, crew, plot, day);
    }

    /** This record with {@code units} whole units; a part unit stays unless the tank is then full. */
    public ShipRecord withEnergy(int units) {
        int e = Math.max(0, units);
        return new ShipRecord(owner, generation, body, crippled, e, design, e >= stats().tank() ? 0 : charge, owed, crew, plot, towed);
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
        return new ShipRecord(owner, generation, body, crippled, c / BeltRules.UNIT, design, c % BeltRules.UNIT, owed, crew, plot, towed);
    }

    /** A new design; energy past what its tank holds is let go. */
    public ShipRecord withDesign(ShipLayout d) {
        return new ShipRecord(owner, generation, body, crippled, energy, d, charge, owed, crew, plot, towed).withHundredths(hundredths());
    }

    /** This record owing this much. */
    public ShipRecord withOwed(Map<String, Integer> items) {
        return new ShipRecord(owner, generation, body, crippled, energy, design, charge, items, crew, plot, towed);
    }

    public ShipRecord withCrew(CrewRights rights) {
        return new ShipRecord(owner, generation, body, crippled, energy, design, charge, owed, rights, plot, towed);
    }

    public ShipRecord withPlot(int n) {
        return new ShipRecord(owner, generation, body, crippled, energy, design, charge, owed, crew, n, towed);
    }

    /** Put away in the hangar: nothing of it is left in the world. */
    public ShipRecord away() {
        return new ShipRecord(owner, generation, null, crippled, energy, design, charge, owed, crew, plot, towed);
    }

    public ShipStats stats() {
        return ShipStats.of(design);
    }

    /** Whether a body of this generation is the current one. */
    public boolean current(int bodyGeneration, UUID bodyId) {
        return bodyGeneration == generation && bodyId.equals(body);
    }
}
