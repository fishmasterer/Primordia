package dev.primordia.neoforge.form;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.primordia.core.companion.MoveTuning;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.MoveTuningPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads {@code data/primordia/movement_tuning.json} into {@link MoveTuning} on load and {@code /reload}. A number it leaves out keeps its usual value. */
public final class MoveTuningFile extends SimplePreparableReloadListener<String> {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ResourceLocation FILE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "movement_tuning.json");
    private static volatile String text = "{}";

    @Override
    protected String prepare(ResourceManager resources, ProfilerFiller profiler) {
        var file = resources.getResource(FILE);
        if (file.isEmpty()) return "{}";
        try (Reader r = file.get().openAsReader()) {
            return JsonParser.parseReader(r).toString();
        } catch (Exception e) {
            LOG.error("Could not read {}; the usual numbers are used", FILE, e);
            return "{}";
        }
    }

    @Override
    protected void apply(String json, ResourceManager resources, ProfilerFiller profiler) {
        text = json;
        use(json);
    }

    /** Puts a file's numbers to use: the server's own, and on a client what its server sent. */
    public static void use(String json) {
        List<String> problems = new ArrayList<>();
        Map<String, Double> numbers = new LinkedHashMap<>();
        try {
            for (var e : JsonParser.parseString(json).getAsJsonObject().entrySet()) try {
                numbers.put(e.getKey(), e.getValue().getAsDouble());
            } catch (RuntimeException bad) {
                problems.add(e.getKey() + " is not a number");
            }
        } catch (RuntimeException e) {
            problems.add("not a JSON object");
        }
        MoveTuning.use(MoveTuning.read(numbers, problems));
        for (String p : problems) LOG.warn("{}: {}", FILE, p);
    }

    public static MoveTuningPayload payload() { return new MoveTuningPayload(text); }
}
