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
import dev.primordia.core.civ.war.Walls;
import dev.primordia.neoforge.civ.war.SiegeGround;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.Storm;
import dev.primordia.neoforge.claim.Claims;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
            // As the game does it: the land is read elsewhere, and the server never waits for it. It finds the same cities.
            var search = RivalCities.forTestsSearch(server, town);
            int turns = 1;
            long worst = 0, limit = System.nanoTime() + 60_000_000_000L;
            for (boolean done = false; !done; turns++) {
                long began = System.nanoTime();
                done = search.getAsBoolean();
                worst = Math.max(worst, System.nanoTime() - began);
                helper.assertTrue(began < limit, "The search comes to an end");
                java.util.concurrent.locks.LockSupport.parkNanos(200_000);
            }
            ring = data.atlas(town.id());
            var spread = ring.stream().map(id -> data.get(id).orElseThrow()).map(c -> c.name() + " " + c.x() + " " + c.z() + " " + c.trait() + " " + c.ground()).toList();
            LOG.info("A ring of big cities a spot at a time: {} turns, the longest {} ms", turns, worst / 1_000_000);
            helper.assertTrue(turns > ring.size(), "It stops for each spot's land: " + turns);
            for (UUID id : ring) RivalCityWorld.forget(server, id);
            helper.assertTrue(data.atlas(town.id()).isEmpty(), "Forgotten, to be found again in one go");
            long from = System.nanoTime();
            ring = RivalCities.ensureRing(server, town);
            var whole = ring.stream().map(id -> data.get(id).orElseThrow()).map(c -> c.name() + " " + c.x() + " " + c.z() + " " + c.trait() + " " + c.ground()).toList();
            helper.assertTrue(whole.equals(spread), "The same cities either way: " + spread + " and " + whole);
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
            BigCities.forTestsOn(true);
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
        Rings before = data.rings(); // other tests' cities may have settled the wide ones
        data.put(unseen);
        data.put(stands);
        data.forTestsRings(null);
        try {
            BigCities.forTestsOn(false);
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
            BigCities.forTestsOn(true);
            data.forTestsRings(before);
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
                // Whole in one chunk, wherever the arena lies: what is built is counted by the chunk.
                int wx = c.x() + 60, wz = c.z() + 20;
                theirs[1] = new BlockPos(wx - Math.max(0, (wx & 15) - 13), c.y() + 1, wz - Math.max(0, (wz & 15) - 12));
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

    /** A scarecrow at the edge of the loaded land: the search for a golem's body around its head used to crash the game there. */
    @GameTest(template = "floor")
    public static void aScarecrowStandsAtTheEdgeOfTheLoadedLand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var chunk = level.getChunk(helper.absolutePos(BlockPos.ZERO).offset(0, 0, 96_000)); // this one alone
        BlockPos at = new BlockPos(chunk.getPos().getMaxBlockX(), level.getMinBuildHeight() + 20, chunk.getPos().getMaxBlockZ());
        helper.assertFalse(level.hasChunkAt(at.east()), "The next ground isn't loaded");
        level.setBlock(at, net.minecraft.world.level.block.Blocks.CARVED_PUMPKIN.defaultBlockState(), 2);
        helper.assertTrue(level.getBlockState(at).is(net.minecraft.world.level.block.Blocks.CARVED_PUMPKIN), "Its head is on");
        helper.succeed();
    }

    /**
     * A town that stands from before its houses kept their walls (28 Dec playtest: "why the walls cut off", "floating trapdoors") is mended where it
     * stands, once: its walls close, the awnings of shops that aren't there go, and what somebody has built in a gap stays.
     */
    @GameTest(template = "floor", batch = "big_city_mend", timeoutTicks = 12_000)
    public static void aTownWithHolesIsMended(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3)).offset(0, 0, 40_000);
        var s = RivalCityRules.start(1);
        UUID id = new UUID(UUID.randomUUID().getMostSignificantBits(), 43); // its shape comes from the low half: some shapes had no awning in the air
        RivalCity founded = new RivalCity(id, "Mendham", UUID.randomUUID(), 0, dev.primordia.core.civ.rival.RivalTrait.DEVOUT, level.dimension().location().toString(), at.getX(), RivalCity.UNPLACED, at.getZ(), 1, 1,
                s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false).on(CityGround.on(CityShape.HILL, 1));
        data.put(founded.grown(2, 24, RivalCityRules.start(2).buildings(), founded.stock()));
        level.getChunk(at.getX() >> 4, at.getZ() >> 4);
        int[] stage = {0};
        BlockPos[] gap = new BlockPos[2]; // one where somebody built, and one its holder took away
        helper.onEachTick(() -> {
            RivalCity c = data.get(id).orElse(null);
            if (c == null || stage[0] > 1) return;
            java.util.concurrent.locks.LockSupport.parkNanos(5_000_000);
            if (!c.placed()) {
                RivalCityWorld.lay(level, c);
                return;
            }
            for (int i = 0; i < 12; i++) RivalCityWorld.forTestsWide(level, c);
            int[] shown = data.shown(id);
            if (RivalCityWorld.builtSize(shown).isEmpty() || shown[2] < RivalCityLayout.BIG_PLAN_VERSION) return;
            if (stage[0]++ == 0) {
                var kit = RivalCityWorld.kit(level, c);
                int seed = (int) id.getLeastSignificantBits();
                var now = dev.primordia.core.civ.BigCityBuilder.build(c.ground(), kit, seed, CitySize.TOWN);
                var was = dev.primordia.core.civ.BigCityBuilder.build(c.ground(), kit, seed, CitySize.TOWN, 2);
                int[] n = new int[2];
                now.forEach((x, y, z, b) -> {
                    if (y < 1 || b.equals("air") || was.get(x, y, z) != null) return;
                    BlockPos p = new BlockPos(c.x() + x, c.y() + y, c.z() + z);
                    level.getChunk(p);
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
                    if (n[0]++ == 0) level.setBlock(gap[0] = p, Blocks.BRICKS.defaultBlockState(), 2 | 16 | 32);
                    else if (n[0] == 2) dev.primordia.neoforge.civ.rival.CityHands.forTestsTouch(server, id, gap[1] = p);
                });
                was.forEach((x, y, z, b) -> {
                    if (y < 1 || b.equals("air") || now.get(x, y, z) != null) return;
                    BlockPos p = new BlockPos(c.x() + x, c.y() + y, c.z() + z);
                    level.getChunk(p);
                    dev.primordia.neoforge.work.Building.stateOf(b).ifPresent(st -> level.setBlock(p, st, 2 | 16 | 32));
                    if (b.contains("_trapdoor[")) n[1]++;
                });
                helper.assertTrue(n[0] > 100 && n[1] > 0, "It had holes and awnings in the air: " + n[0] + ", " + n[1]);
                helper.assertFalse(RivalCityWorld.unfinished(data, c), "One built today has nothing to mend");
                data.setShown(id, 0, CitySize.TOWN.ordinal() + 1, 2);
                helper.assertTrue(RivalCityWorld.unfinished(data, c), "An older one is come back to");
                return;
            }
            var plan = dev.primordia.core.civ.BigCityBuilder.build(c.ground(), RivalCityWorld.kit(level, c), (int) id.getLeastSignificantBits(), CitySize.TOWN);
            var was = dev.primordia.core.civ.BigCityBuilder.build(c.ground(), RivalCityWorld.kit(level, c), (int) id.getLeastSignificantBits(), CitySize.TOWN, 2);
            int[] left = new int[2];
            plan.forEach((x, y, z, b) -> {
                BlockPos p = new BlockPos(c.x() + x, c.y() + y, c.z() + z);
                if (y >= 1 && !b.equals("air") && was.get(x, y, z) == null && !p.equals(gap[0]) && !p.equals(gap[1]) && level.getChunk(p).getBlockState(p).isAir()) left[0]++;
            });
            was.forEach((x, y, z, b) -> {
                BlockPos p = new BlockPos(c.x() + x, c.y() + y, c.z() + z);
                if (y >= 1 && !b.equals("air") && plan.get(x, y, z) == null && !level.getChunk(p).getBlockState(p).isAir()) left[1]++;
            });
            helper.assertTrue(left[0] == 0 && left[1] == 0, "Its walls are whole and nothing hangs in the air: " + left[0] + " holes, " + left[1] + " left over");
            helper.assertTrue(level.getBlockState(gap[0]).is(Blocks.BRICKS), "What somebody built in a gap stays");
            helper.assertTrue(data.work(id).from().isEmpty(), "It is done with");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(stage[0] == 2, "It has been mended: " + java.util.Arrays.toString(data.shown(id)) + ", " + data.work(id));
            helper.assertTrue(level.getChunk(gap[1]).getBlockState(gap[1]).isAir(), "What its holder took away stays away");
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
        List<BlockPos> water = flood(level, at, plan);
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

    /** Water before a plan's quay, level with the land. */
    private static List<BlockPos> flood(ServerLevel level, BlockPos at, CityGround plan) {
        var b = plan.bounds(CitySize.CITY);
        List<BlockPos> water = new ArrayList<>();
        for (int dx = b.x0() - 20; dx <= b.x1() + 20; dx++) for (int dz = b.z0() - 20; dz <= b.z1() + 20; dz++) {
            double out = plan.beyond(dx, dz, CitySize.CITY);
            int[] p = CityGround.turned(dx, dz, 4 - plan.turn());
            if (out <= 0 || out > 20 || plan.shape().orElseThrow().edgeTowards(p[0], p[1]) != CityShape.Edge.QUAY) continue;
            int x = at.getX() + dx, z = at.getZ() + dz;
            BlockPos top = new BlockPos(x, level.getChunk(x >> 4, z >> 4).getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15), z);
            level.setBlock(top, Blocks.WATER.defaultBlockState(), 2 | 16);
            water.add(top);
        }
        return water;
    }

    /** In the marsh a city on a plan stands on piles, two over the land and as far over the water at its quay, with steps at its gates at every size and pools that keep to their place. */
    @GameTest(template = "floor", batch = "big_city_marsh", timeoutTicks = 12_000)
    public static void aBigCityInTheMarshStandsOnPiles(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3)).offset(0, 0, -66_000);
        CityGround plan = CityGround.on(CityShape.HARBOUR_FORT, 1);
        var s = RivalCityRules.start(1);
        UUID id = UUID.randomUUID();
        data.put(new RivalCity(id, "Mireham", UUID.randomUUID(), 0, dev.primordia.core.civ.rival.RivalTrait.BUILDER, level.dimension().location().toString(), at.getX(), RivalCity.UNPLACED, at.getZ(), 1, 1,
                s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false).on(plan));
        flood(level, at, plan);
        for (int i = -1; i <= 1; i++) for (int k = -1; k <= 1; k++) level.getChunk((at.getX() >> 4) + i, (at.getZ() >> 4) + k);
        int surface = Integer.MAX_VALUE; // some of this flat world's villages stand here and there
        for (int i = -16; i <= 16; i += 4) for (int k = -16; k <= 16; k += 4) surface = Math.min(surface, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, at.getX() + i, at.getZ() + k) - 1);
        int land = surface;
        TownLookGameTests.biome(level, at.atY(land), net.minecraft.world.level.biome.Biomes.SWAMP);
        int[] stage = {0};
        helper.onEachTick(() -> {
            RivalCity c = data.get(id).orElse(null);
            if (c == null || stage[0] > 2) return;
            java.util.concurrent.locks.LockSupport.parkNanos(5_000_000);
            if (!c.placed()) {
                RivalCityWorld.lay(level, c);
                return;
            }
            for (int i = 0; i < 12; i++) RivalCityWorld.forTestsWide(level, c);
            CitySize built = RivalCityWorld.builtSize(data.shown(id)).orElse(null);
            if (built == null || !built.atLeast(c.size())) {
                dev.primordia.neoforge.civ.rival.BigCityWorld.forTestsDue(server, id);
                return;
            }
            helper.assertTrue(c.y() == land + 2 && c.ground().open() == CityGround.Open.KEPT, "Two over the land and the water, with its quay: " + (c.y() - land) + " over " + land + ", " + c.ground().open());
            check(helper, level, c, built, new BlockPos[2]);
            marsh(helper, level, c, built, land);
            stage[0]++;
            if (stage[0] < 3) data.put(c.grown(2 * stage[0], 20 + 10 * stage[0], RivalCityRules.start(2 * stage[0]).buildings(), c.stock()));
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(stage[0] == 3, "It has grown to a city: " + stage[0] + ", " + java.util.Arrays.toString(data.shown(id)) + ", " + data.work(id));
            RivalCityWorld.forget(server, id);
        });
    }

    private static void marsh(GameTestHelper helper, ServerLevel level, RivalCity c, CitySize size, int land) {
        for (CityGround.Gate g : c.ground().gates(size))
            for (int side = -2; side <= 2; side++) for (int i = 0; i < 2; i++) {
                BlockPos step = new BlockPos(c.x() + g.dx() + (1 + i) * g.outX() + side * g.outZ(), c.y() - i, c.z() + g.dz() + (1 + i) * g.outZ() + side * g.outX());
                var is = level.getChunk(step).getBlockState(step);
                helper.assertTrue(is.is(Blocks.MANGROVE_STAIRS) && level.getBlockState(step.above()).isAir() && level.getBlockState(step.above(2)).isAir(), "As a " + size + " it has steps down from the gate at " + g + ": " + is);
            }
        int wet = 0, spilt = 0, piles = 0, bare = 0;
        var b = c.ground().bounds(size);
        for (int dx = b.x0() - 8; dx <= b.x1() + 8; dx++) for (int dz = b.z0() - 8; dz <= b.z1() + 8; dz++) {
            double out = c.ground().beyond(dx, dz, size);
            BlockPos at = new BlockPos(c.x() + dx, land, c.z() + dz);
            var is = level.getChunk(at).getBlockState(at.above());
            boolean rim = false; // not where two parts of its outline meet
            for (int i = -1; i <= 1; i++) for (int k = -1; k <= 1; k++) rim |= c.ground().beyond(dx + i, dz + k, size) > 0;
            if (out <= 0 && rim) {
                if (is.is(Blocks.MANGROVE_LOG) || is.is(Blocks.MANGROVE_ROOTS)) piles++; else bare++;
            } else if (out > 0) {
                var f = level.getFluidState(at);
                if (f.isSource()) wet++; else if (!f.isEmpty()) spilt++;
            } else for (int y = -1; y <= 0; y++) {
                var f = level.getFluidState(new BlockPos(at.getX(), c.y() + y, at.getZ()));
                if (!f.isEmpty() && !f.isSource()) spilt++;
            }
        }
        LOG.info("A big city in the marsh as a {}: {} piles, {} of its edge without, {} pools, {} spilt", size, piles, bare, wet, spilt);
        helper.assertTrue(piles > 100 && bare * 50 < piles, "Piles under its edge: " + piles + ", " + bare + " without");
        helper.assertTrue(wet > 100 && spilt == 0, "Pools lie by it and none runs off: " + wet + ", " + spilt);
    }

    /** A siege of a big city from its camp to its keep: one gate, ladders and a breach beside it, a barred quay, the waves in the square, and the last stand up in the keep. */
    @GameTest(template = "floor", batch = "big_city_siege", timeoutTicks = 6000)
    public static void aBigCityIsBesiegedAndTaken(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        ServerLevel level = helper.getLevel();
        level.setDayTime(Math.floorDiv(level.getDayTime(), 24_000L) * 24_000L + 1_000);
        var server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        String dim = level.dimension().location().toString();
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2)), at = helper.absolutePos(new BlockPos(3, 1, 3)).offset(0, 0, 60_000);
        Town t = new Town(UUID.randomUUID(), p.getUUID(), "Stormton", new Town.Hall(dim, hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
        TownSavedData.get(server).put(t);
        UUID other = RivalCities.ensureRing(server, t).get(0), id = UUID.randomUUID();
        CityGround plan = CityGround.on(CityShape.HARBOUR_FORT, 2).seen(true);
        var s = RivalCityRules.start(4);
        data.put(new RivalCity(id, "Fortham", data.get(other).orElseThrow().species(), 0, dev.primordia.core.civ.rival.RivalTrait.BUILDER, dim, at.getX(), RivalCity.UNPLACED, at.getZ(), 4, 4,
                s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false).on(plan));
        var b = plan.bounds(CitySize.CITY);
        java.util.function.Consumer<Boolean> force = on -> {
            for (int x = at.getX() + b.x0() - 32 >> 4; x <= at.getX() + b.x1() + 32 >> 4; x++) for (int z = at.getZ() + b.z0() - 32 >> 4; z <= at.getZ() + b.z1() + 48 >> 4; z++) level.setChunkForced(x, z, on);
        };
        force.accept(true);
        helper.onEachTick(() -> {
            RivalCity now = data.get(id).orElse(null);
            if (now == null || RivalCityWorld.builtSize(data.shown(id)).isPresent()) return;
            java.util.concurrent.locks.LockSupport.parkNanos(5_000_000);
            if (!now.placed()) {
                RivalCityWorld.lay(level, now);
                return;
            }
            helper.assertTrue(dev.primordia.neoforge.civ.rival.BigCityWorld.building(server, now), "It is being built");
            for (int i = 0; i < 12; i++) RivalCityWorld.forTestsWide(level, now);
        });
        String[] failed = {null};
        helper.succeedWhen(() -> {
            helper.assertTrue(failed[0] == null, failed[0]);
            helper.assertTrue(RivalCityWorld.builtSize(data.shown(id)).filter(CitySize.CITY::equals).isPresent(), "It stands");
            try {
                besiege(helper, level, p, t, data.get(id).orElseThrow());
            } catch (net.minecraft.gametest.framework.GameTestAssertException e) {
                failed[0] = e.getMessage();
                throw e;
            } finally {
                Sieges.forTestsForget(server, id);
                force.accept(false);
                TownSavedData.get(server).remove(t.id());
                for (UUID c : data.atlas(t.id())) RivalCityWorld.forget(server, c);
                data.forgetTown(t.id());
                RivalCityWorld.forget(server, id);
            }
        });
    }

    private static void besiege(GameTestHelper helper, ServerLevel level, ServerPlayer p, Town t, RivalCity c) {
        var server = level.getServer();
        UUID id = c.id();
        BlockPos o = new BlockPos(c.x(), c.y(), c.z());
        Walls w = Walls.of(c.ground(), CitySize.CITY);
        var gate = w.gates().getFirst();
        java.util.function.BiFunction<Integer, Integer, BlockPos> front = (out, side) -> o.offset(w.face(gate, out)[0] + (gate.dx == 0 ? side : 0), 1, w.face(gate, out)[1] + (gate.dz == 0 ? side : 0));
        crowd(helper, level, c);
        CastleGameTests.court(helper, level, p, c, List.of("lord:" + id, "court:KIN", "court:OTHER_KIN", "court:GUEST", "court:OTHER_GUEST", "court:GUARD", "court:OTHER_GUARD"));
        // Its camp stands before the great gate.
        helper.assertTrue(!Sieges.declare(p, o.offset(-gate.dx * 170, 1, -gate.dz * 170), true), "Behind it there is no gate to plant a banner before");
        helper.assertTrue(Sieges.declare(p, front.apply(30, 6), true), "Declared before its gate");
        Sieges.forTestsWear(server, id, 1);
        Sieges.forTestsStep(server, id, false);
        BlockPos gap = Sieges.forTestsBreach(server, id).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("The wall has a gap"));
        for (int out = 0; out <= 2; out++) for (int up = 3; up <= 9; up++)
            helper.assertTrue(level.getBlockState(gap.offset(gate.dx * out, up, gate.dz * out)).isAir(), "Right through: " + gap.subtract(o) + " " + out + " " + up);

        stand(p, front.apply(9, 2));
        Storm.forTestsAssault(server, id);
        Sieges.forTestsStep(server, id, false);
        java.util.function.Predicate<Integer> shut = ring -> level.getBlockState(front.apply(ring - w.ring, 0).above()).is(Sieges.CITY_GATE.get());
        helper.assertTrue(shut.test(w.ring) && shut.test(w.innerRing()), "Both of its gates are shut");
        var all = Sieges.forTestsDefenders(level, id);
        long near = all.stream().filter(e -> w.along(gate, e.getX() - o.getX(), e.getZ() - o.getZ()) > w.ring - 40).count();
        LOG.info("The big city's garrison: {} of {}, {} by the attacked wall", all.size(), Sieges.forTestsGarrison(id), near);
        helper.assertTrue(all.size() >= 6 && near == all.size(), "All who are out are by the wall that is attacked: " + near + " of " + all.size());
        helper.assertTrue(all.stream().allMatch(e -> w.out(e.getX() - o.getX() - 0.5, e.getZ() - o.getZ() - 0.5) < 3), "and none is outside");

        // The quay is barred, from the water and from the town.
        int[] quay = CityGround.turned(-123, 0, c.ground().turn()), town = CityGround.turned(-116, 0, c.ground().turn());
        for (int[][] way : new int[][][] {{quay, town}, {town, quay}}) {
            stand(p, o.offset(way[0][0], 1, way[0][1]));
            SiegeGround.forTestsBar(p);
            stand(p, o.offset(way[1][0], 1, way[1][1]));
            SiegeGround.forTestsBar(p);
            helper.assertTrue(Math.abs(p.getX() - (o.getX() + way[0][0] + 0.5)) < 0.1, "Set back where they stood: " + p.position().subtract(o.getX(), o.getY(), o.getZ()));
            stand(p, front.apply(40, 0));
            SiegeGround.forTestsBar(p);
        }

        // Some run for the keep, and the rest are beaten: the governor makes his stand there.
        stand(p, front.apply(9, 2));
        Storm.forTestsBreak(level, id, 20);
        for (int i = 0; i < 16; i++) Sieges.forTestsStep(server, id, false);
        for (int i = 0; i < 400 && !Storm.atHallDoors(id) && Sieges.on(server, id).isPresent(); i++) {
            SiegeGameTests.down(p, id);
            Sieges.forTestsStep(server, id, false);
        }
        helper.assertTrue(Storm.atHallDoors(id) && !Storm.forTestsHall(id), "The walls are won, and the doors of its Hall still stand");
        Storm.forTestsDoorstep(level, id, true);
        for (int i = 0; i < 3 && !Storm.forTestsHall(id); i++) Sieges.forTestsStep(server, id, false);
        helper.assertTrue(Storm.forTestsHall(id), "The walls are won, and the hall is next: " + Storm.forTestsRan(id)[0] + " ran");
        for (int i = 0; i < 11; i++) Sieges.forTestsStep(server, id, false);
        RivalCity now = RivalCityData.get(server).get(id).orElseThrow();
        var hall = dev.primordia.neoforge.civ.rival.HallCourt.place(server, now).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("It has a great hall"));
        BlockPos seat = dev.primordia.neoforge.civ.rival.HallCourt.at(now, hall, dev.primordia.core.civ.GreatHall.SEAT), door = dev.primordia.neoforge.civ.rival.HallCourt.at(now, hall, dev.primordia.core.civ.GreatHall.DOORSTEP);
        var chief = Sieges.forTestsChief(level, id).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("The governor stands in the hall"));
        helper.assertTrue(chief.distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(seat)) < 9, "at the high seat: " + chief.position() + ", " + seat);
        // Everybody is within its walls, on its floor or its gallery, with those who came in by the door.
        var room = new net.minecraft.world.phys.AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(seat), net.minecraft.world.phys.Vec3.atLowerCornerOf(door)).inflate(dev.primordia.core.civ.GreatHall.HALF, 0, dev.primordia.core.civ.GreatHall.HALF).expandTowards(0, 6, 0);
        var guards = Sieges.forTestsDefenders(level, id);
        helper.assertTrue(guards.size() >= 5 && guards.stream().allMatch(e -> room.contains(e.position()) && !e.isInWall()), "with those who ran about him: " + guards.stream().map(e -> e.blockPosition().subtract(seat).toShortString() + (e.isInWall() ? " in a wall" : "")).toList());
        helper.assertTrue(room.contains(p.position()) && p.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(door)) < p.position().distanceTo(chief.position()), "and the besiegers face them from the door: " + p.position().subtract(net.minecraft.world.phys.Vec3.atLowerCornerOf(seat)));
        SiegeGameTests.down(p, id);
        chief.invulnerableTime = 0;
        chief.hurt(level.damageSources().playerAttack(p), 100_000);
        for (int i = 0; i < 3 && RivalCities.holder(server, id).isEmpty(); i++) Sieges.forTestsStep(server, id, false);
        helper.assertTrue(RivalCities.holder(server, id).equals(Optional.of(t.id())), "He yields: the city is taken");
        helper.assertTrue(!shut.test(w.ring) && !shut.test(w.innerRing()) && !level.getBlockState(gap.offset(gate.dx, 3, gate.dz)).isAir(), "Its gates are open again, and its wall is whole");
    }

    /** Its people are out by day, some of them beyond the old town, and reading its streets costs little enough. */
    private static void crowd(GameTestHelper helper, ServerLevel level, RivalCity c) {
        long was = level.getDayTime(), longest = 0, all = 0;
        level.setDayTime(Math.floorDiv(was, 24_000L) * 24_000L + 6_000);
        int want = dev.primordia.core.civ.rival.CityRoutine.shown(c.citizens()), passes = want / dev.primordia.core.crowd.CrowdRules.ARRIVE + 2;
        long first = 0;
        for (int i = 0; i < passes; i++) {
            long from = System.nanoTime();
            RivalCityWorld.forTestsTownsfolk(level, c);
            long took = System.nanoTime() - from;
            if (i == 0) first = took;
            else longest = Math.max(longest, took);
            all += took;
        }
        var out = RivalCityWorld.folk(level.getServer(), c.id()).stream().filter(e -> "citizen".equals(e.getPersistentData().getString("PrimordiaCityRole"))).toList();
        long round = out.stream().filter(e -> Math.max(Math.abs(e.getX() - c.x()), Math.abs(e.getZ() - c.z())) > CityShape.OLD_TOWN + 6).count();
        LOG.info("A big city's people: {} of {} out, {} beyond the old town; the first pass {} us with its streets read, the longest after it {} us, {} us in all", out.size(), want, round, first / 1000, longest / 1000, all / 1000);
        helper.assertTrue(out.size() == want, "All its people are out: " + out.size() + " of " + want);
        helper.assertTrue(round * 10 >= want, "Some live and walk beyond the old town: " + round + " of " + want);
        level.setDayTime(was);
        RivalCityWorld.forTestsHide(level.getServer(), c.id());
    }

    private static void stand(ServerPlayer p, BlockPos at) {
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
    }

    static void check(GameTestHelper helper, ServerLevel level, RivalCity c, CitySize size, BlockPos[] theirs) {
        var plan = dev.primordia.core.civ.BigCityBuilder.build(c.ground(), RivalCityWorld.kit(level, c), (int) c.id().getLeastSignificantBits(), size);
        int[] n = new int[2];
        List<String> wrong = new ArrayList<>();
        Map<String, Integer> kinds = new java.util.TreeMap<>();
        // The wards its people have given to a tavern and a back street aren't as the plan has them.
        plan.forEach((x, y, z, b) -> {
            if (dev.primordia.neoforge.civ.rival.CityPlanning.forTestsPlaced(level.getServer(), c.id(), x, z).isPresent()) return;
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
