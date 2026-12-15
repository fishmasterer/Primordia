package dev.primordia.neoforge.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Loads data/&lt;namespace&gt;/parts/*.json on every datapack (re)load.
 *
 * <p>On a dedicated server the loaded parts reach clients through
 * {@link dev.primordia.neoforge.network.SyncPartsPayload}, which calls {@link #acceptSync}.
 */
public final class PartDataLoader extends SimpleJsonResourceReloadListener implements PartLookup {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().create();
    public static final PartDataLoader INSTANCE = new PartDataLoader();

    private volatile Map<String, PartDefinition> parts = Map.of();
    private volatile Map<String, GenomeCodecs.PartJson> raw = Map.of();

    private PartDataLoader() {
        super(GSON, "parts");
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Map<String, PartDefinition> loaded = new HashMap<>();
        Map<String, GenomeCodecs.PartJson> loadedRaw = new HashMap<>();
        files.forEach((id, json) -> GenomeCodecs.PART_JSON.parse(JsonOps.INSTANCE, json)
                .resultOrPartial(err -> LOG.error("Bad part file {}: {}", id, err))
                .ifPresent(p -> {
                    loaded.put(id.toString(), p.toDefinition(id.toString()));
                    loadedRaw.put(id.toString(), p);
                }));
        parts = Map.copyOf(loaded);
        raw = Map.copyOf(loadedRaw);
        LOG.info("Loaded {} creature parts", parts.size());
    }

    /** Client side: replace the parts with the server's. */
    public void acceptSync(Map<String, GenomeCodecs.PartJson> synced) {
        Map<String, PartDefinition> defs = new HashMap<>();
        synced.forEach((id, p) -> defs.put(id, p.toDefinition(id)));
        parts = Map.copyOf(defs);
        raw = Map.copyOf(synced);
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
