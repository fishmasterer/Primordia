package dev.primordia.core.progress;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.Locale;
import java.util.Optional;

/**
 * What a creature can eat. It comes from its mouth parts: a plant mouth and a meat mouth together make an
 * omnivore, and a creature with no mouth can't be fed at all.
 */
public enum Diet {
    NONE, HERBIVORE, CARNIVORE, OMNIVORE;

    public boolean eatsPlants() { return this == HERBIVORE || this == OMNIVORE; }

    public boolean eatsMeat() { return this == CARNIVORE || this == OMNIVORE; }

    /** Whether food of this kind is accepted. {@code meat} is true for meat and fish. */
    public boolean accepts(boolean meat) { return meat ? eatsMeat() : eatsPlants(); }

    public Diet combine(Diet o) {
        boolean plants = eatsPlants() || o.eatsPlants(), meat = eatsMeat() || o.eatsMeat();
        return plants && meat ? OMNIVORE : plants ? HERBIVORE : meat ? CARNIVORE : NONE;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static Optional<Diet> parse(String s) {
        for (Diet d : values()) if (d.id().equals(s)) return Optional.of(d);
        return Optional.empty();
    }

    /** The diet of a whole creature: every mouth part's diet combined. */
    public static Diet of(Genome g, PartLookup parts) {
        Diet d = NONE;
        for (PartPlacement p : g.parts()) {
            Optional<PartDefinition> def = parts.get(p.partId());
            if (def.isPresent() && def.get().slot().is(PartSlot.MOUTH)) d = d.combine(def.get().diet());
        }
        return d;
    }
}
