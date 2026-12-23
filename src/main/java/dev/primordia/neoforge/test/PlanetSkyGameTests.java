package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetCharacter.Day;
import dev.primordia.core.galaxy.PlanetCharacter.Moon;
import dev.primordia.core.galaxy.PlanetCharacter.Sky;
import dev.primordia.core.galaxy.PlanetCharacter.Spin;
import dev.primordia.core.galaxy.PlanetClock;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.TestPlanets;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.worldgen.PlanetDays;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

/** A planet's own day (docs/planet-sky.md): its light, its sleeping, and the home world's time, which it never moves. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PlanetSkyGameTests {
    private PlanetSkyGameTests() {}

    private static final Moon MOON = new Moon(1, 0xD8D4CC, 12);

    /** A planet with air, the day given, and three moons. */
    private static PlanetRecipe planet(String name, long seed, Day day) {
        PlanetRecipe m = TestPlanets.moon(new PlanetId("gametest-sky-" + name, 0), seed);
        // A generated planet's own kind of world, with air: not the story moon's, whose night never ends.
        PlanetRecipe base = new PlanetRecipe(m.id(), m.name(), m.seed(), "rolled_barren", m.gravity(), List.of(), m.seaLevel(), m.fluid(), m.palette(),
                0x78A7FF, 0xC0D8FF, m.ground(), m.script(), m.life(), m.kind(), m.sites(), Optional.empty(), m.deep());
        PlanetCharacter c = PlanetCharacter.none(base.life()).withDay(day)
                .withSky(new Sky(List.of(MOON, MOON, MOON), PlanetCharacter.Ring.NONE, false, Optional.empty()));
        return base.withCharacter(c);
    }

    private static PlanetLevel make(GameTestHelper helper, PlanetRecipe recipe) {
        ServerLevel level = RuntimePlanets.make(helper.getLevel().getServer(), recipe);
        helper.assertTrue(level instanceof PlanetLevel, "The planet " + recipe.id().dimension() + " is made");
        return (PlanetLevel) level;
    }

    private static void sleep(ServerLevel level) {
        NeoForge.EVENT_BUS.post(new SleepFinishedTimeEvent(level, level.getDayTime() + 24_000, level.getDayTime()));
    }

    /** The sun turns at the planet's own pace, but the day every timer reads is the world's. */
    @GameTest(template = "floor", batch = "planet_sky", timeoutTicks = 200)
    public static void aPlanetKeepsItsOwnDay(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = planet("turning", 71, new Day(48_000, Spin.TURNING));
        PlanetLevel level = make(helper, recipe);
        try {
            helper.assertTrue(level.getDayTime() == server.overworld().getDayTime(), "Timers read the world's day there");
            long own = PlanetClock.dayTime(recipe.character().day(), recipe.seed(), level.getGameTime(), PlanetDays.slept(server, recipe.id().dimension()));
            helper.assertTrue(level.getTimeOfDay(1) == level.dimensionType().timeOfDay(own), "Its sun is where its own day puts it");
            helper.assertTrue(PlanetDays.shownTime(level) == own, "A ship over it shows the same sky");
        } finally {
            RuntimePlanets.drop(server, recipe.id());
        }
        helper.succeed();
    }

    /** A world whose sun stands at night is night, lit by its three moons; one standing at noon is day. */
    @GameTest(template = "floor", batch = "planet_sky", timeoutTicks = 200)
    public static void aLockedWorldStandsWhereItsSunIs(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe night = planet("night", 72, new Day(30_000, Spin.NIGHT)), noon = planet("noon", 73, new Day(30_000, Spin.NOON));
        PlanetLevel dark = make(helper, night), light = make(helper, noon);
        helper.runAfterDelay(3, () -> {
            try {
                helper.assertTrue(dark.isNight() && !dark.isDay(), "Locked at night, it is night");
                helper.assertTrue(dark.getSkyDarken() == PlanetClock.darkest(night.character().sky()) && dark.getSkyDarken() < PlanetClock.HOME_DARKEN,
                        "Three moons light its night: sky darkened by " + dark.getSkyDarken());
                helper.assertTrue(light.isDay(), "Locked at noon, it is day");
            } finally {
                RuntimePlanets.drop(server, night.id());
                RuntimePlanets.drop(server, noon.id());
            }
            helper.succeed();
        });
    }

    /** Everyone on a planet asleep: its night passes, there only. The home world's time doesn't move. */
    @GameTest(template = "floor", batch = "planet_sky", timeoutTicks = 200)
    public static void aNightSleptOnAPlanetPassesThereOnly(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = planet("sleep", 74, new Day(36_000, Spin.TURNING));
        PlanetLevel level = make(helper, recipe);
        String dim = recipe.id().dimension();
        try {
            long home = server.overworld().getDayTime(), was = PlanetDays.slept(server, dim);
            sleep(level);
            long slept = PlanetDays.slept(server, dim);
            helper.assertTrue(slept > was, "The night passed there");
            helper.assertTrue(Math.floorMod(PlanetDays.shownTime(level), PlanetClock.UNITS) < 2, "It is dawn there: " + PlanetDays.shownTime(level));
            helper.assertTrue(server.overworld().getDayTime() == home, "The home world's time is the same: " + home + " then " + server.overworld().getDayTime());
            sleep(level);
            helper.assertTrue(PlanetDays.slept(server, dim) == slept, "At dawn there is no night left to sleep through");
        } finally {
            RuntimePlanets.drop(server, recipe.id());
        }
        helper.succeed();
    }

    /** With someone on the planet awake, or on a world whose sun never sets, nothing is skipped. */
    @GameTest(template = "floor", batch = "planet_sky", timeoutTicks = 200)
    public static void aNightIsSleptThroughOnlyByEveryone(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe turning = planet("awake", 75, new Day(24_000, Spin.TURNING)), locked = planet("locked", 76, new Day(24_000, Spin.NIGHT));
        PlanetLevel level = make(helper, turning), still = make(helper, locked);
        ServerPlayer p = TestPlayers.mock(helper);
        try {
            p.teleportTo(level, 0.5, 200, 0.5, 0, 0);
            helper.assertTrue(p.level() == level, "Someone is on the planet");
            long was = PlanetDays.slept(server, turning.id().dimension());
            sleep(level);
            helper.assertTrue(PlanetDays.slept(server, turning.id().dimension()) == was, "They are awake, so the night goes on");
            sleep(still);
            helper.assertTrue(PlanetDays.slept(server, locked.id().dimension()) == 0, "A sun that never moves can't be slept past");
        } finally {
            p.teleportTo(helper.getLevel(), 0.5, 2, 0.5, 0, 0);
            RuntimePlanets.drop(server, turning.id());
            RuntimePlanets.drop(server, locked.id());
        }
        helper.succeed();
    }

    /** A bed on a planet sets the sleeper's spawn there, and at night lets them sleep. */
    @GameTest(template = "floor", batch = "planet_sky", timeoutTicks = 200)
    public static void aBedOnAPlanetSetsASpawn(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = planet("bed", 77, new Day(24_000, Spin.NIGHT));
        PlanetLevel level = make(helper, recipe);
        ServerPlayer p = TestPlayers.mock(helper);
        try {
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 4, 4);
            BlockPos foot = new BlockPos(4, y, 4), head = foot.relative(Direction.SOUTH);
            for (BlockPos at : List.of(foot, head, foot.above(), head.above(), foot.above(2), head.above(2))) level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(foot.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(head.below(), Blocks.STONE.defaultBlockState());
            BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
            level.setBlockAndUpdate(foot, bed.setValue(BedBlock.PART, BedPart.FOOT));
            level.setBlockAndUpdate(head, bed.setValue(BedBlock.PART, BedPart.HEAD));
            p.teleportTo(level, 4.5, y, 3.5, 0, 0);
            p.setGameMode(net.minecraft.world.level.GameType.CREATIVE); // no monster nearby keeps them up
            var answer = p.startSleepInBed(head);
            helper.assertTrue(p.getRespawnDimension() == level.dimension(), "Their spawn is on the planet");
            helper.assertTrue(answer.right().isPresent(), "At night they sleep: " + answer.left().map(Object::toString).orElse(""));
        } finally {
            p.stopSleeping();
            p.setRespawnPosition(net.minecraft.world.level.Level.OVERWORLD, null, 0, false, false);
            p.teleportTo(helper.getLevel(), 0.5, 2, 0.5, 0, 0);
            RuntimePlanets.drop(server, recipe.id());
        }
        helper.succeed();
    }

    /** A diurnal herd on a planet, as the wild spawner marks one. Not put in the world: only its clock is asked. */
    private static dev.primordia.neoforge.entity.CreatureEntity herd(PlanetLevel level, long id) {
        var c = Primordia.CREATURE.get().create(level);
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()));
        c.setWildMark(new dev.primordia.neoforge.wild.spawn.WildMark(id, "test", dev.primordia.core.wild.spawn.Niche.Context.LAND, level.getGameTime(),
                dev.primordia.core.wild.spawn.Niche.Rhythm.DIURNAL));
        return c;
    }

    private static dev.primordia.core.wild.spawn.Niche nightOnly() {
        return new dev.primordia.core.wild.spawn.Niche("test_night", -1, dev.primordia.core.wild.spawn.Niche.Context.LAND, dev.primordia.core.wild.spawn.Niche.Bucket.COMMON,
                1, 2, 4, java.util.Set.of(dev.primordia.core.wild.spawn.TimeOfDay.NIGHT), java.util.Set.of(), dev.primordia.core.wild.spawn.Niche.Where.ANY,
                dev.primordia.core.wild.spawn.Niche.Rhythm.NOCTURNAL, dev.primordia.core.wild.spawn.Niche.Body.ANY);
    }

    /**
     * Creatures keep the planet's hours, whatever the world's are: under a sun standing at noon a herd is up and a
     * night-only species stays in; under one standing at midnight the herd sleeps and the night species comes out.
     */
    @GameTest(template = "floor", batch = "planet_sky", timeoutTicks = 200)
    public static void creaturesKeepThePlanetsHours(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe noon = planet("herd-noon", 78, new Day(24_000, Spin.NOON)), night = planet("herd-night", 79, new Day(24_000, Spin.NIGHT));
        PlanetLevel day = make(helper, noon), dark = make(helper, night);
        try {
            helper.assertTrue(Math.floorMod(PlanetDays.hours(day), 24_000L) == PlanetClock.NOON, "Its creatures' clock is its own: noon");
            var up = herd(day, 9101);
            var down = herd(dark, 9102);
            try {
                var awake = dev.primordia.neoforge.wild.spawn.HerdRhythmGoal.phaseOf(up);
                helper.assertTrue(awake != dev.primordia.core.wild.spawn.HerdRhythm.Phase.SLEEP, "At its noon the herd is up: " + awake);
                helper.assertTrue(dev.primordia.neoforge.wild.spawn.HerdRhythmGoal.phaseOf(down) == dev.primordia.core.wild.spawn.HerdRhythm.Phase.SLEEP,
                        "At its midnight the herd sleeps");
                var niche = nightOnly();
                var sunlit = new dev.primordia.core.wild.spawn.SpawnConditions(dev.primordia.neoforge.wild.spawn.SpawnProbe.time(day),
                        dev.primordia.core.wild.spawn.Weather.CLEAR, List.of());
                var dim = new dev.primordia.core.wild.spawn.SpawnConditions(dev.primordia.neoforge.wild.spawn.SpawnProbe.time(dark),
                        dev.primordia.core.wild.spawn.Weather.CLEAR, List.of());
                helper.assertTrue(sunlit.time() == dev.primordia.core.wild.spawn.TimeOfDay.DAY && dim.time() == dev.primordia.core.wild.spawn.TimeOfDay.NIGHT,
                        "The spawner reads each planet's hour: " + sunlit.time() + ", " + dim.time());
                var refused = dev.primordia.core.wild.spawn.SpawnRules.check(niche, sunlit).blocked();
                var allowed = dev.primordia.core.wild.spawn.SpawnRules.check(niche, dim).blocked();
                helper.assertTrue(refused != null && refused.startsWith("wrong time") && (allowed == null || !allowed.startsWith("wrong time")),
                        "A night-only species stays in under the standing noon sun and comes out under the standing night");
            } finally {
                up.discard();
                down.discard();
            }
        } finally {
            RuntimePlanets.drop(server, noon.id());
            RuntimePlanets.drop(server, night.id());
        }
        helper.succeed();
    }
}
