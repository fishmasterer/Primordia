package dev.primordia.core.wild.spawn;

import java.util.List;

/**
 * Everything a spawn pass knows about one column: the biome, the time, the weather and the points found there.
 *
 * @param time null where the dimension has no day (the Nether): niches with a time condition never fit there
 */
public record SpawnConditions(TimeOfDay time, Weather weather, List<SpawnPoint> points) {
    public SpawnConditions {
        points = List.copyOf(points);
    }
}
