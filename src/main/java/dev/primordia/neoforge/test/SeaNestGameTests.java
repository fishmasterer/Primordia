package dev.primordia.neoforge.test;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.job.DayRoutine;
import dev.primordia.core.job.Fetching;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.job.Tasks;
import dev.primordia.core.sim.Roles;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.NestKeeping;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.job.Activities;
import dev.primordia.neoforge.nest.NestJobs;
import dev.primordia.neoforge.nest.NestWorkTab;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.Set;

/** In-game checks for the roles at a Reef Nest under deep water (docs/nest.md), with its residents far over the bed to begin with. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class SeaNestGameTests {
    private SeaNestGameTests() {}

    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final int WIDE = 20, DEEP = 16;

    private static void fill(ServerLevel level, BlockPos from, BlockPos to, BlockState s) {
        for (BlockPos p : BlockPos.betweenClosed(from, to)) level.setBlock(p, s, QUIET);
    }

    /** One test's sea: a basin with a bed of sand, high over the arena, and a level 5 Nest on it with food for days. */
    private static final class Sea {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos at;
        final ServerPlayer owner;
        final NestBlockEntity nest;

        Sea(GameTestHelper helper, long time) {
            this.helper = helper;
            level = helper.getLevel();
            level.setDayTime(time);
            at = helper.absolutePos(new BlockPos(3, 61, 3));
            clear();
            fill(level, at.offset(-WIDE - 1, -2, -WIDE - 1), at.offset(WIDE + 1, DEEP - 1, WIDE + 1), Blocks.STONE.defaultBlockState());
            fill(level, at.offset(-WIDE, -1, -WIDE), at.offset(WIDE, -1, WIDE), Blocks.SAND.defaultBlockState());
            fill(level, at.offset(-WIDE, 0, -WIDE), at.offset(WIDE, DEEP - 1, WIDE), Blocks.WATER.defaultBlockState());
            owner = TestPlayers.mock(helper);
            owner.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            owner.moveTo(Vec3.atBottomCenterOf(at.above(DEEP)));
            NestBlock.hatch(owner);
            owner.getFoodData().setFoodLevel(20);
            level.setBlockAndUpdate(at, Primordia.NEST.get().defaultBlockState().setValue(NestBlock.WATERLOGGED, true));
            nest = (NestBlockEntity) level.getBlockEntity(at);
            nest.claim(owner);
            Nests.setHome(owner, nest);
            nest.lookRound();
            nest.setNestLevel(5);
            nest.setFood(100);
        }

        private void clear() {
            for (Entity e : level.getEntitiesOfClass(Entity.class, new AABB(at).inflate(WIDE + 24), e -> !(e instanceof ServerPlayer))) e.discard();
        }

        void drain() {
            clear();
            fill(level, at.offset(-WIDE - 1, -2, -WIDE - 1), at.offset(WIDE + 1, DEEP - 1, WIDE + 1), Blocks.AIR.defaultBlockState());
        }

        CreatureEntity creature(BlockPos p, boolean gills) {
            Genome g = NestWorkGameTests.worker(owner.getUUID());
            if (gills) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:gill_slits").orElseThrow());
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            c.setGenome(g);
            c.moveTo(Vec3.atBottomCenterOf(p));
            level.addFreshEntity(c);
            c.tame(owner);
            c.setHealth(c.getMaxHealth());
            return c;
        }

        /** One that lives at the Nest and has the role, ten blocks over the bed. */
        CreatureEntity resident(String role, int dx, int dz) {
            CreatureEntity c = creature(at.offset(dx, 10, dz), true);
            helper.assertTrue(NestKeeping.settle(nest, c) == null && NestJobs.pin(nest, c.getUUID(), role), "Lives there as a " + role);
            return c;
        }

        String task(CreatureEntity c) { return Activities.of(c.getUUID()).task(); }

        String told(CreatureEntity c) { return " (at " + c.position().subtract(Vec3.atBottomCenterOf(at)) + ", " + Activities.of(c.getUUID()) + ")"; }
    }

    /** In deep water every role gets to its work: a swimmer goes as fast as it walks, and looks for work on the bed and at the top of the water. */
    @GameTest(template = "floor", batch = "sea_nest_roles", timeoutTicks = 1600)
    public static void everyRoleWorksUnderDeepWater(GameTestHelper helper) {
        Sea sea = new Sea(helper, 1000);
        for (int i = -6; i <= 6; i += 3) sea.level.setBlock(sea.at.offset(i, 0, 8), Blocks.SEAGRASS.defaultBlockState(), QUIET);
        for (int i = 0; i < 8; i++) {
            var fish = EntityType.COD.create(sea.level);
            fish.moveTo(Vec3.atCenterOf(sea.at.offset(i - 4, 6, -6)));
            fish.setPersistenceRequired();
            sea.level.addFreshEntity(fish);
        }
        ItemEntity feather = new ItemEntity(sea.level, sea.at.getX() - 6.5, sea.at.getY() + 1, sea.at.getZ() + 3.5, new ItemStack(Items.FEATHER, 3));
        sea.level.addFreshEntity(feather);
        CreatureEntity guard = sea.resident(Roles.GUARD, -5, 0), hauler = sea.resident(JobCatalogue.HAULER, -3, 0), gatherer = sea.resident(Roles.GATHERER, -1, 0),
                hunter = sea.resident(Roles.HUNTER, 1, 0), builder = sea.resident(Roles.BUILDER, 3, 0), healer = sea.resident(JobCatalogue.HEALER, 5, 0);
        Vec3[] seen = {guard.position()};
        double[] swum = {0};
        Set<String> did = new HashSet<>();
        helper.onEachTick(() -> {
            swum[0] += guard.position().distanceTo(seen[0]);
            seen[0] = guard.position();
            if (gatherer.work.carriedCount() > 0) did.add(Roles.GATHERER);
            if (hunter.work.carriedCount() > 0) did.add(Roles.HUNTER);
            if (sea.task(healer).equals(Tasks.CLEAN) && healer.activity() == dev.primordia.core.anim.Activity.HEAL) did.add(JobCatalogue.HEALER);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(did.contains(Roles.GATHERER), "The Gatherer finds the seagrass far under it" + sea.told(gatherer));
            helper.assertTrue(did.contains(Roles.HUNTER), "The Hunter catches a fish" + sea.told(hunter));
            helper.assertTrue(did.contains(JobCatalogue.HEALER), "With nobody hurt the Healer picks a packmate clean" + sea.told(healer));
            helper.assertTrue(swum[0] > 40, "The Guard does its round: " + swum[0] + sea.told(guard));
            helper.assertTrue(sea.nest.yard().store().countItem(Items.SAND) >= Fetching.STONE_PER_TRIP, "The Builder digs sand" + sea.told(builder));
            helper.assertTrue(!feather.isAlive() && sea.nest.yard().store().countItem(Items.FEATHER) == 3, "The Hauler fetches what floated up" + sea.told(hauler));
            sea.drain();
        });
    }

    /** With nothing lying about a Hauler combs the bed, and what it finds is taken home. Only one spot in four has something, so it gets time for many. */
    @GameTest(template = "floor", batch = "sea_nest_comb", timeoutTicks = 7200)
    public static void aReefHaulerCombsTheBed(GameTestHelper helper) {
        Sea sea = new Sea(helper, 1000);
        CreatureEntity hauler = sea.resident(JobCatalogue.HAULER, 2, 0);
        int food = sea.nest.food();
        boolean[] combed = {false};
        helper.onEachTick(() -> combed[0] |= sea.task(hauler).equals(Tasks.COMB) && hauler.activity() == dev.primordia.core.anim.Activity.HARVEST);
        helper.succeedWhen(() -> {
            helper.assertTrue(combed[0], "It looks over the bed" + sea.told(hauler));
            int found = dev.primordia.core.nest.ReefCombing.FINDS.stream().mapToInt(id -> sea.nest.yard().store().countItem(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)))).sum();
            helper.assertTrue(found > 0 || sea.nest.food() > food, "It brings something home" + sea.told(hauler));
            sea.drain();
        });
    }

    /** A Builder raises a plan on the seabed from the Nest's store. */
    @GameTest(template = "floor", batch = "sea_nest_build", timeoutTicks = 1600)
    public static void aReefBuilderBuildsOnTheBed(GameTestHelper helper) {
        Sea sea = new Sea(helper, 1000);
        sea.nest.yard().store().addItem(new ItemStack(Items.OAK_PLANKS, 8));
        CreatureEntity builder = sea.resident(Roles.BUILDER, 2, 0);
        WorkGameTests.ensureWall();
        BlockPos o = sea.at.offset(4, 0, 4);
        String dim = sea.level.dimension().location().toString();
        var board = dev.primordia.neoforge.work.WorkData.get(sea.level.getServer()).board();
        for (var left : board.all()) if (left.status().open() && left.dimension().equals(dim) && left.distanceSq(o.getX(), o.getY(), o.getZ()) < 96 * 96) left.cancel();
        dev.primordia.neoforge.claim.Claims.ownerAt(sea.level.getServer(), sea.level.dimension(), o).ifPresent(who ->
                dev.primordia.neoforge.claim.Claims.unclaim(sea.level.getServer(), dev.primordia.neoforge.claim.Claims.chunk(sea.level.dimension(), o), who));
        var order = new dev.primordia.core.work.WorkOrder(java.util.UUID.randomUUID(), dev.primordia.core.ownership.Owner.player(sea.owner.getUUID()), WorkGameTests.WALL,
                dim, o.getX(), o.getY(), o.getZ(), 0, false);
        helper.assertTrue(board.add(order, 1).isEmpty(), "Order taken");
        helper.succeedWhen(() -> {
            long planks = BlockPos.betweenClosedStream(o, o.offset(4, 3, 4)).filter(p -> sea.level.getBlockState(p).is(Blocks.OAK_PLANKS)).count();
            helper.assertTrue(planks >= 3, "Planks on the bed: " + planks + ", order " + order.status() + " " + order.waitingFor() + sea.told(builder));
            order.cancel();
            sea.drain();
        });
    }

    /** At dusk they gather round a warm vent on the bed, not in the water over it. */
    @GameTest(template = "floor", batch = "sea_nest_dusk", timeoutTicks = 600)
    public static void aReefNestGathersRoundAVent(GameTestHelper helper) {
        Sea sea = new Sea(helper, DayRoutine.DUSK_FROM + 100);
        BlockPos vent = sea.at.offset(7, 0, 0);
        sea.level.setBlock(vent.below(), Blocks.MAGMA_BLOCK.defaultBlockState(), QUIET);
        CreatureEntity c = sea.resident(Roles.GATHERER, 7, 0);
        helper.succeedWhen(() -> {
            helper.assertTrue(c.position().distanceTo(Vec3.atBottomCenterOf(vent)) < 5, "Down at the vent" + sea.told(c));
            helper.assertTrue(c.getHealth() == c.getMaxHealth(), "and not burnt by it");
            sea.drain();
        });
    }

    /** One with lungs only that still lives at a Reef Nest has no work there, and says why. */
    @GameTest(template = "floor", batch = "sea_nest_lungs", timeoutTicks = 100)
    public static void oneThatCantBreatheThereSaysSo(GameTestHelper helper) {
        Sea sea = new Sea(helper, 1000);
        CreatureEntity c = sea.creature(sea.at.above(DEEP - 1), false);
        // It moved in while the Nest was dry; then the sea came over it.
        fill(sea.level, sea.at.above(), sea.at.above(DEEP - 1), Blocks.AIR.defaultBlockState());
        sea.nest.lookRound();
        helper.assertTrue(NestKeeping.settle(sea.nest, c) == null, "Anyone can live at a dry one");
        fill(sea.level, sea.at.above(), sea.at.above(DEEP - 1), Blocks.WATER.defaultBlockState());
        sea.nest.lookRound();
        NestKeeping.check(c);
        NestJobs.assign(sea.nest);
        NestJobs.watch(c);
        sea.owner.moveTo(Vec3.atBottomCenterOf(sea.at.above(2)));
        var row = NestWorkTab.view(sea.owner, sea.nest).workers().get(0);
        helper.assertTrue(row.role().isEmpty() && row.reason().equals(NestJobs.CANT_BREATHE), "The Work tab says why: " + row);
        helper.assertFalse(c.livesInWater(), "It doesn't swim like one that breathes there");
        helper.assertTrue(c.hasStatus(dev.primordia.core.companion.StatusBoard.Reason.STUCK), "So does the bubble over it");
        c.setGenome(GenomeEdits.addPart(c.genome().orElseThrow(), PartDataLoader.INSTANCE.get("primordia:gill_slits").orElseThrow()));
        NestKeeping.check(c);
        NestJobs.assign(sea.nest);
        helper.assertTrue(c.livesInWater() && !c.work.role().isEmpty(), "Given gills, it swims and works: " + c.work.role());
        c.setOrder(dev.primordia.core.companion.Order.FOLLOW);
        helper.assertFalse(c.hasStatus(dev.primordia.core.companion.StatusBoard.Reason.STUCK), "It takes no bubble with it when it leaves");
        sea.drain();
        helper.succeed();
    }
}
