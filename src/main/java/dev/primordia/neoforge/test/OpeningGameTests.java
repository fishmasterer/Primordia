package dev.primordia.neoforge.test;

import dev.primordia.core.moment.Opening;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.moment.LeftThings;
import dev.primordia.neoforge.moment.Openings;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.tidepool.TidePool;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The ship's opening on the server: what it takes, what it keeps safe, and that it always ends with a Spawnling in the water. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class OpeningGameTests {
    private OpeningGameTests() {}

    private static final BlockPos NEST = new BlockPos(0, 1, 0);

    private static ServerPlayer player(GameTestHelper helper, double x, double z) {
        ServerPlayer p = TestPlayers.survival(helper);
        p.moveTo(helper.absoluteVec(new Vec3(x, 2, z)));
        return p;
    }

    private static ServerPlayer taken(GameTestHelper helper, Opening.Length length) { return taken(helper, length, 0); }

    /** A pool with a Nest at its corner, {@code up} blocks over the arena's floor, and a player the ship has just come for. */
    private static ServerPlayer taken(GameTestHelper helper, Opening.Length length, int up) {
        for (int x = 0; x < 7; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 7; z++) helper.setBlock(new BlockPos(x, y + up, z), Blocks.AIR);
        for (int x = 1; x <= 5; x++) for (int y = 1; y <= 2; y++) for (int z = 1; z <= 5; z++) helper.setBlock(new BlockPos(x, y + up, z), Blocks.WATER);
        helper.setBlock(NEST.above(up), Primordia.NEST.get());
        ServerPlayer p = player(helper, 0.5, 0.5);
        p.moveTo(p.position().add(0, up, 0));
        p.getInventory().clearContent();
        p.getInventory().add(new ItemStack(Items.OAK_LOG, 7));
        p.getInventory().add(new ItemStack(Primordia.JOURNAL_ITEM.get()));
        helper.assertTrue(Openings.bring(p, helper.absolutePos(NEST.above(up)), length), "The ship comes");
        return p;
    }

    private static boolean swimming(ServerPlayer p) {
        return Stages.isSpawnling(p) && p.serverLevel().getFluidState(p.blockPosition()).is(FluidTags.WATER);
    }

    @GameTest(template = "floor", batch = "opening_short", timeoutTicks = 600)
    public static void theShipLeavesASpawnlingInThePool(GameTestHelper helper) {
        ServerPlayer p = taken(helper, Opening.Length.SHORT);
        helper.assertTrue(!Forms.isEvolved(p) && p.getInventory().countItem(Items.OAK_LOG) == 7, "Nothing changes until the screen is dark");
        helper.assertFalse(p.hurt(p.damageSources().generic(), 5), "Nothing hurts them");
        helper.runAfterDelay((long) (Math.max(Opening.ENCLOSED.length(), Opening.SHORT.length()) * 20) + 10, () -> {
            helper.assertTrue(swimming(p), "A Spawnling in the water at " + p.blockPosition());
            helper.assertFalse(Openings.taken(p), "The scene is over");
            helper.assertTrue(p.getInventory().countItem(Items.OAK_LOG) == 0, "Their things stayed");
            helper.assertTrue(p.getInventory().countItem(Primordia.JOURNAL_ITEM.get()) == 1, "The journal came along");
            LeftThings.giveBack(p, helper.absolutePos(NEST));
            helper.assertTrue(p.getInventory().countItem(Items.OAK_LOG) == 7, "The Nest gives them back");
            LeftThings.giveBack(p, helper.absolutePos(NEST));
            helper.assertTrue(p.getInventory().countItem(Items.OAK_LOG) == 7, "Once");
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "opening_skip", timeoutTicks = 300)
    public static void skippingLandsAtOnce(GameTestHelper helper) {
        ServerPlayer p = taken(helper, Opening.Length.FULL);
        helper.runAfterDelay(10, () -> {
            Openings.skip(p);
            helper.assertTrue(swimming(p) && Openings.taken(p), "In the water, with the splash still to see");
            Openings.skip(p);
        });
        helper.runAfterDelay(20 + (long) ((Opening.FREE - Opening.SPLASH) * 20), () -> {
            helper.assertFalse(Openings.taken(p), "Skipping twice doesn't start it again");
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "opening_leave", timeoutTicks = 100)
    public static void leavingFinishesIt(GameTestHelper helper) {
        ServerPlayer p = taken(helper, Opening.Length.FULL);
        helper.runAfterDelay(10, () -> {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(p));
            helper.assertTrue(swimming(p) && !Openings.taken(p), "Whoever leaves comes back in the water");
            helper.assertTrue(p.getData(Primordia.LEFT_THINGS).stacks().size() == 1, "And their things are kept");
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "opening_nest", timeoutTicks = 100)
    public static void theNestHoldsUntilItEnds(GameTestHelper helper) {
        ServerPlayer p = taken(helper, Opening.Length.FULL);
        ServerPlayer other = player(helper, 3, 0.5);
        BlockPos nest = helper.absolutePos(NEST);
        other.gameMode.destroyBlock(nest);
        helper.assertBlockPresent(Primordia.NEST.get(), NEST);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "opening_dry", timeoutTicks = 100)
    public static void ifTheWaterGoesTheyHatchOnLand(GameTestHelper helper) {
        // High up: at floor level the pool search finds the pools other tests built.
        int up = TidePoolRules.SEA_START_RANGE;
        ServerPlayer p = taken(helper, Opening.Length.FULL, up);
        for (int x = 1; x <= 5; x++) for (int y = 1; y <= 2; y++) for (int z = 1; z <= 5; z++) helper.setBlock(new BlockPos(x, y + up, z), Blocks.AIR);
        Openings.skip(p);
        helper.assertTrue(Forms.isEvolved(p) && !Stages.isSpawnling(p) && !Openings.taken(p), "On land instead");
        helper.assertTrue(p.getInventory().countItem(Items.OAK_LOG) == 7, "With their things");
        helper.succeed();
    }

    /** A friend in the light goes along; one who stands off, or already has a body, doesn't. */
    @GameTest(template = "floor", batch = "opening_friends", timeoutTicks = 400)
    public static void aFriendInTheLightGoesToo(GameTestHelper helper) {
        ServerPlayer p = taken(helper, Opening.Length.FULL);
        BlockPos nest = helper.absolutePos(NEST);
        ServerPlayer friend = player(helper, 0.5, 1.2), stranger = player(helper, 1.2, 0.5);
        ((NestBlockEntity) helper.getLevel().getBlockEntity(nest)).claim(p);
        Teams.offer(p, friend);
        Teams.offer(friend, p);
        helper.assertTrue(Teams.allied(p, friend) && !Teams.allied(p, stranger), "Teamed");
        for (ServerPlayer o : java.util.List.of(friend, stranger)) o.setNoGravity(true);
        // Just after the light comes on, whichever cut plays: this arena may have a roof.
        helper.runAfterDelay((long) (Opening.FULL.clock(Opening.LIFT) * 20) + 5, () -> {
            helper.assertTrue(Openings.taken(friend) || Stages.isSpawnling(friend), "The friend went");
            helper.assertTrue(!Forms.isEvolved(stranger) && !Openings.taken(stranger), "The stranger didn't");
            Openings.skip(p);
            Openings.skip(friend);
            helper.assertTrue(swimming(p) && swimming(friend) && TidePool.data(p).pool().equals(TidePool.data(friend).pool()), "Into the same pool");
            helper.succeed();
        });
    }
}
