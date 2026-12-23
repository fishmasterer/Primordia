package dev.primordia.neoforge.test;

import dev.primordia.core.claim.Claimant;
import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetCharacter.Day;
import dev.primordia.core.galaxy.PlanetCharacter.Spin;
import dev.primordia.core.galaxy.PlanetCharacter.Weather;
import dev.primordia.core.galaxy.PlanetCharacter.WeatherKind;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.TestPlanets;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.PlanetWeathers;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.block.CropGrowEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A planet's weather (docs/planet-sky.md, "Weather"): it storms only inside its cells, and each kind brings one rule.
 * Each test holds the planet in one storm over a known place ({@link PlanetWeathers#forTestsHold}), high above its
 * ground so the land under it doesn't matter.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PlanetWeatherGameTests {
    private PlanetWeatherGameTests() {}

    /** Where the tests build: above any planet's hills, under its roof. */
    private static final int Y = 260;

    /** A generated planet with air, a sun standing at noon, and the weather given. */
    private static PlanetRecipe planet(String name, long seed, Weather weather) {
        PlanetRecipe m = TestPlanets.moon(new PlanetId("gametest-weather-" + name, 0), seed);
        PlanetRecipe base = new PlanetRecipe(m.id(), m.name(), m.seed(), "rolled_barren", m.gravity(), List.of(), m.seaLevel(), m.fluid(), m.palette(),
                0x78A7FF, 0xC0D8FF, m.ground(), m.script(), m.life(), m.kind(), m.sites(), Optional.empty());
        return base.withCharacter(PlanetCharacter.none(base.life()).withDay(new Day(24_000, Spin.NOON)).withWeather(weather));
    }

    private static PlanetLevel make(GameTestHelper helper, PlanetRecipe recipe) {
        ServerLevel level = RuntimePlanets.make(helper.getLevel().getServer(), recipe);
        helper.assertTrue(level instanceof PlanetLevel, "The planet " + recipe.id().dimension() + " is made");
        return (PlanetLevel) level;
    }

    private static void drop(PlanetLevel level, PlanetRecipe recipe) {
        PlanetWeathers.forTestsRelease(level);
        RuntimePlanets.drop(level.getServer(), recipe.id());
    }

    /** A block to stand on at {@link #Y}, with its chunk loaded; the place just above it is returned. */
    private static BlockPos floor(ServerLevel level, int x, int z, Block block) {
        level.getChunk(x >> 4, z >> 4);
        BlockPos at = new BlockPos(x, Y, z);
        level.setBlockAndUpdate(at, block.defaultBlockState());
        return at.above();
    }

    /** The planet's surface rock, as its recipe lays it. */
    private static Block ownGround(PlanetLevel level) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse(level.recipe().palette().surface()));
    }

    /** Rain falls only inside a cell and only on open ground, and it puts fires out there. */
    @GameTest(template = "floor", batch = "planet_weather", timeoutTicks = 200)
    public static void rainFallsOnlyInsideItsCell(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = planet("rain", 81, new Weather(WeatherKind.RAIN, 0.4, false));
        PlanetLevel level = make(helper, recipe);
        boolean fireTick = server.getGameRules().getBoolean(GameRules.RULE_DOFIRETICK);
        try {
            PlanetWeathers.forTestsHold(level, WeatherKind.RAIN, 20, 20, 50);
            BlockPos open = floor(level, 20, 20, Blocks.STONE), roofed = floor(level, 26, 26, Blocks.STONE), away = floor(level, 130, 130, Blocks.STONE);
            level.setBlockAndUpdate(roofed.above(3), Blocks.STONE.defaultBlockState());
            helper.assertTrue(level.isRaining(), "A wet storm is somewhere on the planet");
            helper.assertTrue(level.isRainingAt(open), "It rains in the cell");
            helper.assertTrue(!level.isRainingAt(roofed), "Not under a roof");
            helper.assertTrue(!level.isRainingAt(away), "Not outside the cell");
            helper.assertTrue(!level.isThundering() && level.getRainLevel(1) == 0, "The world's own rain never reaches the planet");
            helper.assertTrue(PlanetWeathers.shelterFromRain(level, open) && !PlanetWeathers.shelterFromRain(level, away), "Herds in the cell look for cover");
            helper.assertTrue(dev.primordia.neoforge.wild.spawn.SpawnProbe.weather(level, 20, 20) == dev.primordia.core.wild.spawn.Weather.RAIN
                    && dev.primordia.neoforge.wild.spawn.SpawnProbe.weather(level, 130, 130) == dev.primordia.core.wild.spawn.Weather.CLEAR, "The spawner reads the storm by place");

            server.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(true, server);
            helper.assertTrue(!burns(level, open), "A fire in the rain goes out");
            helper.assertTrue(burns(level, away), "One outside the cell burns on");
        } finally {
            server.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(fireTick, server);
            drop(level, recipe);
        }
        helper.succeed();
    }

    /** Whether a young fire at a place lasts forty of its ticks. */
    private static boolean burns(ServerLevel level, BlockPos at) {
        BlockState fire = Blocks.FIRE.defaultBlockState();
        for (int i = 0; i < 40; i++) {
            level.setBlockAndUpdate(at, fire.setValue(FireBlock.AGE, 0));
            level.getBlockState(at).tick(level, at, level.random);
            if (!level.getBlockState(at).is(Blocks.FIRE)) return false;
        }
        level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        return true;
    }

    /** Lightning goes for the tallest thing near; in a claim it is light and noise only. */
    @GameTest(template = "floor", batch = "planet_weather", timeoutTicks = 200)
    public static void thunderStrikesTheTallestAndSparesClaims(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = planet("thunder", 82, new Weather(WeatherKind.THUNDER, 0.4, false));
        PlanetLevel level = make(helper, recipe);
        Claimant owner = Claimant.player(UUID.randomUUID());
        var chunk = Claims.chunk(level.dimension(), new BlockPos(42, Y, 42));
        try {
            PlanetWeathers.forTestsHold(level, WeatherKind.THUNDER, 40, 40, 80);
            Block rock = ownGround(level);
            floor(level, 40, 40, rock);
            for (int y = 0; y < 8; y++) level.setBlockAndUpdate(new BlockPos(42, Y + y, 42), rock.defaultBlockState());
            var wild = PlanetWeathers.forTestsStrike(level, new BlockPos(40, Y, 40));
            helper.assertTrue(wild.at().equals(new BlockPos(42, Y + 8, 42)), "It hits the top of the tower: " + wild.at());
            helper.assertTrue(wild.harmful(), "On the planet's own rock, out in the open, it can burn");
            Claims.claim(server, chunk, owner, 0, null);
            var claimed = PlanetWeathers.forTestsStrike(level, new BlockPos(40, Y, 40));
            helper.assertTrue(claimed.at().equals(wild.at()) && !claimed.harmful(), "In a claim it breaks and burns nothing");

            floor(level, 100, 100, rock);
            for (int y = 0; y < 8; y++) level.setBlockAndUpdate(new BlockPos(102, Y + y, 102), Blocks.OAK_PLANKS.defaultBlockState());
            var made = PlanetWeathers.forTestsStrike(level, new BlockPos(100, Y, 100));
            helper.assertTrue(made.at().equals(new BlockPos(102, Y + 8, 102)) && !made.harmful(), "A plank tower outside any claim draws the strike, but takes no harm: " + made);
        } finally {
            Claims.unclaim(server, chunk, owner);
            drop(level, recipe);
        }
        helper.succeed();
    }

    /** Snow slows a walker off made ground (only on its planet), lays a layer outside claims, and melts only once a colony has warmed the world out of snow. */
    @GameTest(template = "floor", batch = "planet_weather", timeoutTicks = 200)
    public static void snowSlowsLaysAndMelts(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = planet("snow", 83, new Weather(WeatherKind.SNOW, 0.4, false));
        PlanetLevel level = make(helper, recipe);
        ServerPlayer p = TestPlayers.mock(helper);
        Claimant owner = Claimant.player(UUID.randomUUID());
        var chunk = Claims.chunk(level.dimension(), new BlockPos(90, Y, 90));
        try {
            PlanetWeathers.forTestsHold(level, WeatherKind.SNOW, 60, 60, 100);
            Block ground = ownGround(level);
            BlockPos wild = floor(level, 60, 60, ground), made = floor(level, 70, 70, Blocks.STONE_BRICKS), claimed = floor(level, 90, 90, ground);
            double base = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
            p.teleportTo(level, wild.getX() + 0.5, wild.getY(), wild.getZ() + 0.5, 0, 0);
            PlanetWeathers.forTestsSecond(server);
            double slowed = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
            helper.assertTrue(Math.abs(slowed - base * (1 - PlanetWeathers.SNOW_SLOW)) < 1e-6, "On the planet's own ground a tenth slower: " + base + " to " + slowed);
            p.teleportTo(helper.getLevel(), 0.5, 2, 0.5, 0, 0);
            PlanetWeathers.forTestsSecond(server);
            helper.assertTrue(Math.abs(p.getAttributeValue(Attributes.MOVEMENT_SPEED) - base) < 1e-6, "Gone home mid-storm, at full speed again");
            p.teleportTo(level, wild.getX() + 0.5, wild.getY(), wild.getZ() + 0.5, 0, 0);
            PlanetWeathers.forTestsSecond(server);
            p.teleportTo(level, made.getX() + 0.5, made.getY(), made.getZ() + 0.5, 0, 0);
            PlanetWeathers.forTestsSecond(server);
            helper.assertTrue(Math.abs(p.getAttributeValue(Attributes.MOVEMENT_SPEED) - base) < 1e-6, "On made ground at full speed");

            Claims.claim(server, chunk, owner, 0, null);
            PlanetWeathers.forTestsPrecipitation(level, wild);
            PlanetWeathers.forTestsPrecipitation(level, claimed);
            PlanetWeathers.forTestsPrecipitation(level, made);
            helper.assertTrue(level.getBlockState(wild).is(Blocks.SNOW), "A layer lies on open ground");
            helper.assertTrue(level.getBlockState(claimed).isAir(), "None in a claim");
            helper.assertTrue(level.getBlockState(made).isAir(), "None on made blocks");

            PlanetWeathers.forTestsHold(level, WeatherKind.SNOW, 5_000, 5_000, 100); // the storm has moved on; its sun stands at noon
            PlanetWeathers.forTestsPrecipitation(level, wild);
            helper.assertTrue(level.getBlockState(wild).is(Blocks.SNOW), "While it is a snow world, its snow stays");
            PlanetWeathers.forTestsHold(level, WeatherKind.RAIN, 5_000, 5_000, 100); // a colony has warmed it to rain
            PlanetWeathers.forTestsPrecipitation(level, wild);
            helper.assertTrue(level.getBlockState(wild).isAir(), "Warmed out of snow, the layer melts in the sun");
        } finally {
            Claims.unclaim(server, chunk, owner);
            p.teleportTo(helper.getLevel(), 0.5, 2, 0.5, 0, 0);
            drop(level, recipe);
        }
        helper.succeed();
    }

    /** Plants do not grow under falling ash. */
    @GameTest(template = "floor", batch = "planet_weather", timeoutTicks = 200)
    public static void ashStopsPlantsGrowing(GameTestHelper helper) {
        PlanetRecipe recipe = planet("ash", 84, new Weather(WeatherKind.ASH, 0.4, false));
        PlanetLevel level = make(helper, recipe);
        try {
            PlanetWeathers.forTestsHold(level, WeatherKind.ASH, 20, 20, 50);
            BlockPos under = floor(level, 20, 20, Blocks.FARMLAND), clear = floor(level, 130, 130, Blocks.FARMLAND);
            var inAsh = new CropGrowEvent.Pre(level, under, Blocks.WHEAT.defaultBlockState());
            var outside = new CropGrowEvent.Pre(level, clear, Blocks.WHEAT.defaultBlockState());
            NeoForge.EVENT_BUS.post(inAsh);
            NeoForge.EVENT_BUS.post(outside);
            helper.assertTrue(inAsh.getResult() == CropGrowEvent.Pre.Result.DO_NOT_GROW, "Under the ash a crop waits");
            helper.assertTrue(outside.getResult() != CropGrowEvent.Pre.Result.DO_NOT_GROW, "Outside it grows");
            var sapling = new net.neoforged.neoforge.event.level.BlockGrowFeatureEvent(level, level.random, under, null);
            NeoForge.EVENT_BUS.post(sapling);
            helper.assertTrue(sapling.isCanceled(), "No tree grows under it either");
        } finally {
            drop(level, recipe);
        }
        helper.succeed();
    }

    /** In fog a hunter comes twice as near before it is seen; in dust, wild herds lie down. */
    @GameTest(template = "floor", batch = "planet_weather", timeoutTicks = 200)
    public static void fogHidesHuntersAndDustPutsHerdsDown(GameTestHelper helper) {
        PlanetRecipe foggy = planet("fog", 85, new Weather(WeatherKind.FOG, 0.4, false)), dusty = planet("dust", 86, new Weather(WeatherKind.DUST, 0.4, false));
        PlanetLevel fog = make(helper, foggy), dust = make(helper, dusty);
        try {
            PlanetWeathers.forTestsHold(fog, WeatherKind.FOG, 20, 20, 50);
            helper.assertTrue(PlanetWeathers.sight(fog, 20, 20) == PlanetWeathers.FOG_SIGHT && PlanetWeathers.sight(fog, 130, 130) == 1, "Half sight in the fog, all of it outside");
            PlanetWeathers.forTestsHold(dust, WeatherKind.DUST, 20, 20, 50);
            var c = Primordia.CREATURE.get().create(dust);
            c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID()));
            c.setWildMark(new dev.primordia.neoforge.wild.spawn.WildMark(9201, "test", dev.primordia.core.wild.spawn.Niche.Context.LAND, dust.getGameTime(),
                    dev.primordia.core.wild.spawn.Niche.Rhythm.DIURNAL));
            try {
                c.setPos(20.5, Y + 1, 20.5);
                helper.assertTrue(dev.primordia.neoforge.wild.spawn.HerdRhythmGoal.phaseOf(c) == dev.primordia.core.wild.spawn.HerdRhythm.Phase.SLEEP, "In the dust the herd lies down");
                c.setPos(130.5, Y + 1, 130.5);
                helper.assertTrue(dev.primordia.neoforge.wild.spawn.HerdRhythmGoal.phaseOf(c) != dev.primordia.core.wild.spawn.HerdRhythm.Phase.SLEEP, "Outside it, at noon, it is up");
            } finally {
                c.discard();
            }
        } finally {
            drop(fog, foggy);
            drop(dust, dusty);
        }
        helper.succeed();
    }

    /** On a planet with a hazard, a storm makes it bite half again as fast on an uncovered body; any roof stops that. */
    @GameTest(template = "floor", batch = "planet_weather", timeoutTicks = 200)
    public static void aStormSpeedsTheHazardUnlessRoofed(GameTestHelper helper) {
        PlanetRecipe recipe = planet("hazard", 87, new Weather(WeatherKind.RAIN, 0.4, false));
        PlanetLevel level = make(helper, recipe);
        ServerPlayer p = TestPlayers.mock(helper);
        try {
            PlanetWeathers.forTestsHold(level, WeatherKind.RAIN, 20, 20, 50);
            BlockPos open = floor(level, 20, 20, Blocks.STONE), roofed = floor(level, 26, 26, Blocks.STONE);
            level.setBlockAndUpdate(roofed.above(3), Blocks.STONE.defaultBlockState());
            p.teleportTo(level, open.getX() + 0.5, open.getY(), open.getZ() + 0.5, 0, 0);
            helper.assertTrue(PlanetWeathers.hazardPace(p) == PlanetWeathers.STORM_HAZARD, "Out in the storm, half again as fast");
            p.teleportTo(level, roofed.getX() + 0.5, roofed.getY(), roofed.getZ() + 0.5, 0, 0);
            helper.assertTrue(PlanetWeathers.hazardPace(p) == 1, "Under a roof, as usual");
            PlanetWeathers.forTestsRelease(level);
            helper.assertTrue(PlanetWeathers.forTestsWorked(level).equals(recipe.character().weather()), "Untouched, it keeps the weather it was dealt");
            dev.primordia.neoforge.voyage.Climates.forTestsSet(level.getServer(), recipe.id().dimension(), 50, 50, 3);
            dev.primordia.neoforge.voyage.Climates.forTestsWater(level.getServer(), recipe.id().dimension(), 90);
            Weather wet = PlanetWeathers.forTestsWorked(level);
            helper.assertTrue(wet.kind() == WeatherKind.RAIN && wet.share() >= 0.6, "Made wet, it rains there often: " + wet);
            dev.primordia.neoforge.voyage.Climates.forTestsWater(level.getServer(), recipe.id().dimension(), 20);
            helper.assertTrue(PlanetWeathers.forTestsWorked(level).kind() == WeatherKind.FOG, "Made dry, never: fog, as on any dry mild planet");
        } finally {
            dev.primordia.neoforge.voyage.Climates.forTestsForget(level.getServer(), recipe.id().dimension());
            p.teleportTo(helper.getLevel(), 0.5, 2, 0.5, 0, 0);
            drop(level, recipe);
        }
        helper.succeed();
    }
}
