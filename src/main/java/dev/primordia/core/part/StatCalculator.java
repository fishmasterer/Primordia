package dev.primordia.core.part;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Turns a genome into stats and abilities, and prices edits in DNA. Pure and deterministic. */
public final class StatCalculator {
    private StatCalculator() {}

    /** Unknown part ids are skipped here; {@link GenomeValidator} reports them. */
    public static CreatureProfile profile(Genome genome, PartLookup parts) {
        Stats total = Stats.BASE;
        Set<String> abilities = new LinkedHashSet<>();
        int complexity = 0;
        boolean canMove = false;

        for (PartPlacement p : genome.parts()) {
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def == null) continue;
            int n = p.instances();
            // Stats scale with part size; complexity does not, so big parts are not a free lunch.
            total = total.plus(def.stats().times(p.scale() * n));
            complexity += def.complexity() * n;
            abilities.addAll(def.abilities());
            canMove |= def.slot().isLocomotion();
        }
        return new CreatureProfile(total.clamped(), abilities, complexity, canMove);
    }

    /**
     * DNA cost of changing {@code before} into {@code after}. Part instances the creature already had are free;
     * only added instances are charged. Removing parts refunds nothing (keeps players from farming swaps).
     */
    public static int editCost(Genome before, Genome after, PartLookup parts) {
        Map<String, Integer> owned = countInstances(before == null ? List.of() : before.parts());
        int cost = 0;
        for (Map.Entry<String, Integer> e : countInstances(after.parts()).entrySet()) {
            int added = e.getValue() - owned.getOrDefault(e.getKey(), 0);
            if (added > 0) {
                cost += added * parts.get(e.getKey()).map(PartDefinition::cost).orElse(0);
            }
        }
        return cost;
    }

    static Map<String, Integer> countInstances(List<PartPlacement> placements) {
        Map<String, Integer> counts = new HashMap<>();
        for (PartPlacement p : placements) counts.merge(p.partId(), p.instances(), Integer::sum);
        return counts;
    }
}
