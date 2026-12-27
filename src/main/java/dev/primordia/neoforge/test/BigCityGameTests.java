package dev.primordia.neoforge.test;

import dev.primordia.neoforge.Primordia;
import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.CitySites;
import dev.primordia.core.civ.rival.CoastRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.Rings;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.BigCities;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.claim.Claims;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Where big cities stand (docs/big-cities.md): the plan the land takes, the room between them, and the ground they claim. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class BigCityGameTests {
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private BigCityGameTests() {}

    /** On the Overworld's own noise: most dry spots take a plan, all six come up, and the same spot always gets the same. No ground is loaded. */
    @GameTest(template = "floor", batch = "siege_coast", timeoutTicks = 800)
    public static void theLandTakesAPlan(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        var settings = access.registryOrThrow(net.minecraft.core.registries.Registries.NOISE_SETTINGS).getHolderOrThrow(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.OVERWORLD);
        var biomes = net.minecraft.world.level.biome.MultiNoiseBiomeSource.createFromPreset(access.registryOrThrow(net.minecraft.core.registries.Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getHolderOrThrow(net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        var gen = new net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator(biomes, settings);
        var shape = settings.value().noiseSettings();
        CoastRules.Land land = RivalCities.land(gen, net.minecraft.world.level.levelgen.RandomState.create(settings.value(), access.lookupOrThrow(net.minecraft.core.registries.Registries.NOISE), 8100L),
                net.minecraft.world.level.LevelHeightAccessor.create(shape.minY(), shape.height()));
        Map<CityShape, Integer> got = new EnumMap<>(CityShape.class);
        int dry = 0, planned = 0, at = 0, looks = 0;
        long total = 0, rough = 0, round = 0, longest = 0;
        for (int i = 0; i < 100; i++) {
            int x = i % 10 * 1700, z = i / 10 * 1700;
            if (land.sea(x, z) || !land.dry(x, z)) continue;
            dry++;
            long from = System.nanoTime();
            Optional<CityGround> g = CitySites.choose(land, x, z, i, s -> true);
            long took = System.nanoTime() - from;
            total += took;
            if (i % 10 == 0) helper.assertTrue(g.equals(CitySites.choose(land, x, z, i, s -> true)), "The same spot gets the same plan");
            rough += Math.abs(land.rough(x, z) - land.ground(x, z));
            longest = Math.max(longest, took);
            if (g.isPresent()) at++;
            from = System.nanoTime();
            for (int n = 1; n <= BigCities.LOOKS && g.isEmpty(); n++) {
                int[] near = dev.primordia.core.civ.rival.DryLand.spot(x, z, n);
                g = CitySites.choose(land, near[0], near[1], i, s -> true);
                looks++;
            }
            round += System.nanoTime() - from;
            if (g.isEmpty()) continue;
            planned++;
            got.merge(g.get().shape().orElseThrow(), 1, Integer::sum);
                    }
        String all = at + " of " + dry + " dry spots take a plan, " + planned + " with " + looks + " looks round them, " + round / 1_000_000 / Math.max(1, looks) + " ms each: " + got + ", " + total / 1_000_000 / Math.max(1, dry) + " ms a look, the longest " + longest / 1_000_000 + "; its height is off by " + rough / Math.max(1, dry);
        LOG.info("Big cities: {}", all);
        helper.assertTrue(dry > 30 && planned * 4 >= dry && got.size() >= 4, all);
        helper.succeed();
    }

    /** A new world's ring: wider, every city on a plan, room between their walls, one great city; and one that is laid claims what its plan covers and a chunk round it. */
    @GameTest(template = "floor", batch = "big_city_ring", timeoutTicks = 1200)
    public static void aNewWorldHasBigCitiesFurtherApart(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3)).offset(0, 0, 26_000);
        String dim = level.dimension().location().toString();
        Town town = new Town(UUID.randomUUID(), UUID.randomUUID(), "Broadham", new Town.Hall(dim, at.getX(), at.getY(), at.getZ()), TownStyle.MERCANTILE, 1, 0);
        TownSavedData.get(server).put(town);
        BigCities.forTestsOn(true);
        data.forTestsRings(Rings.WIDE);
        List<UUID> ring = List.of();
        try {
            long from = System.nanoTime();
            ring = RivalCities.ensureRing(server, town);
            LOG.info("A ring of big cities took {} ms", (System.nanoTime() - from) / 1_000_000);
            List<RivalCity> cities = new ArrayList<>();
            for (UUID id : ring) cities.add(data.get(id).orElseThrow());
            helper.assertTrue(cities.size() == RivalCityRules.count(1), "All of its cities have room: " + cities.size());
            int great = 0;
            for (RivalCity c : cities) {
                helper.assertTrue(c.ground().planned(), c.name() + " is on a plan");
                helper.assertTrue(Rings.WIDE.at(c.distanceTo(at.getX(), at.getZ())).isPresent(), "in a wide band: " + c.distanceTo(at.getX(), at.getZ()));
                if (c.ground().shape().get() == CityShape.GREAT) great++;
                for (RivalCity o : cities)
                    helper.assertTrue(o == c || c.distanceTo(o.x(), o.z()) >= data.half(c) + data.half(o) + RivalCityRules.BETWEEN, "with room between it and the next");
            }
            helper.assertTrue(great <= 1, "One great city at most: " + great);
            var back = RivalCityData.forTestsAgain(data, level.registryAccess());
            helper.assertTrue(back.rings() == Rings.WIDE && back.get(ring.get(0)).orElseThrow().ground().equals(cities.get(0).ground()), "The rings and the plan are saved");

            RivalCity c = cities.get(0);
            // The middle of a chunk of its claim that isn't in its plan, and somebody's chest in a corner the plan leaves out.
            RivalCityLayout.Site site = null;
            for (int i = 0; i < 400 && site == null; i++) {
                for (int cx = c.x() - 280 >> 4; cx <= c.x() + 280 >> 4 && i == 0; cx++) for (int cz = c.z() - 280 >> 4; cz <= c.z() + 280 >> 4; cz++) level.getChunk(cx, cz);
                site = RivalCityWorld.lay(level, c);
            }
            helper.assertTrue(site == RivalCityLayout.Site.GOOD, "It is laid: " + site);
            int inside = 0, outside = 0;
            for (int dx = -280; dx <= 280; dx += 8) for (int dz = -280; dz <= 280; dz += 8) {
                double out = c.ground().beyond(dx, dz, CitySize.CITY);
                boolean own = Claims.map(server).ownerAt(new dev.primordia.core.claim.ChunkRef(dim, c.x() + dx >> 4, c.z() + dz >> 4)).filter(RivalCityWorld.claimant(c.id())::equals).isPresent();
                if (out <= 0) {
                    helper.assertTrue(own, "All its plan covers is its own: " + dx + ", " + dz);
                    inside++;
                } else if (out > 32) {
                    helper.assertTrue(!own, "and nothing further off than a chunk round it: " + dx + ", " + dz);
                    outside++;
                }
            }
            helper.assertTrue(inside > 100 && outside > 100, "Looked at both: " + inside + ", " + outside);
            RivalCity laid = data.get(c.id()).orElseThrow();
            helper.assertTrue(laid.placed() && laid.ground().shape().equals(c.ground().shape()) && laid.ground().turn() == c.ground().turn(), "It keeps its plan");
            level.setBlockAndUpdate(new BlockPos(c.x(), laid.y() + 1, c.z()), Blocks.AIR.defaultBlockState());
        } finally {
            BigCities.forTestsOn(false);
            data.forTestsRings(null);
            for (UUID id : ring) RivalCityWorld.forget(server, id);
            data.forgetTown(town.id());
            TownSavedData.get(server).remove(town.id());
        }
        helper.succeed();
    }

    /** An old world keeps its rings; a city of it that stands never changes, and one nobody saw yet is asked once. */
    @GameTest(template = "floor", batch = "big_city_old", timeoutTicks = 400)
    public static void anOldWorldKeepsWhatItHas(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3)).offset(0, 0, 30_000);
        String dim = level.dimension().location().toString();
        var s = RivalCityRules.start(1);
        RivalCity unseen = new RivalCity(UUID.randomUUID(), "Oldham", UUID.randomUUID(), 0, dev.primordia.core.civ.rival.RivalTrait.BUILDER, dim, at.getX(), RivalCity.UNPLACED, at.getZ(), 1, 1,
                s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false);
        RivalCity stands = new RivalCity(UUID.randomUUID(), "Stoodham", UUID.randomUUID(), 0, dev.primordia.core.civ.rival.RivalTrait.BUILDER, dim, at.getX() + 900, 70, at.getZ(), 1, 1,
                s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false);
        data.put(unseen);
        data.put(stands);
        try {
            helper.assertTrue(BigCities.forTestsSettle(level, unseen) == unseen, "While big cities are off nothing is asked");
            BigCities.forTestsOn(true);
            BigCities.begin(server);
            helper.assertTrue(data.rings() == Rings.USUAL, "A world with cities keeps its rings");
            helper.assertTrue(BigCities.forTestsSettle(level, stands) == stands, "One that stands is left alone");
            RivalCity big = BigCities.forTestsSettle(level, unseen);
            helper.assertTrue(big.ground().planned() && big.x() == unseen.x() && big.z() == unseen.z(), "One nobody saw gets a plan where it is");
            // One with no room is asked once: it isn't asked again when the room is there.
            RivalCity tight = new RivalCity(UUID.randomUUID(), "Tightham", UUID.randomUUID(), 0, dev.primordia.core.civ.rival.RivalTrait.BUILDER, dim, at.getX() + 300, RivalCity.UNPLACED, at.getZ(), 1, 1,
                    s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false);
            data.put(tight);
            helper.assertTrue(!BigCities.forTestsSettle(level, tight).ground().planned(), "No room between two others");
            RivalCityWorld.forget(server, unseen.id());
            RivalCityWorld.forget(server, stands.id());
            boolean again = BigCities.forTestsSettle(level, tight).ground().planned();
            RivalCityWorld.forget(server, tight.id());
            helper.assertTrue(!again, "and it stays as it was settled");
        } finally {
            BigCities.forTestsOn(false);
            RivalCityWorld.forget(server, unseen.id());
            RivalCityWorld.forget(server, stands.id());
        }
        helper.succeed();
    }

    /**
     * A city on a plan goes up as a village and grows into a town and a city: what stands at the end is the plan, block for block, though it was
     * stopped halfway and read back from its save, and somebody's chest in a street and a cottage on its new ground are still there.
     */
    @GameTest(template = "floor", batch = "big_city_build", timeoutTicks = 12_000)
    public static void aBigCityGrowsPieceByPiece(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3)).offset(0, 0, 36_000);
        String dim = level.dimension().location().toString();
        CityGround plan = CityGround.on(CityShape.HARBOUR_FORT, 1);
        var s = RivalCityRules.start(1);
        UUID id = UUID.randomUUID();
        data.put(new RivalCity(id, "Growham", UUID.randomUUID(), 0, dev.primordia.core.civ.rival.RivalTrait.MERCHANT, dim, at.getX(), RivalCity.UNPLACED, at.getZ(), 1, 1,
                s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false).on(plan));
        level.getChunk(at.getX() >> 4, at.getZ() >> 4);
        int[] stage = {0};
        long[] took = new long[3];
        BlockPos[] theirs = new BlockPos[2];
        helper.onEachTick(() -> {
            RivalCity c = data.get(id).orElse(null);
            if (c == null || stage[0] > 2) return;
            java.util.concurrent.locks.LockSupport.parkNanos(5_000_000); // a test server ticks faster than ground is made
            if (!c.placed()) {
                RivalCityWorld.lay(level, c);
                return;
            }
            long from = System.nanoTime();
            for (int i = 0; i < 12; i++) RivalCityWorld.forTestsWide(level, c);
            took[0] += System.nanoTime() - from;
            if (stage[0] == 2 && took[1] == 0 && data.work(id).part() > 0) {
                took[1] = 1;
                var back = RivalCityData.forTestsAgain(data, level.registryAccess());
                helper.assertTrue(back.work(id).equals(data.work(id)) && java.util.Arrays.equals(back.shown(id), data.shown(id)),
                        "Where it was is saved, to the strip: " + data.work(id));
                dev.primordia.neoforge.civ.rival.BigCityWorld.forTestsRestart(server, id);
            }
            CitySize built = RivalCityWorld.builtSize(data.shown(id)).orElse(null);
            if (built == null || !built.atLeast(c.size())) {
                dev.primordia.neoforge.civ.rival.BigCityWorld.forTestsDue(server, id); // no waiting for tomorrow
                return;
            }
            helper.assertTrue(c.ground().open() == CityGround.Open.WALLED, "No water by it: walled all round");
            check(helper, level, c, built, theirs);
            LOG.info("A big city stands as a {} after {} ms of building", built, took[0] / 1_000_000);
            stage[0]++;
            if (stage[0] == 1) {
                // Somebody's chest by the square, and a wall on ground the town will take.
                theirs[0] = new BlockPos(c.x() + 9, c.y() + 1, c.z() + 1);
                theirs[1] = new BlockPos(c.x() + 60, c.y() + 1, c.z() + 20);
                level.setBlockAndUpdate(theirs[0], Blocks.CHEST.defaultBlockState());
                for (int k = 0; k < 9; k++) level.setBlockAndUpdate(theirs[1].offset(0, 0, k % 4).above(k / 4), Blocks.BRICKS.defaultBlockState());
                for (int k = 0; k < 9; k++) level.setBlockAndUpdate(theirs[1].offset(1, 0, k % 4).above(k / 4), Blocks.BRICKS.defaultBlockState());
                for (int k = 0; k < 9; k++) level.setBlockAndUpdate(theirs[1].offset(2, 0, k % 4).above(k / 4), Blocks.BRICKS.defaultBlockState());
                data.put(c.grown(2, 24, RivalCityRules.start(2).buildings(), c.stock()));
            } else if (stage[0] == 2) data.put(c.grown(4, 40, RivalCityRules.start(4).buildings(), c.stock()));
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(stage[0] == 3, "It has grown to a city: " + stage[0] + ", " + java.util.Arrays.toString(data.shown(id)) + ", " + data.work(id));
            var arena = dev.primordia.neoforge.civ.rival.Colosseums.of(server, id);
            helper.assertTrue(arena.isPresent(), "It has its colosseum");
            RivalCityWorld.forget(server, id);
        });
    }

    /** What the largest plan costs the server: each strip is short, so that nobody feels it go up. */
    @GameTest(template = "floor", batch = "big_city_cost", timeoutTicks = 12_000)
    public static void theGreatCityGoesUpWithoutAStop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3)).offset(0, 0, 48_000);
        var s = RivalCityRules.start(4);
        UUID id = UUID.randomUUID();
        data.put(new RivalCity(id, "Greatham", UUID.randomUUID(), 0, dev.primordia.core.civ.rival.RivalTrait.MARTIAL, level.dimension().location().toString(), at.getX(), RivalCity.UNPLACED, at.getZ(), 4, 4,
                s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false).on(CityGround.on(CityShape.GREAT, 0)));
        List<Long> took = new ArrayList<>();
        helper.onEachTick(() -> {
            RivalCity c = data.get(id).orElse(null);
            if (c == null || RivalCityWorld.builtSize(data.shown(id)).isPresent()) return;
            java.util.concurrent.locks.LockSupport.parkNanos(5_000_000);
            if (!c.placed()) {
                RivalCityWorld.lay(level, c);
                return;
            }
            for (int i = 0; i < 12; i++) {
                long from = System.nanoTime();
                dev.primordia.neoforge.civ.rival.BigCityWorld.forTestsStrip(level, c);
                took.add(System.nanoTime() - from);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(RivalCityWorld.builtSize(data.shown(id)).isPresent(), "It stands: " + java.util.Arrays.toString(data.shown(id)));
            took.sort(Long::compare);
            String all = took.size() + " strips, " + took.stream().mapToLong(Long::longValue).sum() / 1_000_000 + " ms in all, one in a hundred over " + took.get(took.size() * 99 / 100) / 1000 + " us, the longest " + took.get(took.size() - 1) / 1000 + " us";
            LOG.info("The great city: {}", all);
            helper.assertTrue(took.get(took.size() * 99 / 100) < 25_000_000, all);
            RivalCityWorld.forget(server, id);
        });
    }

    /** A plan with a quay by the water keeps it: jetties stand over the water, nothing is filled in before it, and it is settled as it is laid. */
    @GameTest(template = "floor", batch = "big_city_quay", timeoutTicks = 12_000)
    public static void aHarbourKeepsItsQuay(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3)).offset(0, 0, 42_000);
        var s = RivalCityRules.start(4);
        UUID id = UUID.randomUUID();
        CityGround plan = CityGround.on(CityShape.HARBOUR_FORT, 0);
        RivalCity founded = new RivalCity(id, "Quayham", UUID.randomUUID(), 0, dev.primordia.core.civ.rival.RivalTrait.MERCHANT, level.dimension().location().toString(), at.getX(), RivalCity.UNPLACED, at.getZ(), 4, 4,
                s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false).on(plan);
        data.put(founded);
        var b = plan.bounds(CitySize.CITY);
        List<BlockPos> water = new ArrayList<>();
        for (int dx = b.x0() - 20; dx <= b.x1(); dx++) for (int dz = b.z0() - 20; dz <= b.z1() + 20; dz++) {
            double out = plan.beyond(dx, dz, CitySize.CITY);
            if (out <= 0 || out > 20 || CityShape.HARBOUR_FORT.edgeTowards(dx, dz) != CityShape.Edge.QUAY) continue;
            int x = at.getX() + dx, z = at.getZ() + dz;
            BlockPos top = new BlockPos(x, level.getChunk(x >> 4, z >> 4).getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15), z);
            level.setBlock(top, Blocks.WATER.defaultBlockState(), 2 | 16);
            water.add(top);
        }
        helper.assertTrue(water.size() > 1000, "There is water before its quay: " + water.size());
        boolean[] done = {false};
        helper.onEachTick(() -> {
            RivalCity c = data.get(id).orElse(null);
            if (c == null || done[0]) return;
            java.util.concurrent.locks.LockSupport.parkNanos(5_000_000);
            if (!c.placed()) {
                RivalCityWorld.lay(level, c);
                return;
            }
            for (int i = 0; i < 12; i++) RivalCityWorld.forTestsWide(level, c);
            if (RivalCityWorld.builtSize(data.shown(id)).isEmpty()) return;
            helper.assertTrue(c.ground().open() == CityGround.Open.KEPT, "Its quay is kept");
            check(helper, level, c, CitySize.CITY, new BlockPos[2]);
            var drawn = dev.primordia.core.civ.BigCityBuilder.build(c.ground(), RivalCityWorld.kit(level, c), (int) id.getLeastSignificantBits(), CitySize.CITY);
            int left = 0, jetties = 0;
            for (BlockPos w : water) {
                if (drawn.get(w.getX() - c.x(), 0, w.getZ() - c.z()) != null) jetties++;
                else if (!level.getChunk(w).getBlockState(w).getFluidState().isEmpty()) left++;
            }
            helper.assertTrue(jetties > 40 && left * 20 > (water.size() - jetties) * 19, "The water is left: " + left + " of " + water.size() + ", " + jetties + " under jetties");
            done[0] = true;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(done[0], "It stands: " + java.util.Arrays.toString(data.shown(id)));
            RivalCityWorld.forget(server, id);
        });
    }

    private static void check(GameTestHelper helper, ServerLevel level, RivalCity c, CitySize size, BlockPos[] theirs) {
        var plan = dev.primordia.core.civ.BigCityBuilder.build(c.ground(), RivalCityWorld.kit(level, c), (int) c.id().getLeastSignificantBits(), size);
        int[] n = new int[2];
        List<String> wrong = new ArrayList<>();
        Map<String, Integer> kinds = new java.util.TreeMap<>();
        plan.forEach((x, y, z, b) -> {
            BlockPos at = new BlockPos(c.x() + x, c.y() + y, c.z() + z);
            var want = dev.primordia.neoforge.work.Building.stateOf(b);
            if (want.isEmpty() || at.equals(theirs[0])) return;
            if (theirs[1] != null && at.getX() >> 4 == theirs[1].getX() >> 4 && Math.abs(at.getZ() - theirs[1].getZ()) < 24) return; // left alone, by the chunk
            n[0]++;
            var is = level.getChunk(at).getBlockState(at);
            if (is.is(want.get().getBlock()) || y == 1 && x == 0 && z == 0 || y == 2 && x == 0 && z == 0) return;
            n[1]++;
            kinds.merge(b.split("\\[")[0] + " " + is.getBlock().getDescriptionId(), 1, Integer::sum);
            if (wrong.size() < 12) wrong.add(x + " " + y + " " + z + " " + b + " is " + is.getBlock());
        });
        helper.assertTrue(n[1] * 500 < n[0], "As a " + size + " it is as it was drawn: " + n[1] + " of " + n[0] + " aren't, " + kinds + wrong);
        if (theirs[0] != null) helper.assertTrue(level.getChunk(theirs[0]).getBlockState(theirs[0]).is(Blocks.CHEST), "A chest is left where it is");
        if (theirs[1] != null) helper.assertTrue(level.getChunk(theirs[1]).getBlockState(theirs[1]).is(Blocks.BRICKS), "and so is a wall");
    }
}
