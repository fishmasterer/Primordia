package dev.primordia.neoforge.test;

import com.mojang.logging.LogUtils;
import dev.primordia.core.start.StartValley;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.moment.Place;
import dev.primordia.core.moment.Sleep;
import dev.primordia.core.moment.SleepStage;
import dev.primordia.neoforge.moment.OpeningGround;
import dev.primordia.neoforge.moment.SleepGround;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.start.StartLand;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.start.StartWorld;
import dev.primordia.neoforge.tidepool.TidePool;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.LoggerChunkProgressListener;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.DerivedLevelData;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Development only: the start valleys many worlds would get (docs/start-valley.md).
 * {@code ./gradlew runGameTestServer -PvalleySamples=20} finds the valley of twenty world seeds, writes them to
 * build/valley-samples/valleys.tsv with how long each took, and the shape of the land round the first four. No game test runs.
 * {@code -PvalleySamples=nests:12} makes only the land round the Nest spot of twelve seeds, and says whether the sea can be begun in there.
 * {@code -PvalleySamples=giants:12} makes the land round the ledge and the Nest spot of twelve seeds, and says whether the long sleep's
 * giant finds ground to walk on there (docs/land-opening.md).
 * {@code -PvalleySamples=made:1000,8919} makes the land of those seeds for real instead, checks the Nest spot, and saves
 * every block round the start.
 */
public final class ValleySampler {
    private ValleySampler() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** Blocks out from the start that a picture of the land reaches. */
    private static final int HALF = 208, PICTURES = 4;
    /** The lowest block saved of made land, and how many above it. */
    private static final int LOW = 40, TALL = 144;

    public static void registerIfAsked() {
        String asked = System.getProperty("primordia.valleySamples");
        if (asked == null) return;
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
            try {
                Path to = Path.of(System.getProperty("primordia.valleySamples.to"));
                if (asked.startsWith("made:")) made(e.getServer(), to, asked.substring(5).split(","));
                else if (asked.startsWith("nests:")) nests(e.getServer(), Integer.parseInt(asked.substring(6)));
                else if (asked.startsWith("giants:")) giants(e.getServer(), Integer.parseInt(asked.substring(7)));
                else sample(e.getServer(), to, Integer.parseInt(asked));
            } catch (IOException x) {
                throw new java.io.UncheckedIOException(x);
            }
            Runtime.getRuntime().halt(0);
        });
    }

    /** The seed of the level being made: a level asks for it before its own fields are set. */
    private static long making;

    /** An ordinary overworld of any seed, beside the test server's own. It is never saved. */
    private static final class Made extends ServerLevel {
        private final long seed = making;

        Made(MinecraftServer server, LevelStem stem) {
            super(server, server.executor, server.storageSource, new DerivedLevelData(server.getWorldData(), server.getWorldData().overworldData()),
                    ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "valley/" + System.currentTimeMillis())), stem,
                    LoggerChunkProgressListener.createFromGameruleRadius(0), false, BiomeManager.obfuscateSeed(making), List.of(), false, server.overworld().getRandomSequences());
        }

        @Override
        public long getSeed() {
            return seed == 0 ? making : seed;
        }
    }

    private static void made(MinecraftServer server, Path dir, String[] seeds) throws IOException {
        Files.createDirectories(dir);
        for (String s : seeds) {
            ServerLevel level = level(server, Long.parseLong(s));
            var found = StartWorld.find(level);
            if (found.isEmpty()) continue;
            var f = found.get();
            long from = System.nanoTime();
            byte[] out = new byte[HALF * HALF * 4 * TALL];
            Map<Block, Integer> names = new LinkedHashMap<>();
            var pos = new BlockPos.MutableBlockPos();
            for (int x = 0; x < HALF * 2; x++) for (int z = 0; z < HALF * 2; z++) {
                int wx = f.start().x() - HALF + x, wz = f.start().z() - HALF + z;
                if (Math.hypot(x - HALF, z - HALF) > HALF - 8) continue;
                var chunk = level.getChunk(wx >> 4, wz >> 4);
                for (int y = 0; y < TALL; y++) {
                    Block b = chunk.getBlockState(pos.set(wx, y + LOW, wz)).getBlock();
                    if (b != Blocks.AIR) out[(x * HALF * 2 + z) * TALL + y] = (byte) (int) names.computeIfAbsent(b, k -> names.size() + 1);
                }
            }
            Files.write(dir.resolve(s + ".blocks"), out);
            BlockPos nest = new BlockPos(f.nest().x(), level.getHeight(Heightmap.Types.MOTION_BLOCKING, f.nest().x(), f.nest().z()), f.nest().z());
            List<String> lines = new ArrayList<>();
            for (var at : List.of(f.start(), f.water(), f.nest(), f.beach(), f.site())) lines.add(at.x() + "\t" + at.y() + "\t" + at.z());
            lines.add(String.valueOf(f.yaw()));
            names.keySet().forEach(b -> lines.add(BuiltInRegistries.BLOCK.getKey(b).getPath()));
            Files.write(dir.resolve(s + ".names"), lines);
            LOG.info("ValleySampler: {} made in {} s; start {}, ground there {}; nest {}, ground there {}, water to begin in {}, open sky {}; path of {}", s, (System.nanoTime() - from) / 1_000_000_000L,
                    f.start(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, f.start().x(), f.start().z()), f.nest(), nest.getY(),
                    TidePool.findPool(level, nest).isPresent(), level.canSeeSky(nest), f.path().size());
        }
    }

    private static ServerLevel level(MinecraftServer server, long seed) {
        making = seed;
        return new Made(server, new LevelStem(server.registryAccess().lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(BuiltinDimensionTypes.OVERWORLD), generator(server)));
    }

    private static void nests(MinecraftServer server, int count) {
        int good = 0;
        for (int n = 0; n < count; n++) {
            ServerLevel level = level(server, 500_000 + n * 104_729L);
            var f = StartWorld.find(level);
            if (f.isEmpty()) continue;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) level.getChunk((f.get().nest().x() >> 4) + dx, (f.get().nest().z() >> 4) + dz);
            BlockPos nest = new BlockPos(f.get().nest().x(), level.getHeight(Heightmap.Types.MOTION_BLOCKING, f.get().nest().x(), f.get().nest().z()), f.get().nest().z());
            boolean sea = TidePool.findPool(level, nest).isPresent(), sky = level.canSeeSky(nest);
            if (sea && sky) good++;
            LOG.info("ValleySampler: {} nest {}, ground there {}, water to begin in {}, open sky {}", level.getSeed(), f.get().nest(), nest.getY(), sea, sky);
        }
        LOG.info("ValleySampler: {} of {} Nest spots will do", good, count);
    }

    private static void giants(MinecraftServer server, int count) {
        int asked = 0, came = 0, whole = 0;
        for (int n = 0; n < count; n++) {
            ServerLevel level = level(server, 500_000 + n * 104_729L);
            var f = StartWorld.find(level);
            if (f.isEmpty()) continue;
            for (var at : List.of(f.get().start(), f.get().nest())) {
                for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) level.getChunk((at.x() >> 4) + dx, (at.z() >> 4) + dz);
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.x(), at.z());
                double x = at.x() + 0.5, z = at.z() + 0.5, dx = f.get().site().x() + 0.5 - x, dz = f.get().site().z() + 0.5 - z, far = Math.hypot(dx, dz);
                Place p = new Place(x, y, z, x + dx / far * 10, y, z + dz / far * 10, y);
                Genome g = WildSpawns.designFor(level, "minecraft:plains", level.getBiome(new BlockPos(at.x(), y, at.z())), n % WildSpawns.SPECIES_PER_BIOME);
                CreatureRig rig = new CreatureRig(g, PartDataLoader.INSTANCE);
                double size = Math.clamp(5.2 / Math.max(0.1, rig.bodyHeight() + g.maxRadius()), 2, 10);
                long from = System.nanoTime();
                SleepStage s = SleepStage.find(p, OpeningGround.of(level), new SleepGround(level), SleepStage.Feet.of(rig, size));
                asked++;
                if (s.walk() != null) came++;
                if (s.walk() != null && s.share() == 1) whole++;
                LOG.info("ValleySampler: {} {} view {}, giant {}, turned {}, hand {}, size {}, feet at most {} blocks off, {} ms", level.getSeed(), at == f.get().start() ? "ledge" : "shore", s.spot() != null, s.walk() != null,
                        Math.round(Math.toDegrees(s.place().turn() - p.turn())), s.hand(), s.share(), s.walk() == null ? "-" : off(s.walk(), rig, size * s.share(), new SleepGround(level)), (System.nanoTime() - from) / 1_000_000);
            }
        }
        LOG.info("ValleySampler: a giant comes at {} of {} Nests, whole at {}", came, asked, whole);
    }

    /** The most any foot that is down is off the ground, all along the giant's way. */
    private static String off(SleepStage.Walk walk, CreatureRig rig, double size, SleepGround land) {
        double most = 0;
        for (double t = Sleep.WINTER + 0.2; t < Sleep.INSIDE; t += 0.05) {
            SleepStage.Stand at = walk.at(t);
            CreatureRig.GroundHeight ground = at.ground(land, size);
            for (var leg : rig.pose(new CreatureRig.Motion(at.gone() / size * rig.plan().frequency(1), t, 0, at.walks()), ground).legs())
                if (leg.planted()) most = Math.max(most, Math.abs(leg.foot().y() - ground.at(leg.foot().x(), leg.foot().z())) * size);
        }
        return String.format(java.util.Locale.ROOT, "%.2f", most);
    }

    private static NoiseBasedChunkGenerator generator(MinecraftServer server) {
        var access = server.registryAccess();
        var settings = access.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        var biomes = access.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD);
        return new NoiseBasedChunkGenerator(MultiNoiseBiomeSource.createFromPreset(biomes), settings);
    }

    private static void sample(MinecraftServer server, Path dir, int count) throws IOException {
        Files.createDirectories(dir);
        var access = server.registryAccess();
        var settings = access.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        var gen = generator(server);
        List<String> out = new ArrayList<>();
        for (int n = 0; n < count; n++) {
            long seed = 1000 + n * 7919L;
            StartLand land = new StartLand(gen, RandomState.create(settings.value(), access.lookupOrThrow(Registries.NOISE), seed), server.overworld(), (x, z) -> false);
            long from = System.nanoTime();
            var found = StartValley.find(land);
            long ms = (System.nanoTime() - from) / 1_000_000;
            String line = seed + "\t" + ms + "\t" + found.map(f -> String.format(java.util.Locale.ROOT, "%.3f\t%d,%d,%d\t%.0f\t%d,%d,%d\t%d,%d,%d\t%d,%d,%d\t%s\t%s", f.score(),
                    f.start().x(), f.start().y(), f.start().z(), f.yaw(), f.nest().x(), f.nest().y(), f.nest().z(), f.beach().x(), f.beach().y(), f.beach().z(),
                    f.site().x(), f.site().y(), f.site().z(), gen.getBiomeSource().getNoiseBiome(f.start().x() >> 2, f.start().y() >> 2, f.start().z() >> 2, land.random().sampler()).unwrapKey().orElseThrow().location().getPath(),
                    f.path().stream().map(s -> s.x() + "," + s.z()).collect(java.util.stream.Collectors.joining(";")))).orElse("none");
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
