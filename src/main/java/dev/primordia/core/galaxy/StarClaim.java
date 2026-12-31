package dev.primordia.core.galaxy;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What a town has built at a star, against another town's there. The star is the town's whose planet there is at the
 * highest level, then the one's with most buildings, then the one's that founded first. Pure.
 *
 * @param level     the highest level of a planet there that it has a colony on
 * @param buildings what stands in all its colonies there
 * @param founded   the world day of its first colony there
 */
public record StarClaim(UUID town, int level, int buildings, long founded) {
    /** The better claim first. Two that founded on the same day go by the town's id, so the map and the server always agree. */
    private static final Comparator<StarClaim> BEST = Comparator.comparingInt(StarClaim::level).thenComparingInt(StarClaim::buildings).reversed()
            .thenComparingLong(StarClaim::founded).thenComparing(StarClaim::town);

    /** The same town's claim with another colony's beside it. */
    public StarClaim with(StarClaim o) {
        return new StarClaim(town, Math.max(level, o.level), buildings + o.buildings, Math.min(founded, o.founded));
    }

    /** The town a star goes to, from every colony there. */
    public static Optional<UUID> holder(Collection<StarClaim> colonies) {
        Map<UUID, StarClaim> by = new HashMap<>();
        for (StarClaim c : colonies) by.merge(c.town, c, StarClaim::with);
        return by.values().stream().min(BEST).map(StarClaim::town);
    }
}
