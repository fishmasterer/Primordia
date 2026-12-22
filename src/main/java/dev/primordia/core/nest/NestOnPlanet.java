package dev.primordia.core.nest;

import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.TerraRules;

import java.util.Optional;

/** A Nest on another planet (Nest system design, step 8). Pure; the game side is {@code neoforge.voyage.PlanetNests}. */
public final class NestOnPlanet {
    private NestOnPlanet() {}

    /** On a Barren planet only its own creatures can work. From Sheltered on, anyone can. */
    public static boolean works(TerraRules.Stage stage, boolean ownSpecies) {
        return ownSpecies || stage != TerraRules.Stage.BARREN;
    }

    /**
     * Spice a Nest's Builders gather each dawn: one a pip, and never more than a colony's kin would find by hand
     * ({@link SpiceRules#gathers}). None once their owner's town has a colony there: the colony gathers it then.
     */
    public static int spice(Optional<Spice> spice, TerraRules.Stage stage, int builderPips, boolean colony) {
        return colony ? 0 : Math.min(Math.max(0, builderPips), SpiceRules.gathers(spice, stage));
    }
}
