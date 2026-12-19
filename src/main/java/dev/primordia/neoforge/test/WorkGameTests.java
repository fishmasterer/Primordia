package dev.primordia.neoforge.test;

import dev.primordia.core.ownership.Owner;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.Job;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.Work;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Creature jobs and building (0.12.0): blueprints load, builders build from chests, gatherers fill chests, saves. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class WorkGameTests {
    private WorkGameTests() {}

    /** A three-plank wall with a torch on top: small enough for the test arena. */
    static final String WALL = "primordia:gametest_wall";

    static void ensureWall() {
        if (Blueprints.get(WALL).isPresent()) return;
        Blueprints.REGISTRY.builtin(WALL, Blueprint.of("Test wall",
                Map.of("P", "minecraft:oak_planks", "T", "minecraft:torch"),
                List.of(List.of("PPP"), List.of(" T ")), new int[]{0, 0, 0}));
    }

    private static void clearArena(GameTestHelper helper) {
        for (int x = 0; x < 7; x++) for (int y = 1; y < 5; y++) for (int z = 0; z < 7; z++)
            if (!helper.getBlockState(new BlockPos(x, y, z)).isAir()) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
    }

    private static ServerPlayer owner(GameTestHelper helper) {
        clearArena(helper);
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(6, 1, 6)));
        return p;
    }

    private static CreatureEntity worker(GameTestHelper helper, ServerPlayer owner, Job job, BlockPos at) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), at);
        c.tame(owner);
        c.setGenome(Presets.ALL.get("starter").apply(owner.getUUID()));
        Work.setJob(c, job);
        return c;
    }

    private static ChestBlockEntity chest(GameTestHelper helper, BlockPos rel, ItemStack... items) {
        helper.setBlock(rel, Blocks.CHEST);
        ChestBlockEntity chest = (ChestBlockEntity) helper.getBlockEntity(rel);
        for (int i = 0; i < items.length; i++) chest.setItem(i, items[i]);
        return chest;
    }

    private static WorkOrder wallOrder(GameTestHelper helper, ServerPlayer p, BlockPos rel) {
        ensureWall();
        BlockPos o = helper.absolutePos(rel);
        WorkOrder order = new WorkOrder(UUID.randomUUID(), Owner.player(p.getUUID()), WALL,
                helper.getLevel().dimension().location().toString(), o.getX(), o.getY(), o.getZ(), 0, false);
        helper.assertTrue(WorkData.get(helper.getLevel().getServer()).board().add(order, 1).isEmpty(), "order refused");
        return order;
    }

    @GameTest(template = "floor")
    public static void shippedBlueprintsLoad(GameTestHelper helper) {
        for (String id : List.of("primordia:hut", "primordia:camp", "primordia:watchtower", "primordia:den", "primordia:larder", "primordia:watch_post", "primordia:rival_camp",
                "primordia:den_lodge", "primordia:den_dome", "primordia:larder_cellar", "primordia:larder_racks",
                "primordia:watch_post_stilts", "primordia:watch_post_stone"))
        {
            helper.assertTrue(Blueprints.get(id).isPresent(), "missing blueprint " + id);
            for (var c : Blueprints.get(id).get().cells())
                helper.assertTrue(Building.stateOf(c.block()).isPresent(), id + ": unknown block " + c.block());
        }
        helper.assertTrue(Blueprints.get("primordia:hut").get().cost().getOrDefault("minecraft:oak_planks", 0) > 20, "hut needs planks");
        helper.assertTrue(Blueprints.REGISTRY.lastReport().problems().isEmpty(), "blueprint problems: " + Blueprints.REGISTRY.lastReport().problems());
        helper.succeed();
    }

    /** Staking a hut or building a camp fells the trees over it, so no trunk cuts through (0.19.0 playtest). */
    @GameTest(template = "floor")
    public static void sitesClearTrees(GameTestHelper helper) {
        clearArena(helper);
        // Building.clearTrees looks up to CLEAR_ABOVE blocks over the blueprint's top and a block outside its
        // footprint, which reaches past the space the test framework clears (20 blocks over the arena). Leaves or logs
        // left up there by an earlier test once made it count 10, not 7 (CI on PR 340): clear that space first.
        var den = Blueprints.get("primordia:den").get();
        Building.clearTrees(helper.getLevel(), den, helper.absolutePos(new BlockPos(1, 1, 1)), 0);
        for (int y = 1; y <= 6; y++) helper.setBlock(new BlockPos(3, y, 3), Blocks.OAK_LOG);
        helper.setBlock(new BlockPos(2, 6, 3), Blocks.OAK_LEAVES);
        helper.setBlock(new BlockPos(3, 1, 1), Blocks.STONE);
        int n = Building.clearTrees(helper.getLevel(), den, helper.absolutePos(new BlockPos(1, 1, 1)), 0);
        helper.assertTrue(n == 7, "removed " + n);
        for (int y = 1; y <= 6; y++) helper.assertBlockPresent(Blocks.AIR, new BlockPos(3, y, 3));
        helper.assertBlockPresent(Blocks.AIR, new BlockPos(3, 6, 3));
        helper.assertBlockPresent(Blocks.AIR, new BlockPos(2, 6, 3));
        helper.assertBlockPresent(Blocks.STONE, new BlockPos(3, 1, 1));
        helper.setBlock(new BlockPos(3, 1, 1), Blocks.AIR);
        helper.succeed();
    }

    /**
     * Tribe huts stay on the Tribe side of the line (design spec section 2): no glass, doors, stairs, slab roofs,
     * lanterns or torches. The fire is the only light.
     */
    @GameTest(template = "floor")
    public static void tribeHutsHaveNoCityBlocks(GameTestHelper helper) {
        for (var k : dev.primordia.core.tribe.HutKind.values())
            for (var st : k.styles())
                for (var c : Blueprints.get(st.blueprint()).orElseThrow().cells()) {
                    String id = c.id();
                    helper.assertFalse(id.contains("glass") || id.contains("door") || id.contains("stairs") || id.contains("_slab")
                            || id.contains("lantern") || id.contains("torch"), st.blueprint() + " has " + id);
                }
        helper.succeed();
    }

    /** Wild tribe camps and op commands place a whole blueprint at once, turned. */
    @GameTest(template = "floor")
    public static void campPlacesAtOnce(GameTestHelper helper) {
        clearArena(helper);
        BlockPos origin = helper.absolutePos(new BlockPos(3, 1, 3));
        int n = Building.placeAll(helper.getLevel(), Blueprints.get("primordia:camp").get(), origin, 1);
        helper.assertTrue(n > 10, "only " + n + " blocks placed");
        helper.assertBlockPresent(Blocks.CAMPFIRE, new BlockPos(3, 1, 3));
        helper.assertBlockPresent(Blocks.TORCH, new BlockPos(0, 2, 0));
        helper.assertBlockPresent(Blocks.OAK_FENCE, new BlockPos(6, 1, 6));
        helper.succeed();
    }

    /** A rival camp is a cleared ground with huts, a fire and stores around the spot its Totem takes. Its own batch: at
     *  9 by 9 it is wider than the arena. */
    @GameTest(template = "floor", batch = "rival_camp_blueprint")
    public static void rivalCampPlacesAround(GameTestHelper helper) {
        clearArena(helper);
        BlockPos origin = helper.absolutePos(new BlockPos(4, 1, 4));
        int n = Building.placeAll(helper.getLevel(), Blueprints.get("primordia:rival_camp").get(), origin, 2);
        helper.assertTrue(n > 60, "only " + n + " blocks placed");
        helper.assertTrue(helper.getLevel().getBlockState(origin).isAir(), "The Totem's spot is left clear");
        int fires = 0, hay = 0;
        for (BlockPos q : BlockPos.betweenClosed(origin.offset(-4, -1, -4), origin.offset(4, 3, 4))) {
            if (helper.getLevel().getBlockState(q).is(Blocks.CAMPFIRE)) fires++;
            if (helper.getLevel().getBlockState(q).is(Blocks.HAY_BLOCK)) hay++;
        }
        helper.assertTrue(fires == 1 && hay >= 9, "A fire and thatched huts (the arena cuts one off): " + fires + " fires, " + hay + " hay");
        helper.succeed();
    }

    /** A builder walks over, takes planks and a torch from the chest and builds the wall, solid blocks first. */
    @GameTest(template = "floor", timeoutTicks = 600)
    public static void builderBuildsFromTheSiteChest(GameTestHelper helper) {
        ServerPlayer p = owner(helper);
        ChestBlockEntity chest = chest(helper, new BlockPos(0, 1, 5), new ItemStack(Items.OAK_PLANKS, 3), new ItemStack(Items.TORCH, 1));
        WorkOrder order = wallOrder(helper, p, new BlockPos(2, 1, 1));
        worker(helper, p, Job.BUILDER, new BlockPos(3, 1, 4));
        helper.succeedWhen(() -> {
            helper.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(2, 1, 1));
            helper.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(4, 1, 1));
            helper.assertBlockPresent(Blocks.TORCH, new BlockPos(3, 2, 1));
            helper.assertTrue(chest.isEmpty(), "chest still has items");
            helper.assertTrue(order.status() == WorkOrder.Status.DONE, "order is " + order.status());
        });
    }

    /**
     * 0.16.2 playtest: a builder finished the first layer and then stalled. It now builds the upper layers from
     * the ground beside the wall instead of climbing onto the layer below and walling itself in.
     */
    @GameTest(template = "floor", timeoutTicks = 1200)
    public static void builderReachesUpperLayers(GameTestHelper helper) {
        ServerPlayer p = owner(helper);
        String tall = "primordia:gametest_tall_wall";
        if (Blueprints.get(tall).isEmpty()) Blueprints.REGISTRY.builtin(tall, Blueprint.of("Tall test wall",
                Map.of("P", "minecraft:oak_planks"),
                List.of(List.of("PPP"), List.of("PPP"), List.of("PPP"), List.of("PPP")), new int[]{0, 0, 0}));
        BlockPos o = helper.absolutePos(new BlockPos(2, 1, 3));
        WorkOrder order = new WorkOrder(UUID.randomUUID(), Owner.player(p.getUUID()), tall,
                helper.getLevel().dimension().location().toString(), o.getX(), o.getY(), o.getZ(), 0, true);
        helper.assertTrue(WorkData.get(helper.getLevel().getServer()).board().add(order, 1).isEmpty(), "order refused");
        CreatureEntity c = worker(helper, p, Job.BUILDER, new BlockPos(3, 1, 5));
        helper.succeedWhen(() -> {
            for (int y = 1; y <= 4; y++) for (int x = 2; x <= 4; x++)
                helper.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(x, y, 3));
            helper.assertTrue(order.status() == WorkOrder.Status.DONE, "order is " + order.status());
            helper.assertFalse(c.isInWall(), "builder walled itself in");
        });
    }

    /**
     * Playtest, Dec 2026: "builders are way slower at building civilization buildings (and the tribe's watchtower)
     * because they are taller and out of reach". A builder hands blocks up from the ground, so a ten-high pillar goes
     * up at its normal pace: before, every block past its reach waited eight seconds, which is far past this timeout.
     */
    @GameTest(template = "floor", timeoutTicks = 500)
    public static void builderBuildsTallAtFullPace(GameTestHelper helper) {
        ServerPlayer p = owner(helper);
        String pillar = "primordia:gametest_tall_pillar";
        List<List<String>> layers = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) layers.add(List.of("P"));
        if (Blueprints.get(pillar).isEmpty()) Blueprints.REGISTRY.builtin(pillar, Blueprint.of("Tall test pillar",
                Map.of("P", "minecraft:oak_planks"), layers, new int[]{0, 0, 0}));
        BlockPos o = helper.absolutePos(new BlockPos(3, 1, 3));
        // The arena has a barrier roof: open the pillar's cell in it, and put it back when done.
        var roof = helper.getBlockState(new BlockPos(3, 5, 3));
        helper.setBlock(new BlockPos(3, 5, 3), Blocks.AIR);
        WorkOrder order = new WorkOrder(UUID.randomUUID(), Owner.player(p.getUUID()), pillar,
                helper.getLevel().dimension().location().toString(), o.getX(), o.getY(), o.getZ(), 0, true);
        helper.assertTrue(WorkData.get(helper.getLevel().getServer()).board().add(order, 1).isEmpty(), "order refused");
        CreatureEntity c = worker(helper, p, Job.BUILDER, new BlockPos(3, 1, 5));
        helper.succeedWhen(() -> {
            for (int y = 1; y <= 10; y++) helper.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(3, y, 3));
            helper.assertTrue(order.status() == WorkOrder.Status.DONE, "order is " + order.status());
            helper.assertTrue(c.getY() < o.getY() + 2, "The builder stayed on the ground, at " + c.getY() + " over " + o.getY());
            for (int y = 6; y <= 10; y++) helper.setBlock(new BlockPos(3, y, 3), Blocks.AIR);
            helper.setBlock(new BlockPos(3, 5, 3), roof);
        });
    }

    /** With nothing in the chest the order waits; filling the chest gets it going again. */
    @GameTest(template = "floor", timeoutTicks = 800)
    public static void builderWaitsForMaterials(GameTestHelper helper) {
        ServerPlayer p = owner(helper);
        ChestBlockEntity chest = chest(helper, new BlockPos(0, 1, 5));
        WorkOrder order = wallOrder(helper, p, new BlockPos(2, 1, 1));
        worker(helper, p, Job.BUILDER, new BlockPos(3, 1, 4));
        helper.runAfterDelay(200, () -> {
            helper.assertTrue(order.status() == WorkOrder.Status.WAITING, "expected waiting, was " + order.status());
            helper.assertTrue(order.waitingFor().equals("minecraft:oak_planks"), "waiting for " + order.waitingFor());
            helper.assertBlockNotPresent(Blocks.OAK_PLANKS, new BlockPos(2, 1, 1));
            chest.setItem(0, new ItemStack(Items.OAK_PLANKS, 3));
            chest.setItem(1, new ItemStack(Items.TORCH, 1));
            helper.succeedWhen(() -> helper.assertTrue(order.status() == WorkOrder.Status.DONE, "order is " + order.status()));
        });
    }

    /** Builders stay put when told to stay. */
    @GameTest(template = "floor", timeoutTicks = 200)
    public static void stayPausesTheJob(GameTestHelper helper) {
        ServerPlayer p = owner(helper);
        chest(helper, new BlockPos(0, 1, 5), new ItemStack(Items.OAK_PLANKS, 3), new ItemStack(Items.TORCH, 1));
        WorkOrder order = wallOrder(helper, p, new BlockPos(2, 1, 1));
        CreatureEntity c = worker(helper, p, Job.BUILDER, new BlockPos(3, 1, 4));
        c.setOrder(dev.primordia.core.companion.Order.STAY);
        helper.runAfterDelay(150, () -> {
            helper.assertTrue(order.placed() == 0, "placed " + order.placed() + " while staying");
            helper.succeed();
        });
    }

    /** A gatherer picks up drops around its post and puts them in the chest there. */
    @GameTest(template = "floor", timeoutTicks = 600)
    public static void gathererFillsTheChest(GameTestHelper helper) {
        ServerPlayer p = owner(helper);
        ChestBlockEntity chest = chest(helper, new BlockPos(1, 1, 1));
        worker(helper, p, Job.HAULER, new BlockPos(3, 1, 3));
        ItemEntity drop = helper.spawnItem(Items.COBBLESTONE, 5.5f, 1, 5.5f);
        drop.getItem().setCount(5);
        helper.succeedWhen(() -> helper.assertTrue(chest.countItem(Items.COBBLESTONE) == 5,
                "chest has " + chest.countItem(Items.COBBLESTONE) + " cobblestone"));
    }

    /** Orders and a creature's job survive a save. */
    @GameTest(template = "floor")
    public static void jobsAndOrdersSave(GameTestHelper helper) {
        ServerPlayer p = owner(helper);
        WorkOrder order = wallOrder(helper, p, new BlockPos(2, 1, 1));
        order.waitFor("minecraft:oak_planks");
        WorkData data = WorkData.get(helper.getLevel().getServer());
        CompoundTag saved = data.save(new CompoundTag(), helper.getLevel().registryAccess());
        helper.assertTrue(saved.getInt("DataVersion") == dev.primordia.neoforge.save.SaveFormats.WORK.current(), "not stamped");
        WorkData loaded = WorkData.FACTORY.deserializer().apply(saved, helper.getLevel().registryAccess());
        WorkOrder back = loaded.board().get(order.id()).orElse(null);
        helper.assertTrue(back != null, "order lost");
        helper.assertTrue(back.owner().equals(order.owner()) && back.x() == order.x() && back.status() == WorkOrder.Status.WAITING
                && back.waitingFor().equals("minecraft:oak_planks") && back.blueprint().equals(WALL), "order changed on load");
        order.cancel();

        CreatureEntity c = worker(helper, p, Job.GUARD, new BlockPos(3, 1, 3));
        CompoundTag tag = new CompoundTag();
        c.saveWithoutId(tag);
        CreatureEntity copy = helper.spawn(Primordia.CREATURE.get(), new BlockPos(5, 1, 5));
        copy.load(tag);
        helper.assertTrue(copy.work.job() == Job.GUARD, "job lost");
        helper.assertTrue(copy.work.post().equals(c.work.post()), "post lost");
        helper.succeed();
    }
    /**
     * A guard whose post is cleared while its post goal runs must not crash the server (0.25.12 crash: GuardPostGoal.tick
     * called post().get() on an empty post). Ticks the running goal by hand after clearing the job, as the goal selector
     * can between its stop checks.
     */
    @GameTest(template = "floor")
    public static void guardPostGoalSurvivesLostPost(GameTestHelper helper) {
        ServerPlayer p = owner(helper);
        CreatureEntity c = worker(helper, p, Job.GUARD, new BlockPos(3, 1, 3));
        var goal = c.goals().getAvailableGoals().stream().map(w -> w.getGoal())
                .filter(g -> g.getClass().getSimpleName().equals("GuardPostGoal")).findFirst().orElseThrow();
        helper.assertTrue(c.work.post().isPresent() && goal.canUse(), "a posted guard should want its post");
        goal.start();
        goal.tick();
        c.work.set(c, Job.NONE, null);
        try {
            goal.tick();
        } catch (RuntimeException e) {
            helper.fail("guard post goal crashed after its post was cleared: " + e);
            return;
        }
        helper.assertFalse(goal.canUse() || goal.canContinueToUse(), "a guard with no post should stop guarding");
        helper.succeed();
    }
}
