package dev.primordia.neoforge.test;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.dwell.DwellSites;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.dwell.DwellSearch;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.CreatureRecord;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.wild.spawn.SpawnProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Life in the water and under the ground (docs/dwellings.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class DwellGameTests {
    private DwellGameTests() {}

    /** A dark room deep under stone is a cave spot; the open floor and the room's roof are not. */
    @GameTest(template = "floor", timeoutTicks = 200)
    public static void aDeepDarkFloorIsACave(GameTestHelper helper) {
        for (int x = 0; x <= 6; x++) for (int z = 0; z <= 6; z++) for (int y = 2; y <= 12; y++) {
            boolean wall = x == 0 || x == 6 || z == 0 || z == 6;
            if (wall || y > 4) helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        }
        BlockPos in = helper.absolutePos(new BlockPos(3, 2, 3));
        helper.succeedWhen(() -> { // once the light has settled
            var points = SpawnProbe.points(helper.getLevel(), in.getX(), in.getZ(), in.getY() - 1, in.getY() + 14);
            var caves = points.stream().filter(p -> p.context() == Niche.Context.CAVE).toList();
            helper.assertTrue(caves.size() == 1 && caves.get(0).y() == in.getY(), "One cave floor, in the room: " + points);
            helper.assertTrue(points.stream().filter(p -> p.context() == Niche.Context.LAND).count() == 2, "Both floors are still land spots for older niches");
        });
    }

    /** Water under rock is a flooded cave's: it has no sky, and a pool in the open does, however deep. */
    @GameTest(template = "floor", timeoutTicks = 200)
    public static void waterKnowsItsSky(GameTestHelper helper) {
        WildSpawnGameTests.pool(helper);
        BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(sky(helper, at), "An open pool has the sky over it");
            for (int x = 0; x <= 5; x++) for (int z = 0; z <= 5; z++) helper.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
            helper.succeedWhen(() -> helper.assertFalse(sky(helper, at), "Under a roof it has none"));
        });
    }

    private static boolean sky(GameTestHelper helper, BlockPos at) {
        return SpawnProbe.points(helper.getLevel(), at.getX(), at.getZ(), at.getY() - 1, at.getY() + 1).stream()
                .filter(p -> p.context() == Niche.Context.WATER).findFirst().orElseThrow().sky();
    }

    /** Tamed, saved and loaded, a swimmer still swims: it keeps its depth, stays in its water and never drowns. */
    @GameTest(template = "floor", timeoutTicks = 300)
    public static void aTamedSwimmerStillSwims(GameTestHelper helper) {
        WildSpawnGameTests.pool(helper);
        CreatureEntity wild = WildSpawnGameTests.schoolIn(helper, 1, 9595).get(0);
        wild.setTame(true, false);
        helper.assertTrue(wild.wildMark() == null && wild.livesInWater() && wild.isAmphibious() && !wild.isAquatic(), "Tame, it is no school's, and at home in the water");
        CompoundTag tag = new CompoundTag();
        wild.saveWithoutId(tag);
        helper.assertTrue(tag.getCompound(CreatureRecord.KEY).getString("dwelling").equals("water"), "Its dwelling is saved");
        wild.discard();
        CreatureEntity pet = Primordia.CREATURE.get().create(helper.getLevel());
        pet.load(tag);
        pet.setUUID(UUID.randomUUID());
        helper.getLevel().addFreshEntity(pet);
        helper.assertTrue(pet.livesInWater() && pet.getNavigation() instanceof net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation, "Loaded, it paths through water");
        double[] lowest = {Double.MAX_VALUE};
        helper.onEachTick(() -> lowest[0] = Math.min(lowest[0], pet.getAirSupply()));
        helper.runAfterDelay(240, () -> {
            helper.assertTrue(pet.isAlive() && pet.isInWater() && lowest[0] >= pet.getMaxAirSupply() - 20, "Still in the water, with its breath: " + pet.blockPosition() + ", air " + lowest[0]);
            helper.succeed();
        });
    }

    /** A tamed wader walks like any land creature again: it paths over water, not along the bottom, and steps no higher than others. */
    @GameTest(template = "floor")
    public static void aTamedWaderPathsOverWater(GameTestHelper helper) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 2, 3));
        double step = c.getAttributeBaseValue(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT);
        c.setDwelling(Dwelling.WATER);
        helper.assertTrue(c.getAttributeBaseValue(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT) == 1.0, "A swimmer steps up a block ashore");
        c.setDwelling(Dwelling.LAND);
        helper.assertTrue(c.getNavigation().canFloat(), "Back on land its navigation floats");
        helper.assertTrue(c.getAttributeBaseValue(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT) == step, "And it steps as before");
        helper.succeed();
    }

    /** One that is in water away from its home leaves the swimming to others, so the goal that takes it home can run. */
    @GameTest(template = "floor", timeoutTicks = 200)
    public static void aSwimmerFarFromHomeGoesHome(GameTestHelper helper) {
        WildSpawnGameTests.pool(helper);
        CreatureEntity c = WildSpawnGameTests.schoolIn(helper, 1, 9797).get(0);
        c.setTame(true, false);
        helper.succeedWhen(() -> {
            helper.assertTrue(c.isInWater(), "In the water");
            c.clearRestriction();
            helper.assertTrue(dev.primordia.neoforge.wild.spawn.WaterLifeGoal.applies(c), "At home it swims about");
            c.restrictTo(c.blockPosition().offset(40, 0, 0), 8);
            helper.assertFalse(dev.primordia.neoforge.wild.spawn.WaterLifeGoal.applies(c), "Far from home it doesn't");
        });
    }

    /** Goals keep the navigation they were made with. Once a creature lives in the water, that one steers by the new one, or it would neither flee nor follow. */
    @GameTest(template = "floor", timeoutTicks = 200)
    public static void anOldNavigationStillMovesASwimmer(GameTestHelper helper) {
        WildSpawnGameTests.pool(helper);
        CreatureEntity c = WildSpawnGameTests.schoolIn(helper, 1, 9696).get(0);
        c.goals().removeAllGoals(g -> true);
        c.setDwelling(Dwelling.LAND);
        c.setTame(true, false);
        var old = c.getNavigation();
        c.setDwelling(Dwelling.WATER);
        helper.assertTrue(old != c.getNavigation() && old.isDone(), "It has a new navigation, and nowhere to go yet");
        c.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 1.5)));
        var to = helper.absoluteVec(new net.minecraft.world.phys.Vec3(4.5, 2, 4.5));
        helper.onEachTick(() -> {
            if (old.isDone()) old.moveTo(to.x, to.y, to.z, 1);
        });
        helper.succeedWhen(() -> helper.assertTrue(c.position().distanceTo(to) < 1.6, "It got there by the old one: " + c.position().distanceTo(to)));
    }

    /** What lives on land saves no dwelling, so its save is the same as before there were any; one from an older save is a land creature. */
    @GameTest(template = "floor")
    public static void aLandCreatureSavesAsItDid(GameTestHelper helper) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 2, 3));
        CompoundTag tag = new CompoundTag();
        c.saveWithoutId(tag);
        helper.assertFalse(tag.getCompound(CreatureRecord.KEY).contains("dwelling") && !tag.getCompound(CreatureRecord.KEY).getString("dwelling").isEmpty(), "Nothing to say");
        tag.getCompound(CreatureRecord.KEY).remove("dwelling");
        CreatureEntity old = Primordia.CREATURE.get().create(helper.getLevel());
        old.load(tag);
        helper.assertTrue(old.dwelling() == Dwelling.LAND && !old.isAmphibious(), "At home on land");
        helper.succeed();
    }

    /** A city of the water isn't a misplaced one: it is neither built on land nor moved there, and its dwelling is saved. */
    @GameTest(template = "floor", batch = "dwell_city")
    public static void aWaterCityWaitsWhereItIs(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3));
        RivalCityData data = RivalCityData.get(server);
        RivalCity c = new RivalCity(UUID.randomUUID(), "Reefholm", UUID.randomUUID(), 0, RivalTrait.BUILDER, level.dimension().location().toString(),
                at.getX() + 9000, RivalCity.UNPLACED, at.getZ(), 2, 2, 12, List.of(), Stockpile.EMPTY, 0, 0, 0, -1, List.of(), "", 0, 0, false).living(Dwelling.WATER);
        data.put(c);
        try {
            helper.assertTrue(RivalCityWorld.lay(level, c) == null && RivalCityWorld.buildNow(level, c.id()).isEmpty(), "Nobody can build it yet");
            RivalCity still = data.get(c.id()).orElseThrow();
            helper.assertTrue(!still.placed() && still.x() == c.x() && still.z() == c.z(), "It stays where it was put");
            CompoundTag saved = RivalCityData.write(still);
            helper.assertTrue(RivalCityData.readCity(saved).dwelling() == Dwelling.WATER, "Saved and read, it is of the water");
            saved.remove("Dwelling");
            helper.assertTrue(RivalCityData.readCity(saved).dwelling() == Dwelling.LAND && !RivalCityData.write(RivalCityData.readCity(saved)).contains("Dwelling"), "An older city is of the land, and saves as it did");
        } finally {
            data.forgetCity(c.id());
        }
        helper.succeed();
    }

    /** The same for a tribe, through the whole file. */
    @GameTest(template = "floor", batch = "dwell_tribe")
    public static void aCaveTribeKeepsItsDwelling(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        RivalSavedData data = new RivalSavedData();
        var camp = new Tribe.Totem("minecraft:overworld", 40, RivalTribe.UNPLACED, 40);
        RivalTribe land = RivalTribe.free(UUID.randomUUID(), "Up", 1, UUID.randomUUID(), Diet.OMNIVORE, 0, camp, 5);
        RivalTribe cave = RivalTribe.free(UUID.randomUUID(), "Down", 2, UUID.randomUUID(), Diet.OMNIVORE, 0, camp, 5).living(Dwelling.UNDERGROUND);
        data.put(land);
        data.put(cave);
        CompoundTag saved = data.save(new CompoundTag(), registries);
        helper.assertTrue(saved.getList("Rivals", Tag.TAG_COMPOUND).stream().filter(t -> ((CompoundTag) t).contains("Dwelling")).count() == 1, "Only the cave's says so");
        RivalSavedData back = RivalSavedData.load(saved, registries);
        helper.assertTrue(back.get(cave.id()).orElseThrow().equals(cave) && back.get(land.id()).orElseThrow().equals(land), "Both read back as they were");
        helper.succeed();
    }

    /** On the Overworld's own noise: the sea and the rock both have room for camps and cities, and what is found is really there. */
    @GameTest(template = "floor", batch = "siege_coast", timeoutTicks = 400)
    public static void theOverworldHasRoomForThem(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        var settings = access.registryOrThrow(Registries.NOISE_SETTINGS).getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD);
        var biomes = MultiNoiseBiomeSource.createFromPreset(access.registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getHolderOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        var gen = new NoiseBasedChunkGenerator(biomes, settings);
        var shape = settings.value().noiseSettings();
        var random = RandomState.create(settings.value(), access.lookupOrThrow(Registries.NOISE), 8100L);
        var land = RivalCities.land(gen, random, LevelHeightAccessor.create(shape.minY(), shape.height()));
        var rock = DwellSearch.rock(random);
        var needs = List.of(DwellSites.Need.CAMP, DwellSites.Need.city(RivalCityLayout.maxFootprint()));
        int[] sea = new int[2], under = new int[2], caves = new int[2];
        int all = 100, open = 0;
        long[] took = new long[2];
        for (int i = 0; i < all; i++) {
            int x = i % 10 * 340, z = i / 10 * 340;
            if (land.ground(x, z) < land.seaLevel()) open++;
            for (int n = 0; n < 2; n++) {
                var need = needs.get(n);
                long t0 = System.nanoTime();
                var bed = DwellSites.seabed(land, x, z, need);
                took[0] += System.nanoTime() - t0;
                if (bed.isPresent()) {
                    sea[n]++;
                    helper.assertTrue(land.seaLevel() - bed.getAsInt() >= need.room(), "Deep enough at " + x + ", " + z);
                }
                t0 = System.nanoTime();
                var floor = DwellSites.inRock(land, rock, x, z, shape.minY() + 20, need);
                took[1] += System.nanoTime() - t0;
                if (floor.isEmpty()) continue;
                under[n]++;
                if (!rock.solid(x, floor.getAsInt() + 2, z)) caves[n]++;
            }
        }
        String found = all + " spots, " + open + " of them wet: camps on the seabed " + sea[0] + ", cities " + sea[1] + "; camps in the rock " + under[0] + " (" + caves[0]
                + " in a cave), cities " + under[1] + " (" + caves[1] + "); " + took[0] / 1_000_000 + " and " + took[1] / 1_000_000 + " ms";
        com.mojang.logging.LogUtils.getLogger().info("Dwelling sites: {}", found);
        helper.assertTrue(sea[0] >= sea[1] && sea[1] > 0 && under[0] > all / 2 && under[1] > all / 2, found);
        helper.succeed();
    }
}
