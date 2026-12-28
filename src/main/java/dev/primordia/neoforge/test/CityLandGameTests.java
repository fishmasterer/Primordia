package dev.primordia.neoforge.test;

import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.BigCityWorld;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** How rival cities sit on hills and shores (docs/big-cities.md, "The land round it"). {@link CityLandSampler} looks at many more. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class CityLandGameTests {
    private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private CityLandGameTests() {}

    /** A town between a mountain and two bays, on land the game itself makes: it slopes into both, its gates lead out, and no tree is left hanging. */
    @GameTest(template = "floor", batch = "city_land", timeoutTicks = 2400)
    public static void aTownSitsWellOnAHillside(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerLevel level = ValleySampler.level(server, 8100), wild = ValleySampler.level(server, 8100);
        CityLandSampler.City town = CityLandSampler.city(level, wild, 10).orElseThrow();
        Map<String, List<String>> wrong = town.faults();
        LOG.info("{}: {}", town, String.valueOf(wrong));
        // The land's own ledges and overhangs leave a sheer drop here and there.
        List<String> cliffs = wrong.remove("cliff");
        helper.assertTrue(wrong.isEmpty() && (cliffs == null || CityLandSampler.count(cliffs) < 20), town + ": " + wrong + ", " + cliffs);
        RivalCityWorld.forget(server, town.c().id());
        helper.succeed();
    }

    /**
     * A city with a wall all round had no land graded round it: a hill by a gate stopped it up. One built so gets its slopes when it is
     * next gone over, but not where somebody lives.
     */
    @GameTest(template = "floor", batch = "city_land_mend", timeoutTicks = 2400)
    public static void aHillBeforeAGateIsCutBack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        // Where this world's last run built one, no other would find room.
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3)).offset((int) (level.getGameTime() % 40) * 1000, 0, 61_000);
        var s = RivalCityRules.start(4);
        UUID id = UUID.randomUUID();
        data.put(new RivalCity(id, "Hillgate", UUID.randomUUID(), 0, RivalTrait.MARTIAL, level.dimension().location().toString(), at.getX(), RivalCity.UNPLACED, at.getZ(), 4, 4,
                s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false).on(CityGround.on(CityShape.CROSSROADS, 0)));
        RivalCity c = RivalCityWorld.buildNow(level, id).orElseThrow();
        CityLandSampler.City city = new CityLandSampler.City(level, level, c, data.half(c) + RivalCityLayout.WIDE_BANK + 4);
        helper.assertTrue(city.size() == CitySize.CITY && city.shut().isEmpty(), "It stands and its gates are open: " + city.shut());

        CityGround.Gate gate = c.ground().gates(CitySize.CITY).getFirst();
        int side = gate.outX() == 0 ? 1 : 0; // across the way out
        hill(level, c, gate, side, 0);
        BlockPos chest = spot(c, gate, side, 12, 40).atY(c.y() + 9);
        hill(level, c, gate, side, 40);
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        helper.assertTrue(city.shut().size() == 1, "A hill stops up the great gate: " + city.shut());
        // What grew on a hill cut away from under it, two high, over the city and outside it; and one on its sand.
        List<BlockPos> strays = List.of(new BlockPos(c.x() + 30, c.y() + 30, c.z() + 30), new BlockPos(c.x() - 60, c.y() + 45, c.z() + 5), spot(c, gate, side, 9, -20).atY(c.y() + 25));
        for (BlockPos b : strays) for (int up = 0; up < 2; up++) level.setBlock(b.above(up), Blocks.CACTUS.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        BlockPos grows = spot(c, gate, side, 20, 50).atY(c.y() + 9);
        level.setBlock(grows, Blocks.CACTUS.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        int[] shown = data.shown(id);
        data.setShown(id, 0, shown[1], RivalCityLayout.BIG_PLAN_VERSION - 1);
        // Its plans are drawn beside this thread, on a slow machine for some seconds: a strip that changes nothing waits for them.
        long until = System.nanoTime() + 60_000_000_000L;
        for (int pass = 0; System.nanoTime() < until && data.shown(id)[2] < RivalCityLayout.BIG_PLAN_VERSION; pass++) {
            if (pass % 50 == 49) java.util.concurrent.locks.LockSupport.parkNanos(2_000_000);
            // Ground asked for comes between ticks, and this is all one.
            if (pass % 500 == 0) for (int x = c.x() - city.reach() >> 4; x <= c.x() + city.reach() >> 4; x++) for (int z = c.z() - city.reach() >> 4; z <= c.z() + city.reach() >> 4; z++) level.getChunk(x, z);
            BigCityWorld.forTestsStrip(level, c);
        }
        helper.assertTrue(data.shown(id)[2] == RivalCityLayout.BIG_PLAN_VERSION && data.shown(id)[0] == 0, "It was gone over: " + java.util.Arrays.toString(data.shown(id)));
        helper.assertTrue(city.shut().isEmpty(), "and one can walk out of it again: " + city.shut());
        helper.assertTrue(level.getBlockState(chest).is(Blocks.CHEST) && level.getBlockState(chest.below()).is(Blocks.SAND), "The hill somebody lives on is as it was");
        for (BlockPos b : strays) helper.assertTrue(level.getBlockState(b).isAir() && level.getBlockState(b.above()).isAir(), "No cactus hangs in the air at " + b.subtract(at));
        helper.assertTrue(level.getBlockState(grows).is(Blocks.CACTUS), "One that stands on its sand is left");
        RivalCityWorld.forget(server, id);
        helper.succeed();
    }

    private static BlockPos spot(RivalCity c, CityGround.Gate g, int side, int out, int along) {
        return new BlockPos(c.x() + g.dx() + out * g.outX() + along * side, 0, c.z() + g.dz() + out * g.outZ() + along * (1 - side));
    }

    /** Eight blocks of sand, with sheer sides, from right outside the wall. */
    private static void hill(ServerLevel level, RivalCity c, CityGround.Gate g, int side, int along) {
        for (int out = 1; out <= 24; out++) for (int a = along - 14; a <= along + 14; a++) for (int y = 1; y <= 8; y++) {
            BlockPos at = spot(c, g, side, out, a).atY(c.y() + y);
            if (c.ground().beyond(at.getX() - c.x(), at.getZ() - c.z(), CitySize.CITY) > 0 && level.getBlockState(at).isAir()) level.setBlock(at, Blocks.SAND.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }
}
