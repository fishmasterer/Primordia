package dev.primordia.core.tribe;

import java.util.List;

/**
 * Datapack settings for rival tribes ({@code data/primordia/tribe/rivals.json}): how many, their starting sizes, the
 * tribe population that releases the later ones, and how far from the Totem their camps go.
 */
public record RivalsConfig(int count, List<Integer> sizes, int releasePopulation, int minDistance, int maxDistance) {
    /** The spec's numbers: 3 rivals of 6, 8 and 10; the later two at 8 members; 150 to 400 blocks away. */
    public static final RivalsConfig DEFAULT = new RivalsConfig(3, List.of(6, 8, 10), 8, 150, 400);

    public RivalsConfig {
        count = Math.max(0, count);
        sizes = sizes == null ? List.of() : List.copyOf(sizes);
        releasePopulation = Math.max(1, releasePopulation);
        minDistance = Math.max(0, minDistance);
        maxDistance = Math.max(minDistance, maxDistance);
    }
}
