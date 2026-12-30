package dev.primordia.neoforge.test;

import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.neoforge.tribe.TribeGoals;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.job.Jobs;
import dev.primordia.core.companion.Order;
import dev.primordia.core.job.DayRoutine;
import dev.primordia.core.nest.NestDawn;
import dev.primordia.core.nest.NestWork;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.work.Job;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.NestKeeping;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.job.JobWheel;
import dev.primordia.neoforge.nest.CreatureMoves;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.nest.BoxMarks;
import dev.primordia.neoforge.nest.WhoRests;
import dev.primordia.neoforge.network.OpenCreaturesPayload;
import dev.primordia.neoforge.nest.NestDawnPay;
import dev.primordia.neoforge.nest.Fainting;
import dev.primordia.neoforge.nest.NestJobs;
import dev.primordia.neoforge.nest.PackSkills;
import dev.primordia.neoforge.nest.NestLedger;
import dev.primordia.neoforge.nest.NestStoresMenu;
import dev.primordia.neoforge.nest.Resident;
import dev.primordia.neoforge.nest.NestWorkTab;
import dev.primordia.neoforge.network.LookQueryPayload;
import dev.primordia.neoforge.network.NestWorkPayload;
import dev.primordia.neoforge.network.OpenWorkPayload;
import net.minecraft.core.BlockPos;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** In-game checks for the Nest as a working home (Nest system design, 22 Dec 2026). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class NestWorkGameTests {
    private NestWorkGameTests() {}

    /** Every Nest role's job file loads and says what the shipped catalogue says, and any body can be rated by it. */
    @GameTest(template = "floor", batch = "nestwork")
    public static void rolesLoadAndRateABody(GameTestHelper helper) {
        for (String role : NestRoles.ALL) {
            helper.assertTrue(Jobs.REGISTRY.all().containsKey(Primordia.MODID + ":" + role), "Job file for " + role);
            helper.assertTrue(Jobs.get(role).orElseThrow().equals(JobCatalogue.BUILTIN.get(role)), role + "'s file matches the shipped job");
        }
        var rated = Jobs.rate(Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()));
        helper.assertTrue(rated.keySet().stream().toList().equals(NestRoles.ALL), "Rated in every role");
        helper.assertTrue(rated.values().stream().allMatch(r -> r.pips() >= 0 && r.pips() <= NestRoles.MAX_PIPS), "Pips 0 to 3");
        helper.succeed();
    }

    // ---- roles at work (step 3). Each has its own batch: a Nest's ground reaches past one test's floor. -----------------

    private static final BlockPos NEST = new BlockPos(3, 1, 2), CHEST = new BlockPos(5, 1, 2);
    private static final long MORNING = 1000;

    /** An owned Nest of this level on a cleared floor in the morning, with nothing loose or wild near it. */
    static NestBlockEntity nest(GameTestHelper helper, int level) {
        for (int x = 0; x < 7; x++) for (int y = 1; y < 5; y++) for (int z = 0; z < 7; z++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        // The arenas lie close enough for a Nest to reach a chest that another test left in the next one.
        BlockPos at = helper.absolutePos(NEST);
        int reach = dev.primordia.core.nest.NestWork.CHEST_RANGE;
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-reach, -reach, -reach), at.offset(reach, reach, reach)))
            if (helper.getLevel().getBlockEntity(b) instanceof net.minecraft.world.Container) helper.getLevel().setBlockAndUpdate(b, Blocks.AIR.defaultBlockState());
        // Every mob an earlier test left near: a resident fights a monster beside it instead of working.
        for (Entity e : helper.getLevel().getEntitiesOfClass(Entity.class, new AABB(at).inflate(64),
                e -> e instanceof ItemEntity || e instanceof net.minecraft.world.entity.Mob)) e.discard();
        // Land another test's tribe or town still claims: a Builder skips every block there, and calls the plan done.
        var dim = helper.getLevel().dimension();
        var server = helper.getLevel().getServer();
        for (int dx = -32; dx <= 32; dx += 16) for (int dz = -32; dz <= 32; dz += 16) {
            BlockPos b = at.offset(dx, 0, dz);
            Claims.ownerAt(server, dim, b).ifPresent(o -> Claims.unclaim(server, Claims.chunk(dim, b), o));
        }
        helper.getLevel().setDayTime(MORNING);
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(3, 1, 5)));
        NestBlock.hatch(p);
        p.getFoodData().setFoodLevel(20);
        helper.setBlock(NEST, Primordia.NEST.get());
        NestBlockEntity nest = (NestBlockEntity) helper.getBlockEntity(NEST);
        nest.claim(p);
        Nests.setHome(p, nest);
        nest.setNestLevel(level);
        owner = p;
        return nest;
    }

    /** The player of the last {@link #nest}; read at once, since tests run on one thread. */
    static ServerPlayer owner;

    /** A creature of {@code p}'s in the pack whose body can do {@code role}. */
    static dev.primordia.core.genome.Genome worker(java.util.UUID author) {
        // The starter body with a grasping arm, so it can do every role: it eats anything, and Builders need arms.
        var g = Presets.ALL.get("starter").apply(author);
        var parts = new java.util.ArrayList<>(g.parts());
        parts.add(new dev.primordia.core.genome.PartPlacement("primordia:arm_grasper", 0.8, 90, dev.primordia.core.anim.Vec3.ZERO, 1.0, true));
        return new dev.primordia.core.genome.Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), parts, g.paint(), 1, 0);
    }

    private static CreatureEntity pack(GameTestHelper helper, ServerPlayer p, String role) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 4));
        c.setGenome(worker(p.getUUID()));
        helper.assertTrue(c.genome().map(b -> Jobs.rate(b).get(role).pips()).orElse(0) > 0, "The sample body can be a " + role);
        c.tame(p);
        c.setHealth(c.getMaxHealth()); // a hurt creature or a hungry player would eat from the Nest
        return c;
    }

    /** One that lives at the Nest, pinned to the role. */
    private static CreatureEntity resident(GameTestHelper helper, NestBlockEntity nest, ServerPlayer p, String role) {
        CreatureEntity c = pack(helper, p, role);
        helper.assertTrue(NestKeeping.settle(nest, c) == null, "Settles");
        helper.assertTrue(NestJobs.pin(nest, c.getUUID(), role), "Pinned as " + role);
        helper.assertTrue(c.work.role().equals(role) && c.order() == Order.NEST, "Has the role: " + c.work.role());
        return c;
    }

    private static ChestBlockEntity chest(GameTestHelper helper, ItemStack... items) {
        helper.setBlock(CHEST, Blocks.CHEST);
        ChestBlockEntity chest = (ChestBlockEntity) helper.getBlockEntity(CHEST);
        for (int i = 0; i < items.length; i++) chest.setItem(i, items[i]);
        return chest;
    }

    private static int count(ChestBlockEntity chest, Item item) {
        return chest.countItem(item);
    }

    /** A Gatherer picks ripe wheat, plants it again, feeds the Nest and puts the seeds in the chest. */
    @GameTest(template = "floor", batch = "nestwork_gather", timeoutTicks = 1200)
    public static void gathererFeedsTheNest(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 2);
        // With room left in its load it also gathers from the grass and water another test left outside this one's walls,
        // where it can't get to: whatever it would pick goes first.
        for (BlockPos q : BlockPos.betweenClosed(nest.getBlockPos().offset(-32, -8, -32), nest.getBlockPos().offset(32, 8, 32)))
            if (!helper.getLevel().getFluidState(q).isEmpty() || TribeGoals.harvestValue(helper.getLevel(), q, helper.getLevel().getBlockState(q)) > 0 || TribeGoals.forageValue(helper.getLevel(), q) > 0)
                helper.getLevel().setBlock(q, Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        for (int x = 0; x < 3; x++) {
            helper.setBlock(new BlockPos(x, 0, 6), Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7));
            helper.setBlock(new BlockPos(x, 1, 6), Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7));
        }
        ChestBlockEntity chest = chest(helper);
        resident(helper, nest, owner, Roles.GATHERER);
        helper.succeedWhen(() -> {
            helper.assertTrue(nest.food() >= 2, "Wheat feeds the Nest: " + nest.food());
            helper.assertTrue(count(chest, Items.WHEAT) == 0, "Food goes to the Nest first");
            for (int x = 0; x < 3; x++) helper.assertTrue(helper.getBlockState(new BlockPos(x, 1, 6)).is(Blocks.WHEAT)
                    && helper.getBlockState(new BlockPos(x, 1, 6)).getValue(CropBlock.AGE) < 7, "Picked and planted again: " + helper.getBlockState(new BlockPos(x, 1, 6)));
        });
    }

    /** A Hunter takes one of a herd, brings the meat and the bone to the Nest, and leaves enough to breed. */
    @GameTest(template = "floor", batch = "nestwork_hunt", timeoutTicks = 1200)
    public static void hunterBringsMeatAndBone(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 2);
        ChestBlockEntity chest = chest(helper);
        for (int i = 0; i < 5; i++) helper.spawn(EntityType.COW, new BlockPos(1 + i, 1, 6)).setNoAi(true);
        CreatureEntity c = resident(helper, nest, owner, Roles.HUNTER);
        helper.succeedWhen(() -> {
            helper.assertTrue(nest.food() > 0, "Meat feeds the Nest; after " + c.getTarget() + " carrying " + c.work.carriedCopy()
                    + " at " + helper.relativePos(c.blockPosition()) + " " + dev.primordia.neoforge.job.Activities.of(c.getUUID()));
            helper.assertTrue(nest.yard().store().countItem(Items.BONE) > 0 && count(chest, Items.BONE) == 0, "The bone goes to the Nest's store");
        });
    }

    /** A Hauler takes loose food to the Nest and the rest to the chest, and leaves what was only just dropped. */
    @GameTest(template = "floor", batch = "nestwork_haul", timeoutTicks = 1200)
    public static void haulerSortsWhatLiesAbout(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 1);
        ChestBlockEntity chest = chest(helper);
        CreatureEntity c = resident(helper, nest, owner, JobCatalogue.HAULER);
        helper.assertTrue(c.work.job() == Job.HAULER, "The hauling job runs under the role");
        ItemEntity log = helper.spawnItem(Items.OAK_LOG, 1, 1, 5), apple = helper.spawnItem(Items.APPLE, 1, 1, 6);
        helper.runAfterDelay(100, () -> helper.assertTrue(log.isAlive() && apple.isAlive(), "Fresh drops are left alone"));
        helper.succeedWhen(() -> {
            helper.assertTrue(count(chest, Items.OAK_LOG) == 1, "The log is in the chest");
            helper.assertTrue(nest.food() == 4, "The apple feeds the Nest: " + nest.food());
        });
    }

    /** With the Nest's store full and no chest near it a Hauler leaves goods lying, and says why. */
    @GameTest(template = "floor", batch = "nestwork_nochest", timeoutTicks = 800)
    public static void haulerSaysItNeedsAChest(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 1);
        CreatureEntity c = resident(helper, nest, owner, JobCatalogue.HAULER);
        ServerPlayer p = owner;
        for (int i = 0; i < nest.yard().store().open(); i++) nest.yard().store().setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        ItemEntity log = helper.spawnItem(Items.OAK_LOG, 1, 1, 5);
        helper.succeedWhen(() -> {
            helper.assertTrue(log.isAlive(), "The log stays where it is");
            if (c.getTarget() != null) c.getTarget().discard(); // a wild creature that wandered in after the ground was cleared
            var look = LookQueryPayload.answer(p, c.getId()).orElseThrow();
            helper.assertTrue(look.role().equals(JobCatalogue.HAULER) && look.reason().equals(NestJobs.NO_CHEST), "The Look card says why: " + look + "; the log is " + log.getAge() + " ticks old at " + helper.relativeVec(log.position()) + ", the Hauler at " + helper.relativeVec(c.position()) + ", and it fights " + c.getTarget());
        });
    }

    /** Whoever looks at a Nest reads whose it is and how full, and nobody reads one from afar. */
    @GameTest(template = "floor", batch = "nestwork_look", timeoutTicks = 100)
    public static void aNestSaysHowItStands(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 2);
        nest.addFood(12);
        ServerPlayer p = owner;
        p.moveTo(nest.getBlockPos().getCenter().add(0, 0, 3));
        var a = dev.primordia.neoforge.network.LookNest.answer(p, nest.getBlockPos()).orElseThrow();
        helper.assertTrue(a.yours() && a.owner().equals(nest.ownerName()) && a.food() == nest.food() && a.residents() == nest.residentCount() && a.room() == nest.residentCapacity(), "It tells its owner: " + a);
        helper.assertTrue(dev.primordia.neoforge.network.LookNest.answer(p, nest.getBlockPos().above()).isEmpty(), "Air has nothing to say");
        p.moveTo(nest.getBlockPos().getCenter().add(0, 0, 60));
        helper.assertTrue(dev.primordia.neoforge.network.LookNest.answer(p, nest.getBlockPos()).isEmpty(), "Too far to be looked at");
        helper.succeed();
    }

    /** Who and what a pop-up is about comes through the network with it, and a creature's news has that creature. */
    @GameTest(template = "floor", batch = "nestwork_look")
    public static void aPopUpBringsWhoItIsAbout(GameTestHelper helper) {
        CreatureEntity c = resident(helper, nest(helper, 3), owner, Roles.BUILDER);
        var body = c.genome().orElseThrow();
        var sent = new dev.primordia.neoforge.network.NotifyToastPayload("alert.raid", net.minecraft.network.chat.Component.literal("They are coming"), net.minecraft.network.chat.Component.empty(),
                new ItemStack(Items.TORCH), true, new dev.primordia.neoforge.network.NotifyToastPayload.Scene(java.util.List.of(body, body), "primordia:detail_tail_club", 40));
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), helper.getLevel().registryAccess());
        dev.primordia.neoforge.network.NotifyToastPayload.STREAM_CODEC.encode(buf, sent);
        var got = dev.primordia.neoforge.network.NotifyToastPayload.STREAM_CODEC.decode(buf);
        helper.assertTrue(got.scene().equals(sent.scene()) && got.alert() && got.icon().is(Items.TORCH) && buf.readableBytes() == 0, "It arrives as it was sent: " + got);
        helper.succeed();
    }

    /** A Builder raises a plan in the Nest's ground from the chests near the Nest. */
    @GameTest(template = "floor", batch = "nestwork_build", timeoutTicks = 1600)
    public static void builderBuildsNearTheNest(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 3);
        chest(helper, new ItemStack(Items.OAK_PLANKS, 8), new ItemStack(Items.TORCH, 4));
        CreatureEntity c = resident(helper, nest, owner, Roles.BUILDER);
        // Earlier tests move the clock to other days, and a dawn that passes while this test runs would find an empty
        // Nest and leave the Builder unfed, resting: stock it, as a real Nest would be.
        nest.setFood(100);
        WorkGameTests.ensureWall();
        BlockPos o = helper.absolutePos(new BlockPos(1, 1, 6));
        // An open order an earlier test left in a neighbouring arena lies in this Nest's ground too, and the Builder
        // would go to the nearer one: close them, so the test doesn't hang on which tests ran before it.
        var level = helper.getLevel();
        var board = dev.primordia.neoforge.work.WorkData.get(level.getServer()).board();
        String dim = helper.getLevel().dimension().location().toString();
        for (var left : board.all())
            if (left.status().open() && left.dimension().equals(dim) && left.distanceSq(o.getX(), o.getY(), o.getZ()) < 96 * 96) left.cancel();
        // So does land an earlier test claimed and left: nobody else's Builder may touch it, and the order would close unbuilt.
        for (int x = 0; x < 3; x++) {
            BlockPos at = o.east(x);
            dev.primordia.neoforge.claim.Claims.ownerAt(level.getServer(), level.dimension(), at).ifPresent(left ->
                    dev.primordia.neoforge.claim.Claims.unclaim(level.getServer(), dev.primordia.neoforge.claim.Claims.chunk(level.dimension(), at), left));
        }
        var order = new dev.primordia.core.work.WorkOrder(java.util.UUID.randomUUID(), dev.primordia.core.ownership.Owner.player(owner.getUUID()), WorkGameTests.WALL,
                helper.getLevel().dimension().location().toString(), o.getX(), o.getY(), o.getZ(), 0, false);
        helper.assertTrue(dev.primordia.neoforge.work.WorkData.get(helper.getLevel().getServer()).board().add(order, 1).isEmpty(), "Order taken");
        helper.assertTrue(NestJobs.builds(c, o) && !NestJobs.builds(c, o.offset(200, 0, 0)), "Builds in the Nest's ground only");
        helper.succeedWhen(() -> {
            for (int x = 1; x < 4; x++)
                helper.assertTrue(helper.getBlockState(new BlockPos(x, 1, 6)).is(Blocks.OAK_PLANKS), "Planks at " + x + ",1,6; the Builder is at " + helper.relativeVec(c.position())
                        + " on " + board.assignment(c.getUUID()).flatMap(board::get).map(w -> w.x() + "," + w.y() + "," + w.z() + " " + w.status()).orElse("nothing") + ", target " + c.getTarget()
                        + "; order " + order.status() + " " + order.waitingFor() + ", working " + NestJobs.does(c, Roles.BUILDER) + ", unfed " + nest.isUnfed(c.getUUID())
                        + ", day time " + helper.getLevel().getDayTime() + ", job " + c.work.job());
        });
    }

    /** Guards answer for the whole ground, the others only for themselves; a Guard walks by day and stands watch at dusk. */
    @GameTest(template = "floor", batch = "nestwork_guard")
    public static void guardsHoldTheGround(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 1);
        CreatureEntity guard = resident(helper, nest, owner, Roles.GUARD), hauler = resident(helper, nest, owner, JobCatalogue.HAULER);
        guard.setNoAi(true);
        hauler.setNoAi(true);
        var zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(5, 1, 5));
        zombie.setNoAi(true);
        zombie.moveTo(Vec3.atCenterOf(nest.getBlockPos()).add(12, 0, 0));
        helper.assertTrue(NestKeeping.guards(guard, zombie), "The Guard goes for it");
        helper.assertFalse(NestKeeping.guards(hauler, zombie), "The Hauler keeps working");
        zombie.moveTo(hauler.position().add(3, 0, 0));
        helper.assertTrue(NestKeeping.guards(hauler, zombie), "A Hauler defends itself");
        zombie.discard();
        helper.assertTrue(dev.primordia.neoforge.nest.NestGoals.patrols(guard), "On patrol by day");
        helper.getLevel().setDayTime(DayRoutine.DUSK_FROM + 100);
        helper.assertFalse(dev.primordia.neoforge.nest.NestGoals.patrols(guard), "At its post from dusk");
        helper.getLevel().setDayTime(MORNING);
        helper.succeed();
    }

    /** Dawn brings one meal each; who misses out rests until there is food, and nobody is charged for days before roles. */
    @GameTest(template = "floor", batch = "nestwork_meals")
    public static void dawnMealsAndGoingWithout(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 1);
        CreatureEntity a = resident(helper, nest, owner, Roles.GUARD), b = resident(helper, nest, owner, JobCatalogue.HAULER);
        a.setNoAi(true);
        b.setNoAi(true);
        var level = helper.getLevel();
        nest.addFood(NestWork.MEAL);
        NestDawnPay.pass(level.getServer());
        helper.assertTrue(nest.food() == NestWork.MEAL, "The first day is free");
        level.setDayTime(MORNING + DayRoutine.DAY);
        NestDawnPay.pass(level.getServer());
        helper.assertTrue(nest.food() == 0 && nest.unfed().size() == 1, "One meal, one goes without: " + nest.unfed());
        CreatureEntity hungry = nest.isUnfed(a.getUUID()) ? a : b, full = hungry == a ? b : a;
        helper.assertFalse(NestJobs.does(hungry, hungry.work.role()), "The unfed one rests");
        helper.assertTrue(NestJobs.does(full, full.work.role()), "The fed one works");
        var saved = nest.saveWithFullMetadata(level.registryAccess());
        nest.loadWithComponents(saved, level.registryAccess());
        helper.assertTrue(nest.isUnfed(hungry.getUUID()) && nest.residents().get(a.getUUID()).pinned()
                && nest.residents().get(a.getUUID()).working().equals(Roles.GUARD), "Meals, pins and roles are saved");
        nest.addFood(NestWork.MEAL + 1);
        NestJobs.tick(level, nest);
        helper.assertTrue(nest.unfed().isEmpty() && nest.food() == 1, "Fed as soon as food comes");
        level.setDayTime(MORNING);
        helper.succeed();
    }

    private static String asleep(GameTestHelper helper, CreatureEntity c) {
        return "at " + helper.relativePos(c.blockPosition()) + ", " + c.activity() + ", " + c.work + ", time " + helper.getLevel().getDayTime() + ", age " + c.tickCount + ", health " + c.getHealth()
                + ", target " + c.getTarget() + ", hurt by " + c.getLastHurtByMob() + ", goals " + c.goalSelector.getAvailableGoals().stream().filter(g -> g.isRunning()).map(g -> g.getGoal().getClass().getSimpleName()).toList();
    }

    /** At night residents lie down on the Straw Beds in the ground, and a bed mends them. */
    @GameTest(template = "floor", batch = "nestwork_night", timeoutTicks = 800)
    public static void residentsSleepOnStrawBeds(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 1);
        BlockPos bed = new BlockPos(1, 1, 5);
        helper.setBlock(bed, dev.primordia.neoforge.tribe.TribePaint.STRAW_BED.get());
        CreatureEntity c = resident(helper, nest, owner, JobCatalogue.HAULER);
        c.setHealth(c.getMaxHealth() / 2);
        float hurt = c.getHealth();
        helper.getLevel().setDayTime(16_000);
        helper.succeedWhen(() -> {
            // A tribe of the test before this one may still send somebody by, whom a resident fights instead of sleeping.
            for (var other : helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, c.getBoundingBox().inflate(64), e -> e != c)) other.discard();
            helper.assertTrue(c.position().distanceTo(Vec3.atBottomCenterOf(helper.absolutePos(bed))) < 2.5, "On its bed: " + asleep(helper, c));
            helper.assertTrue(c.getHealth() > hurt, "Mends asleep: " + asleep(helper, c));
            helper.getLevel().setDayTime(MORNING);
        });
    }

    /** One that already lies on the ground gets up and goes to a bed laid later, though the Nest stands in its way. */
    @GameTest(template = "floor", batch = "nestwork_late_bed", timeoutTicks = 900)
    public static void residentsMoveToABedLaidLater(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 1);
        CreatureEntity c = resident(helper, nest, owner, JobCatalogue.HAULER);
        helper.getLevel().setDayTime(16_000);
        // Beds that other tests left in this Nest's ground.
        for (BlockPos b : NestJobs.find(helper.getLevel(), nest.getBlockPos(), nest.radius(), 12, x -> x.is(dev.primordia.neoforge.tribe.TribePaint.STRAW_BED.get()), 128))
            helper.getLevel().setBlockAndUpdate(b, Blocks.AIR.defaultBlockState());
        BlockPos bed = new BlockPos(3, 0, 17);
        helper.runAfterDelay(250, () -> helper.setBlock(bed, dev.primordia.neoforge.tribe.TribePaint.STRAW_BED.get()));
        helper.startSequence().thenIdle(251).thenWaitUntil(() ->
                helper.assertTrue(c.position().distanceTo(Vec3.atBottomCenterOf(helper.absolutePos(bed))) < 2.3,
                        "On its bed, not at " + helper.relativeVec(c.position()) + " doing " + c.activity() + ", " + dev.primordia.neoforge.job.Activities.of(c.getUUID()) + ", after " + c.getTarget() + ", hurt by " + c.getLastHurtByMob()))
                .thenExecute(() -> helper.getLevel().setDayTime(MORNING)).thenSucceed();
    }

    /** A role stays with a creature between Nest, pack and storage; its Nest's goods don't. */
    @GameTest(template = "floor", batch = "nestwork_role")
    public static void aRoleGoesWithTheCreature(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 2);
        ServerPlayer p = owner;
        CreatureEntity c = resident(helper, nest, p, Roles.GATHERER);
        c.setNoAi(true);
        java.util.UUID id = c.getUUID();
        int pack = OpenCreaturesPayload.PACK, here = OpenCreaturesPayload.NEST, store = OpenCreaturesPayload.STORAGE;
        c.work.carry(new ItemStack(Items.WHEAT, 3));
        c.work.carry(new ItemStack(Items.WHEAT, 2));
        helper.assertTrue(c.work.carriedCount() == 5, "Carries five");
        helper.assertTrue(CreatureMoves.tryMove(p, nest, id, here, pack) == null && c.work.carriedCount() == 0 && c.work.pin().equals(Roles.GATHERER),
                "To the pack: role kept, load left");
        helper.assertTrue(CreatureMoves.tryMove(p, nest, id, pack, store) == null && CreatureMoves.tryMove(p, nest, id, store, here) == null, "Stored and back");
        CreatureEntity back = (CreatureEntity) helper.getLevel().getEntity(id);
        NestJobs.assign(nest);
        helper.assertTrue(back.work.role().equals(Roles.GATHERER) && nest.residents().get(id).pinned(), "Still a pinned Gatherer");
        helper.succeed();
    }

    /** The whistle's wheel is the same for pack and Nest: roles the body can do, with pips; a pick pins a resident. */
    @GameTest(template = "floor", batch = "nestwork_wheel")
    public static void oneWheelForPackAndNest(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 1);
        ServerPlayer p = owner;
        CreatureEntity c = pack(helper, p, Roles.GATHERER);
        c.setNoAi(true);
        var wheel = JobWheel.wheel(p, c).orElseThrow();
        helper.assertTrue(wheel.options().get(0).job().equals(Roles.IDLE) && wheel.options().stream().anyMatch(o -> o.job().equals(Roles.GATHERER) && o.pips() > 0),
                "The pack wheel: " + wheel);
        helper.assertTrue(JobWheel.pick(p, c.getId(), JobCatalogue.HAULER) && c.work.job() == Job.HAULER, "A pack Hauler hauls round its post, as before");
        helper.assertTrue(JobWheel.pick(p, c.getId(), Roles.GATHERER) && c.work.job() == Job.NONE && c.work.pin().equals(Roles.GATHERER), "A Gatherer waits for a Nest");
        helper.assertTrue(NestKeeping.settle(nest, c) == null, "Settles");
        NestJobs.assign(nest);
        helper.assertTrue(NestRoles.opensAt(c.work.role()) == 1 && nest.residents().get(c.getUUID()).pinned(),
                "Gathering opens at level 2: until then it helps with something open");
        var home = JobWheel.wheel(p, c).orElseThrow();
        helper.assertTrue(home.options().stream().allMatch(o -> NestRoles.opensAt(o.job()) == 1), "Only open roles at the Nest: " + home);
        nest.setNestLevel(2);
        NestJobs.assign(nest);
        helper.assertTrue(c.work.role().equals(Roles.GATHERER), "It starts when the role opens");
        helper.assertTrue(JobWheel.pick(p, c.getId(), Roles.GUARD) && c.work.role().equals(Roles.GUARD) && c.work.job() == Job.GUARD, "Pinned as Guard from the wheel");
        helper.assertTrue(JobWheel.pick(p, c.getId(), "") && !nest.residents().get(c.getUUID()).pinned(), "Handed back to Auto");
        helper.succeed();
    }

    /** The Work tab: brings a pack creature into a role, pins, unpins, turns Auto off, refuses locked roles, and reaches the client. */
    @GameTest(template = "floor", batch = "nestwork_tab")
    public static void workTabGivesRoles(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 2);
        ServerPlayer p = owner;
        CreatureEntity c = pack(helper, p, Roles.GATHERER);
        c.setNoAi(true);
        BlockPos at = nest.getBlockPos();
        p.moveTo(Vec3.atCenterOf(at).add(1, 0, 1));
        NestWorkTab.act(p, new NestWorkPayload(at, c.getUUID(), OpenCreaturesPayload.PACK, JobCatalogue.SCOUT));
        helper.assertFalse(nest.hasResident(c.getUUID()), "A locked role moves nobody");
        NestWorkTab.act(p, new NestWorkPayload(at, c.getUUID(), OpenCreaturesPayload.PACK, Roles.GATHERER));
        helper.assertTrue(nest.hasResident(c.getUUID()) && c.work.role().equals(Roles.GATHERER), "Brought in as a Gatherer");
        OpenWorkPayload view = NestWorkTab.view(p, nest);
        helper.assertTrue(view.worker(c.getUUID()).orElseThrow().pinned() && view.rows().stream().anyMatch(r -> r.id().equals(c.getUUID())
                && r.role().equals(Roles.GATHERER) && r.place() == OpenCreaturesPayload.NEST), "The tab shows it: " + view.workers());
        var buf = io.netty.buffer.Unpooled.buffer();
        OpenWorkPayload.STREAM_CODEC.encode(buf, view);
        OpenWorkPayload got = OpenWorkPayload.STREAM_CODEC.decode(buf);
        helper.assertTrue(got.workers().equals(view.workers()) && got.rows().size() == view.rows().size() && got.rows().get(0).role().equals(view.rows().get(0).role())
                && got.auto() && buf.readableBytes() == 0, "Reaches the client whole");
        NestWorkTab.act(p, NestWorkPayload.auto(at, false));
        NestWorkTab.act(p, new NestWorkPayload(at, c.getUUID(), OpenCreaturesPayload.NEST, ""));
        helper.assertTrue(!nest.auto() && !nest.residents().get(c.getUUID()).pinned() && c.work.role().equals(Roles.GATHERER), "Auto off: it keeps what it had");
        var stranger = TestPlayers.mock(helper);
        stranger.moveTo(Vec3.atCenterOf(at).add(1, 0, 1));
        NestWorkTab.act(stranger, NestWorkPayload.auto(at, true));
        helper.assertFalse(nest.auto(), "Only the owner decides");
        helper.succeed();
    }

    /** A resident given a job before Nests had roles keeps it, as its owner's pick. */
    @GameTest(template = "floor", batch = "nestwork_old")
    public static void oldJobsBecomePins(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 1);
        CreatureEntity c = pack(helper, owner, JobCatalogue.HAULER);
        c.setNoAi(true);
        helper.assertTrue(NestKeeping.settle(nest, c) == null, "Settles");
        nest.setPin(c.getUUID(), "");
        nest.setWorking(c.getUUID(), "");
        c.work.setRole("");
        c.work.setPin("");
        c.work.set(c, Job.HAULER, nest.getBlockPos());
        NestJobs.sync(nest, c);
        NestJobs.assign(nest);
        helper.assertTrue(c.work.role().equals(JobCatalogue.HAULER) && nest.residents().get(c.getUUID()).pinned(), "Still a Hauler, pinned");
        helper.succeed();
    }

    // ---- dawn pay, the land and the store (step 4) ---------------------------------------------------------------------

    /** A Nest nobody is near, known to the ledger only, with one resident for each role. */
    private static net.minecraft.core.GlobalPos farNest(GameTestHelper helper, ServerPlayer p, int dx, int food, String... roles) {
        var at = net.minecraft.core.GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(NEST).offset(dx, 0, 100_000));
        var living = new java.util.ArrayList<Resident>();
        for (String role : roles) {
            CreatureEntity c = pack(helper, p, role);
            living.add(new Resident(c.getUUID(), "Worker " + role, c.genome(), role, true, role));
            c.discard();
        }
        NestLedger.enter(p.server, at, new NestLedger.Entry(p.getUUID(), food, 2, "nest", living, 3, "minecraft:forest"));
        NestLedger.yard(p.server, at).set(new NestDawn.Land(java.util.Map.of(Roles.GATHERER, java.util.Map.of("minecraft:wheat", 40),
                Roles.BUILDER, java.util.Map.of("minecraft:oak_log", 9)), ""), NestWork.mealDay(helper.getLevel().getDayTime()));
        return at;
    }

    private static void forget(GameTestHelper helper, net.minecraft.core.GlobalPos... far) {
        for (var at : far) NestLedger.forget(helper.getLevel(), at.pos());
        helper.getLevel().setDayTime(MORNING);
    }

    /** A far Nest pays at dawn without its chunk loading: food and goods in, meals out, and a tally for the morning. */
    @GameTest(template = "floor", batch = "nestdawn_far")
    public static void farNestPaysAtDawn(GameTestHelper helper) {
        nest(helper, 1);
        ServerPlayer p = owner;
        var level = helper.getLevel();
        var at = farNest(helper, p, 0, 0, Roles.GATHERER, Roles.BUILDER);
        level.setDayTime(MORNING + DayRoutine.DAY);
        NestDawnPay.pass(p.server);
        var yard = NestLedger.yard(p.server, at);
        int logs = yard.store().countItem(Items.OAK_LOG), food = NestLedger.owned(p).get(at).food(), in = yard.morning().getOrDefault("food", 0);
        helper.assertTrue(logs > 0 && yard.morning().get("minecraft:oak_log") == logs, "The Builder's logs are in the store: " + yard.morning());
        helper.assertTrue(in > 0 && food == in - NestWork.MEAL * (2 - yard.unfed().size()), "Wheat in, meals out: " + in + " in, " + food + " left, unfed " + yard.unfed());
        helper.assertFalse(level.isLoaded(at.pos()), "No chunk was loaded for it");
        NestDawnPay.pass(p.server);
        helper.assertTrue(yard.store().countItem(Items.OAK_LOG) == logs, "Once a dawn");
        var reg = level.registryAccess();
        var tag = NestLedger.get(p.server).save(new net.minecraft.nbt.CompoundTag(), reg);
        helper.assertTrue(tag.toString().contains("oak_log"), "The store is saved with the ledger");
        var again = NestLedger.FACTORY.deserializer().apply(tag, reg);
        helper.assertTrue(again.save(new net.minecraft.nbt.CompoundTag(), reg).equals(tag), "Saved, loaded and saved the same");
        forget(helper, at);
        helper.succeed();
    }

    /** An outpost's Hauler takes its goods to the home Nest each dawn; without one they wait there. */
    @GameTest(template = "floor", batch = "nestdawn_outpost")
    public static void haulersBringOutpostGoodsHome(GameTestHelper helper) {
        NestBlockEntity home = nest(helper, 3);
        ServerPlayer p = owner;
        var with = farNest(helper, p, 0, 60, Roles.BUILDER, JobCatalogue.HAULER);
        var without = farNest(helper, p, 1000, 60, Roles.BUILDER);
        // The home's own dawn comes too: it has nobody, so whatever it gets was carried there.
        NestDawnPay.pass(p.server);
        helper.getLevel().setDayTime(MORNING + DayRoutine.DAY);
        NestDawnPay.pass(p.server);
        int here = home.yard().store().countItem(Items.OAK_LOG);
        helper.assertTrue(here > 0 && NestLedger.yard(p.server, with).store().isEmpty(), "Carried home: " + here);
        helper.assertTrue(NestLedger.yard(p.server, without).store().countItem(Items.OAK_LOG) == here, "No Hauler: they wait");
        helper.assertTrue(home.yard().morning().getOrDefault("minecraft:oak_log", 0) == here && NestLedger.yard(p.server, with).morning().get("minecraft:oak_log") == null,
                "Told once, where they ended up");
        var cards = dev.primordia.neoforge.nest.NestList.cards(p, p.blockPosition());
        helper.assertTrue(cards.stream().anyMatch(c -> c.at().equals(without) && !c.hauler() && c.waiting() == here)
                && cards.stream().anyMatch(c -> c.at().equals(with) && c.hauler()), "The Nests tab says so");
        forget(helper, with, without);
        helper.succeed();
    }

    /** A Nest you stayed near all day isn't paid twice; food changed while it was away is taken over when it loads. */
    @GameTest(template = "floor", batch = "nestdawn_near")
    public static void watchedDaysAreNotPaidTwice(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 3);
        ServerPlayer p = owner;
        var level = helper.getLevel();
        CreatureEntity c = resident(helper, nest, p, Roles.BUILDER);
        c.setNoAi(true);
        nest.addFood(100);
        var land = new NestDawn.Land(java.util.Map.of(Roles.BUILDER, java.util.Map.of("minecraft:oak_log", 9)), "");
        nest.yard().set(land, NestWork.mealDay(MORNING));
        NestDawnPay.watched(level, nest.yard(), NestDawn.WORK_TICKS);
        level.setDayTime(MORNING + DayRoutine.DAY);
        NestDawnPay.pass(p.server);
        helper.assertTrue(nest.yard().store().isEmpty() && nest.food() == 100 - NestWork.MEAL, "Watched all day: only the meal");
        level.setDayTime(MORNING + 2 * DayRoutine.DAY);
        NestDawnPay.pass(p.server);
        helper.assertTrue(nest.yard().store().countItem(Items.OAK_LOG) > 0, "Away all day: paid");
        NestLedger.owe(p.server, net.minecraft.core.GlobalPos.of(level.dimension(), nest.getBlockPos()), 33);
        nest.onLoad();
        helper.assertTrue(nest.food() == 33, "Takes over the ledger's food when it loads: " + nest.food());
        level.setDayTime(MORNING);
        helper.succeed();
    }

    /** The Work tab says what the land gives; the store opens by level, shows as a tab, and spills when the Nest breaks. */
    @GameTest(template = "floor", batch = "nestdawn_store")
    public static void landAndStore(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 2);
        ServerPlayer p = owner;
        helper.setBlock(new BlockPos(1, 0, 6), Blocks.FARMLAND);
        helper.setBlock(new BlockPos(1, 1, 6), Blocks.WHEAT);
        for (int i = 0; i < 4; i++) helper.spawn(EntityType.COW, new BlockPos(1 + i, 1, 5)).setNoAi(true);
        nest.yard().set(NestDawn.Land.UNSEEN, NestWork.mealDay(MORNING));
        NestJobs.tick(helper.getLevel(), nest);
        var gives = NestWorkTab.view(p, nest).ground().gives();
        helper.assertTrue(gives.get(Roles.GATHERER).contains("minecraft:wheat") && gives.get(Roles.HUNTER).contains("minecraft:beef")
                && gives.get(Roles.HUNTER).contains("minecraft:leather"), "What this land gives: " + gives);
        helper.assertTrue(nest.yard().store().open() == 9, "One row at level 2");
        nest.setNestLevel(3);
        helper.assertTrue(nest.yard().store().open() == 18, "Two rows at level 3");
        nest.yard().store().setItem(0, new ItemStack(Items.OAK_LOG, 5));
        p.moveTo(Vec3.atCenterOf(nest.getBlockPos()).add(1, 0, 1));
        NestStoresMenu menu = NestStoresMenu.of(1, p.getInventory(), nest, NestStoresMenu.view(p, nest)); // a mock player has no screen to open
        p.containerMenu = menu;
        helper.assertTrue(menu.open == 18 && menu.stillValid(p), "The Stores tab shows two rows");
        p.containerMenu.quickMoveStack(p, 0);
        helper.assertTrue(p.getInventory().countItem(Items.OAK_LOG) == 5 && nest.yard().store().isEmpty(), "Takes goods out");
        NestBlock.action(p, nest.getBlockPos(), dev.primordia.neoforge.network.NestActionPayload.BACK);
        helper.assertFalse(p.containerMenu instanceof NestStoresMenu, "Another tab closes it");
        nest.yard().store().setItem(0, new ItemStack(Items.OAK_LOG, 7));
        helper.setBlock(NEST, Blocks.AIR);
        helper.assertItemEntityCountIs(Items.OAK_LOG, NEST, 3, 7);
        helper.setBlock(new BlockPos(1, 1, 6), Blocks.AIR);
        helper.succeed();
    }

    /** With its store over half full, a Hauler moves goods on into the chest. */
    @GameTest(template = "floor", batch = "nestdawn_overflow", timeoutTicks = 800)
    public static void haulerMovesTheOverflow(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 1);
        ChestBlockEntity chest = chest(helper);
        var store = nest.yard().store();
        for (int i = 0; i < 7; i++) store.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        resident(helper, nest, owner, JobCatalogue.HAULER);
        helper.succeedWhen(() -> {
            helper.assertTrue(store.used() * 2 <= store.open(), "Room in the store again: " + store.used());
            helper.assertTrue(count(chest, Items.COBBLESTONE) + store.items() >= 7 * 64 - 64 && count(chest, Items.COBBLESTONE) > 0, "Nothing lost");
        });
    }

    // ---- needs, goals and looks (step 5) -----------------------------------------------------------------------------

    /** Food for a day, a bed for everyone and no raid to fear at dawn: Thriving, and the day's work goes a quarter faster. */
    @GameTest(template = "floor", batch = "nestneeds_thriving")
    public static void needsMetAtDawnThrives(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 3);
        ServerPlayer p = owner;
        CreatureEntity c = resident(helper, nest, p, Roles.BUILDER);
        var yard = nest.yard();
        double before = dev.primordia.neoforge.nest.NestCare.speed(c);
        nest.setFood(50);
        yard.set(NestDawn.Land.UNSEEN, NestWork.mealDay(MORNING) - 1);
        NestDawnPay.pass(p.server);
        helper.assertTrue(!yard.thriving() && dev.primordia.neoforge.nest.NestCare.look(nest).shortOf().orElseThrow() == dev.primordia.core.nest.NestNeeds.Need.BEDS, "No bed, so not Thriving");
        helper.setBlock(new BlockPos(1, 1, 1), dev.primordia.neoforge.tribe.TribePaint.STRAW_BED.get());
        var look = dev.primordia.neoforge.nest.NestCare.look(nest);
        helper.assertTrue(look.beds() == 1 && look.thrives(), "The bed is counted at once: " + look);
        helper.getLevel().setDayTime(MORNING + DayRoutine.DAY);
        NestDawnPay.pass(p.server);
        helper.assertTrue(yard.thriving() && before == 1 && dev.primordia.neoforge.nest.NestCare.speed(c) == 1.25, "Thriving at the next dawn, and faster");
        helper.assertTrue(NestDawn.made(java.util.List.of(), yard.land(), 1, 1.25).isEmpty(), "Nothing from nobody");
        helper.getLevel().setDayTime(MORNING);
        helper.succeed();
    }

    /** A Nest nobody is near keeps count too: a Guard's nights, and Thriving from the beds it was last seen with. */
    @GameTest(template = "floor", batch = "nestneeds_far")
    public static void farNestCountsItsNights(GameTestHelper helper) {
        nest(helper, 1);
        ServerPlayer p = owner;
        var at = farNest(helper, p, 0, 0, Roles.GUARD);
        NestLedger.owe(p.server, at, 60);
        for (int d = 1; d <= 2; d++) {
            helper.getLevel().setDayTime(MORNING + d * DayRoutine.DAY);
            NestDawnPay.pass(p.server);
        }
        var saved = NestLedger.get(p.server).save(new net.minecraft.nbt.CompoundTag(), helper.getLevel().registryAccess()).toString();
        helper.assertTrue(saved.contains("GuardNights:2"), "Two nights guarded, and saved");
        helper.assertFalse(NestLedger.yard(p.server, at).thriving(), "No bed was ever seen there");
        forget(helper, at);
        helper.succeed();
    }

    /** What counts for a Nest's goals: its owner's deeds as a creature, a raid held off, an egg hatched in its ground. */
    @GameTest(template = "floor", batch = "nestneeds_deeds")
    public static void deedsCountTowardsLevels(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 3);
        ServerPlayer p = owner;
        CreatureEntity c = resident(helper, nest, p, Roles.BUILDER);
        var first = dev.primordia.neoforge.nest.NestUpgrades.goals(p, nest);
        helper.assertTrue(first.stream().noneMatch(dev.primordia.core.nest.NestGrowth.Goal::met), "Nothing done yet: " + first);
        BlockPos fossil = helper.absolutePos(new BlockPos(6, 1, 6));
        for (int i = 0; i < 3; i++) dev.primordia.neoforge.progress.Progression.openFossil(p, helper.getLevel(), fossil);
        dev.primordia.neoforge.data.Journals.tally(p, dev.primordia.core.journal.JournalExtras.MIGRATIONS);
        nest.yard().set(NestDawn.Land.UNSEEN, NestWork.mealDay(MORNING));
        var raid = dev.primordia.neoforge.nest.Raids.start(p, nest, "test:raider", "Raider", c.genome().orElseThrow(), 0);
        dev.primordia.neoforge.nest.Raids.tickAll(p.server);
        raid.leader().tame(p); // impressed: called off
        dev.primordia.neoforge.nest.Raids.tickAll(p.server);
        helper.assertTrue(raid.outcome == dev.primordia.neoforge.nest.Raids.Outcome.CALMED, "Outcome " + raid.outcome);
        for (CreatureEntity r : raid.raiders) r.discard();
        var goals = dev.primordia.neoforge.nest.NestUpgrades.goals(p, nest);
        helper.assertTrue(goals.stream().allMatch(dev.primordia.core.nest.NestGrowth.Goal::met), "Dug, moved and held off: " + goals);
        helper.getLevel().setDayTime(MORNING + DayRoutine.DAY);
        NestDawnPay.pass(p.server);
        helper.assertTrue(nest.yard().raidMorning().equals(dev.primordia.neoforge.nest.NestYard.HELD), "Told next morning");
        nest.setNestLevel(4);
        dev.primordia.neoforge.nest.NestCare.hatched(helper.getLevel(), nest.getBlockPos().offset(200, 0, 0), p.getUUID());
        helper.assertTrue(dev.primordia.neoforge.nest.NestUpgrades.goals(p, nest).stream().noneMatch(g -> g.key().equals("hatch") && g.met()), "Not one hatched far off");
        dev.primordia.neoforge.nest.NestCare.hatched(helper.getLevel(), nest.getBlockPos().east(), p.getUUID());
        helper.assertTrue(dev.primordia.neoforge.nest.NestUpgrades.goals(p, nest).stream().anyMatch(g -> g.key().equals("hatch") && g.met()), "One hatched here counts");
        helper.getLevel().setDayTime(MORNING);
        helper.succeed();
    }

    /** Befriending counts at once: how many, of how many species, and one born to a role. */
    @GameTest(template = "floor", batch = "nestneeds_friends")
    public static void friendsCountTowardsLevels(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 1);
        ServerPlayer p = owner;
        for (String kind : new String[]{"test:a", "test:a", "test:b"}) dev.primordia.neoforge.data.Journals.befriended(p, kind, kind);
        dev.primordia.neoforge.data.Journals.met(p, "test:c", "C");
        helper.assertTrue(goal(p, nest, "befriend").met() && goal(p, nest, "meet").met(), "Two friends, three species met");
        nest.setNestLevel(2);
        helper.assertTrue(goal(p, nest, "kinds").met() && !goal(p, nest, "alpha").met(), "Two kinds of friend, no alpha yet");
        dev.primordia.neoforge.data.Journals.note(p, dev.primordia.core.journal.Chronicle.Kind.BEAST, "Old Tusk", "alpha");
        helper.assertTrue(goal(p, nest, "alpha").met(), "An alpha in the Chronicle counts, whenever it was");
        nest.setNestLevel(4);
        CreatureEntity c = pack(helper, p, Roles.BUILDER);
        c.work.setDays(java.util.Map.of());
        boolean born = Jobs.rate(c.genome().orElseThrow()).values().stream().anyMatch(r -> r.pips() >= 3);
        helper.assertTrue(goal(p, nest, "born").met() == born, "A friend born to a role counts");
        dev.primordia.neoforge.data.Journals.tally(p, dev.primordia.core.journal.JournalExtras.BORN_FRIENDS);
        helper.assertTrue(goal(p, nest, "born").met(), "And is remembered after it has gone");
        c.discard();
        helper.succeed();
    }

    private static dev.primordia.core.nest.NestGrowth.Goal goal(ServerPlayer p, NestBlockEntity nest, String key) {
        return dev.primordia.neoforge.nest.NestUpgrades.goals(p, nest).stream().filter(g -> g.key().equals(key)).findFirst().orElseThrow();
    }

    /** The block wears its level, and a Nest whose block fell behind catches up; it stays its owner's Nest throughout. */
    @GameTest(template = "floor", batch = "nestneeds_looks", timeoutTicks = 200)
    public static void blockLooksItsLevel(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 1);
        for (int l = 1; l <= 5; l++) {
            nest.setNestLevel(l);
            helper.assertTrue(helper.getBlockState(NEST).getValue(NestBlock.LEVEL) == l && helper.getBlockEntity(NEST) == nest, "Level " + l);
        }
        helper.getLevel().setBlock(nest.getBlockPos(), helper.getBlockState(NEST).setValue(NestBlock.LEVEL, 1), 3);
        helper.succeedWhen(() -> helper.assertTrue(helper.getBlockState(NEST).getValue(NestBlock.LEVEL) == 5 && nest.isOwner(owner), "Catches up"));
    }

    // ---- the Scout, the Healer and long service (step 6) ----------------------------------------------------------------

    /** A Scout tells of one place each dawn, you follow it by going there, and it pays no DNA. */
    @GameTest(template = "floor", batch = "nestscout_lead")
    public static void scoutBringsALead(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 4);
        ServerPlayer p = owner;
        CreatureEntity c = resident(helper, nest, p, JobCatalogue.SCOUT);
        BlockPos fossil = nest.getBlockPos().offset(40, 0, 0);
        // A boss or a wild creature another test left about would be the better lead. This one is a batch of its own, so whoever is wild here is a leftover.
        helper.getLevel().getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(nest.getBlockPos()).inflate(96, 128, 96), e -> e != c && (!e.isTame() || e.getY() > nest.getBlockPos().getY() + 60))
                .forEach(net.minecraft.world.entity.Entity::discard);
        // And so would a fossil one left in a nearer arena.
        for (BlockPos b : BlockPos.betweenClosed(nest.getBlockPos().offset(-64, -2, -64), nest.getBlockPos().offset(64, 6, 64)))
            if (helper.getLevel().getBlockState(b).is(Primordia.FOSSIL.get())) helper.getLevel().removeBlock(b, false);
        helper.getLevel().getChunkAt(fossil);
        helper.getLevel().setBlock(fossil, Primordia.FOSSIL.get().defaultBlockState(), 3);
        nest.setFood(100);
        nest.yard().set(NestDawn.Land.UNSEEN, NestWork.mealDay(MORNING) - 1);
        NestDawnPay.pass(p.server);
        var lead = nest.yard().lead();
        helper.getLevel().removeBlock(fossil, false);
        helper.assertTrue(lead.isPresent() && lead.get().kind() == dev.primordia.core.nest.NestScouting.Kind.FOSSIL, "Found it: " + lead);
        helper.assertTrue(dev.primordia.neoforge.nest.NestCare.home(p, nest).lead().equals(lead.get().line()), "On the Nest tab");
        int dna = dev.primordia.neoforge.data.Evolution.get(p).dna();
        dev.primordia.neoforge.nest.NestScouts.follow(p);
        helper.assertFalse(followed(p, nest), "Not from the Nest");
        p.moveTo(Vec3.atBottomCenterOf(fossil.offset(-10, 0, 0)));
        dev.primordia.neoforge.nest.NestScouts.follow(p);
        helper.assertTrue(followed(p, nest) && dev.primordia.neoforge.data.Evolution.get(p).dna() == dna, "Followed by going there, for no DNA");
        helper.getLevel().setDayTime(MORNING + DayRoutine.DAY);
        NestDawnPay.pass(p.server);
        helper.assertTrue(nest.yard().lead().filter(s -> s.x() == fossil.getX()).isEmpty(), "Not told twice");
        helper.getLevel().setDayTime(MORNING);
        helper.succeed();
    }

    private static boolean followed(ServerPlayer p, NestBlockEntity nest) {
        nest.setNestLevel(4);
        return dev.primordia.neoforge.nest.NestUpgrades.goals(p, nest).stream().anyMatch(g -> g.key().equals("lead") && g.met());
    }

    /** With a Scout at home a raid is announced three times earlier, and comes from the side it was seen on. */
    @GameTest(template = "floor", batch = "nestscout_raid")
    public static void scoutSeesRaidsComing(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 4);
        ServerPlayer p = owner;
        CreatureEntity c = resident(helper, nest, p, JobCatalogue.SCOUT);
        var body = c.genome().orElseThrow();
        var seen = dev.primordia.neoforge.nest.Raids.start(p, nest, "test:raider", "Raider", body, 100);
        helper.assertTrue(seen.warning(p.server) == 300 && seen.scouted(), "Three times the warning, and a side: " + seen.warning(p.server));
        dev.primordia.neoforge.nest.Raids.reset();
        NestJobs.pin(nest, c.getUUID(), Roles.GUARD);
        var plain = dev.primordia.neoforge.nest.Raids.start(p, nest, "test:raider", "Raider", body, 100);
        helper.assertTrue(plain.warning(p.server) == 100 && !plain.scouted(), "As before without one");
        dev.primordia.neoforge.nest.Raids.reset();
        helper.succeed();
    }

    /** A Healer mends a hurt pack creature in the ground, and gets a downed one up. */
    @GameTest(template = "floor", batch = "nestheal", timeoutTicks = 900)
    public static void healerTendsTheHurt(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 5);
        ServerPlayer p = owner;
        nest.setFood(100);
        resident(helper, nest, p, JobCatalogue.HEALER);
        CreatureEntity hurt = pack(helper, p, Roles.GUARD);
        hurt.setNoAi(true);
        hurt.moveTo(helper.absoluteVec(new Vec3(2.5, 1, 5.5)));
        hurt.hurt(helper.getLevel().damageSources().generic(), 1000); // a companion goes down instead of dying
        helper.assertTrue(hurt.isDowned(), "Down");
        hurt.setDownedTicksForTest(100_000);
        helper.succeedWhen(() -> {
            helper.assertFalse(hurt.isDowned(), "Got up");
            helper.assertTrue(hurt.getHealth() >= hurt.getMaxHealth() * 0.3f + 3, "And mended further: " + hurt.getHealth());
        });
    }

    /** The last hurt one gets well by itself while a Healer is on the way, on an odd tick and on an even one: the Healer stops (it crashed the game in 0.35.0). */
    @GameTest(template = "floor", batch = "nestheal_well", timeoutTicks = 600)
    public static void healerStopsWhenNobodyIsHurt(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 5);
        ServerPlayer p = owner;
        nest.setFood(100);
        CreatureEntity c = resident(helper, nest, p, JobCatalogue.HEALER);
        CreatureEntity hurt = pack(helper, p, Roles.GUARD);
        hurt.setNoAi(true);
        hurt.setHealth(1);
        int[] well = {0};
        helper.onEachTick(() -> {
            if (well[0] == 4) return;
            if (!dev.primordia.neoforge.nest.NestGoals.tendsForTest(c)) hurt.setHealth(1);
            else if (hurt.getHealth() < hurt.getMaxHealth() && (c.tickCount + c.getId()) % 2 == well[0] % 2) {
                hurt.setHealth(hurt.getMaxHealth());
                well[0]++;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(well[0] == 4, "Got well by itself: " + well[0]);
            helper.assertFalse(dev.primordia.neoforge.nest.NestGoals.tendsForTest(c), "And the Healer let it go");
        });
    }

    /** Mending costs the Nest's food, and a Healer with none waits; an enemy close by keeps a downed one down. */
    @GameTest(template = "floor", batch = "nestheal_food", timeoutTicks = 900)
    public static void healerNeedsFoodAndSafety(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 5);
        ServerPlayer p = owner;
        p.getFoodData().setFoodLevel(20);
        nest.setFood(0);
        CreatureEntity c = resident(helper, nest, p, JobCatalogue.HEALER);
        CreatureEntity hurt = pack(helper, p, Roles.GUARD);
        hurt.setNoAi(true);
        hurt.setHealth(1);
        helper.runAfterDelay(100, () -> {
            // It gets well a little by itself, which is far from a Healer's whole point.
            helper.assertTrue(hurt.getHealth() < 1 + 2 * dev.primordia.core.companion.Resting.step(hurt.getMaxHealth()), "Not mended without food: " + hurt.getHealth());
            var a = dev.primordia.neoforge.job.Activities.of(c.getUUID());
            helper.assertTrue(a.reason().equals(NestJobs.UNFED), "Says why: " + a.reason());
            hurt.hurt(helper.getLevel().damageSources().generic(), 1000);
            hurt.setDownedTicksForTest(100_000);
            nest.setFood(100);
            var zombie = helper.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(1, 1, 1));
            zombie.setNoAi(true);
            zombie.setInvulnerable(true);
            helper.runAfterDelay(400, () -> {
                helper.assertTrue(hurt.isDowned(), "Not raised beside an enemy");
                zombie.discard();
                // In 20 seconds without work it may have strolled up onto what a test beside this one built, and there is no time left for the way back.
                c.getNavigation().stop();
                c.moveTo(helper.absoluteVec(new Vec3(3.5, 1, 3.5)));
                helper.succeedWhen(() -> helper.assertFalse(hurt.isDowned(), "Raised once it is gone: " + dev.primordia.neoforge.job.Activities.of(c.getUUID()) + " at " + helper.relativePos(c.blockPosition())));
            });
        });
    }

    /** The Healer's field skill: only those who fell back, also while the others fight, one pulse a pack, never itself or a downed one. */
    @GameTest(template = "floor", batch = "nestfield_heal")
    public static void fieldHealerMendsAtRest(GameTestHelper helper) {
        nest(helper, 1);
        ServerPlayer p = owner;
        CreatureEntity a = field(helper, p, JobCatalogue.HEALER, true), b = field(helper, p, JobCatalogue.HEALER, true), hurt = field(helper, p, "", false);
        var pack = java.util.List.of(a, b, hurt);
        hurt.setHealth(2);
        a.setHealth(5);
        PackSkills.readyForTest(p, pack, dev.primordia.core.companion.FieldSkills.REST_TICKS - 1);
        PackSkills.tick(p);
        helper.assertTrue(hurt.getHealth() == 2, "Nothing so soon after a blow");
        PackSkills.readyForTest(p, pack, dev.primordia.core.companion.FieldSkills.REST_TICKS);
        PackSkills.tick(p);
        PackSkills.tick(p);
        helper.assertTrue(hurt.getHealth() == 3 && a.getHealth() == 5, "One pulse for the most hurt, two Healers or not: " + hurt.getHealth() + " " + a.getHealth());
        var zombie = helper.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(1, 1, 1));
        zombie.setNoAi(true);
        hurt.setTarget(zombie);
        a.setHealth(a.getMaxHealth());
        PackSkills.readyForTest(p, pack, 1000);
        PackSkills.tick(p);
        helper.assertTrue(hurt.getHealth() == 3, "Not one still fighting");
        hurt.setTarget(null);
        b.setTarget(zombie);
        b.hurt(helper.getLevel().damageSources().generic(), 1);
        PackSkills.tick(p);
        helper.assertTrue(hurt.getHealth() == 4, "One that fell back is mended while another fights: " + hurt.getHealth());
        zombie.discard();
        a.setHealth(5);
        b.discard();
        hurt.setHealth(hurt.getMaxHealth());
        PackSkills.readyForTest(p, pack, 1000);
        PackSkills.tick(p);
        helper.assertTrue(a.getHealth() == 5, "Never itself");
        hurt.hurt(helper.getLevel().damageSources().generic(), 1);
        PackSkills.tick(p);
        helper.assertTrue(hurt.getHealth() < hurt.getMaxHealth(), "A hit starts the wait again");
        helper.succeed();
    }

    /** The other field skills: a Guard draws an attacker, a Hunter hits the owner's mark harder, a Hauler hands over drops, a Builder digs Fossils faster, a Scout marks one. */
    @GameTest(template = "floor", batch = "nestfield")
    public static void fieldSkillsOnTheRoad(GameTestHelper helper) {
        nest(helper, 1);
        ServerPlayer p = owner;
        var level = helper.getLevel();
        var zombie = helper.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(1, 1, 1));
        zombie.setTarget(p);
        CreatureEntity guard = field(helper, p, Roles.GUARD, false);
        PackSkills.tick(p);
        helper.assertTrue(zombie.getTarget() == guard, "Turns on the Guard: " + zombie.getTarget());
        guard.discard();

        CreatureEntity hunter = field(helper, p, Roles.HUNTER, true);
        zombie.hurt(level.damageSources().mobAttack(hunter), 4);
        float plain = zombie.getMaxHealth() - zombie.getHealth();
        zombie.setHealth(zombie.getMaxHealth());
        zombie.invulnerableTime = 0;
        zombie.hurt(level.damageSources().playerAttack(p), 1);
        zombie.setHealth(zombie.getMaxHealth());
        zombie.invulnerableTime = 0;
        zombie.hurt(level.damageSources().mobAttack(hunter), 4);
        float marked = zombie.getMaxHealth() - zombie.getHealth();
        helper.assertTrue(marked > plain * 1.15f, "Harder on the owner's mark: " + plain + " then " + marked);
        hunter.discard();
        zombie.discard();

        CreatureEntity hauler = field(helper, p, JobCatalogue.HAULER, false);
        ItemEntity drop = new ItemEntity(level, p.getX() + 3, p.getY(), p.getZ(), new ItemStack(Items.STICK, 5));
        drop.setNoPickUpDelay();
        level.addFreshEntity(drop);
        for (int i = 0; i < 40; i++) drop.tick();
        p.moveTo(p.getX() + 1, p.getY(), p.getZ()); // on the move
        PackSkills.tick(p);
        helper.assertTrue(hauler.work.carriedCount() == 5 && !drop.isAlive(), "Picks it up: " + hauler.work.carriedCount());
        for (int i = 0; i < 3; i++) PackSkills.tick(p);
        helper.assertTrue(hauler.work.carriedCount() == 0 && p.getInventory().countItem(Items.STICK) == 5, "Hands it over at a stop");
        hauler.discard();

        helper.setBlock(new BlockPos(5, 1, 5), Primordia.FOSSIL.get());
        BlockPos fossil = helper.absolutePos(new BlockPos(5, 1, 5));
        var state = level.getBlockState(fossil);
        float alone = p.getDigSpeed(state, fossil);
        CreatureEntity builder = field(helper, p, Roles.BUILDER, true);
        helper.assertTrue(p.getDigSpeed(state, fossil) >= alone * 1.9f, "Fossils dig out faster by a Builder");
        builder.discard();

        CreatureEntity scout = field(helper, p, JobCatalogue.SCOUT, false);
        PackSkills.readyForTest(p, java.util.List.of(scout), 1000);
        PackSkills.tick(p);
        helper.assertFalse(level.getEntitiesOfClass(net.minecraft.world.entity.Display.BlockDisplay.class, new AABB(fossil).inflate(1)).isEmpty(), "Marks the Fossil");
        helper.succeed();
    }

    /** A pack creature nobody gets up faints: it recovers at the home Nest on its food, can't be moved, and stands there again as it was. */
    @GameTest(template = "floor", batch = "nestfaint", timeoutTicks = 200)
    public static void faintsAndRecoversAtTheNest(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 3);
        ServerPlayer p = owner;
        nest.setFood(100);
        CreatureEntity c = pack(helper, p, Roles.GUARD);
        c.setGivenName("Pip");
        java.util.UUID id = c.getUUID();
        Fainting.faint(c);
        helper.assertTrue(c.isRemoved(), "It has left");
        helper.assertTrue(helper.getLevel().getEntitiesOfClass(dev.primordia.neoforge.remains.RemainsEntity.class, new AABB(nest.getBlockPos()).inflate(12)).isEmpty(), "No Remains");
        var row = dev.primordia.neoforge.nest.CreatureMoves.nestRows(p, nest).stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow();
        helper.assertTrue(row.recovers() && row.clock() > 0 && row.name().equals("Pip"), "Shown at the Nest with a clock: " + row.clock());
        helper.assertTrue("nest.creatures.recovering".equals(dev.primordia.neoforge.nest.CreatureMoves.tryMove(p, nest, id,
                dev.primordia.neoforge.network.OpenCreaturesPayload.NEST, dev.primordia.neoforge.network.OpenCreaturesPayload.PACK)), "Can't be moved yet");
        Fainting.pass(p.server, dev.primordia.core.nest.Recovery.TICKS / 2);
        helper.assertTrue(nest.food() == 90, "Half the food for half the day: " + nest.food());
        nest.setFood(0);
        Fainting.pass(p.server, dev.primordia.core.nest.Recovery.TICKS);
        row = dev.primordia.neoforge.nest.CreatureMoves.nestRows(p, nest).stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow();
        helper.assertTrue(row.clock() < 0, "Waits with no food: " + row.clock());
        nest.setFood(100);
        Fainting.pass(p.server, dev.primordia.core.nest.Recovery.TICKS / 2);
        helper.assertTrue(nest.food() == 90, "20 food in all: " + nest.food());
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getLevel().getEntity(id) instanceof CreatureEntity, "Stands at the Nest");
            CreatureEntity back = (CreatureEntity) helper.getLevel().getEntity(id);
            helper.assertTrue(back.isOwnedBy(p) && back.order().inPack() && back.givenName().equals("Pip") && !back.isDowned(), "In the pack as it was");
            helper.assertTrue(Math.abs(back.getHealth() - back.getMaxHealth() / 2) < 0.6, "At half health: " + back.getHealth());
            helper.assertFalse(Fainting.recovers(p.server, p.getUUID(), id), "No longer recovering");
            back.discard();
        });
    }

    /** A resident keeps its place and its pinned role while it recovers, and doesn't work; a fed Healer halves the time. */
    @GameTest(template = "floor", batch = "nestfaint_resident", timeoutTicks = 200)
    public static void residentRecoversInItsPlace(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 5);
        ServerPlayer p = owner;
        nest.setFood(100);
        CreatureEntity c = resident(helper, nest, p, Roles.GUARD);
        resident(helper, nest, p, JobCatalogue.HEALER);
        java.util.UUID id = c.getUUID();
        Fainting.faint(c);
        helper.assertTrue(nest.hasResident(id) && nest.residents().get(id).working().isEmpty() && nest.residents().get(id).pinned(), "Keeps its place, not its work");
        Fainting.pass(p.server, dev.primordia.core.nest.Recovery.TICKS / 2);
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getLevel().getEntity(id) instanceof CreatureEntity, "Up after half a day with a Healer");
            CreatureEntity back = (CreatureEntity) helper.getLevel().getEntity(id);
            helper.assertTrue(back.order() == Order.NEST && nest.hasResident(id), "Lives there again: " + back.order());
            NestJobs.assign(nest);
            helper.assertTrue(back.work.role().equals(Roles.GUARD), "At its own work: " + back.work.role());
            back.discard();
        });
    }

    /** With no Nest it recovers in Storage for nothing, and a save keeps it on the way. */
    @GameTest(template = "floor", batch = "nestfaint_storage")
    public static void faintsToStorageWithoutANest(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.moveTo(helper.absoluteVec(new Vec3(3, 1, 3)));
        CreatureEntity c = pack(helper, p, Roles.GUARD);
        java.util.UUID id = c.getUUID();
        Fainting.faint(c);
        var storage = dev.primordia.neoforge.nest.CreatureStorage.get(p.server);
        helper.assertTrue(storage.recovering(p.getUUID()).size() == 1 && storage.size(p.getUUID()) == 0, "Recovers, not to be called out");
        var saved = storage.save(new net.minecraft.nbt.CompoundTag(), helper.getLevel().registryAccess());
        var again = dev.primordia.neoforge.nest.CreatureStorage.FACTORY.deserializer().apply(saved, helper.getLevel().registryAccess());
        helper.assertTrue(again.recovering(p.getUUID()).size() == 1 && again.recovering(p.getUUID()).get(0).id().equals(id)
                && again.recovering(p.getUUID()).get(0).left() == storage.recovering(p.getUUID()).get(0).left(), "Kept by a save");
        Fainting.pass(p.server, dev.primordia.core.nest.Recovery.STORAGE_TICKS);
        helper.assertTrue(storage.recovering(p.getUUID()).isEmpty() && storage.size(p.getUUID()) == 1, "Well, in Storage");
        storage.take(p.getUUID(), id);
        helper.succeed();
    }

    /** A hurt one in Storage gets well with time and with its owner's sleep, a save keeps how far it is, and it comes out as well as shown. */
    @GameTest(template = "floor", batch = "nestrest_storage")
    public static void hurtOnesHealInStorage(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.moveTo(helper.absoluteVec(new Vec3(3, 1, 3)));
        CreatureEntity c = pack(helper, p, Roles.GUARD);
        java.util.UUID id = c.getUUID();
        c.setHealth(c.getMaxHealth() * 0.25f);
        var storage = CreatureStorage.get(p.server);
        helper.assertTrue(CreatureStorage.store(p, c, true), "Stored");
        long now = dev.primordia.neoforge.clock.WorldClock.now(p.server);
        storage.beginRests(now);
        float in = CreatureStorage.shownHealth(storage.stored(p.getUUID(), id).orElseThrow(), now);
        helper.assertTrue(Math.abs(in - 0.25f) < 0.01f, "Goes in as hurt as it was: " + in);
        Fainting.sleptBy(p, storage, dev.primordia.core.companion.Resting.BOX_TICKS / 2);
        var reg = helper.getLevel().registryAccess();
        var again = CreatureStorage.FACTORY.deserializer().apply(storage.save(new net.minecraft.nbt.CompoundTag(), reg), reg);
        float half = CreatureStorage.shownHealth(again.stored(p.getUUID(), id).orElseThrow(), now);
        helper.assertTrue(Math.abs(half - 0.75f) < 0.01f, "Half a day heals half, and a save keeps it: " + half);
        CreatureEntity out = CreatureStorage.release(p, id, helper.getLevel(), helper.absolutePos(new BlockPos(4, 1, 4)));
        helper.assertTrue(out != null && Math.abs(out.getHealth() / out.getMaxHealth() - 0.75f) < 0.03f, "Comes out as well as it was shown");
        out.discard();
        helper.succeed();
    }

    /** The box: swapping two, stars that keep one from being let go, newcomers' marks, and all of it kept in the box and out of it. */
    @GameTest(template = "floor", batch = "nestbox")
    public static void theBoxSwapsAndMarks(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 3);
        ServerPlayer p = owner;
        var storage = CreatureStorage.get(p.server);
        int PACK = OpenCreaturesPayload.PACK, BOX = OpenCreaturesPayload.STORAGE;
        CreatureEntity in = pack(helper, p, Roles.GUARD);
        java.util.UUID boxed = in.getUUID();
        BoxMarks.joined(in);
        helper.assertTrue(dev.primordia.neoforge.entity.Nests.sendHome(p, in), "Sent to the box");
        helper.assertTrue(boxRow(p, nest, boxed).fresh() && boxRow(p, nest, boxed).marks().days() == 0, "New in the box, and joined today");
        CreatureMoves.move(p, nest.getBlockPos(), boxed, BOX, OpenCreaturesPayload.SEEN, null);
        helper.assertTrue(!boxRow(p, nest, boxed).fresh(), "Looked at, it is new no more");
        CreatureMoves.move(p, nest.getBlockPos(), boxed, BOX, OpenCreaturesPayload.STAR, null);
        helper.assertTrue(boxRow(p, nest, boxed).star(), "A star");
        helper.assertTrue("nest.creatures.starred".equals(CreatureMoves.tryMove(p, nest, boxed, BOX, OpenCreaturesPayload.WILD)) && storage.size(p.getUUID()) == 1, "One with a star isn't let go");
        java.util.List<CreatureEntity> party = new java.util.ArrayList<>();
        while (CreatureEntity.packSize(p) < CreatureEntity.packLimit(p)) party.add(pack(helper, p, Roles.GUARD));
        java.util.UUID rests = party.get(0).getUUID();
        helper.assertTrue("nest.creatures.pack_full".equals(CreatureMoves.tryMove(p, nest, boxed, BOX, PACK)), "The party is full");
        helper.assertTrue(CreatureMoves.swap(p, nest, boxed, BOX, java.util.UUID.randomUUID()) != null && storage.size(p.getUUID()) == 1, "Not for somebody who isn't there");
        helper.assertTrue(CreatureMoves.swap(p, nest, java.util.UUID.randomUUID(), BOX, rests) != null && helper.getLevel().getEntity(rests) instanceof CreatureEntity back && back.isOwnedBy(p)
                && storage.size(p.getUUID()) == 1, "Nobody goes in when nobody comes out");
        helper.assertTrue(CreatureMoves.swap(p, nest, boxed, BOX, rests) == null, "Swapped");
        helper.assertTrue(helper.getLevel().getEntity(boxed) instanceof CreatureEntity && boxRow(p, nest, boxed).place() == PACK && boxRow(p, nest, boxed).star(), "It came along, its star too");
        helper.assertTrue(boxRow(p, nest, rests).place() == BOX && !boxRow(p, nest, rests).fresh() && CreatureEntity.packSize(p) == CreatureEntity.packLimit(p), "The other rests, and is no newcomer");
        party.forEach(net.minecraft.world.entity.Entity::discard);
        helper.getLevel().getEntity(boxed).discard();
        helper.succeed();
    }

    private static OpenCreaturesPayload.Row boxRow(ServerPlayer p, NestBlockEntity nest, java.util.UUID id) {
        return CreatureMoves.rows(p, nest).stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow();
    }

    /** A friend won with a full party waits for the player's word: another one rests for it, or it goes into the box itself, and so it does with no word. */
    @GameTest(template = "floor", batch = "nestwhorests")
    public static void aFullPartySaysWhoRests(GameTestHelper helper) {
        nest(helper, 3);
        ServerPlayer p = owner;
        var storage = CreatureStorage.get(p.server);
        java.util.List<CreatureEntity> party = new java.util.ArrayList<>();
        while (CreatureEntity.packSize(p) < CreatureEntity.packLimit(p)) party.add(pack(helper, p, Roles.GUARD));
        CreatureEntity one = pack(helper, p, Roles.GUARD), two = pack(helper, p, Roles.GUARD), three = pack(helper, p, Roles.GUARD);
        WhoRests.begin(one);
        WhoRests.answer(p, one.getUUID(), party.get(0).getUUID());
        helper.assertTrue(!WhoRests.waits(one) && one.isAlive() && storage.stored(p.getUUID(), party.get(0).getUUID()).isPresent(), "It comes along and the other rests");
        WhoRests.begin(two);
        WhoRests.answer(p, two.getUUID(), null);
        helper.assertTrue(two.isRemoved() && storage.stored(p.getUUID(), two.getUUID()).isPresent(), "Or it rests itself");
        WhoRests.begin(three);
        WhoRests.tick(three);
        helper.assertTrue(three.isAlive() && WhoRests.waits(three), "It waits");
        p.moveTo(p.position().add(60, 0, 0));
        WhoRests.tick(three);
        helper.assertTrue(three.isRemoved() && storage.stored(p.getUUID(), three.getUUID()).isPresent(), "Left behind, it goes into the box");
        one.discard();
        party.forEach(net.minecraft.world.entity.Entity::discard);
        helper.succeed();
    }

    /** One stored before its health was kept comes out no worse than it went in, and well after a day. */
    @GameTest(template = "floor", batch = "nestrest_old")
    public static void onesStoredBeforeHealToo(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.moveTo(helper.absoluteVec(new Vec3(3, 1, 3)));
        CreatureEntity c = pack(helper, p, Roles.GUARD);
        c.setHealth(c.getMaxHealth() * 0.5f);
        var tag = new net.minecraft.nbt.CompoundTag();
        c.saveWithoutId(tag);
        c.discard();
        var storage = CreatureStorage.get(p.server);
        storage.add(p.getUUID(), tag, true);
        long now = dev.primordia.neoforge.clock.WorldClock.now(p.server);
        storage.beginRests(now);
        var kept = storage.stored(p.getUUID(), c.getUUID()).orElseThrow();
        helper.assertTrue(CreatureStorage.shownHealth(kept, now) < 0 && CreatureStorage.shownHealth(kept, now + dev.primordia.core.companion.Resting.BOX_TICKS) == 1,
                "Not known at first, well after a day");
        CreatureEntity out = CreatureStorage.release(p, c.getUUID(), helper.getLevel(), helper.absolutePos(new BlockPos(4, 1, 4)));
        helper.assertTrue(out != null && Math.abs(out.getHealth() / out.getMaxHealth() - 0.5f) < 0.03f, "No worse than it went in");
        out.discard();
        helper.succeed();
    }

    /** Beside its owner a hurt one mends once nothing has touched it for a while, and not in a fight. */
    @GameTest(template = "floor", batch = "nestrest_pack")
    public static void hurtOnesMendBesideYou(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.moveTo(helper.absoluteVec(new Vec3(3, 1, 3)));
        CreatureEntity c = field(helper, p, Roles.GUARD, false), foe = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 1, 1));
        foe.setNoAi(true);
        c.setHealth(c.getMaxHealth() / 2);
        float was = c.getHealth();
        PackSkills.readyForTest(p, List.of(c), 20);
        PackSkills.rest(c);
        helper.assertTrue(c.getHealth() == was, "Not a second after a blow");
        PackSkills.readyForTest(p, List.of(c), 20 * 60);
        c.setTarget(foe);
        PackSkills.rest(c);
        helper.assertTrue(c.getHealth() == was, "Not in a fight");
        c.setTarget(null);
        PackSkills.rest(c);
        helper.assertTrue(c.getHealth() > was, "Mends once it is over");
        c.discard();
        foe.discard();
        helper.succeed();
    }

    /** One in {@code p}'s pack with this field skill, standing still. */
    private static CreatureEntity field(GameTestHelper helper, ServerPlayer p, String role, boolean strong) {
        CreatureEntity c = pack(helper, p, Roles.GUARD);
        c.setNoAi(true);
        PackSkills.giveForTest(c, role, strong);
        return c;
    }

    /** A Healer keeps its keeper's eggs warm anywhere in the ground, and nobody else's. */
    @GameTest(template = "floor", batch = "nestheal_egg")
    public static void healerWarmsEggs(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 5);
        ServerPlayer p = owner;
        CreatureEntity c = resident(helper, nest, p, JobCatalogue.HEALER);
        BlockPos far = nest.getBlockPos().offset(30, 0, 0);
        helper.assertTrue(dev.primordia.neoforge.nest.NestCare.healerWarms(helper.getLevel(), far, p.getUUID()), "Warm across the ground");
        helper.assertFalse(dev.primordia.neoforge.nest.NestCare.healerWarms(helper.getLevel(), nest.getBlockPos().offset(80, 0, 0), p.getUUID()), "Not past it");
        helper.assertFalse(dev.primordia.neoforge.nest.NestCare.healerWarms(helper.getLevel(), far, java.util.UUID.randomUUID()), "Not a stranger's");
        NestJobs.pin(nest, c.getUUID(), Roles.GUARD);
        helper.assertFalse(dev.primordia.neoforge.nest.NestCare.healerWarms(helper.getLevel(), far, p.getUUID()), "Not without a Healer");
        helper.succeed();
    }

    /** Ten fed working days, near or far, make a creature Seasoned; it keeps that through its save and in the pack. */
    @GameTest(template = "floor", batch = "nestseasoned")
    public static void longServiceMakesSeasoned(GameTestHelper helper) {
        NestBlockEntity nest = nest(helper, 3);
        ServerPlayer p = owner;
        CreatureEntity c = resident(helper, nest, p, Roles.BUILDER);
        int pips = NestJobs.ratings(c.genome(), c.work.days()).get(Roles.BUILDER).pips();
        nest.setFood(200);
        nest.yard().set(NestDawn.Land.UNSEEN, NestWork.mealDay(MORNING));
        for (int d = 1; d <= dev.primordia.core.nest.NestService.DAYS; d++) {
            helper.assertTrue(c.work.days().getOrDefault(Roles.BUILDER, 0) == d - 1, "Day " + d + ": " + c.work.days());
            helper.getLevel().setDayTime(MORNING + d * DayRoutine.DAY);
            NestDawnPay.pass(p.server);
            NestJobs.tick(helper.getLevel(), nest);
        }
        helper.assertTrue(NestJobs.ratings(c.genome(), c.work.days()).get(Roles.BUILDER).pips() == pips + 1, "One more pip: " + c.work.days());
        var tag = new net.minecraft.nbt.CompoundTag();
        c.saveWithoutId(tag);
        CreatureEntity again = Primordia.CREATURE.get().create(helper.getLevel());
        again.load(tag);
        helper.assertTrue(again.work.days().equals(c.work.days()), "Saved with the creature");
        helper.assertTrue(dev.primordia.neoforge.entity.CreatureRecord.summary(tag).nestDays().equals(c.work.days()), "And read from storage");
        again.discard();
        helper.getLevel().setDayTime(MORNING);
        helper.succeed();
    }
}
