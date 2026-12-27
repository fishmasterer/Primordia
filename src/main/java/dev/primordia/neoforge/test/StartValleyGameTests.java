package dev.primordia.neoforge.test;

import dev.primordia.core.start.StartGround;
import dev.primordia.core.start.StartValley.Found;
import dev.primordia.core.start.StartValley.Spot;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.start.StartWorld;
import dev.primordia.neoforge.wild.FirstNeighbours;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

/**
 * In-game checks for the valley a new world begins in (docs/start-valley.md). The test world has none, so each lays a
 * made-up one round its floor and takes it away again. Finding one in real land is {@code StartValleyTests}' and
 * {@link ValleySampler}'s work.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class StartValleyGameTests {
    private StartValleyGameTests() {}

    private static Found valley(GameTestHelper helper) {
        return valley(helper, 3, 1, 3);
    }

    private static Found valley(GameTestHelper helper, int x, int y, int z) {
        BlockPos o = helper.absolutePos(new BlockPos(x, y, z));
        Spot start = new Spot(o.getX(), o.getY(), o.getZ());
        return new Found(start, 90, new Spot(o.getX() - 70, o.getY() - 20, o.getZ()), new Spot(o.getX() - 40, o.getY() - 10, o.getZ()),
                new Spot(o.getX() - 60, o.getY() - 10, o.getZ()), new Spot(o.getX() - 100, o.getY() - 5, o.getZ() + 20),
                List.of(start, new Spot(o.getX() - 40, o.getY() - 10, o.getZ())), 0.8);
    }

    /** Two newcomers stand on the ledge side by side, both looking out over the water. */
    @GameTest(template = "floor", batch = "start_valley_stand")
    public static void newcomersFaceTheValley(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Found f = valley(helper, 0, 0, 40); // out from under the test floor's roof
        ServerPlayer one = TestPlayers.mock(helper), two = TestPlayers.mock(helper);
        StartWorld.stand(one, level, f);
        StartWorld.stand(two, level, f);
        Vec3 ledge = new Vec3(f.start().x() + 0.5, f.start().y(), f.start().z() + 0.5);
        helper.assertTrue(one.position().distanceTo(ledge) < 0.1, "The first stands on the ledge itself: " + one.position());
        helper.assertTrue(one.distanceTo(two) > 1 && one.distanceTo(two) < 4, "The second stands beside them, " + one.distanceTo(two) + " away");
        helper.assertTrue(one.getYRot() == f.yaw() && two.getYRot() == f.yaw(), "Both face the way the valley does");
        helper.succeed();
    }

    /** The valley is kept with the world, and asked about the same after a restart. */
    @GameTest(template = "floor", batch = "start_valley_kept")
    public static void theValleyIsKept(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        long day = level.getDayTime();
        Found f = valley(helper);
        try {
            helper.assertTrue(StartWorld.valley(level).isEmpty(), "The test world has no valley of its own");
            StartWorld.forTests(level, Optional.of(f));
            helper.assertTrue(WorldStoreGameTests.reload(level.getServer(), StartWorld.Data.KIND).get().valley().equals(Optional.of(f)), "It reads back as it was");
            int x = f.start().x(), z = f.start().z();
            level.setDayTime(StartGround.BEGINS);
            helper.assertTrue(StartWorld.safe(level, x + 10, z), "Nothing hunts by the ledge before the first dawn");
            helper.assertFalse(StartWorld.safe(level, x + 200, z), "Far off it may");
            level.setDayTime(StartGround.DUSK_OVER);
            helper.assertFalse(StartWorld.safe(level, x + 10, z), "And anywhere once the first dusk is over");
            helper.assertTrue(StartWorld.treeless(level, new BlockPos(x, f.start().y(), z)), "No tree is made on the ledge");
            helper.assertTrue(StartWorld.keepsOff(level, x + 30, z, 18), "No find is dealt where it would forbid a Nest");
            helper.assertFalse(StartWorld.keepsOff(level, x + 300, z, 18), "Further off there may be one");
        } finally {
            level.setDayTime(day);
            StartWorld.forTests(level, Optional.empty());
        }
        helper.succeed();
    }

    /** The first herd is one species of plant-eaters, there for good. */
    @GameTest(template = "floor", batch = "start_valley_herd")
    public static void theFirstHerdEatsPlants(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(4, 1, 4)).offset(0, 0, 40); // out from under the test floor's roof
        List<CreatureEntity> herd = FirstNeighbours.herdAt(helper.getLevel(), at, at, 6, 2);
        helper.assertTrue(herd.size() >= 3, "A herd of " + herd.size());
        for (CreatureEntity c : herd) {
            helper.assertFalse(c.diet().eatsMeat(), "It eats plants");
            helper.assertTrue(c.isPersistenceRequired(), "It stays");
            c.discard();
        }
        helper.succeed();
    }
}
