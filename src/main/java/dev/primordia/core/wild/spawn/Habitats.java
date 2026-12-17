package dev.primordia.core.wild.spawn;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Which niches live in a biome, from the loaded habitat files.
 *
 * <ul>
 *   <li>The base habitat is the best non-merge match: a file naming the biome's id beats one matching by tag, and
 *       either beats a fallback. Ties go to the first file by id.</li>
 *   <li>Every matching {@code "merge": true} file adds its niches on top (a niche with the same id replaces the
 *       base's), so an add-on can put one new creature into every forest.</li>
 *   <li>A biome with no match at all has no niches. Primordia's two fallbacks cover both dimensions, so a biome is
 *       empty only when a file says so.</li>
 * </ul>
 */
public final class Habitats {
    private Habitats() {}

    /** Every loaded habitat file, by id. Filled by the content pipeline from {@code data/<namespace>/habitats/}. */
    public static final dev.primordia.core.content.ContentRegistry<Habitat> REGISTRY =
            new dev.primordia.core.content.ContentRegistry<Habitat>("habitats").validator((id, h, all, problem) -> validate(h, problem));

    /** Resolves a biome against the loaded habitats. */
    public static Resolved resolve(String biomeId, Predicate<String> hasTag) {
        return resolve(REGISTRY.all(), biomeId, hasTag);
    }

    /** What lives in one biome. {@code sources} are the ids of the files used, base first. */
    public record Resolved(double density, List<Niche> niches, List<String> sources) {
        public static final Resolved EMPTY = new Resolved(1.0, List.of(), List.of());
    }

    /** Resolves a biome against every habitat (iterated in a stable order). */
    public static Resolved resolve(Map<String, Habitat> habitats, String biomeId, Predicate<String> hasTag) {
        String baseId = null;
        Habitat base = null;
        int baseRank = -1;
        List<Map.Entry<String, Habitat>> merges = new ArrayList<>();
        for (var e : habitats.entrySet()) {
            Habitat h = e.getValue();
            int m = h.match(biomeId, hasTag);
            if (m == 0) continue;
            if (h.merge()) {
                merges.add(e);
                continue;
            }
            int rank = h.fallback() ? 0 : m;
            if (rank > baseRank) {
                baseRank = rank;
                base = h;
                baseId = e.getKey();
            }
        }
        if (base == null && merges.isEmpty()) return Resolved.EMPTY;
        Map<String, Niche> niches = new LinkedHashMap<>();
        List<String> sources = new ArrayList<>();
        double density = 1.0;
        if (base != null) {
            base.niches().forEach(n -> niches.put(n.id(), n));
            sources.add(baseId);
            density = base.density();
        }
        for (var e : merges) {
            e.getValue().niches().forEach(n -> niches.put(n.id(), n));
            sources.add(e.getKey());
        }
        return new Resolved(density, List.copyOf(niches.values()), List.copyOf(sources));
    }

    /** Checks one habitat file; reports each problem. */
    public static void validate(Habitat h, Consumer<String> problem) {
        if (h.biomes().isEmpty()) problem.accept("lists no biomes");
        if (h.density() < 0 || h.density() > 10) problem.accept("density must be 0 to 10");
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (Niche n : h.niches()) {
            String where = "niche " + n.id() + ": ";
            if (n.id().isBlank()) problem.accept("a niche has no id");
            if (!ids.add(n.id())) problem.accept(where + "id used twice");
            if (n.slot() < -1 || n.slot() > 3) problem.accept(where + "slot must be 0 to 3");
            if (n.weight() <= 0) problem.accept(where + "weight must be above 0");
            if (n.herdMin() < 1 || n.herdMax() < n.herdMin() || n.herdMax() > 16)
                problem.accept(where + "herd must be [min, max] with 1 <= min <= max <= 16");
            Niche.Where w = n.where();
            if (w.minY() != null && w.maxY() != null && w.minY() > w.maxY()) problem.accept(where + "min_y is above max_y");
            if (w.minLight() != null && w.maxLight() != null && w.minLight() > w.maxLight())
                problem.accept(where + "min_light is above max_light");
            if (w.nearFluid() != null && !w.nearFluid().equals("water") && !w.nearFluid().equals("lava"))
                problem.accept(where + "near_fluid must be water or lava");
            if (w.minDepth() > 0 && n.context() != Niche.Context.WATER)
                problem.accept(where + "min_depth only applies to the water context");
        }
    }
}
