package dev.primordia.core.wild.spawn;

import java.util.List;

/**
 * One habitat file ({@code data/<namespace>/habitats/*.json}): the biomes it covers and the niches that live there.
 *
 * @param biomes   biome ids ({@code minecraft:plains}) or tags ({@code #minecraft:is_forest})
 * @param density  scales the local herd cap in these biomes (1.0 is normal)
 * @param merge    add these niches to whatever habitat the biome already has, instead of replacing it
 * @param fallback a dimension-wide default: used only when no other non-merge habitat matches
 * @param niches   the slots creatures fill here
 */
public record Habitat(List<String> biomes, double density, boolean merge, boolean fallback, List<Niche> niches) {
    public Habitat {
        biomes = List.copyOf(biomes);
        niches = List.copyOf(niches);
    }

    /** How well this habitat matches a biome: 2 by id, 1 by tag, 0 not at all. */
    public int match(String biomeId, java.util.function.Predicate<String> hasTag) {
        int best = 0;
        for (String b : biomes) {
            if (b.startsWith("#")) {
                if (best < 1 && hasTag.test(b.substring(1))) best = 1;
            } else if (b.equals(biomeId)) {
                return 2;
            }
        }
        return best;
    }
}
