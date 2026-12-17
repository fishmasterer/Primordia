package dev.primordia.core.tribe;

import java.util.List;

/**
 * Datapack settings for rival tribes ({@code data/primordia/tribe/rivals.json}): how many, their starting sizes, the
 * tribe population that releases the later ones, how far from the Totem their camps go, and how many must be won
 * before the tribe may found a town.
 *
 * <p>Spore has 5 rivals; the density check (gap 3) found 3 too few to choose between. The built-in file now settles
 * 5 but still asks for 3 wins, so the extra two are a choice of which rivals to win, not more work: the Tribe
 * stage's length stays about the same.
 *
 * @param winsNeeded rivals to win before the town; at most {@code count}, and {@code count} when 0 or less
 */
public record RivalsConfig(int count, List<Integer> sizes, int releasePopulation, int minDistance, int maxDistance,
                           int winsNeeded) {
    /** The built-in numbers: 5 rivals of 6, 8, 10, 7 and 12; all five at founding (core gameplay plan, step 2); 150 to 400 blocks away; 3 to win. */
    public static final RivalsConfig DEFAULT = new RivalsConfig(5, List.of(6, 8, 10, 7, 12), 1, 150, 400, 3);

    /** Every rival must be won (the old rule, for packs that don't say {@code wins_needed}). */
    public RivalsConfig(int count, List<Integer> sizes, int releasePopulation, int minDistance, int maxDistance) {
        this(count, sizes, releasePopulation, minDistance, maxDistance, count);
    }

    public RivalsConfig {
        count = Math.max(0, count);
        winsNeeded = winsNeeded <= 0 ? count : Math.min(winsNeeded, count);
        sizes = sizes == null ? List.of() : List.copyOf(sizes);
        releasePopulation = Math.max(1, releasePopulation);
        minDistance = Math.max(0, minDistance);
        maxDistance = Math.max(minDistance, maxDistance);
    }
}
