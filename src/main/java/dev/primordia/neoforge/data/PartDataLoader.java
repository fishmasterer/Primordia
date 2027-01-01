package dev.primordia.neoforge.data;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.content.LoadReport;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartTiers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * The live creature parts, from {@code data/<namespace>/parts/*.json}. Loading, /reload and client sync go
 * through the shared {@link dev.primordia.neoforge.content.ContentPipeline} (kind "parts"), after slots and
 * abilities, so part files can use datapack slots and abilities.
 */
public final class PartDataLoader implements PartLookup {
    public static final PartDataLoader INSTANCE = new PartDataLoader();

    private volatile Map<String, PartDefinition> parts = Map.of();
    private volatile Map<String, GenomeCodecs.PartJson> raw = Map.of();

    private PartDataLoader() {}

    /** The pipeline's hook: swaps in a decoded set of parts. Unknown abilities are reported but kept. */
    public LoadReport accept(Map<String, GenomeCodecs.PartJson> loaded, List<String> decodeProblems) {
        List<String> problems = new ArrayList<>(decodeProblems);
        Map<String, PartDefinition> defs = new TreeMap<>();
        Map<String, GenomeCodecs.PartJson> rawAll = new TreeMap<>();
        loaded.forEach((id, p) -> {
            for (String a : p.abilities())
                if (!Abilities.REGISTRY.contains(a)) problems.add(id + ": unknown ability " + a + " (kept, but nothing uses it)");
            for (String w : p.work())
                if (dev.primordia.core.work.BodyWork.Kind.parse(w).isEmpty()) problems.add(id + ": unknown work " + w + " (left out)");
            if (PartTiers.tierOf(id) > 1) problems.add(id + ": a part file name ending in _2 or _3 clashes with tier names");
            // "tiers": 3 also makes <id>_t2 and <id>_t3 (PartTiers), drawn with the same model.
            PartTiers.expand(p.toDefinition(id), p.tiers()).forEach((tierId, def) -> {
                if (defs.containsKey(tierId)) return;
                defs.put(tierId, def);
                rawAll.put(tierId, tierId.equals(id) ? p : p.asTier(def));
            });
        });
        parts = Collections.unmodifiableMap(new LinkedHashMap<>(defs));
        raw = Map.copyOf(rawAll);
        return new LoadReport("parts", defs.size(), defs.size(), problems);
    }

    public Map<String, GenomeCodecs.PartJson> rawParts() {
        return raw;
    }

    @Override
    public Optional<PartDefinition> get(String id) {
        return Optional.ofNullable(parts.get(id));
    }

    /** Model path, socket and other render-side data for a part. */
    public Optional<GenomeCodecs.PartJson> renderData(String id) {
        return Optional.ofNullable(raw.get(id));
    }

    public Map<String, PartDefinition> all() {
        return parts;
    }
}
