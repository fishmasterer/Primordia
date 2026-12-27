package dev.primordia.core.civ.hero;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * Every hero of a world. Immutable.
 *
 * @param begun the players whose companions were made heroes when they first had a town. It happens once: later ones are theirs to choose
 */
public record HeroBook(Map<UUID, Hero> heroes, Set<UUID> begun) {
    public static final HeroBook EMPTY = new HeroBook(Map.of(), Set.of());

    public HeroBook {
        heroes = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(heroes));
        begun = Set.copyOf(begun);
    }

    public Optional<Hero> get(UUID id) {
        return Optional.ofNullable(heroes.get(id));
    }

    /** A player's own, in the order they came. */
    public List<Hero> of(UUID owner) {
        return heroes.values().stream().filter(h -> h.owner().equals(owner)).toList();
    }

    public HeroBook with(Hero h) {
        if (h.equals(heroes.get(h.id()))) return this;
        Map<UUID, Hero> m = new LinkedHashMap<>(heroes);
        m.put(h.id(), h);
        return new HeroBook(m, begun);
    }

    public HeroBook without(UUID id) {
        if (!heroes.containsKey(id)) return this;
        Map<UUID, Hero> m = new LinkedHashMap<>(heroes);
        m.remove(id);
        return new HeroBook(m, begun);
    }

    public HeroBook change(UUID id, UnaryOperator<Hero> with) {
        return get(id).map(h -> with(with.apply(h))).orElse(this);
    }

    public HeroBook began(UUID player) {
        if (begun.contains(player)) return this;
        Set<UUID> s = new LinkedHashSet<>(begun);
        s.add(player);
        return new HeroBook(heroes, s);
    }
}
