package dev.primordia.neoforge.civ.field;

import dev.primordia.core.battle.Plan;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.genome.Genome;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * One side of a battle before it is on the field: whose bodies they are, the colour they wear, what their commander is like,
 * and their groups.
 */
public record FieldForce(Genome body, int colour, Plan.Nature nature, List<Unit> units) {
    /** So many of one troop, the first of them their captain if they have one. */
    public record Unit(Troop troop, int count, boolean captain) {}

    public FieldForce {
        units = List.copyOf(units);
    }

    public int count() {
        return units.stream().mapToInt(Unit::count).sum();
    }

    /**
     * An army of about this many for trying a battle out: a line, some who shoot, some who break a line and some who run.
     *
     * @param tier 1 to 4, how good they are
     */
    public static FieldForce sample(Genome body, int colour, Plan.Nature nature, int count, int tier) {
        List<Unit> units = new ArrayList<>();
        int shots = count / 4, shock = count / 6, fast = count / 6, line = count - shots - shock - fast;
        add(units, Troop.Group.LINE, tier, line);
        add(units, Troop.Group.SHOTS, tier, shots);
        add(units, Troop.Group.SHOCK, tier, shock);
        add(units, Troop.Group.RIDERS, tier, fast);
        return new FieldForce(body, colour, nature, units);
    }

    private static void add(List<Unit> units, Troop.Group group, int tier, int count) {
        if (count <= 0) return;
        Troop.all().stream().filter(t -> t.role().group() == group && t.lands().isEmpty() && !t.elite() && t.tier() <= tier)
                .max(Comparator.comparingInt(Troop::tier)).ifPresent(t -> units.add(new Unit(t, count, count >= 4)));
    }
}
