package dev.primordia.neoforge.civ;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.neoforge.Primordia;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.Reader;
import java.util.Optional;

/** Reads {@code data/primordia/civ_tuning.json} each time a server loads its data. A file with a mistake in it is reported and the mod's own numbers are used. */
public final class CivTuningLoader extends SimplePreparableReloadListener<Optional<JsonElement>> {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ResourceLocation FILE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, CivTuning.FILE);

    @Override
    protected Optional<JsonElement> prepare(ResourceManager manager, ProfilerFiller profiler) {
        return manager.getResource(FILE).flatMap(r -> {
            try (Reader in = r.openAsReader()) {
                return Optional.of(JsonParser.parseReader(in));
            } catch (IOException | RuntimeException e) {
                LOG.error("Primordia {}: can't be read", FILE, e);
                return Optional.empty();
            }
        });
    }

    @Override
    protected void apply(Optional<JsonElement> file, ResourceManager manager, ProfilerFiller profiler) {
        try {
            CivTuning.use(file.orElse(null));
        } catch (RuntimeException e) {
            LOG.error("Primordia {}: {}", FILE, e.toString());
            CivTuning.use(null);
        }
    }
}
