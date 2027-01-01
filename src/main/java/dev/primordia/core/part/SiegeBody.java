package dev.primordia.core.part;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;

import java.util.Map;
import java.util.Set;

/**
 * Which bodies climb a wall and which ram a gate (docs/sieges.md, "Climbers and rammers"). Grasping arms and clawed feet climb, horns, tusks,
 * clubs and heavy heads ram: their part files say so. How the body is built adds the rest. Derived from the genome every time; never stored.
 */
public final class SiegeBody {
    private SiegeBody() {}

    /** A body of this weight or more rams with nothing on its head, and one under {@link #LIGHT} never does. */
    public static final double HEAVY = 0.40, LIGHT = 0.06;
    /** So many legs hold on to a wall without claws. */
    public static final int LEGS = 6;

    /** How heavy a body is: its width twice over, times its length. */
    public static double weight(Genome g) {
        return g.maxRadius() * g.maxRadius() * g.spineLength();
    }

    public static boolean heavy(Genome g) {
        return weight(g) >= HEAVY;
    }

    /** Adds what the build of a body gives to what its parts brought, and takes what it is too heavy or too light for. */
    static void apply(Genome g, PartLookup parts, Set<String> abilities, Map<String, Integer> levels) {
        boolean heavy = heavy(g);
        if (heavy) {
            if (abilities.add(Abilities.RAM)) levels.put(Abilities.RAM, 1);
            if (abilities.contains(Abilities.CLIMB)) levels.put(Abilities.CLIMB, 1);
        } else {
            int legs = 0;
            for (PartPlacement p : g.parts()) if (parts.get(p.partId()).filter(d -> d.slot().is(PartSlot.LEG)).isPresent()) legs += p.instances();
            if (legs >= LEGS && abilities.add(Abilities.CLIMB)) levels.put(Abilities.CLIMB, 1);
            if (weight(g) < LIGHT && abilities.remove(Abilities.RAM)) levels.remove(Abilities.RAM);
        }
    }

    /** Whether a body is heavy and has something to ram with besides: its blows count for more. */
    public static boolean both(Genome g, PartLookup parts) {
        return heavy(g) && g.parts().stream().anyMatch(p -> parts.get(p.partId()).filter(d -> d.abilities().contains(Abilities.RAM)).isPresent());
    }
}
