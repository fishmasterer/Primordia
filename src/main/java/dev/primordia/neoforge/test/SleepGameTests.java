package dev.primordia.neoforge.test;

import dev.primordia.core.moment.Opening;
import dev.primordia.core.moment.Sleep;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.moment.Openings;
import dev.primordia.neoforge.moment.Sleeps;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.wild.FirstNeighbours;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The long sleep on the server: what it gives, what it keeps safe, and that it always ends with a land body at the Nest. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class SleepGameTests {
    private SleepGameTests() {}

    private static final BlockPos NEST = new BlockPos(3, 1, 3);

    private static ServerPlayer player(GameTestHelper helper, double x, double z) {
        ServerPlayer p = TestPlayers.survival(helper);
        p.moveTo(helper.absoluteVec(new Vec3(x, 1, z)));
        p.getInventory().clearContent();
        p.getInventory().add(new ItemStack(Items.OAK_LOG, 7));
        return p;
    }

    private static ServerPlayer asleep(GameTestHelper helper, Opening.Length length) {
        helper.setBlock(NEST, Primordia.NEST.get());
        ServerPlayer p = player(helper, 4.5, 4.5);
        helper.assertTrue(Sleeps.lay(p, helper.absolutePos(NEST), length), "They lie down");
        return p;
    }

    private static boolean onLand(ServerPlayer p) {
        return Forms.isEvolved(p) && !Stages.isSpawnling(p) && p.getInventory().countItem(Items.OAK_LOG) == 7;
    }

    private static long ticks(double seconds) { return Math.round(seconds * 20); }

    @GameTest(template = "floor", batch = "sleep_short", timeoutTicks = 700)
    public static void theSleepEndsInALandBodyAtTheNest(GameTestHelper helper) {
        ServerPlayer p = asleep(helper, Opening.Length.SHORT);
        helper.assertTrue(!Forms.isEvolved(p) && Openings.taken(p), "Nothing changes until the shell has closed");
        helper.assertFalse(p.hurt(p.damageSources().generic(), 5), "Nothing hurts them");
        helper.runAfterDelay(ticks(Sleep.SHORT.length()) + 10, () -> {
            helper.assertTrue(onLand(p) && !Openings.taken(p), "A creature on land, with all they carried");
            helper.assertTrue(p.position().distanceTo(Vec3.atBottomCenterOf(helper.absolutePos(NEST))) < 1.5, "At the Nest: " + p.position());
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "sleep_push", timeoutTicks = 200)
    public static void pushesBreakTheShell(GameTestHelper helper) {
        ServerPlayer p = asleep(helper, Opening.Length.SHORT);
        Sleeps.push(p);
        helper.assertTrue(Openings.taken(p) && !Forms.isEvolved(p), "A push before there is a shell does nothing");
        long prompt = ticks(Sleep.SHORT.clock(42)) + 3;
        helper.runAfterDelay(prompt, () -> {
            helper.assertTrue(Forms.isEvolved(p) && Openings.taken(p), "Changed, and still inside");
            p.setOnGround(true);
            helper.assertFalse(FirstNeighbours.ready(p), "Nobody comes to say hello before the shell is open");
            Sleeps.push(p);
        });
        // One push, and it is over sooner than if left alone.
        helper.runAfterDelay(prompt + ticks(Sleep.FREE - Sleep.BREAKS) + 5, () -> {
            helper.assertTrue(onLand(p) && !Openings.taken(p), "Out");
            p.setOnGround(true);
            helper.assertTrue(FirstNeighbours.ready(p), "And now they may");
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "sleep_skip", timeoutTicks = 200)
    public static void skippingBreaksItOpen(GameTestHelper helper) {
        ServerPlayer p = asleep(helper, Opening.Length.FULL);
        helper.runAfterDelay(10, () -> {
            Openings.skip(p);
            helper.assertTrue(onLand(p) && Openings.taken(p), "Changed, with the shell still to fall");
            Openings.skip(p);
        });
        helper.runAfterDelay(20 + ticks(Sleep.FREE - Sleep.BREAKS), () -> {
            helper.assertFalse(Openings.taken(p), "Skipping twice doesn't start it again");
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "sleep_leave", timeoutTicks = 100)
    public static void leavingFinishesTheSleep(GameTestHelper helper) {
        ServerPlayer p = asleep(helper, Opening.Length.FULL);
        helper.runAfterDelay(10, () -> {
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(p));
            helper.assertTrue(onLand(p) && !Openings.taken(p), "Whoever leaves comes back hatched");
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "sleep_walk", timeoutTicks = 100)
    public static void walkingOffEndsTheSleep(GameTestHelper helper) {
        ServerPlayer p = asleep(helper, Opening.Length.FULL), other = player(helper, 1.5, 1.5);
        other.gameMode.destroyBlock(helper.absolutePos(NEST));
        helper.assertBlockPresent(Primordia.NEST.get(), NEST);
        p.moveTo(p.position().add(0, 9, 0));
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(!Openings.taken(p) && !Forms.isEvolved(p), "No scene, and nothing changed");
            NestBlock.chooseHatch(other, helper.absolutePos(NEST), false, Opening.Length.OFF);
            helper.assertTrue(onLand(other) && !Openings.taken(other), "With the scene off it is at once");
            helper.succeed();
        });
    }

    /** A friend who picks the land at the same Nest before it closes sleeps under the same shell. */
    @GameTest(template = "floor", batch = "sleep_friends", timeoutTicks = 100)
    public static void aFriendSleepsThereToo(GameTestHelper helper) {
        ServerPlayer p = asleep(helper, Opening.Length.FULL), friend = player(helper, 2.5, 4.5);
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(Sleeps.lay(friend, helper.absolutePos(NEST), Opening.Length.FULL), "The friend lies down");
            Openings.skip(p);
            helper.assertTrue(onLand(p) && !Forms.isEvolved(friend) && Openings.taken(friend), "Each wakes in their own time");
            Openings.skip(friend);
            helper.assertTrue(onLand(friend), "And so do they");
            helper.succeed();
        });
    }

    /** One of the herd's young comes to look, stands still before the hole, and is one of the herd afterwards. */
    @GameTest(template = "floor", batch = "sleep_young", timeoutTicks = 300)
    public static void aYoungOneComesToLook(GameTestHelper helper) {
        var herd = FirstNeighbours.herdAt(helper.getLevel(), helper.absolutePos(NEST), helper.absolutePos(new BlockPos(6, 1, 6)), 1, 1);
        helper.assertTrue(herd.size() == 1, "A herd of one");
        CreatureEntity grown = herd.getFirst();
        grown.setNoAi(true);
        ServerPlayer p = asleep(helper, Opening.Length.SHORT);
        AABB near = new AABB(helper.absolutePos(NEST)).inflate(4);
        helper.runAfterDelay(ticks(Sleep.SHORT.clock(42)) + 4, () -> {
            var young = helper.getLevel().getEntitiesOfClass(CreatureEntity.class, near, CreatureEntity::isBaby);
            helper.assertTrue(young.size() == 1 && young.getFirst().isNoAi(), "One young one, still: " + young);
            young.getFirst().getAttribute(Attributes.JUMP_STRENGTH).setBaseValue(1.1);
            Openings.skip(p);
            helper.runAfterDelay(5, () -> {
                helper.assertTrue(young.getFirst().getAttributeValue(Attributes.JUMP_STRENGTH) < 0.43, "A jumper keeps low while the logo shows");
                helper.assertTrue(young.getFirst().isAlive() && !young.getFirst().isNoAi(), "Then it is its own again");
                young.getFirst().discard();
                grown.discard();
                helper.succeed();
            });
        });
    }

    /** Startled, it jumps to dry ground: from the water it would leap high in front of the player and the logo. */
    @GameTest(template = "floor", batch = "sleep_way_off")
    public static void theYoungOneJumpsToDryGround(GameTestHelper helper) {
        Vec3 from = helper.absoluteVec(new Vec3(3.5, 2, 0.5)), back = helper.absoluteVec(new Vec3(3.5, 2, 1.5)).subtract(from);
        helper.assertTrue(back.distanceTo(Sleeps.wayOff(helper.getLevel(), from, back)) < 0.01, "Straight back over open ground");
        for (int x = 0; x < 7; x++) for (int z = 4; z < 7; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.WATER);
        Vec3 way = Sleeps.wayOff(helper.getLevel(), from, back);
        helper.assertTrue(way != null && way.distanceTo(back) > 0.5, "Aside when there is water behind it: " + way);
        BlockPos under = BlockPos.containing(from.add(way.scale(4.5))).below();
        helper.assertTrue(helper.getLevel().getFluidState(under).isEmpty(), "To dry ground");
        for (int x = 0; x < 7; x++) for (int z = 1; z < 7; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.WATER);
        way = Sleeps.wayOff(helper.getLevel(), from, back);
        helper.assertTrue(way == null || helper.getLevel().getFluidState(BlockPos.containing(from.add(way.scale(3))).below()).isEmpty(), "Never into the water: " + way);
        helper.succeed();
    }
}
