package dev.primordia.neoforge.test;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Planets;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The planets' own ground (docs/planet-terrain-plan.md). The game test server has no planet dimensions, so each test
 * builds a planet's generator straight from its noise settings and samples it on a fixed seed.
 * {@code ./gradlew runGameTestServer -PplanetMaps} draws each planet's ground to build/planet-maps/ and stops.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PlanetTerrainGameTests {
    private PlanetTerrainGameTests() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private static final long SEED = 20261218L;

    /** The planets with terrain of their own, and the biome each stands in. */
    private static final Map<String, String> PLANETS = new LinkedHashMap<>();
    static {
        PLANETS.put("hush", "hush_plains");
        PLANETS.put("selke", "selke_sea");
        PLANETS.put("scald", "scald_ash");
        PLANETS.put("brumal", "brumal_tundra");
        PLANETS.put("fallow", "fallow_waste");
        PLANETS.put("verdance", "verdance_canopy");
        PLANETS.put("loft", "loft_islands");
    }

    /** A planet's generator, sampled without a level. */
    private record Ground(NoiseGeneratorSettings settings, NoiseBasedChunkGenerator generator, RandomState random, LevelHeightAccessor heights) {
        int at(int x, int z) {
            return generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, random);
        }
    }

    private static Ground ground(ServerLevel level, ResourceLocation settingsId, ResourceLocation biomeId) {
        return ground(level, settingsId, biomeId, SEED);
    }

    private static Ground ground(ServerLevel level, ResourceLocation settingsId, ResourceLocation biomeId, long seed) {
        var access = level.registryAccess();
        Holder<NoiseGeneratorSettings> settings = access.registryOrThrow(Registries.NOISE_SETTINGS)
                .getHolderOrThrow(ResourceKey.create(Registries.NOISE_SETTINGS, settingsId));
        Holder<Biome> biome = access.registryOrThrow(Registries.BIOME).getHolderOrThrow(ResourceKey.create(Registries.BIOME, biomeId));
        var generator = new NoiseBasedChunkGenerator(new FixedBiomeSource(biome), settings);
        var random = RandomState.create(settings.value(), access.lookupOrThrow(Registries.NOISE), seed);
        var shape = settings.value().noiseSettings();
        return new Ground(settings.value(), generator, random, LevelHeightAccessor.create(shape.minY(), shape.height()));
    }

    private static Ground planet(ServerLevel level, String id) {
        return ground(level, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, id), ResourceLocation.fromNamespaceAndPath(Primordia.MODID, PLANETS.get(id)));
    }

    private static double[] grid(Ground g) {
        double[] out = new double[16 * 16];
        for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) out[i * 16 + j] = g.at(i * 96 - 768, j * 96 - 768);
        return out;
    }

    private static double correlation(double[] a, double[] b) {
        double ma = Arrays.stream(a).average().orElse(0), mb = Arrays.stream(b).average().orElse(0);
        double ab = 0, aa = 0, bb = 0;
        for (int i = 0; i < a.length; i++) {
            ab += (a[i] - ma) * (b[i] - mb);
            aa += (a[i] - ma) * (a[i] - ma);
            bb += (b[i] - mb) * (b[i] - mb);
        }
        return aa == 0 || bb == 0 ? 0 : ab / Math.sqrt(aa * bb);
    }

    private static double spread(double[] a) {
        double m = Arrays.stream(a).average().orElse(0);
        return Math.sqrt(Arrays.stream(a).map(v -> (v - m) * (v - m)).average().orElse(0));
    }

    /** No planet's hills follow home's or another planet's, and none is flat. */
    @GameTest(template = "floor", batch = "planets", timeoutTicks = 400)
    public static void planetsHaveTheirOwnGround(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Map<String, double[]> heights = new LinkedHashMap<>();
        heights.put("home", grid(ground(level, ResourceLocation.withDefaultNamespace("overworld"), ResourceLocation.withDefaultNamespace("plains"))));
        for (String p : PLANETS.keySet()) heights.put(p, grid(planet(level, p)));
        if (System.getProperty("primordia.planetMaps") != null) maps(level);
        List<String> names = new ArrayList<>(heights.keySet());
        for (int i = 0; i < names.size(); i++) {
            String a = names.get(i);
            if (!a.equals("home")) helper.assertTrue(spread(heights.get(a)) > 4, a + " is not flat: spread " + spread(heights.get(a)));
            for (int j = i + 1; j < names.size(); j++) {
                double r = correlation(heights.get(a), heights.get(names.get(j)));
                helper.assertTrue(Math.abs(r) < 0.5, a + " and " + names.get(j) + " share their hills: correlation " + r);
            }
        }
        helper.succeed();
    }

    /** The quick way of asking for the land seen from a ship ({@link dev.primordia.neoforge.voyage.Outlook}) gives the ground the game's own does. */
    @GameTest(template = "floor", batch = "planets", timeoutTicks = 400)
    public static void theLandFromAShipIsThePlanets(GameTestHelper helper) {
        for (String p : PLANETS.keySet()) {
            Ground g = planet(helper.getLevel(), p);
            int near = Integer.MIN_VALUE, far = 0;
            for (int i = 0; i < 64; i++) {
                int x = i % 8 * 64 - 256, z = i / 8 * 64 - 256;
                near = dev.primordia.neoforge.voyage.Outlook.surface(g.random().router().finalDensity(), g.heights(), x, z, near);
                if (Math.abs(near - g.at(x, z)) > 6) far++;
            }
            helper.assertTrue(far <= 6, p + ": " + far + " of 64 places are off");
        }
        helper.succeed();
    }

    /** The ground a planet's script makes, before caves and overhangs: its plain ground with its stamps and pads on it. */
    private static double scripted(Ground g, int x, int z) {
        return 128 + 128 * g.random().router().depth().compute(new net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext(x, 128, z));
    }

    /** A planet's terrain script, read out of its offset function. */
    private static dev.primordia.core.terrain.TerrainScript script(ServerLevel level, String p) {
        var offset = level.registryAccess().registryOrThrow(Registries.DENSITY_FUNCTION).get(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, p + "/offset"));
        var found = new dev.primordia.core.terrain.TerrainScript[1];
        offset.mapAll(f -> {
            if (f instanceof dev.primordia.neoforge.worldgen.TerrainScriptFunction t) found[0] = t.script();
            return f;
        });
        return found[0];
    }

    /**
     * Hush's stamps are on its ground in the game itself: craters dig and spires stand well clear of its plain
     * ground, another world seed moves them, and every planet's script holds a pad for each landing zone and its
     * Waymark (run tools/worldgen/planets.py after moving one).
     */
    @GameTest(template = "floor", batch = "planets", timeoutTicks = 400)
    public static void planetsFollowTheirTerrainScripts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var hush = script(level, "hush");
        helper.assertTrue(hush != null && hush.layers().stream().map(l -> l.name()).toList().equals(List.of("basins", "craters", "pocks", "rilles", "spires")),
                "Hush's script holds its five kinds of stamp");
        Ground here = planet(level, "hush");
        Ground elsewhere = ground(level, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "hush"), ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "hush_plains"), SEED + 1);
        var field = new dev.primordia.core.terrain.StampField(new dev.primordia.core.terrain.TerrainScript(hush.layers(), List.of()), 0);
        double deepest = 0, tallest = 0;
        int moved = 0, total = 0;
        for (int x = -1200; x <= 1200; x += 8) for (int z = -1200; z <= 1200; z += 8) {
            double a = scripted(here, x, z), b = scripted(elsewhere, x, z);
            total++;
            if (Math.abs(a - b) > 3) moved++;
            if (x % 64 == 0 && z % 64 == 0) {
                // A spire or a crater floor stands out against the ground 24 blocks away.
                double round = (scripted(here, x + 24, z) + scripted(here, x - 24, z) + scripted(here, x, z + 24) + scripted(here, x, z - 24)) / 4;
                deepest = Math.min(deepest, a - round);
                tallest = Math.max(tallest, a - round);
            }
        }
        helper.assertTrue(field.script().maxDrop() > 40 && field.script().maxRise() > 40, "Hush's stamps can dig and rise 40 blocks");
        helper.assertTrue(moved > total / 4, "Another seed is another Hush: " + moved + " of " + total + " spots moved");
        helper.assertTrue(deepest < -6 || tallest > 6, "Hush's ground has sharp shapes on it: " + deepest + " to " + tallest);
        for (String p : PLANETS.keySet()) {
            var script = script(level, p);
            helper.assertTrue(script != null && script.layers().size() >= 3, p + " has a terrain script of three kinds of stamp or more");
            var planet = Planets.get(Primordia.MODID + ":" + p).orElseThrow();
            List<List<Integer>> spots = new ArrayList<>(planet.zones());
            if (planet.life().hasWaymark()) spots.add(planet.life().waymark());
            for (var spot : spots) {
                helper.assertTrue(script.pads().stream().anyMatch(pad -> pad.x() == spot.get(0) && pad.z() == spot.get(1)),
                        p + " has no pad at " + spot + ": run tools/worldgen/planets.py");
            }
        }
        helper.succeed();
    }

    /**
     * Stamp materials: every block a script names is a real block, every planet's biome places the painter first of
     * its features, and the painter lays a stamp's blocks on rock (and only on rock) and stands a fluid in a bowl.
     */
    @GameTest(template = "floor", batch = "planets")
    public static void stampsPaintTheirOwnBlocks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (String p : PLANETS.keySet()) {
            var script = script(level, p);
            int paints = 0;
            for (var layer : script.layers()) {
                List<String> blocks = new ArrayList<>(layer.paints().stream().map(dev.primordia.core.terrain.TerrainScript.Paint::block).toList());
                if (layer.fill() != null) blocks.add(layer.fill().block());
                paints += layer.paints().size();
                for (String block : blocks) {
                    helper.assertTrue(net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(ResourceLocation.parse(block)), p + " " + layer.name() + ": no block called " + block);
                }
            }
            helper.assertTrue(paints > 0, p + "'s stamps have blocks of their own");
            Biome biome = level.registryAccess().registryOrThrow(Registries.BIOME)
                    .getOrThrow(ResourceKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, PLANETS.get(p))));
            var first = biome.getGenerationSettings().features().get(0);
            helper.assertTrue(first.size() > 0 && first.get(0).unwrapKey().map(k -> k.location().getPath().equals("stamp_paint")).orElse(false),
                    p + "'s biome places the stamp painter before anything else");
        }
        // A mesa wide enough to cover the test's ground, and a pit beside it holding water.
        net.minecraft.core.BlockPos at = helper.absolutePos(new net.minecraft.core.BlockPos(2, 2, 2));
        var mesa = new dev.primordia.core.terrain.TerrainScript.Layer("mesas", dev.primordia.core.terrain.TerrainScript.Kind.MESA, 4096, 1, 3000, 3000, 1, 0.01, 30, 0, 0, 1, 0,
                List.of(new dev.primordia.core.terrain.TerrainScript.Paint(dev.primordia.core.terrain.TerrainScript.Zone.TOP, "minecraft:calcite", 2, 1.0)), null);
        var pit = new dev.primordia.core.terrain.TerrainScript.Layer("pits", dev.primordia.core.terrain.TerrainScript.Kind.PIT, 4096, 1, 3000, 3000, 1, 0.01, 30, 0, 0, 1, 0,
                List.of(), new dev.primordia.core.terrain.TerrainScript.Fill("minecraft:water", 0.5));
        long salt = 1;
        dev.primordia.core.terrain.StampField field = null;
        // The one stamp of each sits somewhere in a 4096 cell; find a salt that puts both over this spot.
        for (; salt < 4000 && field == null; salt++) {
            var f = new dev.primordia.core.terrain.StampField(new dev.primordia.core.terrain.TerrainScript(List.of(mesa, pit), List.of()), salt);
            if (f.paint(at.getX(), at.getZ()) != null && f.fill(at.getX(), at.getZ()) != null) field = f;
        }
        helper.assertTrue(field != null, "A stamp covers the test's ground");
        String before = "";
        for (int dy = 3; dy < 8; dy++) {
            before += level.getBlockState(at.above(dy)).getBlock() + " ";
            level.setBlockAndUpdate(at.above(dy), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
        for (int dy = 0; dy < 3; dy++) level.setBlockAndUpdate(at.above(dy), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        int groundBefore = level.getHeight(Heightmap.Types.OCEAN_FLOOR, at.getX(), at.getZ()) - 1;
        var filled = field.fill(at.getX(), at.getZ());
        // The plain ground is said to stand so that the water's level is two blocks over the stone.
        double plain = at.getY() + 4 - filled.above();
        boolean changed = dev.primordia.neoforge.worldgen.StampPaintFeature.column(level, field, (x, z) -> plain, at.getX(), at.getZ(), Heightmap.Types.OCEAN_FLOOR);
        helper.assertTrue(changed, "The painter changed the column");
        helper.assertTrue(level.getBlockState(at.above(2)).is(net.minecraft.world.level.block.Blocks.CALCITE) && level.getBlockState(at.above(1)).is(net.minecraft.world.level.block.Blocks.CALCITE)
                && level.getBlockState(at).is(net.minecraft.world.level.block.Blocks.STONE), "The top two blocks are the stamp's, the rock under them is left: before, above the stone: " + before + ", ground before at y " + groundBefore + ", ground found at y " + (level.getHeight(Heightmap.Types.OCEAN_FLOOR, at.getX(), at.getZ()) - 1)
                        + ", stone laid from y " + at.getY() + ", blocks " + level.getBlockState(at) + " " + level.getBlockState(at.above(1)) + " " + level.getBlockState(at.above(2))
                        + ", paint " + field.paint(at.getX(), at.getZ()));
        helper.assertTrue(level.getBlockState(at.above(3)).is(net.minecraft.world.level.block.Blocks.WATER) && level.getBlockState(at.above(4)).is(net.minecraft.world.level.block.Blocks.WATER)
                && level.getBlockState(at.above(5)).isAir(), "Water stands in the bowl up to its level and no higher");
        for (int dy = 0; dy < 5; dy++) level.setBlockAndUpdate(at.above(dy), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        helper.succeed();
    }

    /**
     * Regions: a planet's dimension file reads, its biome source lays every one of its biomes somewhere, each lies on
     * the shapes it is named for, each carries the planet's tag, and its species are keyed on the home biome in all.
     */
    @GameTest(template = "floor", batch = "planets", timeoutTicks = 400)
    public static void planetsHaveRegions(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, level.registryAccess());
        Map<String, Integer> regions = Map.of("hush", 4, "scald", 4, "selke", 4, "brumal", 4, "fallow", 3, "verdance", 4, "loft", 3);
        for (String p : PLANETS.keySet()) {
            var file = level.getServer().getResourceManager().getResource(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "dimension/" + p + ".json")).orElseThrow();
            com.google.gson.JsonElement json;
            try (var reader = file.openAsReader()) {
                json = com.google.gson.JsonParser.parseReader(reader);
            } catch (java.io.IOException e) {
                throw new RuntimeException(e);
            }
            var stem = net.minecraft.world.level.dimension.LevelStem.CODEC.parse(ops, json);
            helper.assertTrue(stem.result().isPresent(), p + "'s dimension file reads: " + stem.error().map(Object::toString).orElse(""));
            var generator = (NoiseBasedChunkGenerator) stem.result().get().generator();
            var random = RandomState.create(generator.generatorSettings().value(), level.registryAccess().lookupOrThrow(Registries.NOISE), SEED);
            var planet = Planets.get(Primordia.MODID + ":" + p).orElseThrow();
            var tag = net.minecraft.tags.TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "is_" + p));
            var stamps = dev.primordia.neoforge.worldgen.StampPaintFeature.script(random).orElseThrow().field();
            Map<String, Integer> seen = new LinkedHashMap<>();
            int onShape = 0, shaped = 0;
            for (int x = -1500; x <= 1500; x += 12) for (int z = -1500; z <= 1500; z += 12) {
                var biome = generator.getBiomeSource().getNoiseBiome(x >> 2, 20, z >> 2, random.sampler());
                String id = biome.unwrapKey().orElseThrow().location().getPath();
                seen.merge(id, 1, Integer::sum);
                helper.assertTrue(biome.is(tag), id + " carries the planet's tag, is_" + p);
                helper.assertTrue(dev.primordia.neoforge.wild.spawn.SpawnProbe.biomeId(biome).equals(planet.life().biome()), id + "'s species are the planet's own");
                if (id.equals("hush_basins")) {
                    shaped++;
                    if (stamps.covered(stamps.layer("basins"), x & ~3, z & ~3, 1.0)) onShape++;
                }
                if (id.equals("scald_cinder")) {
                    shaped++;
                    if (stamps.covered(stamps.layer("volcanoes"), x & ~3, z & ~3, 1.05)) onShape++;
                }
            }
            int biomes = generator.getBiomeSource().possibleBiomes().size();
            helper.assertTrue(biomes == regions.get(p) && seen.size() == biomes, p + " has " + regions.get(p) + " regions and all are found: " + seen);
            for (var e : seen.entrySet()) helper.assertTrue(e.getValue() > 300, p + ": " + e.getKey() + " is more than a speck: " + seen);
            if (p.equals("hush") || p.equals("scald")) helper.assertTrue(shaped > 0 && onShape > shaped * 0.95, p + ": its shape's region lies on the shape: " + onShape + " of " + shaped);
            LOG.info("{} regions over its charted area: {}", p, seen);
        }
        helper.succeed();
    }

    /** Every ore a planet's biome places can replace the planet's rock, and every carver can cut it. */
    @GameTest(template = "floor", batch = "planets")
    public static void planetOresAndCavesFitTheirRock(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RandomSource random = RandomSource.create(SEED);
        for (String p : PLANETS.keySet()) {
            Ground g = planet(level, p);
            BlockState rock = g.settings().defaultBlock();
            Biome biome = level.registryAccess().registryOrThrow(Registries.BIOME)
                    .getOrThrow(ResourceKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, PLANETS.get(p))));
            var gen = biome.getGenerationSettings();
            int ores = 0;
            for (var step : gen.features()) {
                for (var placed : step) {
                    var configured = placed.value().getFeatures().toList();
                    for (var feature : configured) {
                        if (!(feature.config() instanceof OreConfiguration ore)) continue;
                        ores++;
                        boolean fits = ore.targetStates.stream().anyMatch(t -> t.target.test(rock, random));
                        helper.assertTrue(fits, p + ": " + placed.unwrapKey().map(k -> k.location().toString()).orElse("an ore") + " cannot replace " + rock);
                    }
                }
            }
            helper.assertTrue(ores > 0, p + " has ores");
            int carvers = 0;
            for (var carver : gen.getCarvers(GenerationStep.Carving.AIR)) {
                carvers++;
                helper.assertTrue(carver.value().config().replaceable.contains(rock.getBlockHolder()),
                        p + ": " + carver.unwrapKey().map(k -> k.location().toString()).orElse("a carver") + " cannot cut " + rock);
            }
            helper.assertTrue(carvers > 0, p + " has caves");
        }
        helper.succeed();
    }

    /** Every landing zone and Waymark spot is on level ground above the planet's sea: its pad holds, whatever the stamps and the rough ground do round it. */
    @GameTest(template = "floor", batch = "planets", timeoutTicks = 400)
    public static void landingZonesAreLandable(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (String p : PLANETS.keySet()) {
            Ground g = planet(level, p);
            var planet = Planets.get(Primordia.MODID + ":" + p).orElseThrow();
            List<List<Integer>> spots = new ArrayList<>(planet.zones());
            if (planet.life().hasWaymark()) spots.add(planet.life().waymark());
            for (var spot : spots) {
                int x = spot.get(0), z = spot.get(1);
                int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
                for (int dx = -8; dx <= 8; dx += 4) for (int dz = -8; dz <= 8; dz += 4) {
                    int h = g.at(x + dx, z + dz);
                    low = Math.min(low, h);
                    high = Math.max(high, h);
                }
                helper.assertTrue(g.at(x, z) > g.settings().seaLevel() + 1,
                        p + " " + x + ", " + z + " is under its sea: ground at " + g.at(x, z) + ", sea at " + g.settings().seaLevel());
                helper.assertTrue(high - low <= 1, p + " " + x + ", " + z + " has a pad, so it should be level: " + low + " to " + high);
            }
        }
        helper.succeed();
    }

    /**
     * Pictures of each planet's ground for tuning its shape, lit from the north-west, sea in blue: a wide one (4
     * blocks a pixel) and a close one round 0, 0 (1 a pixel). They show the ground before caves and overhangs. The
     * run stops once they are written: this is a drawing tool, not a test run.
     */
    private static void maps(ServerLevel level) {
        File dir = new File(System.getProperty("primordia.planetMaps"));
        dir.mkdirs();
        int size = 768;
        for (String p : PLANETS.keySet()) {
            Ground g = planet(level, p);
            var depth = g.random().router().depth();
            int sea = g.settings().seaLevel();
            var stamps = dev.primordia.neoforge.worldgen.StampPaintFeature.script(g.random()).orElse(null);
            for (int step : new int[]{4, 1}) {
                double[][] h = new double[size + 1][size + 1];
                // depth is 0 at the ground; at y 128 it is the ground's offset.
                for (int i = 0; i <= size; i++) for (int j = 0; j <= size; j++)
                    h[i][j] = 128 + 128 * depth.compute(new net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext((i - size / 2) * step, 128, (j - size / 2) * step));
                BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
                double[] all = new double[size * size];
                for (int i = 0; i < size; i++) for (int j = 0; j < size; j++) {
                    all[i * size + j] = h[i][j];
                    double slope = ((h[i + 1][j] - h[i][j]) + (h[i][j + 1] - h[i][j])) / step;
                    int tone = (int) Math.max(0, Math.min(255, 40 + (h[i][j] - 30) * 1.7 - slope * 70));
                    int x = (i - size / 2) * step, z = (j - size / 2) * step;
                    // A stamp's own blocks show in their map colours; the rest is the planet's plain ground, in grey.
                    var painted = stamps == null ? null : stamps.field().paint(x, z);
                    var filled = stamps == null ? null : stamps.field().fill(x, z);
                    String block = filled != null ? filled.block() : painted != null ? painted.block() : null;
                    int rgb = tone << 16 | tone << 8 | tone;
                    if (block != null) {
                        int c = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ResourceLocation.parse(block)).defaultMapColor().col;
                        double k = filled != null ? 1.0 : 0.35 + tone / 255.0 * 0.9;
                        rgb = (int) Math.min(255, (c >> 16 & 255) * k) << 16 | (int) Math.min(255, (c >> 8 & 255) * k) << 8 | (int) Math.min(255, (c & 255) * k);
                    }
                    img.setRGB(i, j, h[i][j] < sea && filled == null ? (tone / 3) << 16 | (tone / 2) << 8 | Math.min(255, tone + 70) : rgb);
                }
                try {
                    javax.imageio.ImageIO.write(img, "png", new File(dir, p + (step == 1 ? "-close" : "-wide") + ".png"));
                } catch (java.io.IOException e) {
                    throw new RuntimeException(e);
                }
                Arrays.sort(all);
                LOG.info("{} {}: ground at y {} (lowest), {} (1 in 10), {} (middle), {} (9 in 10), {} (highest), sea at {}", p, step == 1 ? "close" : "wide",
                        (int) all[0], (int) all[all.length / 10], (int) all[all.length / 2], (int) all[all.length * 9 / 10], (int) all[all.length - 1], sea);
            }
        }
        // Loft's ground is islands, which only the whole generator shows: a small, slower picture, 8 blocks a pixel.
        Ground loft = planet(level, "loft");
        BufferedImage isles = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
        int land = 0;
        for (int i = 0; i < 256; i++) for (int j = 0; j < 256; j++) {
            int h = loft.at((i - 128) * 8, (j - 128) * 8);
            if (h > loft.heights().getMinBuildHeight()) land++;
            int tone = Math.max(0, Math.min(255, 60 + (h - 60) * 2));
            isles.setRGB(i, j, h <= loft.heights().getMinBuildHeight() ? 0x203060 : tone << 16 | tone << 8 | tone);
        }
        try {
            javax.imageio.ImageIO.write(isles, "png", new File(dir, "loft-isles.png"));
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
        LOG.info("loft: {} in 100 of it is island", land * 100 / (256 * 256));
        LOG.info("Planet maps written to {}. Stopping here.", dir.getAbsolutePath());
        Runtime.getRuntime().halt(0);
    }
}
