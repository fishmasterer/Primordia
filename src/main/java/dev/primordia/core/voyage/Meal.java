package dev.primordia.core.voyage;

import javax.annotation.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * What a ship's Galley cooks ({@code docs/ship-interiors.md}, "Meals"). Each meal is eaten at the stove, never carried ({@link Hazard}), and
 * makes one hazard fill the meter half as fast on the next landing, until whoever ate it is back aboard. One meal at a time, or two
 * with a spice rack.
 */
public enum Meal {
    STEW("stew", Hazard.COLD, new Need("cooked_meat", 2), new Need("potatoes", 2)),
    ICE("ice", Hazard.HEAT, new Need("melon", 4), new Need("snow", 1)),
    TEA("tea", Hazard.NO_AIR, new Need("honey", 1), new Need("berries", 2)),
    ROLLS("rolls", Hazard.PRESSURE, new Need("kelp", 3), new Need("cooked_fish", 1)),
    PIE("pie", Hazard.DARK, new Need("glow_berries", 2), new Need("carrots", 1));

    /** Something from the ship's hold, and how many. What counts as it is the item tag {@code primordia:meal/<id>}. */
    public record Need(String id, int count) {
        /** How many it takes with a stock pot aboard ({@link dev.primordia.core.voyage.ship.AddOn}), or without. */
        public int count(boolean pot) {
            return pot ? (count + 1) / 2 : count;
        }
    }

    /** How fast a meal's hazard fills the meter, and what it does for hunger. */
    public static final double PACE = 0.5;
    public static final int FOOD = 8;
    public static final float SATURATION = 0.8f;

    public final String id;
    public final Hazard hazard;
    public final List<Need> needs;

    Meal(String id, Hazard hazard, Need... needs) {
        this.id = id;
        this.hazard = hazard;
        this.needs = List.of(needs);
    }

    public static Optional<Meal> byId(String id) {
        for (Meal m : values()) if (m.id.equals(id)) return Optional.of(m);
        return Optional.empty();
    }

    /** The meal for a hazard. */
    public static Meal against(Hazard h) {
        for (Meal m : values()) if (m.hazard == h) return m;
        throw new IllegalStateException("No meal for " + h);
    }

    /**
     * How fast a world fills the meter of a body that ate this, against one that ate nothing. Where other hazards get through as well the meal
     * is only against its own, so it helps by that one's share of them.
     */
    public static double pace(@Nullable Meal eaten, List<Hazard> hazards, Set<String> abilities, Set<Hazard> worn) {
        return pace(eaten == null ? List.of() : List.of(eaten), hazards, abilities, worn);
    }

    /** The same for all that somebody ate. */
    public static double pace(Collection<Meal> eaten, List<Hazard> hazards, Set<String> abilities, Set<Hazard> worn) {
        double all = 0, left = 0;
        for (Hazard h : hazards) {
            double through = 1 - h.resist(abilities, worn);
            all += through;
            left += through * (eaten.stream().anyMatch(m -> m.hazard == h) ? PACE : 1);
        }
        return all <= 0 ? 1 : left / all;
    }
}
