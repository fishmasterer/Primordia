package dev.primordia.neoforge.content;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import dev.primordia.core.content.LoadReport;
import dev.primordia.neoforge.network.SyncContentPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * The one load, validate and sync path for every kind of data-driven content.
 *
 * <ol>
 *   <li>Server (re)load: read every registered kind's folder, in registration order, so a kind can refer to
 *       kinds registered before it (parts name slots and abilities).</li>
 *   <li>Decode each file with the kind's codec; a bad file is reported and skipped.</li>
 *   <li>Hand the decoded entries to the kind, which validates the whole set and swaps it in.</li>
 *   <li>Send the same JSON text to clients ({@link SyncContentPayload}); they run steps 2 and 3 too.</li>
 * </ol>
 */
public final class ContentPipeline extends SimplePreparableReloadListener<Map<String, Map<ResourceLocation, JsonElement>>> {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().create();
    public static final ContentPipeline INSTANCE = new ContentPipeline();

    private final Map<String, ContentType<?>> types = new LinkedHashMap<>();
    /** Last loaded JSON text per kind, for client sync. */
    private volatile Map<String, Map<String, String>> raw = Map.of();
    private volatile Map<String, LoadReport> reports = Map.of();

    private ContentPipeline() {}

    /** Adds a kind. Call during mod construction; kinds load in the order they are registered. */
    public static synchronized void register(ContentType<?> type) {
        if (INSTANCE.types.containsKey(type.directory()))
            throw new IllegalStateException("Content kind already registered: " + type.directory());
        INSTANCE.types.put(type.directory(), type);
    }

    public List<String> directories() { return List.copyOf(types.keySet()); }

    @Override
    protected Map<String, Map<ResourceLocation, JsonElement>> prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<String, Map<ResourceLocation, JsonElement>> out = new LinkedHashMap<>();
        for (String dir : types.keySet()) {
            Map<ResourceLocation, JsonElement> files = new HashMap<>();
            SimpleJsonResourceReloadListener.scanDirectory(manager, dir, GSON, files);
            out.put(dir, files);
        }
        return out;
    }

    @Override
    protected void apply(Map<String, Map<ResourceLocation, JsonElement>> prepared, ResourceManager manager, ProfilerFiller profiler) {
        Map<String, Map<String, String>> text = new LinkedHashMap<>();
        for (var e : prepared.entrySet()) {
            Map<String, String> byId = new TreeMap<>();
            e.getValue().forEach((id, json) -> byId.put(id.toString(), json.toString()));
            text.put(e.getKey(), byId);
        }
        raw = text;
        reports = loadAll(text);
    }

    /** Client side: load what the server sent. */
    public void acceptSync(SyncContentPayload payload) {
        Map<String, Map<String, String>> text = new LinkedHashMap<>();
        // Keep our registration order, whatever order the payload came in.
        for (String dir : types.keySet()) {
            Map<String, String> sent = payload.content().get(dir);
            if (sent != null) text.put(dir, sent);
        }
        reports = loadAll(text);
    }

    private Map<String, LoadReport> loadAll(Map<String, Map<String, String>> text) {
        Map<String, LoadReport> out = new LinkedHashMap<>();
        for (var t : types.values()) {
            Map<String, String> files = text.getOrDefault(t.directory(), Map.of());
            LoadReport r = load(t, files);
            out.put(t.directory(), r);
            LOG.info("Primordia content {}", r.summary());
            r.problems().forEach(p -> LOG.error("Primordia {}: {}", t.directory(), p));
        }
        return out;
    }

    private static <T> LoadReport load(ContentType<T> type, Map<String, String> files) {
        Map<String, T> decoded = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        files.forEach((id, json) -> {
            JsonElement el;
            try {
                el = JsonParser.parseString(json);
            } catch (RuntimeException ex) {
                problems.add(id + ": not valid JSON (" + ex.getMessage() + ")");
                return;
            }
            type.codec().parse(JsonOps.INSTANCE, el)
                    .resultOrPartial(err -> problems.add(id + ": " + err))
                    .ifPresent(v -> decoded.put(id, v));
        });
        return type.accept().apply(decoded, problems);
    }

    /** What a client needs: everything the server loaded, but for the ship modules and vehicle parts that are as the mod has them, which it has too. */
    public SyncContentPayload syncPayload() {
        Map<String, Map<String, String>> out = new LinkedHashMap<>(raw);
        out.computeIfPresent("ship_modules", (dir, all) -> changed(all, dev.primordia.core.voyage.ship.Modules::isBundled));
        out.computeIfPresent("vehicle_parts", (dir, all) -> changed(all, dev.primordia.core.civ.vehicle.VehicleParts::isBundled));
        return new SyncContentPayload(out);
    }

    private static Map<String, String> changed(Map<String, String> all, java.util.function.BiPredicate<String, String> bundled) {
        Map<String, String> out = new TreeMap<>(all);
        out.entrySet().removeIf(e -> bundled.test(e.getKey(), e.getValue()));
        return out;
    }

    public Map<String, LoadReport> reports() { return reports; }

    public Optional<LoadReport> report(String directory) { return Optional.ofNullable(reports.get(directory)); }
}
