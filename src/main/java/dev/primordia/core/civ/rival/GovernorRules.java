package dev.primordia.core.civ.rival;

import dev.primordia.core.sim.Resource;

import java.util.EnumMap;
import java.util.Map;

/**
 * A governor in every won city (research 13.1, 13.6): picked from the city's own people, so always of its species.
 * It holds the city's loyalty (+3, +2 for sharing the city's species) and works to a focus you set: grow, defend or
 * trade. An Occupied city gets its governor once its unrest is over. A governor's keep replaces the guards' +5; the
 * two never add up.
 */
public final class GovernorRules {
    private GovernorRules() {}

    public static final int KEEP = 3, KIN = 2;

    public enum Focus {
        GROW("Grow", "the city raises as many materials again for itself, to build"),
        DEFEND("Defend", "beats off raids on the city without your guards"),
        TRADE("Trade", "sends half again as much wealth");

        public final String displayName, does;

        Focus(String displayName, String does) {
            this.displayName = displayName;
            this.does = does;
        }

        public Focus next() {
            return values()[(ordinal() + 1) % values().length];
        }

        /** Saved as ordinal + 1, so a missing value (0) is the default, Grow. */
        public static Focus of(int saved) {
            return saved <= 0 || saved > values().length ? GROW : values()[saved - 1];
        }

        public int saved() {
            return ordinal() + 1;
        }
    }

    /** Whether the city has its governor yet: any held city, an Occupied one only after its unrest. */
    public static boolean governed(HeldKind kind, long daysHeld) {
        return kind != HeldKind.OCCUPIED || daysHeld >= RivalCityRules.UNREST_DAYS;
    }

    /** The day's loyalty a governor gives: its keep and kinship. */
    public static int keep(boolean kin) {
        return KEEP + (kin ? KIN : 0);
    }

    /** The day's upkeep loyalty: posted guards' bonus or the governor's, whichever is more, never both. */
    public static int upkeep(boolean guarded, boolean governed, boolean kin) {
        return Math.max(guarded ? RivalCityRules.GUARDED : 0, governed ? keep(kin) : 0);
    }

    /** The day's tribute by focus: what goes to the town, and what a Grow city raises for itself. */
    public record Split(Map<Resource, Long> town, Map<Resource, Long> city) {}

    public static Split split(Map<Resource, Long> tribute, Focus focus, boolean governed) {
        Map<Resource, Long> town = new EnumMap<>(Resource.class), city = new EnumMap<>(Resource.class);
        town.putAll(tribute);
        if (!governed) return new Split(town, city);
        switch (focus) {
            case GROW -> {
                // Tribute is minted, not taken from the city: a Grow governor raises as much again for the city itself.
                long m = town.getOrDefault(Resource.MATERIALS, 0L);
                if (m > 0) city.put(Resource.MATERIALS, m);
            }
            case TRADE -> town.computeIfPresent(Resource.WEALTH, (r, w) -> w + w / 2);
            default -> {}
        }
        return new Split(town, city);
    }

    /** A Defend governor beats off raids on its city as posted guards would. */
    public static boolean defends(Focus focus, boolean governed) {
        return governed && focus == Focus.DEFEND;
    }
}
