package dev.primordia.core.voyage.ship;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Who besides its owner may fly a ship, and who may rebuild it. The owner always may do both.
 *
 * @param named the players {@link Access#NAMED} means, by id, with the name each had when they were added
 */
public record CrewRights(Access fly, Access rebuild, Map<UUID, String> named) {
    /** Names kept for one ship at most. */
    public static final int MOST = 16;

    public enum Access {
        ME, TEAM, NAMED;

        public static Optional<Access> byId(String id) {
            for (Access a : values()) if (a.id().equals(id)) return Optional.of(a);
            return Optional.empty();
        }

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public Access next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    /** Only the owner. */
    public static final CrewRights MINE = new CrewRights(Access.ME, Access.ME, Map.of());

    public CrewRights {
        Map<UUID, String> kept = new LinkedHashMap<>();
        for (var e : named.entrySet()) if (kept.size() < MOST) kept.put(e.getKey(), e.getValue());
        named = java.util.Collections.unmodifiableMap(kept);
    }

    /** @param team whether they are on the owner's team */
    public boolean mayFly(UUID who, UUID owner, boolean team) {
        return may(fly, who, owner, team);
    }

    public boolean mayRebuild(UUID who, UUID owner, boolean team) {
        return may(rebuild, who, owner, team);
    }

    private boolean may(Access a, UUID who, UUID owner, boolean team) {
        return who.equals(owner) || switch (a) {
            case ME -> false;
            case TEAM -> team;
            case NAMED -> named.containsKey(who);
        };
    }

    public CrewRights withFly(Access a) {
        return new CrewRights(a, rebuild, named);
    }

    public CrewRights withRebuild(Access a) {
        return new CrewRights(fly, a, named);
    }

    public CrewRights with(UUID who, String name) {
        Map<UUID, String> m = new LinkedHashMap<>(named);
        m.put(who, name);
        return new CrewRights(fly, rebuild, m);
    }

    public CrewRights without(UUID who) {
        Map<UUID, String> m = new LinkedHashMap<>(named);
        m.remove(who);
        return new CrewRights(fly, rebuild, m);
    }
}
