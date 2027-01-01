package dev.primordia.core.wild;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.progress.UnlockRule;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** The body of an empire's people, drawn from the empire's own number out of every part there is ({@link WildPool}). */
public final class EmpireBodies {
    private EmpireBodies() {}

    /** The same body for the same number, whatever order the parts come in. */
    public static Genome draw(long seed, WildPool era, Collection<PartDefinition> parts, PartLookup lookup) {
        List<PartDefinition> common = new ArrayList<>(), found = new ArrayList<>();
        for (PartDefinition def : era.of(parts).stream().sorted(Comparator.comparing(PartDefinition::id)).toList())
            (def.unlock().type() == UnlockRule.Type.STARTER ? common : found).add(def);
        Genome g = null;
        for (int tries = 0; tries < 24; tries++) { // most first tries walk; the rest are drawn again
            Random r = new Random(seed + tries * 0x9E3779B97F4A7C15L);
            // Its own handful of parts, as a biome's species share the ones native to it.
            List<PartDefinition> theirs = new ArrayList<>(found);
            Collections.shuffle(theirs, r);
            g = WildDesigns.generate(r, -1, Climate.TEMPERATE, null, era, common, theirs.subList(0, Math.min(12, theirs.size())), lookup);
            if (WildDesigns.valid(g, lookup) && StatCalculator.profile(g, lookup).canMove()) break;
        }
        return g;
    }
}
