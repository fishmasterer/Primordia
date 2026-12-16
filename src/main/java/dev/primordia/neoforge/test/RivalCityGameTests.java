package dev.primordia.neoforge.test;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.claim.ClaimExempt;
import dev.primordia.neoforge.claim.Claims;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Rival cities in the world: laid when their ground loads and fits, on land nobody may change. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class RivalCityGameTests {
    private RivalCityGameTests() {}

    /** A level 1 city record off the test grid (other tests leave blocks behind), its ground loaded and nobody's claims near. */
    private static RivalCity city(GameTestHelper helper, int offsetX) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(3, 0, 3)).offset(offsetX, 0, 0);
        int max = RivalCityLayout.maxFootprint();
        for (int x = (c.getX() - max - 16) >> 4; x <= (c.getX() + max + 16) >> 4; x++)
            for (int z = (c.getZ() - max - 16) >> 4; z <= (c.getZ() + max + 16) >> 4; z++) {
                level.getChunk(x, z);
                var ref = new dev.primordia.core.claim.ChunkRef(level.dimension().location().toString(), x, z);
                Claims.map(level.getServer()).ownerAt(ref).ifPresent(o -> Claims.unclaim(level.getServer(), ref, o));
            }
        var s = RivalCityRules.start(1);
        RivalCity city = new RivalCity(UUID.randomUUID(), "Testholm", UUID.randomUUID(), 0, RivalTrait.BUILDER,
                level.dimension().location().toString(), c.getX(), RivalCity.UNPLACED, c.getZ(), 1, 1, s.citizens(), s.buildings(), s.stock(),
                0, 0, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false);
        RivalCityData.get(level.getServer()).put(city);
        return city;
    }

    private static int top(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
    }

    @GameTest(template = "floor", batch = "rival_city_lay")
    public static void aRivalCityIsLaidWhenItsGroundLoads(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCity c = city(helper, 3000);
        RivalCity far = c.at(c.x() + 400_000, RivalCity.UNPLACED, c.z());
        helper.assertTrue(RivalCityWorld.lay(level, far) == null, "Nothing is laid while its ground isn't loaded");

        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.GOOD, "Laid on dry, flat ground");
        RivalCity laid = RivalCityData.get(server).get(c.id()).orElseThrow();
        helper.assertTrue(laid.placed(), "The record knows its height");
        BlockPos hall = new BlockPos(laid.x(), laid.y() + 1, laid.z());
        helper.assertTrue(level.getBlockState(hall).is(RivalCityWorld.RIVAL_HALL.get()) && level.getBlockState(hall.above()).is(Blocks.BELL),
                "The Rival Hall and its bell stand on the plaza");
        helper.assertTrue(level.getBlockState(hall.below()).is(Blocks.DIRT_PATH), "A village's plaza is a path");
        helper.assertTrue(RivalCityWorld.RIVAL_HALL.get() instanceof ClaimExempt, "Anyone may use the Hall");

        Claimant me = RivalCityWorld.claimant(c.id());
        int max = RivalCityLayout.maxFootprint();
        helper.assertTrue(Claims.ownerAt(server, level.dimension(), hall).filter(me::equals).isPresent()
                        && Claims.ownerAt(server, level.dimension(), hall.offset(max, 0, -max)).filter(me::equals).isPresent(),
                "The city claims all the ground it can grow into");
        var p = helper.makeMockServerPlayerInLevel();
        helper.assertTrue(!Claims.may(p, level.dimension(), hall.offset(6, 0, 6), ClaimAction.BREAK)
                && !Claims.may(p, level.dimension(), hall.offset(6, 0, 6), ClaimAction.PLACE)
                && !Claims.may(p, level.dimension(), hall.offset(6, 0, 6), ClaimAction.OPEN_CONTAINERS), "Nobody may change a rival city");

        RivalCityWorld.grow(level, laid);
        helper.assertTrue(RivalCityData.get(server).shown(c.id())[0] == RivalCityLayout.PER_PASS, "Two buildings a pass");
        RivalCityWorld.grow(level, laid);
        helper.assertTrue(RivalCityData.get(server).shown(c.id())[0] == laid.buildings().size(), "Then the rest");
        var plot = RivalCityLayout.plotFor(0).orElseThrow();
        BlockPos origin = dev.primordia.neoforge.civ.TownBuildings.origin(new BlockPos(laid.x(), laid.y(), laid.z()), plot, laid.y());
        helper.assertTrue(level.getBlockState(origin).is(Blocks.COBBLESTONE), "Its first house stands on the first plot");
        helper.assertTrue(RivalCityData.get(server).shown(c.id())[1] == RivalCityLayout.Wall.NONE.ordinal(), "A village has no wall");

        RivalCityWorld.forget(server, c.id());
        helper.assertTrue(Claims.ownerAt(server, level.dimension(), hall).isEmpty(), "Cleaned up");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "rival_city_refuse")
    public static void aRivalCityRefusesWetClaimedOrBuiltGround(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCity c = city(helper, -3000);
        BlockPos centre = new BlockPos(c.x(), top(level, c.x(), c.z()), c.z());
        var was = level.getBlockState(centre);

        level.setBlockAndUpdate(centre.above(), Blocks.WATER.defaultBlockState());
        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.WET, "Water on the plaza: refused");
        level.setBlockAndUpdate(centre.above(), Blocks.AIR.defaultBlockState());

        var ref = Claims.chunk(level.dimension(), centre.offset(24, 0, 0));
        Claimant someone = new Claimant(Claimant.SETTLEMENT, UUID.randomUUID());
        Claims.claim(server, ref, someone, 0, null);
        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.CLAIMED, "A claim on its ground: refused");
        Claims.unclaim(server, ref, someone);

        BlockPos chest = centre.offset(10, 1, 10);
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.BUILT, "Someone's chest on its ground: refused");
        level.setBlockAndUpdate(chest, Blocks.AIR.defaultBlockState());

        helper.assertTrue(!RivalCityData.get(server).get(c.id()).orElseThrow().placed(), "Nothing was laid");
        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.GOOD, "Once the ground is clear, it is laid");
        RivalCityWorld.forget(server, c.id());
        level.setBlockAndUpdate(centre, was);
        helper.succeed();
    }
}
