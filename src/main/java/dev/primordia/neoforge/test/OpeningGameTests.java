package dev.primordia.neoforge.test;

import dev.primordia.core.moment.Opening;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.moment.LeftThings;
import dev.primordia.neoforge.moment.Openings;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.tidepool.TidePool;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.item.ItemEntity;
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

    /** Leaves no water behind: tests about a lost pool look for water well into the arenas beside theirs. */
    private static void done(GameTestHelper helper) {
        for (int x = 1; x <= 5; x++) for (int y = 1; y <= 2; y++) for (int z = 1; z <= 5; z++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        helper.succeed();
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
            done(helper);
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
            done(helper);
        });
    }

    @GameTest(template = "floor", batch = "opening_leave", timeoutTicks = 100)
    public static void leavingFinishesIt(GameTestHelper helper) {
        ServerPlayer p = taken(helper, Opening.Length.FULL);
        helper.runAfterDelay(10, () -> {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(p));
            helper.assertTrue(swimming(p) && !Openings.taken(p), "Whoever leaves comes back in the water");
            helper.assertTrue(p.getData(Primordia.LEFT_THINGS).stacks().size() == 1, "And their things are kept");
            done(helper);
        });
    }

    @GameTest(template = "floor", batch = "opening_nest", timeoutTicks = 100)
    public static void theNestHoldsUntilItEnds(GameTestHelper helper) {
        ServerPlayer p = taken(helper, Opening.Length.FULL);
        ServerPlayer other = player(helper, 3, 0.5);
        BlockPos nest = helper.absolutePos(NEST);
        other.gameMode.destroyBlock(nest);
        helper.assertBlockPresent(Primordia.NEST.get(), NEST);
        done(helper);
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
        done(helper);
    }

    /** A friend who picks the sea at the same Nest goes along; one who only stands there, or may not use it, doesn't. */
    @GameTest(template = "floor", batch = "opening_friends", timeoutTicks = 400)
    public static void aFriendWhoChoosesItGoesToo(GameTestHelper helper) {
        ServerPlayer p = taken(helper, Opening.Length.FULL);
        BlockPos nest = helper.absolutePos(NEST);
        ServerPlayer friend = player(helper, 0.5, 1.2), waiting = player(helper, 0.8, 1), stranger = player(helper, 1.2, 0.5);
        ((NestBlockEntity) helper.getLevel().getBlockEntity(nest)).claim(p);
        for (ServerPlayer o : java.util.List.of(friend, waiting)) {
            Teams.offer(p, o);
            Teams.offer(o, p);
        }
        helper.assertTrue(Teams.allied(p, friend) && !Teams.allied(p, stranger), "Teamed");
        for (ServerPlayer o : java.util.List.of(friend, waiting, stranger)) o.setNoGravity(true);
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(Openings.bring(friend, nest, Opening.Length.FULL), "The friend chooses it");
            NestBlock.chooseHatch(stranger, nest, true, Opening.Length.OFF);
        });
        helper.runAfterDelay((long) (Opening.FULL.clock(Opening.LIFT) * 20) + 5, () -> {
            helper.assertTrue(Openings.taken(friend) || Stages.isSpawnling(friend), "The friend went");
            for (ServerPlayer o : java.util.List.of(waiting, stranger)) helper.assertTrue(!Forms.isEvolved(o) && !Openings.taken(o), "Nobody else did");
            Openings.skip(p);
            Openings.skip(friend);
            helper.assertTrue(swimming(p) && swimming(friend) && TidePool.data(p).pool().equals(TidePool.data(friend).pool()), "Into the same pool");
            done(helper);
        });
    }

    /** A client that doesn't hold the player still can't make a shield of the scene. */
    @GameTest(template = "floor", batch = "opening_walk", timeoutTicks = 100)
    public static void walkingOffEndsIt(GameTestHelper helper) {
        ServerPlayer p = taken(helper, Opening.Length.FULL);
        p.moveTo(p.position().add(0, 9, 0));
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(!Openings.taken(p) && !Forms.isEvolved(p), "No scene, and nothing changed");
            helper.assertTrue(p.getInventory().countItem(Items.OAK_LOG) == 7 && p.getData(Primordia.LEFT_THINGS).stacks().isEmpty(), "With their things");
            done(helper);
        });
    }

    /** With the ship off the start is the same, and so is what waits. */
    @GameTest(template = "floor", batch = "opening_off", timeoutTicks = 100)
    public static void withoutTheShipTheirThingsWaitToo(GameTestHelper helper) {
        ServerPlayer p = taken(helper, Opening.Length.FULL);
        p.moveTo(p.position().add(0, 9, 0));
        helper.runAfterDelay(3, () -> {
            p.moveTo(helper.absoluteVec(new Vec3(0.5, 2, 0.5)));
            p.inventoryMenu.getCraftSlots().setItem(0, new ItemStack(Items.APPLE, 3));
            NestBlock.chooseHatch(p, helper.absolutePos(NEST), true, Opening.Length.OFF);
            helper.assertTrue(swimming(p) && !Openings.taken(p), "At once");
            helper.assertTrue(p.getData(Primordia.LEFT_THINGS).stacks().size() == 2 && p.getInventory().countItem(Items.OAK_LOG) == 0, "Logs and the apples in the crafting grid");
            done(helper);
        });
    }

    /** A full bag takes some of a stack and the rest lands beside the player; and one thing that can't be read loses only itself. */
    @GameTest(template = "floor", batch = "opening_bag", timeoutTicks = 100)
    public static void nothingThatWaitsIsLost(GameTestHelper helper) {
        ServerPlayer p = player(helper, 3, 3);
        p.getInventory().clearContent();
        for (int i = 0; i < 36; i++) p.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
        p.getInventory().setItem(5, new ItemStack(Items.COBBLESTONE, 40));
        p.getInventory().offhand.set(0, new ItemStack(Items.DIRT, 64));
        p.setData(Primordia.LEFT_THINGS, new LeftThings(java.util.List.of(new ItemStack(Items.COBBLESTONE, 64))));
        LeftThings.giveBack(p, helper.absolutePos(NEST));
        int dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(4), i -> i.getItem().is(Items.COBBLESTONE)).stream().mapToInt(i -> i.getItem().getCount()).sum();
        helper.assertTrue(p.getInventory().countItem(Items.COBBLESTONE) + dropped == 104, "All of it: " + dropped + " dropped");

        var ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        CompoundTag saved = (CompoundTag) LeftThings.CODEC.encodeStart(ops, new LeftThings(java.util.List.of(new ItemStack(Items.APPLE), new ItemStack(Items.BREAD)))).getOrThrow();
        saved.getList("stacks", Tag.TAG_COMPOUND).getCompound(0).putString("id", "gone:thing");
        var read = LeftThings.CODEC.parse(ops, saved).getOrThrow().stacks();
        helper.assertTrue(read.size() == 1 && read.getFirst().is(Items.BREAD), "The bread is still there: " + read);
        done(helper);
    }
}
