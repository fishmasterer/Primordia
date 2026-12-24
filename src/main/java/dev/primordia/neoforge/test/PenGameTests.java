package dev.primordia.neoforge.test;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.PenRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.goods.FeedingTroughBlockEntity;
import dev.primordia.neoforge.goods.Goods;
import dev.primordia.neoforge.tribe.PenPostBlockEntity;
import dev.primordia.neoforge.tribe.Pens;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** A tribe's Pen in the world: the fence, livestock joining, the dawn's feeding, food and breeding. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PenGameTests {
    private PenGameTests() {}

    private static final BlockPos POST = new BlockPos(3, 1, 3);

    /** A fence round the edge of the 7 by 7 floor (a 5 by 5 pen inside), grass under it, and a tribe's post in the middle. */
    private static PenPostBlockEntity pen(GameTestHelper helper, int food) {
        return pen(helper, food, UUID.randomUUID());
    }

    private static PenPostBlockEntity pen(GameTestHelper helper, int food, UUID chief) {
        for (int x = 0; x < 7; x++)
            for (int z = 0; z < 7; z++) {
                for (int y = 1; y < 4; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
                helper.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
                if (x == 0 || x == 6 || z == 0 || z == 6) helper.setBlock(new BlockPos(x, 1, z), Blocks.OAK_FENCE);
            }
        var level = helper.getLevel();
        BlockPos totem = helper.absolutePos(new BlockPos(0, 1, 0));
        UUID id = UUID.randomUUID();
        Tribe t = new Tribe(id, chief, "Pen Tribe", new Tribe.Totem(level.dimension().location().toString(), totem.getX(), totem.getY(), totem.getZ()),
                new ChiefCopy(null, Diet.HERBIVORE, Set.of(), StageGoals.Style.KINDRED), food, List.of(), 0, 0, 0, TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, 0);
        TribeSavedData.get(level.getServer()).put(t);
        helper.setBlock(POST, Pens.PEN_POST.get());
        PenPostBlockEntity be = (PenPostBlockEntity) helper.getBlockEntity(POST);
        be.setTribe(id);
        return be;
    }

    private static <T extends Animal> T animal(GameTestHelper helper, EntityType<T> type, int x, int z) {
        T a = helper.spawn(type, new BlockPos(x, 1, z));
        a.setNoAi(true);
        return a;
    }

    private static int food(GameTestHelper helper, PenPostBlockEntity be) {
        return TribeSavedData.get(helper.getLevel().getServer()).get(be.tribe()).orElseThrow().food();
    }

    /** Animals led inside join the tribe, eat grass or trough feed at dawn, give food, and a ready pair breeds. */
    @GameTest(template = "floor", batch = "pens")
    public static void livestockJoinFeedAndBreed(GameTestHelper helper) {
        PenPostBlockEntity be = pen(helper, 0);
        helper.setBlock(new BlockPos(1, 1, 1), Goods.FEEDING_TROUGH.get());
        FeedingTroughBlockEntity trough = (FeedingTroughBlockEntity) helper.getBlockEntity(new BlockPos(1, 1, 1));
        trough.setItem(0, new ItemStack(Items.WHEAT_SEEDS, 5));
        Animal hen1 = animal(helper, EntityType.CHICKEN, 2, 4), hen2 = animal(helper, EntityType.CHICKEN, 4, 4);
        Animal cow = animal(helper, EntityType.COW, 4, 2);
        Animal outside = animal(helper, EntityType.COW, 3, 8);
        be.scan();
        helper.assertTrue(be.enclosure().closed(), "The fence closes the pen");
        helper.assertTrue(be.capacity() == PenRules.capacity(be.enclosure().size()) && be.capacity() >= 3, "Room for " + be.capacity());
        helper.assertTrue(be.livestock().size() == 3 && Pens.penned(cow) && Pens.penned(hen1), "Three animals inside joined: " + be.livestock().size());
        helper.assertFalse(Pens.penned(outside), "The cow outside the fence didn't");
        int before = food(helper, be);
        PenRules.Dawn d = be.dawn();
        helper.assertTrue(Boolean.TRUE.equals(d.fed().get(cow.getUUID().toString())), "The cow grazed");
        helper.assertTrue(trough.countItem(Items.WHEAT_SEEDS) == 3, "The hens ate two seeds from the trough");
        int expected = PenRules.Kind.COW.food + 2 * PenRules.Kind.CHICKEN.food;
        helper.assertTrue(food(helper, be) - before == expected, "The store got " + (food(helper, be) - before) + " food, expected " + expected);
        helper.assertTrue(hen1.isInLove() && hen2.isInLove(), "The two hens are ready to breed");
        helper.assertFalse(cow.isInLove(), "A lone cow has no mate");
        helper.succeed();
    }

    /**
     * A shut gate is fence; an open one is a way out. (The test's own floor is walled in by barriers, so the way out
     * leads only to the strip round the fence; the core tests cover a pen that is open to the world.)
     */
    @GameTest(template = "floor", batch = "pens")
    public static void anOpenGateIsAWayOut(GameTestHelper helper) {
        PenPostBlockEntity be = pen(helper, 0);
        for (int x = 0; x < 7; x++)
            for (int z = 0; z < 7; z++) {
                boolean ring = (x == 1 || x == 5) && z >= 1 && z <= 5 || (z == 1 || z == 5) && x >= 1 && x <= 5;
                if (!POST.equals(new BlockPos(x, 1, z))) helper.setBlock(new BlockPos(x, 1, z), ring ? Blocks.OAK_FENCE : Blocks.AIR);
            }
        BlockPos gate = new BlockPos(3, 1, 1);
        helper.setBlock(gate, Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.OPEN, false));
        be.scan();
        helper.assertTrue(be.enclosure().closed() && be.enclosure().size() == 9, "Shut, the pen is its 3 by 3 floor: " + be.enclosure().size());
        helper.assertTrue(be.blocked(0, -2), "A shut gate is fence");
        helper.setBlock(gate, Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.OPEN, true));
        be.scan();
        helper.assertFalse(be.blocked(0, -2), "An open gate is a way out");
        helper.assertTrue(be.enclosure().size() > 9, "Through the open gate the walk reaches outside the fence: " + be.enclosure().size());
        helper.succeed();
    }

    /** With no grass and no feed, an animal hungry for its third dawn leaves and isn't taken back until hand-fed. */
    @GameTest(template = "floor", batch = "pens")
    public static void hungryLivestockLeave(GameTestHelper helper) {
        PenPostBlockEntity be = pen(helper, 0);
        for (int x = 1; x < 6; x++) for (int z = 1; z < 6; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.DIRT);
        Animal pig = animal(helper, EntityType.PIG, 2, 2);
        be.scan();
        helper.assertTrue(Pens.penned(pig), "The pig joined");
        be.dawn();
        be.dawn();
        helper.assertTrue(Pens.penned(pig), "Two hungry dawns: still the tribe's");
        be.dawn();
        helper.assertFalse(Pens.penned(pig), "The third hungry dawn: it left");
        be.scan();
        helper.assertFalse(Pens.penned(pig), "It doesn't rejoin on its own");
        helper.succeed();
    }

    /** Eggs and feathers lying in the pen end up in the post's slots; a hopper may take them from below. */
    @GameTest(template = "floor", batch = "pens")
    public static void thePostGathersEggs(GameTestHelper helper) {
        PenPostBlockEntity be = pen(helper, 0);
        helper.spawnItem(Items.EGG, 2.5f, 1.2f, 4.5f);
        helper.spawnItem(Items.DIRT, 4.5f, 1.2f, 2.5f);
        be.scan();
        int took = be.gather();
        helper.assertTrue(took == 1 && be.countItem(Items.EGG) == 1, "The egg was gathered (took " + took + ")");
        helper.assertTrue(be.countItem(Items.DIRT) == 0, "Dirt isn't produce");
        helper.assertTrue(be.canTakeItemThroughFace(0, be.getItem(0), net.minecraft.core.Direction.DOWN)
                && !be.canPlaceItemThroughFace(0, new ItemStack(Items.EGG), net.minecraft.core.Direction.UP), "Hoppers take from below and can't fill it");
        helper.succeed();
    }

    /**
     * Your own creature led into the Pen on a lead (Palworld audit, idea 10): it leaves the pack, eats from the trough at
     * dawn, gives no food points and moults one item into the stores, once a day, which a brush then can't repeat.
     */
    @GameTest(template = "floor", batch = "pens_tame")
    public static void yourCreatureMoultsInThePen(GameTestHelper helper) {
        @SuppressWarnings("removal") net.minecraft.server.level.ServerPlayer chief = TestPlayers.mock(helper);
        PenPostBlockEntity be = pen(helper, 0, chief.getUUID());
        for (int x = 1; x < 6; x++) for (int z = 1; z < 6; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.DIRT); // no grass: the trough feeds it
        helper.setBlock(new BlockPos(1, 1, 1), Goods.FEEDING_TROUGH.get());
        FeedingTroughBlockEntity trough = (FeedingTroughBlockEntity) helper.getBlockEntity(new BlockPos(1, 1, 1));
        trough.setItem(0, new ItemStack(Items.WHEAT, 4));
        trough.setItem(1, new ItemStack(Items.APPLE, 4));
        trough.setItem(2, new ItemStack(Items.BEEF, 4));
        dev.primordia.neoforge.entity.CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 4));
        c.setGenome(NestWorkGameTests.worker(chief.getUUID()));
        c.tame(chief);
        c.setNoAi(true);
        be.scan();
        helper.assertFalse(Pens.penned(c), "Not led in: it isn't taken");
        c.setLeashedTo(chief, true);
        be.scan();
        helper.assertTrue(Pens.penned(c) && be.livestock().contains(c), "Led in, it joins the Pen");
        helper.assertFalse(c.order().inPack(), "Out of the pack");
        helper.assertTrue(c.work.role().isEmpty() && c.work.job() == dev.primordia.core.work.Job.NONE, "No job");
        helper.assertFalse(c.isLeashed(), "Off the lead");
        helper.assertFalse(dev.primordia.neoforge.nest.NestJobs.lives(c), "Not a Nest's resident");
        // Chests other tests left within reach of the Totem are the tribe's stores too: the moult would go there.
        BlockPos totem = helper.absolutePos(new BlockPos(0, 1, 0));
        for (BlockPos q : BlockPos.betweenClosed(totem.offset(-8, -4, -8), totem.offset(8, 4, 8)))
            if (helper.getLevel().getBlockEntity(q) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity
                    || helper.getLevel().getBlockEntity(q) instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity)
                helper.getLevel().setBlockAndUpdate(q, Blocks.AIR.defaultBlockState());
        int before = food(helper, be);
        long today = dev.primordia.neoforge.nest.Moults.today(helper.getLevel());
        PenRules.Dawn d = be.dawn();
        helper.assertTrue(d.fed().containsKey(c.getUUID().toString()), "Fed from the trough");
        helper.assertTrue(food(helper, be) == before, "No food points from it");
        int items = 0;
        for (int i = 0; i < be.getContainerSize(); i++) items += be.getItem(i).getCount();
        helper.assertTrue(items >= 1 && c.moultedOn() == today, "It moulted into the stores: " + items + ", moulted on " + c.moultedOn() + " today " + today
                + ", sheds " + dev.primordia.neoforge.nest.Moults.shed(c.genome().orElseThrow(), new java.util.SplittableRandom(1)));
        helper.assertFalse(dev.primordia.neoforge.nest.Moults.ready(c, today), "A brush gets nothing more today");
        be.dawn();
        int again = 0;
        for (int i = 0; i < be.getContainerSize(); i++) again += be.getItem(i).getCount();
        helper.assertTrue(again == items, "A second dawn on the same day gives nothing");
        c.setOrder(dev.primordia.core.companion.Order.FOLLOW);
        helper.assertFalse(Pens.penned(c), "Whistled out, it leaves the Pen");
        TribeSavedData.get(helper.getLevel().getServer()).remove(be.tribe());
        helper.succeed();
    }
}
