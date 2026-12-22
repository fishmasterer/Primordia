package dev.primordia.core.galaxy;

import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.voyage.Planet;

import java.util.List;
import java.util.Optional;

/**
 * The six families of life a generated planet can have: the ones the story planets brought. A family brings its story
 * planet's habitat, part family and apex, and one of its parts covers the hazard it lives with.
 */
public enum PlanetFamily {
    LITHIC("lithic", "Lithic", "hush", "hush_plains", Hazard.NO_AIR),
    ABYSSAL("abyssal", "Abyssal", "selke", "selke_sea", Hazard.PRESSURE),
    SCORIA("scoria", "Scoria", "scald", "scald_ash", Hazard.HEAT),
    MAMMOTH("mammoth", "Mammoth", "brumal", "brumal_tundra", Hazard.COLD),
    MYCEL("mycel", "Mycel", "verdance", "verdance_canopy", Hazard.DARK),
    AERIAL("aerial", "Aerial", "loft", "loft_islands", null);

    /** How recipes name it, and the end of its biome's id ({@link #archetype}). */
    public final String id;
    public final String title;
    private final String planet, habitat;
    /** The hazard its parts cover, or null. */
    public final Hazard covers;

    PlanetFamily(String id, String title, String planet, String habitat, Hazard covers) {
        this.id = id;
        this.title = title;
        this.planet = planet;
        this.habitat = habitat;
        this.covers = covers;
    }

    public static Optional<PlanetFamily> byId(String id) {
        for (PlanetFamily f : values()) if (f.id.equals(id)) return Optional.of(f);
        return Optional.empty();
    }

    /** The biome a planet with this life is made of, which is also its recipe's archetype. */
    public String archetype() {
        return "rolled_" + id;
    }

    /** The archetype of a planet where nothing lives. */
    public static final String BARREN = "rolled_barren";

    /** The life of a planet as the rest of the Space stage sees it. No Waymark: those are the story planets' own. */
    Planet.Life life(boolean apex) {
        return new Planet.Life(title, "primordia:" + habitat, "primordia:is_" + planet, apex ? "primordia:apex/" + planet + ".json" : "", List.of());
    }
}
