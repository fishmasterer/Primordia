package dev.primordia.neoforge.test;

import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.dwell.LowGear;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.LowTribes;
import dev.primordia.neoforge.tribe.MeetingStones;
import dev.primordia.neoforge.tribe.RivalCamps;
import dev.primordia.neoforge.tribe.RivalSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The Meeting Stones of the tribes below, and what they sell (docs/low-tribes.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class MeetingStonesGameTests {
    private MeetingStonesGameTests() {}

    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE, WIDE = 20;

    private static void fill(ServerLevel level, BlockPos at, int from, int to, Block b) {
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-WIDE, from, -WIDE), at.offset(WIDE, to, WIDE))) level.setBlock(p, b.defaultBlockState(), QUIET);
    }

    /** No other test's camp, tribe or blocks overhead near {@code at}: a ring keeps clear of all of them. */
    private static void alone(GameTestHelper helper, BlockPos at) {
        ServerLevel level = helper.getLevel();
        fill(level, at, 9, 60, Blocks.AIR);
        TribeGameTests.freeLand(helper);
        for (RivalTribe o : java.util.List.copyOf(dev.primordia.neoforge.tribe.RivalSavedData.get(level.getServer()).all()))
            if (Math.abs(o.camp().x() - at.getX()) <= 256 && Math.abs(o.camp().z() - at.getZ()) <= 256) dev.primordia.neoforge.tribe.Rivals.forget(level.getServer(), o.tribe());
    }

    /** By day one of the tribe stands in the pool and trades; by night, or after a blow, nobody does. */
    @GameTest(template = "floor", batch = "meeting_stones", timeoutTicks = 300)
    public static void aTribeOfTheSeaTradesAtItsStones(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(3, 40, 3));
        fill(level, at, -4, -1, Blocks.STONE);
        fill(level, at, 0, 8, Blocks.AIR);
        alone(helper, at);
        RivalTribe r = LowTribes.forTestsTribe(level, Dwelling.WATER, at, 5);
        long time = level.getDayTime();
        level.setDayTime(time - time % 24000 + 6000);
        BlockPos stone = MeetingStones.forTestsBuild(level, r, at.getX(), at.getZ()).orElseThrow(() -> new IllegalStateException("No room for the ring"));
        helper.assertTrue(level.getBlockState(stone).is(Primordia.MEETING_STONE.get()), "The stone stands in the middle");
        ServerPlayer p = TestPlayers.mock(helper);
        p.moveTo(stone.getX() + 0.5, stone.getY(), stone.getZ() + 6.5);
        MeetingStones.forTestsTick(level.getServer());
        CreatureEntity who = MeetingStones.forTestsEnvoy(level.getServer(), r.id()).orElseThrow(() -> new IllegalStateException("Nobody came"));
        helper.runAfterDelay(100, () -> {
            MeetingStones.forTestsTick(level.getServer());
            helper.assertTrue(who.isAlive() && who.position().distanceTo(stone.getCenter()) <= 6.5, "It keeps to its pool: " + who.position().subtract(stone.getCenter()));
            helper.assertTrue(level.getFluidState(stone.offset(0, -1, 2)).is(FluidTags.WATER) && level.getFluidState(stone.offset(0, -1, 6)).isEmpty(), "The pool holds its water");
            use(level, p, stone);
            helper.assertTrue(p.containerMenu instanceof MerchantMenu, "The stone opens the trades");
            MerchantOffers offers = ((MerchantMenu) p.containerMenu).getOffers();
            helper.assertTrue(offers.size() == 5 && offers.stream().anyMatch(o -> o.getResult().is(LowGear.AIR_SAC.get())), "An Air Sac is among them");
            offers.getFirst().increaseUses();
            p.closeContainer();
            helper.assertTrue(MeetingStones.forTestsOffers(level.getServer(), r).getFirst().getUses() == 1, "What was swapped is gone for the day");
            level.setDayTime(level.getDayTime() + 12000);
            use(level, p, stone);
            helper.assertTrue(WorldClock.isNight(level.getServer()) && !(p.containerMenu instanceof MerchantMenu), "Nobody trades by night");
            MeetingStones.forTestsTick(level.getServer());
            helper.assertTrue(MeetingStones.forTestsEnvoy(level.getServer(), r.id()).isEmpty() && who.isRemoved(), "It goes home at night");
            level.setDayTime(time);
            MeetingStones.forTestsForget(level.getServer(), r.id());
            RivalCamps.forTestsHide(level.getServer(), r.id());
            RivalSavedData.get(level.getServer()).remove(r.id());
            fill(level, at, -4, 8, Blocks.AIR);
            helper.succeed();
        });
    }

    private static void use(ServerLevel level, ServerPlayer p, BlockPos stone) {
        level.getBlockState(stone).useWithoutItem(level, p, BlockHitResult.miss(Vec3.atCenterOf(stone), net.minecraft.core.Direction.UP, stone));
    }

    /** The ring isn't put over anything somebody built. */
    @GameTest(template = "floor", batch = "meeting_stones_none", timeoutTicks = 100)
    public static void meetingStonesLeaveABuiltPlaceAlone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(3, 40, 3));
        fill(level, at, -4, -1, Blocks.STONE);
        fill(level, at, 0, 8, Blocks.AIR);
        level.setBlock(at.offset(3, 0, 3), Blocks.OAK_PLANKS.defaultBlockState(), QUIET);
        alone(helper, at);
        RivalTribe r = LowTribes.forTestsTribe(level, Dwelling.UNDERGROUND, at, 6);
        helper.assertTrue(MeetingStones.forTestsBuild(level, r, at.getX(), at.getZ()).isEmpty(), "It is built elsewhere");
        helper.assertTrue(level.getBlockState(at.offset(3, 0, 3)).is(Blocks.OAK_PLANKS), "The planks are still there");
        MeetingStones.forTestsForget(level.getServer(), r.id());
        RivalSavedData.get(level.getServer()).remove(r.id());
        fill(level, at, -4, 8, Blocks.AIR);
        helper.succeed();
    }

    /** An Air Sac gives breath and is used up; a Kelp Wrap is kept by a body that wouldn't dry out; a held Glow Jar is a light. */
    @GameTest(template = "floor")
    public static void whatTheTribesBelowSellWorks(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.survival(helper);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(LowGear.AIR_SAC.get(), 2));
        LowGear.AIR_SAC.get().use(helper.getLevel(), p, InteractionHand.MAIN_HAND);
        helper.assertTrue(p.hasEffect(MobEffects.WATER_BREATHING) && p.getMainHandItem().getCount() == 1, "Breath for one Air Sac");
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(LowGear.KELP_WRAP.get()));
        LowGear.KELP_WRAP.get().use(helper.getLevel(), p, InteractionHand.MAIN_HAND);
        helper.assertTrue(!p.hasEffect(LowGear.WRAPPED) && p.getMainHandItem().getCount() == 1, "A body with lungs keeps its Kelp Wrap");
        helper.assertFalse(LowGear.litBy(p), "Kelp gives no light");
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(LowGear.GLOW_JAR.get()));
        helper.assertTrue(LowGear.litBy(p), "A Glow Jar in the hand does");
        helper.succeed();
    }
}
