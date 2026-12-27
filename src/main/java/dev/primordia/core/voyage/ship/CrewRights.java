package dev.primordia.core.voyage.ship;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Who besides its owner may fly a ship, rebuild it, furnish its rooms and berth crew in it. The owner always may do all.
 *
 * @param furnish who may place and break in its rooms' free space, use room plates and open placed chests
 * @param crew    who may berth creatures of their own aboard and set the crew's jobs (interiors brief R3)
 * @param hold    who may open the ship's hold, by its hatch or by any locker or cabinet aboard
 * @param locked  "Lock furnishing": nobody but the owner furnishes, whatever {@code furnish} says
 * @param named   the players {@link Access#NAMED} means, by id, with the name each had when they were added
 */
public record CrewRights(Access fly, Access rebuild, Access furnish, Access crew, Access hold, boolean locked, Map<UUID, String> named) {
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

    /** Only the owner flies and rebuilds it and opens its hold; the owner's team may furnish it and berth crew (old ships too). */
    public static final CrewRights MINE = new CrewRights(Access.ME, Access.ME, Access.TEAM, Access.TEAM, Access.ME, false, Map.of());

    /** The rights of a ship from before rooms could be furnished: theirs to fly and rebuild, furnishing and crew for the team. */
    public CrewRights(Access fly, Access rebuild, Map<UUID, String> named) {
        this(fly, rebuild, Access.TEAM, Access.TEAM, Access.ME, false, named);
    }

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

    /** Whether they may place and break in its rooms and open what is placed there. Lock furnishing leaves only the owner. */
    public boolean mayFurnish(UUID who, UUID owner, boolean team) {
        return who.equals(owner) || !locked && may(furnish, who, owner, team);
    }

    public boolean mayCrew(UUID who, UUID owner, boolean team) {
        return may(crew, who, owner, team);
    }

    /** Whether they may open the hold. Lock furnishing has no say in it. */
    public boolean mayHold(UUID who, UUID owner, boolean team) {
        return may(hold, who, owner, team);
    }

    private boolean may(Access a, UUID who, UUID owner, boolean team) {
        return who.equals(owner) || switch (a) {
            case ME -> false;
            case TEAM -> team;
            case NAMED -> named.containsKey(who);
        };
    }

    public CrewRights withFly(Access a) {
        return new CrewRights(a, rebuild, furnish, crew, hold, locked, named);
    }

    public CrewRights withRebuild(Access a) {
        return new CrewRights(fly, a, furnish, crew, hold, locked, named);
    }

    public CrewRights withFurnish(Access a) {
        return new CrewRights(fly, rebuild, a, crew, hold, locked, named);
    }

    public CrewRights withCrew(Access a) {
        return new CrewRights(fly, rebuild, furnish, a, hold, locked, named);
    }

    public CrewRights withHold(Access a) {
        return new CrewRights(fly, rebuild, furnish, crew, a, locked, named);
    }

    public CrewRights withLocked(boolean on) {
        return new CrewRights(fly, rebuild, furnish, crew, hold, on, named);
    }

    public CrewRights with(UUID who, String name) {
        Map<UUID, String> m = new LinkedHashMap<>(named);
        m.put(who, name);
        return new CrewRights(fly, rebuild, furnish, crew, hold, locked, m);
    }

    public CrewRights without(UUID who) {
        Map<UUID, String> m = new LinkedHashMap<>(named);
        m.remove(who);
        return new CrewRights(fly, rebuild, furnish, crew, hold, locked, m);
    }
}
