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
 * @param ground   block ids or tags a land niche here spawns on when it sets no {@code where.on} of its own
 * @param closed   merge files add nothing to these biomes (the mushroom island, the deep dark)
 */
public record Habitat(List<String> biomes, double density, boolean merge, boolean fallback, List<Niche> niches,
                      List<String> ground, boolean closed) {
    public Habitat {
        biomes = List.copyOf(biomes);
        niches = List.copyOf(niches);
        ground = List.copyOf(ground);
    }

    public Habitat(List<String> biomes, double density, boolean merge, boolean fallback, List<Niche> niches) {
        this(biomes, density, merge, fallback, niches, List.of(), false);
    }

    public Habitat(List<String> biomes, double density, boolean merge, boolean fallback, List<Niche> niches, List<String> ground) {
        this(biomes, density, merge, fallback, niches, ground, false);
    }

    /** The niches with this habitat's ground filled in where a land niche sets none. */
    public List<Niche> groundedNiches() {
        if (ground.isEmpty()) return niches;
        List<Niche> out = new java.util.ArrayList<>(niches.size());
        for (Niche n : niches) out.add(n.context() == Niche.Context.LAND && n.where().on().isEmpty() ? n.withGround(ground) : n);
        return out;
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
