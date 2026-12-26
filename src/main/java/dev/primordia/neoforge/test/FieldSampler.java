package dev.primordia.neoforge.test;

import com.mojang.logging.LogUtils;
import dev.primordia.core.field.FieldLand;
import dev.primordia.core.field.FieldPlace;
import dev.primordia.core.field.FieldPlan;
import dev.primordia.core.field.FieldScore;
import dev.primordia.core.terrain.StampField;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.field.FieldChunks;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.dimension.LevelStem;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Development only: real chunks of battlefields, for a person to look at (docs/battlefields.md).
 * {@code ./gradlew runGameTestServer -PfieldSamples=1} makes one battlefield of every kind of land and saves it to
 * build/field-samples/ for tools/planet-samples/Render.java to draw. The number picks which ones. No game test runs.
 */
public final class FieldSampler {
    private FieldSampler() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final int RADIUS = 20;

    public static void registerIfAsked() {
        String asked = System.getProperty("primordia.fieldSamples");
        if (asked == null) return;
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
            try {
                sample(e.getServer(), Path.of(System.getProperty("primordia.fieldSamples.to")), Long.parseLong(asked));
            } catch (IOException x) {
                throw new java.io.UncheckedIOException(x);
            }
            Runtime.getRuntime().halt(0); // as PlanetSampler: nobody wants these saved
        });
    }

    private static void sample(MinecraftServer server, Path dir, long seed) throws IOException {
        Files.createDirectories(dir);
        List<String> index = new ArrayList<>();
        for (FieldLand land : FieldLand.values()) {
            int i = land.ordinal();
            long own = StampField.mix(seed * 1000003 + i);
            // One of each kind of land, and between them hilly and flat, wooded and open, with water and without.
            FieldPlace place = new FieldPlace(land, StampField.unit(own), land == FieldLand.MEADOW || land == FieldLand.SWAMP || land == FieldLand.SNOW, 0.3 + 0.6 * StampField.unit(own + 1), own);
            FieldPlan plan = FieldPlan.of(place);
            var access = server.registryAccess();
            var biome = access.lookupOrThrow(Registries.BIOME).getOrThrow(ResourceKey.create(Registries.BIOME, ResourceLocation.withDefaultNamespace(land.biome)));
            var type = access.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(ResourceKey.create(Registries.DIMENSION_TYPE, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "battlefield")));
            var key = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "field_sample/" + Long.toHexString(System.currentTimeMillis()) + "/" + land.id()));
            Deep.openLevel(server, key, new LevelStem(type, new FieldChunks(new FixedBiomeSource(biome), (x, z) -> plan)));
            ServerLevel level = server.getLevel(key);
            String name = String.format(Locale.ROOT, "f%02d", i);
            long start = System.nanoTime();
            PlanetSampler.save(level, dir, name, RADIUS);
            LOG.info("FieldSampler: {}, {}, {}, made in {} ms", land, plan.form(), FieldScore.of(plan), (System.nanoTime() - start) / 1000000);
            Files.write(dir.resolve(name + ".plants"), List.of(plants(land)));
            StringBuilder features = new StringBuilder();
            for (FieldPlan.Feature f : plan.features()) features.append(features.isEmpty() ? "" : ";").append(f.kind()).append(',').append(f.x()).append(',').append(f.z()).append(',').append(f.reach());
            index.add(String.join("\t", name, "field", land.id(), plan.form().name(), "-", String.format("#%06x", biome.value().getSkyColor()), String.format("#%06x", biome.value().getFogColor()), "-", "-", "",
                    "field=" + String.format("#%06x", biome.value().getWaterColor()) + "=" + (plan.open(dev.primordia.core.field.FieldSide.NORTH) ? "NS" : "EW") + "=" + features));
            var chunks = level.getChunkSource();
            for (int k = 0; k < 400 && chunks.getLoadedChunksCount() > 0; k++) {
                chunks.tick(() -> true, false);
                while (chunks.pollTask()) Thread.onSpinWait();
            }
        }
        Files.write(dir.resolve("planets.tsv"), index);
    }

    /** The grass and leaves the game gives a biome. A server doesn't have the pictures it reads them from. */
    private static String plants(FieldLand land) {
        return switch (land) {
            case FOREST -> "#79c05a\t#59ae30";
            case DESERT, SAVANNA -> "#bfb755\t#aea42a";
            case SNOW -> "#80b497\t#60a17b";
            case SWAMP -> "#6a7039\t#6a7039";
            case BADLANDS -> "#90814d\t#9e814d";
            case JUNGLE -> "#59c93c\t#30bb0b";
            default -> "#91bd59\t#77ab2f";
        };
    }
}
