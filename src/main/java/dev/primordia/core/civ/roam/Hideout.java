package dev.primordia.core.civ.roam;

import dev.primordia.core.civ.war.Roster;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A camp of robbers beside the road from one city to another (docs/roaming-parties.md, "Hideouts"). Bands come from it and bring back what
 * they take, until somebody clears it out. Immutable; its rules are {@link HideoutRules}.
 *
 * @param a      the city whose traders they rob, and {@code b} the one that waits for them
 * @param name   whose robbers they are: a free tribe's, or outcasts of the city itself
 * @param level  the level of the city when they came, which says how many stay at home and how good their chief is
 * @param roster those who stay at home, their chief among them
 * @param chief  the chief's own stack
 * @param stash  the crates they have brought back, by item
 * @param until  the last day they stay
 * @param known  the players who have spotted it
 */
public record Hideout(UUID id, UUID a, UUID b, String dim, double x, double z, String name, int level, Roster roster, UUID chief, Map<String, Integer> stash, long until, Set<UUID> known) {
    public Hideout {
        stash = Map.copyOf(stash);
        known = Set.copyOf(known);
    }

    public boolean on(UUID from, UUID to) {
        return a.equals(from) && b.equals(to) || a.equals(to) && b.equals(from);
    }

    public double from(double ox, double oz) {
        return Math.hypot(ox - x, oz - z);
    }

    public int crates() {
        return stash.values().stream().mapToInt(n -> n).sum();
    }

    public Hideout with(Roster r) {
        return new Hideout(id, a, b, dim, x, z, name, level, r, chief, stash, until, known);
    }

    public Hideout knownTo(UUID player) {
        Set<UUID> now = new HashSet<>(known);
        now.add(player);
        return new Hideout(id, a, b, dim, x, z, name, level, roster, chief, stash, until, now);
    }

    /** With more crates of something, as far as there is room. */
    public Hideout stashed(String item, int crates) {
        int more = Math.min(crates, HideoutRules.STASH - crates());
        if (more <= 0) return this;
        Map<String, Integer> now = new HashMap<>(stash);
        now.merge(item, more, Integer::sum);
        return new Hideout(id, a, b, dim, x, z, name, level, roster, chief, now, until, known);
    }
}
