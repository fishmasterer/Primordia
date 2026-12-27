package dev.primordia.neoforge.test;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.nest.Tending;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.NestKeeping;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.job.Activities;
import dev.primordia.neoforge.nest.Chores;
import dev.primordia.neoforge.nest.NestJobs;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.tribe.TotemBlock;
import dev.primordia.neoforge.tribe.TotemBlockEntity;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Chores at vanilla blocks (Palworld audit, ideas 1, 2 and 9): tending by parts, the Crafter, and kin at the camp's furnaces. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ChoreGameTests {
    private ChoreGameTests() {}

    private static final BlockPos SPOT = new BlockPos(1, 1, 5), CHEST = new BlockPos(5, 1, 2);

    /** The Nest tests' working body with one more part. */
    private static Genome with(UUID author, String part) {
        Genome g = NestWorkGameTests.worker(author);
        var parts = new ArrayList<>(g.parts());
        parts.add(new PartPlacement(part, 0.5, 0, dev.primordia.core.anim.Vec3.ZERO, 1.0, true));
        return new Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), parts, g.paint(), 1, 0);
    }

    /** One that lives at the Nest, pinned to the role, wearing {@code part}. */
    private static CreatureEntity resident(GameTestHelper helper, NestBlockEntity nest, ServerPlayer p, String role, String part) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 4));
        c.setGenome(part.isEmpty() ? NestWorkGameTests.worker(p.getUUID()) : with(p.getUUID(), part));
        c.tame(p);
        c.setHealth(c.getMaxHealth());
        helper.assertTrue(NestKeeping.settle(nest, c) == null, "Settles");
        helper.assertTrue(NestJobs.pin(nest, c.getUUID(), role), "Pinned as " + role);
        return c;
    }

    /** The parts' chores come from their files: a spark is a heat part, a spitter a water one, a plain arm neither. */
    @GameTest(template = "floor", batch = "chores")
    public static void partsSayTheirChores(GameTestHelper helper) {
        UUID me = UUID.randomUUID();
        helper.assertTrue(Chores.of(java.util.Optional.of(with(me, "primordia:spark_gland"))).contains(Tending.Chore.KINDLE), "Spark gland kindles");
        helper.assertTrue(Chores.of(java.util.Optional.of(with(me, "primordia:spark_gland_3"))).contains(Tending.Chore.KINDLE), "Its higher tier too");
        helper.assertTrue(Chores.of(java.util.Optional.of(with(me, "primordia:mouth_spitter"))).contains(Tending.Chore.WATER), "Spitter waters");
        helper.assertTrue(Chores.of(java.util.Optional.of(NestWorkGameTests.worker(me))).isEmpty(), "The plain worker has no chore");
        helper.succeed();
    }

    /** A Hauler with a heat part and nothing to carry keeps the furnace in the ground lit: the ore cooks with no fuel. */
    @GameTest(template = "floor", batch = "chores_kindle", timeoutTicks = 1200)
    public static void heatPartKeepsTheFurnaceLit(GameTestHelper helper) {
        NestBlockEntity nest = NestWorkGameTests.nest(helper, 1);
        helper.setBlock(SPOT, Blocks.FURNACE);
        AbstractFurnaceBlockEntity f = (AbstractFurnaceBlockEntity) helper.getBlockEntity(SPOT);
        f.setItem(0, new ItemStack(Items.RAW_IRON, 2));
        CreatureEntity c = resident(helper, nest, NestWorkGameTests.owner, JobCatalogue.HAULER, "primordia:spark_gland");
        helper.succeedWhen(() -> {
            helper.assertTrue(f.getItem(2).is(Items.IRON_INGOT), "Iron came out: " + f.getItem(2) + ", doing " + Activities.of(c.getUUID()));
            helper.assertTrue(f.getItem(1).isEmpty(), "No fuel was put in");
        });
    }

    /** Without a heat part the same furnace stays cold. */
    @GameTest(template = "floor", batch = "chores_cold", timeoutTicks = 400)
    public static void noHeatPartNoFire(GameTestHelper helper) {
        NestBlockEntity nest = NestWorkGameTests.nest(helper, 1);
        helper.setBlock(SPOT, Blocks.FURNACE);
        AbstractFurnaceBlockEntity f = (AbstractFurnaceBlockEntity) helper.getBlockEntity(SPOT);
        f.setItem(0, new ItemStack(Items.RAW_IRON, 1));
        resident(helper, nest, NestWorkGameTests.owner, JobCatalogue.HAULER, "");
        helper.runAfterDelay(300, () -> {
            helper.assertTrue(f.litTime == 0 && f.getItem(2).isEmpty(), "Still cold");
            helper.succeed();
        });
    }

    /** A Hauler with a water part wets dry farmland in the ground, with no water near it: one 3 by 3 patch for its pip. */
    @GameTest(template = "floor", batch = "chores_water", timeoutTicks = 1200)
    public static void waterPartWetsTheFarmland(GameTestHelper helper) {
        NestBlockEntity nest = NestWorkGameTests.nest(helper, 1);
        for (int x = 0; x < 3; x++) helper.setBlock(new BlockPos(x, 0, 5), Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 0));
        CreatureEntity c = resident(helper, nest, NestWorkGameTests.owner, JobCatalogue.HAULER, "primordia:mouth_spitter");
        helper.succeedWhen(() -> {
            for (int x = 0; x < 3; x++) {
                var s = helper.getBlockState(new BlockPos(x, 0, 5));
                helper.assertTrue(s.is(Blocks.FARMLAND) && s.getValue(FarmBlock.MOISTURE) == Tending.WET, "Wet at " + x + ": " + s + ", doing " + Activities.of(c.getUUID()));
            }
        });
    }

    /** A Builder with nothing to build works the Crafter: logs from the chest become planks, and the pattern stays. */
    @GameTest(template = "floor", batch = "chores_craft", timeoutTicks = 1600)
    public static void builderWorksTheCrafter(GameTestHelper helper) {
        NestBlockEntity nest = NestWorkGameTests.nest(helper, 3);
        helper.setBlock(CHEST, Blocks.CHEST);
        ChestBlockEntity chest = (ChestBlockEntity) helper.getBlockEntity(CHEST);
        chest.setItem(0, new ItemStack(Items.OAK_LOG, 3));
        helper.setBlock(SPOT, Blocks.CRAFTER);
        CrafterBlockEntity x = (CrafterBlockEntity) helper.getBlockEntity(SPOT);
        x.setItem(0, new ItemStack(Items.OAK_LOG, 1));
        CreatureEntity c = resident(helper, nest, NestWorkGameTests.owner, Roles.BUILDER, "");
        boolean[] seen = new boolean[1];
        helper.onEachTick(() -> seen[0] |= c.activity() == dev.primordia.core.anim.Activity.CRAFT);
        helper.succeedWhen(() -> {
            int planks = chest.countItem(Items.OAK_PLANKS) + nest.yard().store().countItem(Items.OAK_PLANKS);
            helper.assertTrue(planks >= 8, "Planks came home: " + planks + ", carrying " + c.work.carriedCopy() + ", doing " + Activities.of(c.getUUID()));
            helper.assertTrue(x.getItem(0).is(Items.OAK_LOG), "The pattern is still set");
            helper.assertTrue(seen[0], "It was seen at its work");
        });
    }

    // ---- kin -----------------------------------------------------------------------------------------------------

    private static final BlockPos TOTEM = new BlockPos(1, 1, 1);

    /** An idle member with nothing to carry loads the camp's furnace from the Totem's stores: the ore and real fuel. */
    @GameTest(template = "floor", batch = "chores_kin", timeoutTicks = 1200)
    public static void kinLoadTheCampFurnace(GameTestHelper helper) {
        loadsTheFurnace(helper, false);
    }

    /** Something lying where nobody can get to it is left there, and the furnace still gets its ore. */
    @GameTest(template = "floor", batch = "chores_kin_drop", timeoutTicks = 1200)
    public static void kinLeaveADropOutOfReachAndLoadTheFurnace(GameTestHelper helper) {
        loadsTheFurnace(helper, true);
    }

    private static void loadsTheFurnace(GameTestHelper helper, boolean dropOutOfReach) {
        for (int x = 0; x < 8; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 8; z++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (var e : helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new net.minecraft.world.phys.AABB(helper.absolutePos(TOTEM)).inflate(64),
                e -> e instanceof net.minecraft.world.entity.item.ItemEntity || e instanceof net.minecraft.world.entity.Mob)) e.discard();
        helper.getLevel().setDayTime(1000);
        UUID chief = UUID.randomUUID(), id = UUID.randomUUID();
        BlockPos at = helper.absolutePos(TOTEM);
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        c.setGenome(Presets.ALL.get("starter").apply(chief));
        Ownership.assign(c, Owner.settlement(id));
        List<TribeMember> members = new ArrayList<>(List.of(new TribeMember(c.getUUID(), TribeMember.Kind.KIN, Roles.IDLE, 1)));
        // With food for days: a hungry tribe's idle member forages on whatever grass or water the arenas next door have.
        Tribe t = new Tribe(id, chief, "Chore Tribe", new Tribe.Totem(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new ChiefCopy(null, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 40, members, 0, 0, 0, TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, 1);
        TribeSavedData.get(helper.getLevel().getServer()).put(t);
        // It stays idle: when the tribe next shares out its jobs, which goes by the world's clock, it would be sent foraging.
        var jobs = dev.primordia.neoforge.tribe.TribeWorkData.get(helper.getLevel().getServer());
        var none = jobs.of(t);
        for (String r : dev.primordia.core.job.JobCatalogue.tribeIds()) none = none.withTarget(r, 0);
        jobs.put(none.withAuto(false));
        helper.setBlock(TOTEM, Primordia.TOTEM.get().defaultBlockState());
        helper.setBlock(TOTEM.above(), Primordia.TOTEM.get().defaultBlockState().setValue(TotemBlock.HALF, DoubleBlockHalf.UPPER));
        TotemBlockEntity totem = (TotemBlockEntity) helper.getBlockEntity(TOTEM);
        totem.setTribe(id);
        totem.setItem(0, new ItemStack(Items.RAW_IRON, 3));
        totem.setItem(1, new ItemStack(Items.COAL, 4));
        helper.setBlock(SPOT, Blocks.FURNACE);
        AbstractFurnaceBlockEntity f = (AbstractFurnaceBlockEntity) helper.getBlockEntity(SPOT);
        if (dropOutOfReach) {
            BlockPos top = new BlockPos(6, 6, 6);
            for (int y = 1; y < top.getY(); y++) helper.setBlock(new BlockPos(6, y, 6), Blocks.STONE);
            var drop = new net.minecraft.world.entity.item.ItemEntity(helper.getLevel(), 0, 0, 0, new ItemStack(Items.STICK));
            var old = drop.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            old.putShort("Age", (short) 700); // it has lain there long enough for a helper to come for it
            drop.load(old);
            drop.setNoGravity(true);
            drop.setDeltaMovement(0, 0, 0);
            drop.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(helper.absolutePos(top)));
            helper.getLevel().addFreshEntity(drop);
        }
        // Grass grows for ever and a furnace is soon loaded, so grass right beside it doesn't come first.
        BlockPos grass = new BlockPos(3, 1, 5);
        helper.setBlock(grass.below(), Blocks.GRASS_BLOCK);
        helper.setBlock(grass, Blocks.SHORT_GRASS);
        helper.onEachTick(() -> {
            if (totem.countItem(Items.RAW_IRON) == 3 && f.getItem(0).isEmpty() && dev.primordia.core.job.Tasks.FORAGE.equals(Activities.of(c.getUUID()).task())) helper.fail("It forages while the furnace stands empty");
        });
        helper.succeedWhen(() -> {
            boolean loaded = f.getItem(0).is(Items.RAW_IRON) || f.getItem(2).is(Items.IRON_INGOT);
            helper.assertTrue(loaded, "The furnace was loaded: " + f.getItem(0) + " / " + f.getItem(2) + ", doing " + Activities.of(c.getUUID()));
            helper.assertTrue(totem.countItem(Items.COAL) < 4, "Real coal from the stores was burnt or loaded");
            helper.assertTrue(totem.countItem(Items.RAW_IRON) == 0, "All three ores went in");
            // Done: the tribe goes, so its Totem doesn't hold land in the arenas next door.
            TribeSavedData.get(helper.getLevel().getServer()).remove(id);
            totem.setTribe(null);
            if (dropOutOfReach) for (int y = 1; y < 6; y++) helper.setBlock(new BlockPos(6, y, 6), Blocks.AIR);
        });
    }
}
