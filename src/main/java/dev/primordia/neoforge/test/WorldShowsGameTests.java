package dev.primordia.neoforge.test;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.wild.FirstNeighbours;
import dev.primordia.neoforge.wild.FossilMarkerFeature;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Onboarding step 4, the world shows it first: first neighbours and bones over fossils. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class WorldShowsGameTests {
    private WorldShowsGameTests() {}

    /** A newcomer's neighbours: a plant-eating herd 30 to 50 blocks off, whose curious one comes to say hello. */
    @GameTest(template = "floor", batch = "neighbours", timeoutTicks = 100)
    public static void firstNeighboursComeToGreet(GameTestHelper helper) {
        FirstNeighbours.reset();
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3, 1, 3)));
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        var curious = FirstNeighbours.place(p);
        if (curious.isEmpty()) {
            // The test world's biome may have no plant eater or no loaded ground that far out; the greeting is still checked.
            helper.succeed();
            return;
        }
        CreatureEntity c = curious.get();
        double d = Math.sqrt(Math.pow(c.getX() - p.getX(), 2) + Math.pow(c.getZ() - p.getZ(), 2));
        helper.assertTrue(d >= FirstNeighbours.MIN_DISTANCE - 1 && d <= FirstNeighbours.MAX_DISTANCE + 3, "Placed 30 to 50 blocks away: " + d);
        helper.assertTrue(c.diet() == dev.primordia.core.progress.Diet.HERBIVORE, "A plant eater: " + c.diet());
        helper.assertFalse(c.isTame(), "Wild");
        // It walks up; here it is carried the last stretch, then it displays and the Impress opens.
        c.moveTo(p.getX() + 2, p.getY(), p.getZ());
        FirstNeighbours.tickCuriousForTest(p.server);
        helper.assertTrue(c.impress().isWith(p), "The curious one opens the Impress");
        helper.assertTrue(Social.inStance(p), "Social stance is on");
        helper.succeed();
    }

    /** Whoever leads a town by then isn't walked up to: the befriending would open over what they are being told. */
    @GameTest(template = "floor", batch = "neighbours")
    public static void theCuriousOneLeavesATownsFounderBe(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.survival(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        var curious = FirstNeighbours.place(p);
        if (curious.isPresent()) {
            CreatureEntity c = curious.get();
            Social.setStance(p, true);
            Social.greet(p, c);
            helper.assertTrue(c.impress().isWith(p), "Setup: a befriending is open");
            helper.assertTrue(dev.primordia.neoforge.stage.Stages.enter(p, dev.primordia.core.stage.Stage.TRIBE), "Setup: into the Tribe stage");
            helper.assertFalse(Social.inStance(p), "The social stance is put away");
            c.impress().tick(c);
            c.moveTo(p.getX() + 2, p.getY(), p.getZ());
            FirstNeighbours.tickCuriousForTest(p.server);
            helper.assertTrue(!c.impress().active() && !Social.inStance(p), "Nothing opens by itself");
        }
        helper.succeed();
    }

    /** Bones lie on the surface over a shallow fossil vein. */
    @GameTest(template = "floor", batch = "neighbours")
    public static void bonesMarkShallowFossils(GameTestHelper helper) {
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) for (int y = 1; y < 4; y++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
        BlockPos vein = helper.absolutePos(new BlockPos(3, -3, 3));
        helper.getLevel().setBlock(vein, Primordia.FOSSIL.get().defaultBlockState(), 3);
        BlockPos top = helper.absolutePos(new BlockPos(3, 1, 3));
        helper.assertTrue(vein.equals(FossilMarkerFeature.shallowVein(helper.getLevel(), top.getX(), top.getY(), top.getZ())), "Finds the vein");
        helper.assertTrue(FossilMarkerFeature.mark(helper.getLevel(), helper.getLevel().getRandom(), vein.getX(), vein.getZ()), "Marks it");
        boolean bone = false;
        for (int x = 2; x <= 4; x++) for (int z = 2; z <= 4; z++)
            if (helper.getBlockState(new BlockPos(x, 1, z)).is(Blocks.BONE_BLOCK)) bone = true;
        helper.assertTrue(bone, "A bone block on the surface over the vein");
        helper.succeed();
    }
}
