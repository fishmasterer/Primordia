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
        List<PartDefinition> used = new java.util.ArrayList<>();

        for (PartPlacement p : genome.parts()) {
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def == null) continue;
            int n = p.instances();
            // Size is cosmetic, as in Spore, where a part's ability levels come from the part alone: scaling a
            // part up used to add up to 50% stats for free (ROADMAP, 0.16.0 playtest).
            total = total.plus(def.stats().times(n));
            complexity += def.complexity() * n;
            abilities.addAll(def.abilities());
            used.add(def);
            canMove |= def.slot().isLocomotion();
        }
        return new CreatureProfile(total.clamped(), abilities, complexity, canMove, PartTiers.abilityLevels(used));
    }

    /**
     * DNA cost of changing {@code before} into {@code after}: added part instances at their price, minus a refund for
     * removed ones. Spore gives a full refund for parts sold off a creature (spore.fandom.com/wiki/DNA). The refund
     * never exceeds the DNA this body has had spent on it ({@link Genome#dnaSpent}), so free parts (the starter body,
     * parts grown when crawling ashore) refund nothing and no swap can mint DNA. Negative means DNA comes back.
     */
    public static int editCost(Genome before, Genome after, PartLookup parts) {
        Map<String, Integer> owned = countInstances(before == null ? List.of() : before.parts());
        Map<String, Integer> now = countInstances(after.parts());
        int cost = 0, refund = 0;
        for (Map.Entry<String, Integer> e : now.entrySet()) {
            int added = e.getValue() - owned.getOrDefault(e.getKey(), 0);
            if (added > 0) cost += added * price(parts, e.getKey());
        }
        for (Map.Entry<String, Integer> e : owned.entrySet()) {
            int removed = e.getValue() - now.getOrDefault(e.getKey(), 0);
            if (removed > 0) refund += removed * price(parts, e.getKey());
        }
        return cost - Math.min(refund, before == null ? 0 : Math.max(0, before.dnaSpent()));
    }

    private static int price(PartLookup parts, String id) {
        return parts.get(id).map(PartDefinition::cost).orElse(0);
    }

    static Map<String, Integer> countInstances(List<PartPlacement> placements) {
        Map<String, Integer> counts = new HashMap<>();
        for (PartPlacement p : placements) counts.merge(p.partId(), p.instances(), Integer::sum);
        return counts;
    }
}
