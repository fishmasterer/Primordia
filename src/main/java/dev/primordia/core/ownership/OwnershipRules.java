package dev.primordia.core.ownership;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Who may lead, feed, revive or edit something owned, and who counts as a friend. Pure rules: the game layer
 * supplies a {@link World} that answers lookups from saved data, so all of this works with every owner offline.
 */
public final class OwnershipRules {
    private OwnershipRules() {}

    /** What the rules need to know about the world. */
    public interface World {
        /** Players who share and lead a species (its owners). Empty if the species is unknown. */
        Set<UUID> speciesPlayers(UUID species);

        Optional<Settlement> settlement(UUID id);

        /** Two players are on the same team (or the same player). */
        boolean playersAllied(UUID a, UUID b);
    }

    /** The species behind an owner, if any: a species itself, or a settlement's species. */
    public static Optional<UUID> species(Owner o, World w) {
        return switch (o.kind()) {
            case SPECIES -> Optional.of(o.id());
            case SETTLEMENT -> w.settlement(o.id()).map(Settlement::species);
            case PLAYER -> Optional.empty();
        };
    }

    /** Players who directly lead what this owner owns. */
    public static Set<UUID> controllers(Owner o, World w) {
        return switch (o.kind()) {
            case PLAYER -> Set.of(o.id());
            case SPECIES -> Set.copyOf(w.speciesPlayers(o.id()));
            case SETTLEMENT -> {
                Optional<Settlement> s = w.settlement(o.id());
                if (s.isEmpty()) yield Set.of();
                Set<UUID> out = new HashSet<>(w.speciesPlayers(s.get().species()));
                s.get().leader().ifPresent(out::add);
                yield Set.copyOf(out);
            }
        };
    }

    /** May this player give orders, feed for DNA, revive and edit? */
    public static boolean canCommand(Owner o, UUID player, World w) {
        return controllers(o, w).contains(player);
    }

    /** Is the player a friend: a controller, or on a controller's team? */
    public static boolean friendlyToPlayer(Owner o, UUID player, World w) {
        for (UUID c : controllers(o, w)) if (w.playersAllied(c, player)) return true;
        return false;
    }

    /** Two owned things are on the same side: same owner, same species, or controllers on one team. */
    public static boolean allied(Owner a, Owner b, World w) {
        if (a.equals(b)) return true;
        Optional<UUID> sa = species(a, w), sb = species(b, w);
        if (sa.isPresent() && sa.equals(sb)) return true;
        Set<UUID> ca = controllers(a, w), cb = controllers(b, w);
        for (UUID x : ca) for (UUID y : cb) if (w.playersAllied(x, y)) return true;
        return false;
    }
}
