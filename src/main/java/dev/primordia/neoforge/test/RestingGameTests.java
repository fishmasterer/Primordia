package dev.primordia.neoforge.test;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.phone.Resting;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Nobody is hurt in the shared world while they aren't at their phone (docs/shared-world.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class RestingGameTests {
    private RestingGameTests() {}

    private static ServerPlayer player(GameTestHelper helper, double x) {
        ServerPlayer p = TestPlayers.survival(helper);
        TestPlayers.ready(p);
        p.moveTo(helper.absoluteVec(new Vec3(x, 2, 2.5)));
        return p;
    }

    /** Whether a blow gets through. */
    private static boolean hurts(ServerPlayer p, net.minecraft.world.damagesource.DamageSource by) {
        p.invulnerableTime = 0;
        float had = p.getHealth();
        p.hurt(by, 1);
        return p.getHealth() < had;
    }

    @GameTest(template = "floor")
    public static void joiningIsSafeUntilTheFirstStep(GameTestHelper helper) {
        ServerPlayer p = player(helper, 2.5), other = player(helper, 4.5);
        Zombie z = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(5, 2, 5));
        helper.assertTrue(hurts(p, p.damageSources().mobAttack(z)), "A zombie hurts them otherwise");
        Resting.forTestsBegin(p, 1200, false);
        helper.assertFalse(hurts(p, p.damageSources().mobAttack(z)), "Not while they rest");
        z.setTarget(p);
        helper.assertTrue(z.getTarget() == null, "And it doesn't go for them");
        boolean pvp = p.server.isPvpAllowed();
        p.server.setPvpAllowed(true); // off on the test server
        boolean hit = hurts(p, p.damageSources().playerAttack(other));
        p.server.setPvpAllowed(pvp);
        helper.assertTrue(hit, "Another player still can");
        p.moveTo(p.position().add(0, 1, 0));
        Resting.forTestsTick(p);
        helper.assertTrue(Resting.safe(p), "Falling is no step");
        p.moveTo(p.position().add(300, 0, 0));
        Resting.forTestsTick(p);
        helper.assertTrue(Resting.safe(p), "Nor is being put somewhere else");
        p.moveTo(p.position().add(1, 0, 0));
        Resting.forTestsTick(p);
        helper.assertFalse(Resting.safe(p), "A step is");
        helper.assertTrue(hurts(p, p.damageSources().mobAttack(z)), "The zombie hurts them again");
        helper.succeed();
    }

    /** A finger points a whistle beside where the player looks: the server has to look there within the same tick. */
    @GameTest(template = "floor")
    public static void aWhistleGoesWhereTheFingerPoints(GameTestHelper helper) {
        ServerPlayer p = player(helper, 1.5);
        Zombie z = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(6, 2, 2));
        p.setYRot(90); // away from it
        p.setYHeadRot(90);
        p.setXRot(0);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(Primordia.BONE_WHISTLE.get()));
        helper.assertTrue(dev.primordia.neoforge.progress.BoneWhistleItem.aim(p).target() == null, "They look the other way");
        p.connection.handleUseItem(new net.minecraft.network.protocol.game.ServerboundUseItemPacket(net.minecraft.world.InteractionHand.MAIN_HAND, 1, -90, 0));
        helper.assertTrue(dev.primordia.neoforge.progress.BoneWhistleItem.aim(p).target() == z, "The whistle points at the zombie under the finger");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void aPhoneAwayIsSafeButNotForEver(GameTestHelper helper) {
        ServerPlayer p = player(helper, 2.5);
        Resting.forTestsBegin(p, 10, true);
        p.moveTo(p.position().add(1, 0, 0));
        Resting.forTestsTick(p);
        helper.assertTrue(Resting.safe(p), "Being pushed about doesn't end it");
        helper.runAfterDelay(12, () -> {
            helper.assertFalse(Resting.safe(p), "It ends by itself");
            helper.assertTrue(hurts(p, p.damageSources().generic()), "And they can be hurt");
            helper.succeed();
        });
    }
}
