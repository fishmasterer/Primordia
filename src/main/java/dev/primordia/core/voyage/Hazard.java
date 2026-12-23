package dev.primordia.core.voyage;

import java.util.Optional;
import java.util.Set;

/**
 * A planet's hazards (space-stage-plan.md section 5, "one shared rule"). Each one is covered by your body's parts and
 * one worn piece, or it isn't; under cover an exposure meter fills like freezing in powder snow and then hurts slowly.
 * Shelter empties it, a cave or a room slowly, and glow pods growing on the planet give some of it back
 * ({@code core.galaxy.SmallFinds}). There is never a consumable to carry (anti-grind rule 3).
 */
public enum Hazard {
    NO_AIR("no_air", "No air"),
    HEAT("heat", "Heat"),
    COLD("cold", "Cold"),
    PRESSURE("pressure", "Pressure"),
    DARK("dark", "Dark");

    public final String id, title;

    Hazard(String id, String title) {
        this.id = id;
        this.title = title;
    }

    public static Optional<Hazard> byId(String id) {
        for (Hazard h : values()) if (h.id.equals(id)) return Optional.of(h);
        return Optional.empty();
    }

    /**
     * How much of this hazard a body keeps off, 0 (none) to 1 (covered).
     *
     * @param abilities the body's part abilities ("primordia:swim")
     * @param worn      what the worn piece covers, if anything (today a vanilla stand-in: a turtle shell keeps air,
     *                  until the Outfit Editor makes real pieces)
     */
    public double resist(Set<String> abilities, Set<Hazard> worn) {
        if (worn.contains(this)) return 1.0;
        double r = 0;
        switch (this) {
            // Swimmers hold their breath: the meter fills far slower, but it still fills.
            case NO_AIR -> {
                if (abilities.contains("primordia:sealed")) r += 1.0; // a Lithic shell keeps its own air
                if (abilities.contains("primordia:swim")) r += 0.4;
            }
            case HEAT -> {
                if (abilities.contains("primordia:heatproof") || abilities.contains("primordia:lava_walk")) r += 1.0;
                if (abilities.contains("primordia:thermal")) r += 0.5;
            }
            case COLD -> {
                if (abilities.contains("primordia:insulated")) r += 1.0; // a Mammoth pelt
                if (abilities.contains("primordia:thermal")) r += 0.5;
            }
            case PRESSURE -> {
                if (abilities.contains("primordia:deep_body")) r += 1.0; // an Abyssal hide
                if (abilities.contains("primordia:swim")) r += 0.5;
            }
            case DARK -> { if (abilities.contains("primordia:night_eyes") || abilities.contains("primordia:glow")) r += 1.0; }
        }
        return Math.min(1.0, r);
    }
}
