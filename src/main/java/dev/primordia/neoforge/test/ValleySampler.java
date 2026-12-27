package dev.primordia.neoforge.test;

import com.mojang.logging.LogUtils;
import dev.primordia.core.start.StartValley;
import dev.primordia.neoforge.start.StartLand;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Development only: the start valleys many worlds would get (docs/start-valley.md).
 * {@code ./gradlew runGameTestServer -PvalleySamples=20} finds the valley of twenty world seeds, writes them to
 * build/valley-samples/valleys.tsv with how long each took, and the shape of the land round the first four. No game test runs.
 */
public final class ValleySampler {
    private ValleySampler() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** Blocks out from the start that a picture of the land reaches. */
    private static final int HALF = 208, PICTURES = 4;

    public static void registerIfAsked() {
        String asked = System.getProperty("primordia.valleySamples");
        if (asked == null) return;
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
            try {
                sample(e.getServer(), Path.of(System.getProperty("primordia.valleySamples.to")), Integer.parseInt(asked));
            } catch (IOException x) {
                throw new java.io.UncheckedIOException(x);
            }
            Runtime.getRuntime().halt(0);
        });
    }

    private static void sample(MinecraftServer server, Path dir, int count) throws IOException {
        Files.createDirectories(dir);
        var access = server.registryAccess();
        var settings = access.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        var biomes = access.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD);
        var gen = new NoiseBasedChunkGenerator(MultiNoiseBiomeSource.createFromPreset(biomes), settings);
        List<String> out = new ArrayList<>();
        for (int n = 0; n < count; n++) {
            long seed = 1000 + n * 7919L;
            StartLand land = new StartLand(gen, RandomState.create(settings.value(), access.lookupOrThrow(Registries.NOISE), seed), server.overworld());
            long from = System.nanoTime();
            var found = StartValley.find(land);
            long ms = (System.nanoTime() - from) / 1_000_000;
            String line = seed + "\t" + ms + "\t" + found.map(f -> String.format(java.util.Locale.ROOT, "%.3f\t%d,%d,%d\t%.0f\t%d,%d,%d\t%d,%d,%d\t%d,%d,%d\t%s", f.score(),
                    f.start().x(), f.start().y(), f.start().z(), f.yaw(), f.landing().x(), f.landing().y(), f.landing().z(), f.beach().x(), f.beach().y(), f.beach().z(),
                    f.site().x(), f.site().y(), f.site().z(), gen.getBiomeSource().getNoiseBiome(f.start().x() >> 2, f.start().y() >> 2, f.start().z() >> 2, land.random().sampler()).unwrapKey().orElseThrow().location().getPath())).orElse("none");
            LOG.info("ValleySampler: {}", line);
            out.add(line);
            if (found.isPresent() && n < PICTURES) {
                var s = found.get().start();
                short[] h = new short[HALF * HALF * 4];
                IntStream.range(0, h.length).parallel().forEach(i -> h[i] = (short) land.ground(s.x() - HALF + i % (HALF * 2), s.z() - HALF + i / (HALF * 2)));
                ByteBuffer b = ByteBuffer.allocate(h.length * 2).order(ByteOrder.LITTLE_ENDIAN);
                b.asShortBuffer().put(h);
                Files.write(dir.resolve(seed + ".heights"), b.array());
            }
        }
        Files.write(dir.resolve("valleys.tsv"), out);
    }
}
