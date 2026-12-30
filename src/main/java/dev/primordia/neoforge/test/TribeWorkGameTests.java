package dev.primordia.neoforge.test;

import dev.primordia.core.ownership.Owner;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeCombatRules;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.core.work.Job;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.JobBodyData;
import dev.primordia.neoforge.tribe.TribeUpgradeData;
import dev.primordia.neoforge.tribe.TribeCombat;
import dev.primordia.neoforge.tribe.TribeWorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Tribe roles, skills, gatherers, hunters and Bone Whistle orders (Tribe stage, roles and orders). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TribeWorkGameTests {
    private TribeWorkGameTests() {}

    private static final BlockPos TOTEM = new BlockPos(1, 1, 1);

    /** A tribe record with {@code n} kin standing near the Totem spot; no Totem block or land needed. */
    private static Tribe tribe(GameTestHelper helper, UUID chief, Diet diet, int n, List<CreatureEntity> out) {
        clear(helper);
        BlockPos at = helper.absolutePos(TOTEM);
        UUID id = UUID.randomUUID();
        List<TribeMember> members = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2 + i, 1, 2));
            c.setGenome(Presets.ALL.get("starter").apply(chief));
            Ownership.assign(c, Owner.settlement(id));
            members.add(new TribeMember(c.getUUID(), TribeMember.Kind.KIN, Roles.IDLE, i + 1));
            out.add(c);
        }
        Tribe t = new Tribe(id, chief, "Work Tribe", new Tribe.Totem(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new ChiefCopy(null, diet, Set.of(), StageGoals.Style.KINDRED), 0, members, 0, 0, 0, TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, n);
        TribeSavedData.get(helper.getLevel().getServer()).put(t);
        return t;
    }

    /** The floor template has blocks above y 0 in places; tests stand on a clear floor. */
    private static void clear(GameTestHelper helper) {
        for (int x = 0; x < 8; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 8; z++)
            if (!helper.getBlockState(new BlockPos(x, y, z)).is(Blocks.WHEAT) && !helper.getBlockState(new BlockPos(x, y, z)).is(Blocks.FARMLAND))
                helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
    }

    /** Takes away the animals and items earlier tests left near: they draw a worker off. Before the test puts out its own. */
    private static void alone(GameTestHelper helper) {
        for (var e : helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new net.minecraft.world.phys.AABB(helper.absolutePos(TOTEM)).inflate(64),
                e -> e instanceof net.minecraft.world.entity.item.ItemEntity || e instanceof net.minecraft.world.entity.Mob)) e.discard();
    }

    /** Takes away what a worker would pick or fish within its reach: ripe crops go back to seedlings; berries, water and grass go. */
    private static void nothingToPick(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(4, 1, 4));
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-48, -3, -48), at.offset(48, 8, 48))) {
            var ripe = helper.getLevel().getBlockState(q);
            if (dev.primordia.neoforge.tribe.TribeGoals.harvestValue(helper.getLevel(), q, ripe) > 0 || !ripe.getFluidState().isEmpty() || dev.primordia.neoforge.tribe.TribeGoals.forageValue(helper.getLevel(), q) > 0) {
                helper.getLevel().setBlock(q, ripe.getBlock() instanceof CropBlock crop ? crop.getStateForAge(0) : Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            }
        }
    }

    /** The whistle reads what it points at: ripe berries or water mean gather, bare ground means hold there. */
    @GameTest(template = "floor", batch = "tribe_party")
    public static void partyReadsTheTarget(GameTestHelper helper) {
        clear(helper);
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.SWEET_BERRY_BUSH.defaultBlockState()
                .setValue(net.minecraft.world.level.block.SweetBerryBushBlock.AGE, 3));
        var level = helper.getLevel();
        helper.assertTrue(dev.primordia.neoforge.tribe.Party.kindAt(level, helper.absolutePos(new BlockPos(1, 1, 1)))
                == dev.primordia.core.tribe.PartyRules.Kind.GATHER, "ripe berries: gather");
        helper.assertTrue(dev.primordia.neoforge.tribe.Party.kindAt(level, helper.absolutePos(new BlockPos(1, 0, 1)))
                == dev.primordia.core.tribe.PartyRules.Kind.GATHER, "the ground under them too");
        helper.assertTrue(dev.primordia.neoforge.tribe.Party.kindAt(level, helper.absolutePos(new BlockPos(5, 0, 5)))
                == dev.primordia.core.tribe.PartyRules.Kind.GO, "bare floor: hold there");
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.AIR);
        helper.succeed();
    }

    /** A prowler that reaches the Totem steals food and runs; members fight prowlers; campfires are counted. */
    @GameTest(template = "floor", batch = "tribe_nights")
    public static void prowlersStealAtTheTotem(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), Diet.OMNIVORE, 1, kin);
        Tribes.storeFood(server, t.id(), 60);
        int before = TribeSavedData.get(server).get(t.id()).orElseThrow().food();
        helper.setBlock(new BlockPos(4, 1, 4), Blocks.CAMPFIRE);
        helper.assertTrue(dev.primordia.neoforge.tribe.NightProwlers.fires(helper.getLevel(), helper.absolutePos(TOTEM)) == 1, "one lit campfire counted");
        helper.setBlock(new BlockPos(4, 1, 4), Blocks.AIR);
        CreatureEntity prowler = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 1, 1));
        prowler.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
        dev.primordia.neoforge.tribe.NightProwlers.track(prowler, t);
        helper.assertTrue(dev.primordia.neoforge.tribe.NightProwlers.isProwler(prowler), "tagged");
        dev.primordia.neoforge.tribe.NightProwlers.check(server);
        int after = TribeSavedData.get(server).get(t.id()).orElseThrow().food();
        helper.assertTrue(before - after == dev.primordia.core.tribe.NightRules.STEAL_FOOD, "stole " + (before - after) + " of " + before);
        helper.assertTrue(prowler.isRemoved(), "and ran off");
        dev.primordia.neoforge.tribe.NightProwlers.reset();
        cleanUp(helper, TribeSavedData.get(server).get(t.id()).orElseThrow());
        helper.succeed();
    }

    /** Food goes both ways: a player takes a real meal back out of the store, at what it would add going in. */
    @GameTest(template = "floor", batch = "tribe_nights")
    public static void totemGivesMealsBack(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, UUID.randomUUID(), Diet.OMNIVORE, 1, new ArrayList<>());
        @SuppressWarnings("removal") ServerPlayer p = TestPlayers.mock(helper);
        helper.assertTrue(Tribes.takeMeal(p, t.id()).isEmpty(), "an empty store has no meal");
        Tribes.storeFood(server, t.id(), 30);
        var meal = Tribes.takeMeal(p, t.id());
        helper.assertTrue(meal.is(net.minecraft.world.item.Items.BREAD), "an omnivore gets bread, got " + meal);
        int left = TribeSavedData.get(server).get(t.id()).orElseThrow().food();
        helper.assertTrue(left == 30 - Tribes.foodValue(meal), "costs what it's worth going in: " + left);
        cleanUp(helper, TribeSavedData.get(server).get(t.id()).orElseThrow());
        helper.succeed();
    }

    /** Raiders are creatures, not monsters: guards still go for them, other workers don't unless told to defend. */
    @GameTest(template = "floor", batch = "tribe_nights", timeoutTicks = 200)
    public static void guardsMeetRaiders(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        // One member: with two equal members the periodic role re-check may hand the guard post to the other one.
        Tribe t = tribe(helper, UUID.randomUUID(), Diet.OMNIVORE, 1, kin);
        CreatureEntity guard = kin.get(0);
        helper.assertFalse(dev.primordia.neoforge.tribe.TribeGoals.meetsRaiders(guard), "an idle member doesn't meet raiders");
        targets(helper, t, Roles.GUARD, 1);
        // A built Watch Post, as in a real tribe with guards: without one, the periodic role re-check (every 600 ticks,
        // so now and then inside this test) takes the guard post away again before the guard has looked around.
        var post = new dev.primordia.core.tribe.HutPlan(HutKind.WATCH_POST, UUID.randomUUID(), false);
        TribeWorkData.get(server).put(TribeWorkData.get(server).of(t).withHut(post));
        TribeHuts.finish(server, t, post);
        t = TribeSavedData.get(server).get(t.id()).orElseThrow();
        helper.assertTrue(role(helper, t, guard).equals(Roles.GUARD), "the member takes the guard post");
        CreatureEntity raider = helper.spawn(Primordia.CREATURE.get(), new BlockPos(6, 1, 6));
        raider.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
        raider.getPersistentData().putBoolean("PrimordiaRivalRaid", true);
        raider.setNoAi(true);
        helper.assertTrue(dev.primordia.neoforge.tribe.TribeGoals.meetsRaiders(guard), "the guard meets raiders");
        Tribe done = t;
        // Seen once is enough: the guard may land the kill (and clear its target) before a later tick looks.
        java.util.concurrent.atomic.AtomicBoolean seen = new java.util.concurrent.atomic.AtomicBoolean();
        helper.succeedWhen(() -> {
            if (guard.getTarget() == raider || guard.getLastHurtMob() == raider) seen.set(true);
            helper.assertTrue(seen.get(), "guard targets the raider");
            cleanUp(helper, done);
        });
    }

    /** A Rally call brings members off whatever they were stuck fighting. */
    @GameTest(template = "floor", batch = "tribe_nights")
    public static void rallyCallsMembersOffOldFights(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), Diet.OMNIVORE, 1, kin);
        Cow cow = helper.spawn(EntityType.COW, new BlockPos(6, 1, 6));
        cow.setNoAi(true);
        kin.get(0).setTarget(cow);
        TribeRoles.setOrder(server, t, TribeOrder.RALLY);
        helper.assertTrue(kin.get(0).getTarget() == null, "the rally call drops the old target");
        TribeRoles.setOrder(server, t, TribeOrder.WORK);
        cleanUp(helper, t);
        helper.succeed();
    }

    /** Defend calls a member a long way off straight home to the Totem. */
    @GameTest(template = "floor", batch = "tribe_nights")
    public static void defendCallsFarMembersHome(GameTestHelper helper) {
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), Diet.OMNIVORE, 1, kin);
        CreatureEntity c = kin.get(0);
        BlockPos totem = helper.absolutePos(TOTEM);
        helper.assertFalse(dev.primordia.neoforge.tribe.TribeGoals.callHome(c, totem), "a member close by walks");
        c.moveTo(totem.getX() + 40.5, totem.getY() + 1, totem.getZ() + 0.5);
        helper.assertTrue(dev.primordia.neoforge.tribe.TribeGoals.callHome(c, totem), "a far one is called");
        double d = c.position().distanceTo(net.minecraft.world.phys.Vec3.atCenterOf(totem));
        helper.assertTrue(d < 8, "home at the Totem, " + d + " away");
        cleanUp(helper, t);
        helper.succeed();
    }

    /** A builder with nothing to build, here one that was a Hauler, gives up on an item it can't reach, though it is the nearest, and carries the next one home. */
    @GameTest(template = "floor", batch = "tribe_haul", timeoutTicks = 1600)
    public static void haulerGivesUpOnWhatItCannotReach(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        long hour = helper.getLevel().getDayTime();
        helper.getLevel().setDayTime(hour - Math.floorMod(hour, 24_000L) + 1_000); // work time: a hauler sleeps at night, and other tests move the clock
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), Diet.OMNIVORE, 1, kin);
        CreatureEntity c = kin.get(0);
        t = t.withRole(c.getUUID(), dev.primordia.core.job.JobCatalogue.HAULER).storeFood(200).tribe();
        TribeSavedData.get(server).put(t);
        targets(helper, t, dev.primordia.core.job.JobCatalogue.HAULER, 1);
        TribeRoles.setOrder(server, t, TribeOrder.WORK);
        // Under the lid the test's own cage has at 5: an item inside a block is pushed out some way at random, and could fall within reach.
        for (int y = 1; y <= 3; y++) helper.setBlock(new BlockPos(1, y, 6), net.minecraft.world.level.block.Blocks.STONE);
        var high = helper.spawnItem(net.minecraft.world.item.Items.BONE, 1.5f, 4.1f, 6.5f);
        high.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        var low = helper.spawnItem(net.minecraft.world.item.Items.OAK_LOG, 6.5f, 1.1f, 1.5f);
        low.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        // Both have lain long enough, and nothing other tests left lying distracts it. It starts under the high one.
        var totem = helper.absolutePos(TOTEM);
        for (var e : helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(totem).inflate(64)))
            if (e != high && e != low) e.discard();
        for (var e : List.of(high, low)) {
            var tag = e.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            tag.putShort("Age", (short) 400);
            tag.putShort("PickupDelay", (short) 0);
            e.load(tag);
        }
        c.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 1, 6.5)));
        UUID tid = t.id();
        helper.succeedWhen(() -> {
            helper.assertTrue(!low.isAlive(), "The one in reach is carried off: " + dev.primordia.neoforge.job.Activities.of(c.getUUID())
                    + " at " + helper.relativePos(c.blockPosition()));
            helper.assertTrue(high.isAlive(), "The one out of reach stays");
            cleanUp(helper, TribeSavedData.get(server).get(tid).orElseThrow());
        });
    }

    /** Nobody idles (job system step 4): a hunter with no prey scouts, low food pulls builders in, and a stuck member shows a bubble. */
    @GameTest(template = "floor", batch = "tribe_nights", timeoutTicks = 300)
    public static void huntersWithNoPreyScout(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), Diet.OMNIVORE, 2, kin);
        t = t.withRole(kin.get(0).getUUID(), Roles.HUNTER).withRole(kin.get(1).getUUID(), Roles.BUILDER);
        TribeSavedData.get(server).put(t);
        targets(helper, t, Roles.HUNTER, 1);
        CreatureEntity hunter = kin.get(0), builder = kin.get(1);
        UUID tid = t.id();
        helper.assertFalse(dev.primordia.neoforge.tribe.HelpOut.scouts(hunter), "a hunter that hasn't looked yet hunts");
        hunter.getPersistentData().putLong(dev.primordia.neoforge.tribe.TribeGoals.NO_PREY, helper.getLevel().getGameTime());
        helper.assertTrue(dev.primordia.neoforge.tribe.HelpOut.scouts(hunter), "with no prey about it scouts the claim's edge");
        helper.assertFalse(dev.primordia.neoforge.tribe.TribeGoals.gathers(hunter), "and doesn't gather");
        // The test tribe has no food: under a day, so the builder takes food work; with food it goes back to building.
        helper.assertTrue(dev.primordia.neoforge.tribe.TribeGoals.gathers(builder), "low food pulls the builder onto food");
        TribeSavedData.get(server).put(TribeSavedData.get(server).get(t.id()).orElseThrow().storeFood(200).tribe());
        helper.assertFalse(dev.primordia.neoforge.tribe.TribeGoals.gathers(builder), "with food in store it builds");
        // A member blocked for ten seconds shows the stuck bubble; once it works again the bubble goes. (Rally holds the
        // members still, so no goal of theirs reports over the test's own reports.)
        var wd = TribeWorkData.get(server);
        wd.put(wd.of(TribeSavedData.get(server).get(t.id()).orElseThrow()).withOrder(TribeOrder.RALLY));
        dev.primordia.neoforge.job.Activities.blocked(builder, Roles.BUILDER, dev.primordia.core.job.Tasks.BUILD, dev.primordia.core.job.Reason.NOTHING_RIPE);
        helper.runAfterDelay(dev.primordia.core.job.Needs.STUCK_TICKS + 5, () -> {
            dev.primordia.neoforge.job.Activities.blocked(builder, Roles.BUILDER, dev.primordia.core.job.Tasks.BUILD, dev.primordia.core.job.Reason.NOTHING_RIPE);
            var stuck = dev.primordia.neoforge.job.JobWatch.watch(server, TribeSavedData.get(server).get(tid).orElseThrow());
            helper.assertTrue(builder.status().reason() == dev.primordia.core.companion.StatusBoard.Reason.STUCK && stuck.size() == 1,
                    "the stuck bubble shows: " + builder.status());
            dev.primordia.neoforge.job.Activities.working(builder, Roles.BUILDER, dev.primordia.core.job.Ladder.Rung.JOB, dev.primordia.core.job.Tasks.BUILD);
            dev.primordia.neoforge.job.JobWatch.watch(server, TribeSavedData.get(server).get(tid).orElseThrow());
            helper.assertTrue(builder.status().isNone(), "and clears when it works");
            cleanUp(helper, TribeSavedData.get(server).get(tid).orElseThrow());
            helper.succeed();
        });
    }

    /** Guards walk a patrol round the claim by day and keep watch at their post by night (job system step 6). */
    @GameTest(template = "floor", batch = "tribe_patrol") // own batch: it moves the clock
    public static void guardsPatrolByDay(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var level = helper.getLevel();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), Diet.HERBIVORE, 1, kin);
        t = t.withRole(kin.get(0).getUUID(), Roles.GUARD);
        TribeSavedData.get(server).put(t);
        long was = level.getDayTime(), day = was - Math.floorMod(was, 24_000L);
        level.setDayTime(day + 8_000);
        boolean byDay = dev.primordia.neoforge.tribe.HelpOut.patrols(kin.get(0));
        level.setDayTime(day + 15_000);
        boolean byNight = dev.primordia.neoforge.tribe.HelpOut.patrols(kin.get(0));
        level.setDayTime(was);
        helper.assertTrue(byDay, "a guard patrols by day");
        helper.assertFalse(byNight, "and keeps watch at its post by night");
        cleanUp(helper, t);
        helper.succeed();
    }

    /**
     * A builder with nothing to build and no wood in the stores fetches it (job system step 6): it chops a tree inside
     * the claim, takes the logs and replants a sapling where it stood.
     */
    @GameTest(template = "floor", batch = "tribe_fetch", timeoutTicks = 600) // own batch: it holds the clock at day
    public static void buildersFetchWoodAndReplant(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var level = helper.getLevel();
        alone(helper); // food an earlier test left near sent the builder out foraging, and so did its water and plants
        nothingToPick(helper);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), Diet.HERBIVORE, 1, kin);
        TribeSavedData.get(server).put(t.storeFood(500).tribe()); // fed, so the food need doesn't take the builder
        BlockPos trunk = new BlockPos(6, 1, 6);
        helper.setBlock(trunk.below(), Blocks.DIRT);
        for (int y = 0; y < 3; y++) helper.setBlock(trunk.above(y), Blocks.OAK_LOG);
        for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL)
            helper.setBlock(trunk.above(2).relative(d), Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, 1));
        targets(helper, TribeSavedData.get(server).get(t.id()).orElseThrow(), Roles.BUILDER, 1);
        TribeRoles.recheck(server, TribeSavedData.get(server).get(t.id()).orElseThrow());
        long was = level.getDayTime(), day = was - Math.floorMod(was, 24_000L) + 1_000;
        UUID tid = t.id();
        helper.succeedWhen(() -> {
            level.setDayTime(day); // morning: work time
            helper.assertTrue(helper.getBlockState(trunk.above()).isAir() && helper.getBlockState(trunk.above(2)).isAir(), "The tree is felled: the builder is "
                    + (kin.get(0).isAlive() ? "at " + helper.relativePos(kin.get(0).blockPosition()) : "gone") + ", doing " + dev.primordia.neoforge.job.Activities.of(kin.get(0).getUUID())
                    + ", after " + kin.get(0).getTarget());
            helper.assertTrue(helper.getBlockState(trunk).is(Blocks.OAK_SAPLING), "and replanted: " + helper.getBlockState(trunk));
            level.setDayTime(was);
            cleanUp(helper, TribeSavedData.get(server).get(tid).orElseThrow());
        });
    }

    /** The dusk ritual feeds the tribe's feast and quickens its members, once a day. */
    @GameTest(template = "floor", batch = "tribe_nights")
    public static void duskRitualFeastsAndBlesses(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), Diet.OMNIVORE, 2, kin);
        Tribes.storeFood(server, t.id(), 50);
        Tribe fed = TribeSavedData.get(server).get(t.id()).orElseThrow();
        dev.primordia.neoforge.tribe.DuskRitual.reset();
        helper.assertTrue(dev.primordia.neoforge.tribe.DuskRitual.hold(server, helper.getLevel(), fed, null), "held");
        int after = TribeSavedData.get(server).get(t.id()).orElseThrow().food();
        helper.assertTrue(fed.food() - after == dev.primordia.core.tribe.RitualRules.feast(2), "the feast is eaten: " + (fed.food() - after));
        helper.assertTrue(kin.get(0).hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED), "members are quick");
        helper.assertTrue(dev.primordia.neoforge.tribe.DuskRitual.heldToday(server, t.id()), "held today");
        helper.assertFalse(dev.primordia.neoforge.tribe.DuskRitual.hold(server, helper.getLevel(), TribeSavedData.get(server).get(t.id()).orElseThrow(), null),
                "not twice a day");
        dev.primordia.neoforge.tribe.DuskRitual.reset();
        cleanUp(helper, TribeSavedData.get(server).get(t.id()).orElseThrow());
        helper.succeed();
    }

    private static void cleanUp(GameTestHelper helper, Tribe t) {
        unclaim(helper, t); // else nobody can build in the arenas next door
        SaveCorpusWriter.snapshot(helper.getLevel().getServer()); // no-op unless writing the save corpus
        TribeSavedData.get(helper.getLevel().getServer()).remove(t.id());
    }

    private static void targets(GameTestHelper helper, Tribe t, String role, int n) {
        TribeWorkData d = TribeWorkData.get(helper.getLevel().getServer());
        var w = d.of(t);
        for (String r : dev.primordia.core.job.JobCatalogue.tribeIds()) w = w.withTarget(r, 0);
        d.put(w.withAuto(false).withTarget(role, n));
    }

    private static String role(GameTestHelper helper, Tribe t, CreatureEntity c) {
        return TribeRoles.roleOf(TribeSavedData.get(helper.getLevel().getServer()).get(t.id()).orElseThrow(), c.getUUID());
    }

    @GameTest(template = "floor", batch = "tribe_work")
    public static void rolesFollowTargetsAndLocks(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), Diet.HERBIVORE, 2, kin);
        targets(helper, t, Roles.BUILDER, 2);
        TribeRoles.recheck(server, t);
        helper.assertTrue(role(helper, t, kin.get(0)).equals(Roles.BUILDER) && role(helper, t, kin.get(1)).equals(Roles.BUILDER),
                "Both kin build, armless or not");
        helper.assertTrue(kin.get(0).work.job() == Job.BUILDER, "A builder gets the building job");

        targets(helper, t, Roles.GUARD, 2);
        TribeRoles.recheck(server, TribeSavedData.get(server).get(t.id()).orElseThrow());
        helper.assertTrue(role(helper, t, kin.get(0)).equals(Roles.IDLE), "Guards stay locked without a Watch Post");
        targets(helper, t, Roles.HUNTER, 1);
        TribeRoles.recheck(server, TribeSavedData.get(server).get(t.id()).orElseThrow());
        helper.assertTrue(role(helper, t, kin.get(0)).equals(Roles.IDLE), "A herbivore tribe can't hunt");

        var rows = TribeRoles.rows(server, t.id());
        helper.assertTrue(rows.size() == 6 && rows.stream().anyMatch(r -> r.role().equals(Roles.GUARD) && !r.unlocked() && !r.hint().isEmpty()),
                "The Roles tab shows six rows (Healer too, town jobs hidden) with lock hints");
        cleanUp(helper, t);
        helper.succeed();
    }

    /** The Kin page tells the chief about one of their own, gives it a job for good and takes that back; it tells a stranger nothing. */
    @GameTest(template = "floor", batch = "tribe_work")
    public static void theKinPageTellsAndGivesAJob(GameTestHelper helper) {
        ServerPlayer chief = TestPlayers.mock(helper), stranger = TestPlayers.mock(helper);
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), Diet.HERBIVORE, 3, kin);
        TribeRoles.recheck(server, t);
        var id = kin.get(0).getUUID();
        TribeRoles.forTestsPractice(kin.get(0), Roles.BUILDER, 3 * 24_000L);
        var job = dev.primordia.neoforge.network.KinActionPayload.Action.JOB;
        dev.primordia.neoforge.tribe.KinPage.act(stranger, new dev.primordia.neoforge.network.KinActionPayload(job, id, Roles.BUILDER));
        helper.assertTrue(dev.primordia.neoforge.tribe.KinPage.page(stranger, id).isEmpty() && TribeWorkData.get(server).of(t).pins().isEmpty(), "nothing for a stranger");
        dev.primordia.neoforge.tribe.KinPage.act(chief, new dev.primordia.neoforge.network.KinActionPayload(job, id, Roles.BUILDER));
        var page = dev.primordia.neoforge.tribe.KinPage.page(chief, id).orElseThrow();
        helper.assertTrue(page.job().equals(Roles.BUILDER) && page.pinned() && page.marks() == 2 && page.days() == 2, "a skilled builder by order: " + page);
        helper.assertTrue(page.entity() == kin.get(0).getId() && !page.knack().isEmpty() && page.jobs().contains(Roles.BUILDER), "seen in the camp, with a knack: " + page);
        helper.assertTrue(!page.canPack() && !page.canHero(), "kin live at the camp, and heroes come with a town");
        helper.assertTrue(!page.after().equals(id) && dev.primordia.neoforge.tribe.KinPage.page(chief, page.after()).orElseThrow().before().equals(id), "the next one's page leads back");
        dev.primordia.neoforge.tribe.KinPage.act(chief, new dev.primordia.neoforge.network.KinActionPayload(job, id, ""));
        helper.assertFalse(dev.primordia.neoforge.tribe.KinPage.page(chief, id).orElseThrow().pinned(), "and it chooses again");
        ServerPlayer mate = TestPlayers.mock(helper);
        dev.primordia.neoforge.team.Teams.offer(chief, mate);
        dev.primordia.neoforge.team.Teams.offer(mate, chief);
        helper.assertTrue(dev.primordia.neoforge.tribe.KinPage.page(mate, id).filter(q -> q.id().equals(id)).isPresent(), "a teammate who lives in the tribe sees the page too");
        dev.primordia.neoforge.team.Teams.leave(mate);
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.network.KinPagePayload.STREAM_CODEC.encode(buf, page);
        helper.assertTrue(dev.primordia.neoforge.network.KinPagePayload.STREAM_CODEC.decode(buf).equals(page), "the page is the same after the network");
        cleanUp(helper, t);
        helper.succeed();
    }

    /** Job system step 2: Auto sets the counts, the chief's count locks a job, pins hold, and every change applies at once. */
    @GameTest(template = "floor", batch = "tribe_work")
    public static void autoPinsAndJobOrderApplyAtOnce(GameTestHelper helper) {
        ServerPlayer chief = TestPlayers.mock(helper);
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), Diet.HERBIVORE, 3, kin);
        TribeRoles.recheck(server, t);
        var w = TribeWorkData.get(server).of(t);
        helper.assertTrue(w.auto() && w.targets().values().stream().mapToInt(Integer::intValue).sum() == 3,
                "A new tribe is on Auto and shares out its three members: " + w.targets());
        helper.assertTrue(TribeRoles.setTarget(chief, t.id(), Roles.BUILDER, 2), "The chief sets a count");
        helper.assertTrue(TribeWorkData.get(server).of(t).isLocked(Roles.BUILDER), "which locks the builder count");
        long builders = kin.stream().filter(c -> role(helper, t, c).equals(Roles.BUILDER)).count();
        helper.assertTrue(builders == 2, "Two builders at once, without waiting for the re-check: " + builders);
        helper.assertTrue(TribeRoles.pin(chief, t.id(), kin.get(0).getUUID(), Roles.GATHERER), "The chief pins a member");
        helper.assertTrue(role(helper, t, kin.get(0)).equals(Roles.GATHERER), "The pinned member gathers at once");
        TribeRoles.recheck(server, TribeSavedData.get(server).get(t.id()).orElseThrow());
        helper.assertTrue(role(helper, t, kin.get(0)).equals(Roles.GATHERER), "and stays put");
        helper.assertTrue(TribeRoles.unlockTarget(chief, t.id(), Roles.BUILDER) && !TribeWorkData.get(server).of(t).isLocked(Roles.BUILDER),
                "The lock hands the count back to Auto");
        helper.assertTrue(TribeRoles.moveJob(chief, t.id(), Roles.BUILDER, -1)
                && TribeWorkData.get(server).of(t).jobOrder().indexOf(Roles.BUILDER) == 1, "Builders move up the job order");
        ServerPlayer stranger = TestPlayers.mock(helper);
        helper.assertFalse(TribeRoles.pin(stranger, t.id(), kin.get(1).getUUID(), Roles.BUILDER), "A stranger can't pin");
        // In the world: a tool used on a member pins it to the tool's job, and the same tool again lets it go.
        helper.assertTrue(dev.primordia.neoforge.tribe.KinTools.job(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_AXE)).orElse("").equals(Roles.BUILDER)
                && dev.primordia.neoforge.tribe.KinTools.job(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE_HOE)).orElse("").equals(Roles.GATHERER)
                && dev.primordia.neoforge.tribe.KinTools.job(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT)).isEmpty(), "Tools say their jobs");
        Tribe now = TribeSavedData.get(server).get(t.id()).orElseThrow();
        helper.assertTrue(dev.primordia.neoforge.tribe.KinTools.give(chief, now, kin.get(1), Roles.BUILDER)
                && Roles.BUILDER.equals(TribeWorkData.get(server).of(now).pins().get(kin.get(1).getUUID())) && role(helper, t, kin.get(1)).equals(Roles.BUILDER),
                "An axe made it a builder at once");
        helper.assertTrue(dev.primordia.neoforge.tribe.KinTools.give(chief, now, kin.get(1), Roles.BUILDER)
                && !TribeWorkData.get(server).of(now).pins().containsKey(kin.get(1).getUUID()), "The axe again unpins it");
        cleanUp(helper, t);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tribe_work")
    public static void whistleCyclesTribeOrders(GameTestHelper helper) {
        ServerPlayer chief = TestPlayers.mock(helper);
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 1, kin);
        targets(helper, t, Roles.BUILDER, 1);
        TribeRoles.recheck(server, t);
        helper.assertTrue(kin.get(0).work.job() == Job.BUILDER, "Working as a builder");
        helper.assertTrue(TribeRoles.cycleOrder(chief) && TribeRoles.order(server, t.id()) == TribeOrder.RALLY, "Work to Rally");
        helper.assertTrue(kin.get(0).work.job() == Job.NONE, "Jobs pause outside Work");
        helper.assertTrue(TribeRoles.cycleOrder(chief) && TribeRoles.order(server, t.id()) == TribeOrder.DEFEND, "Rally to Defend");
        helper.assertTrue(TribeRoles.cycleOrder(chief) && TribeRoles.order(server, t.id()) == TribeOrder.WORK, "Defend to Work");
        helper.assertTrue(kin.get(0).work.job() == Job.BUILDER, "Back to building");
        helper.assertTrue(TribeRoles.setTarget(chief, t.id(), Roles.GATHERER, 3), "The chief sets targets");
        ServerPlayer stranger = TestPlayers.mock(helper);
        helper.assertFalse(TribeRoles.setTarget(stranger, t.id(), Roles.GATHERER, 0), "A stranger can't");
        cleanUp(helper, t);
        helper.succeed();
    }

    /** Cohesion step 7: the order wheel's tribe wedges need the whistle in hand and the tribe stage. */
    @GameTest(template = "floor", batch = "tribe_work")
    public static void orderWheelGivesTribeOrders(GameTestHelper helper) {
        ServerPlayer chief = TestPlayers.mock(helper);
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 1, kin);
        var wheel = dev.primordia.core.companion.OrderWheel.Entry.class;
        chief.setData(dev.primordia.neoforge.Primordia.FORM, dev.primordia.neoforge.form.Forms.get(chief).withStage(dev.primordia.core.stage.Stage.TRIBE));
        dev.primordia.neoforge.network.WhistleOrderPayload.give(chief, dev.primordia.core.companion.OrderWheel.Entry.DEFEND);
        helper.assertTrue(TribeRoles.order(server, t.id()) == TribeOrder.WORK, "No whistle in hand, no order");
        chief.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.Primordia.BONE_WHISTLE.get()));
        dev.primordia.neoforge.network.WhistleOrderPayload.give(chief, dev.primordia.core.companion.OrderWheel.Entry.DEFEND);
        helper.assertTrue(TribeRoles.order(server, t.id()) == TribeOrder.DEFEND, "The Defend wedge");
        dev.primordia.neoforge.network.WhistleOrderPayload.give(chief, dev.primordia.core.companion.OrderWheel.Entry.WORK);
        helper.assertTrue(TribeRoles.order(server, t.id()) == TribeOrder.WORK, "The Work wedge");
        chief.setData(dev.primordia.neoforge.Primordia.FORM, dev.primordia.neoforge.form.Forms.get(chief).withStage(dev.primordia.core.stage.Stage.CREATURE));
        dev.primordia.neoforge.network.WhistleOrderPayload.give(chief, dev.primordia.core.companion.OrderWheel.Entry.RALLY);
        helper.assertTrue(TribeRoles.order(server, t.id()) == TribeOrder.WORK && wheel != null, "A creature's wheel has no tribe wedges");
        cleanUp(helper, t);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tribe_work_field", timeoutTicks = 600)
    public static void gathererHarvestsAndReplants(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        clear(helper);
        alone(helper);
        BlockPos[] field = {new BlockPos(4, 1, 4), new BlockPos(5, 1, 4), new BlockPos(4, 1, 5)};
        List<CreatureEntity> kin = new ArrayList<>();
        // Members answer their chief and sit while no chief is around, so the chief is here.
        ServerPlayer chief = TestPlayers.mock(helper);
        Tribe[] made = {null};
        helper.startSequence().thenWaitUntil(() -> {
            // A boss arena that stood overhead leaves the ground dark for a moment, and wheat set in the dark pops off.
            for (BlockPos p : field)
                helper.assertTrue(helper.getLevel().getRawBrightness(helper.absolutePos(p), 0) > 8, "Light enough for wheat at " + p);
        }).thenExecute(() -> {
            // Ripe crops other tests left in the arenas round this one draw the gatherer off before it goes home
            // (which arena a test gets depends on how many tests run), and so do berries, water and grass: whatever it would pick goes first.
            nothingToPick(helper);
            for (BlockPos p : field) {
                helper.setBlock(p.below(), Blocks.FARMLAND);
                helper.setBlock(p, ((CropBlock) Blocks.WHEAT).getStateForAge(7));
            }
            made[0] = tribe(helper, chief.getUUID(), Diet.HERBIVORE, 1, kin);
            targets(helper, made[0], Roles.GATHERER, 1);
            TribeRoles.recheck(server, made[0]);
        }).thenWaitUntil(() -> {
            Tribe t = made[0];
            for (BlockPos p : field)
                helper.assertTrue(helper.getBlockState(p).is(Blocks.WHEAT) && !((CropBlock) Blocks.WHEAT).isMaxAge(helper.getBlockState(p)),
                        "Harvested and replanted at " + p + ": " + helper.getBlockState(p) + " below " + helper.getBlockState(p.below()) + " role " + role(helper, t, kin.get(0)) + " at " + kin.get(0).blockPosition() + " job " + kin.get(0).work.job());
            Tribe now = TribeSavedData.get(server).get(t.id()).orElseThrow();
            helper.assertTrue(now.food() > 0, "The harvest reached the Totem: " + now.food() + ", doing " + dev.primordia.neoforge.job.Activities.of(kin.get(0).getUUID()) + " at " + helper.relativePos(kin.get(0).blockPosition()));
            cleanUp(helper, now);
        }).thenSucceed();
    }

    @GameTest(template = "floor", batch = "tribe_work_pen", timeoutTicks = 200)
    public static void hunterSkipsTheLastTwo(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        clear(helper);
        // Prey an earlier test left nearby would draw the hunter, and the test is only about these two.
        for (var e : helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new net.minecraft.world.phys.AABB(helper.absolutePos(new BlockPos(4, 1, 4))).inflate(64))) e.discard();
        Cow a = helper.spawn(EntityType.COW, new BlockPos(5, 1, 5));
        Cow b = helper.spawn(EntityType.COW, new BlockPos(6, 1, 5));
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, TestPlayers.mock(helper).getUUID(), Diet.CARNIVORE, 1, kin);
        targets(helper, t, Roles.HUNTER, 1);
        TribeRoles.recheck(server, t);
        helper.assertTrue(role(helper, t, kin.get(0)).equals(Roles.HUNTER), "A meat-eating tribe hunts");
        helper.runAfterDelay(120, () -> {
            helper.assertTrue(a.isAlive() && b.isAlive(), "The last two cows are left to breed: " + a.getLastDamageSource() + " / " + b.getLastDamageSource() + " " + a.getLastHurtByMob() + " " + b.getLastHurtByMob());
            var target = kin.get(0).getTarget();
            helper.assertTrue(target != a && target != b, "The hunter isn't after them");
            helper.assertTrue(target == null, "Nor after anything else: " + target + (target == null ? "" : " at " + helper.relativeVec(target.position())));
            cleanUp(helper, t);
            helper.succeed();
        });
    }

    // ---- huts -------------------------------------------------------------------------------------------------

    /** Claims the chunks around the test for the tribe, as founding would. */
    private static void claim(GameTestHelper helper, Tribe t) {
        var server = helper.getLevel().getServer();
        var land = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, t.id());
        for (var c : dev.primordia.core.tribe.TribeRules.claimChunks(t.totem().dim(), t.totem().x(), t.totem().z(), 1)) {
            dev.primordia.neoforge.claim.Claims.claim(server, c, land, 0, t.chief());
        }
    }

    private static void unclaim(GameTestHelper helper, Tribe t) {
        dev.primordia.neoforge.claim.Claims.releaseAll(helper.getLevel().getServer(),
                new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, t.id()));
    }

    /** A hut staked in its second style, turned once and flipped, is ordered and shown as that style (the cellar fits under the test's roof). */
    @GameTest(template = "floor", batch = "tribe_huts")
    public static void hutStylesAndFlips(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerPlayer chief = TestPlayers.mock(helper);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 0, kin);
        claim(helper, t);
        Tribes.storeFood(server, t.id(), 100);
        BlockPos origin = helper.absolutePos(new BlockPos(4, 1, 4));
        TribeHuts.Stake stake = new TribeHuts.Stake("larder", t.id(), 0, 1).turned().flipped();
        helper.assertTrue(stake.turns() == (1 | dev.primordia.core.work.Blueprint.MIRROR), "Turned once and flipped: " + stake.turns());
        helper.assertTrue(stake.turned().turns() == (2 | dev.primordia.core.work.Blueprint.MIRROR), "Turning keeps the flip");

        var cards = TribeHuts.cards(server, t.id());
        helper.assertTrue(cards.stream().allMatch(c -> c.styles().size() == (dev.primordia.core.tribe.HutKind.parse(c.hut()).orElseThrow().small() ? 1 : 3)), "Every hut offers three styles, a small hut one");
        helper.assertTrue(cards.stream().flatMap(c -> c.styles().stream()).noneMatch(st -> st.need().containsKey("primordia:painted_planks")),
                "Hut paint is listed as the oak planks that pay for it");

        var order = TribeHuts.stake(chief, stake, origin);
        helper.assertTrue(order.isPresent(), "Staked");
        helper.assertTrue(order.get().blueprint().equals("primordia:larder_cellar") && order.get().turns() == stake.turns(),
                "The order is the Stone cellar, flipped: " + order.get().blueprint() + " " + order.get().turns());
        var cellar = dev.primordia.neoforge.work.Blueprints.get("primordia:larder_cellar").orElseThrow();
        helper.assertTrue(TribeHuts.progress(server, t.id()).map(p -> p.total() == cellar.cells().size()).orElse(false), "Progress counts the cellar's blocks");
        var sites = TribeHuts.sites(server, t);
        helper.assertTrue(sites.size() == 1 && sites.get(0).blueprint().equals("primordia:larder_cellar") && sites.get(0).origin().equals(origin),
                "The site is sent for the ghost");

        // Every block of a flipped cellar lands; its walls are hut paint.
        dev.primordia.neoforge.work.Building.placeAll(helper.getLevel(), cellar, origin, stake.turns());
        int painted = 0;
        for (BlockPos p : TribeHuts.footprint(cellar, origin, stake.turns()))
            if (helper.getLevel().getBlockState(p).is(dev.primordia.neoforge.tribe.TribePaint.PAINTED_PLANKS.get())) painted++;
        helper.assertTrue(painted >= 10, "The cellar's walls are painted: " + painted);

        TribeHuts.cancel(chief, t.id(), order.get().id());
        unclaim(helper, t);
        cleanUp(helper, t);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tribe_huts")
    public static void hutStakeChecksGroundFoodAndClaim(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerPlayer chief = TestPlayers.mock(helper);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 0, kin);
        BlockPos origin = helper.absolutePos(new BlockPos(4, 1, 4));
        TribeHuts.Stake stake = new TribeHuts.Stake("larder", t.id(), 0);

        helper.assertTrue(TribeHuts.stake(chief, stake, origin).isEmpty(), "Refused outside the tribe's land");
        claim(helper, t);
        helper.assertTrue(TribeHuts.stake(chief, stake, origin).isEmpty(), "Refused without food");
        Tribes.storeFood(server, t.id(), 100);
        helper.setBlock(new BlockPos(4, 2, 4), Blocks.COBBLESTONE_WALL);
        helper.assertTrue(TribeHuts.stake(chief, stake, origin).isEmpty(), "Refused over a player's wall");
        helper.setBlock(new BlockPos(4, 2, 4), Blocks.AIR);
        helper.assertFalse(TribeHuts.stake(TestPlayers.mock(helper), stake, origin).isPresent(), "Only the chief stakes huts");

        var order = TribeHuts.stake(chief, stake, origin);
        helper.assertTrue(order.isPresent(), "Staked over clear ground");
        helper.assertTrue(order.get().free(), "Paid in food only: the builders bring their own wood and stone");
        Tribe now = TribeSavedData.get(server).get(t.id()).orElseThrow();
        helper.assertTrue(now.food() == 100 - HutKind.LARDER.food(), "The food is paid: " + now.food());
        helper.assertTrue(TribeHuts.progress(server, t.id()).map(p -> p.hut().equals("larder") && p.total() > 0).orElse(false), "The Huts tab shows it building");
        helper.assertTrue(TribeHuts.cards(server, t.id()).stream().allMatch(c -> c.refusal().isPresent()), "One hut at a time");

        // A player builds into the site after it was staked: builders leave it standing.
        BlockPos wallAt = origin.above();
        helper.getLevel().setBlockAndUpdate(wallAt, Blocks.COBBLESTONE.defaultBlockState());
        var bp = TribeHuts.blueprint(HutKind.LARDER).orElseThrow();
        var steps = dev.primordia.neoforge.work.Building.steps(bp, 0);
        boolean tried = false;
        for (int i = 0; i < steps.size(); i++) {
            if (!dev.primordia.neoforge.work.Building.posOf(order.get(), steps.get(i)).equals(wallAt)) continue;
            var r = dev.primordia.neoforge.work.Building.step(helper.getLevel(), order.get(), i, steps.get(i),
                    dev.primordia.core.work.MaterialStore.FREE, kin.isEmpty() ? chief : kin.get(0));
            helper.assertTrue(r == dev.primordia.neoforge.work.Building.StepResult.SKIPPED, "The step over the wall is skipped: " + r);
            tried = true;
        }
        helper.assertTrue(tried, "The hut has a step where the wall stands");
        helper.assertTrue(helper.getLevel().getBlockState(wallAt).is(Blocks.COBBLESTONE), "The player's block still stands");
        // ...and that step counts as settled, so builders finish instead of skipping it again forever (the Den that
        // kept building past 75/75).
        for (var p : steps)
            if (dev.primordia.neoforge.work.Building.posOf(order.get(), p).equals(wallAt))
                helper.assertTrue(dev.primordia.neoforge.work.Building.settled(helper.getLevel(), order.get(), p), "The skipped step is settled");

        // A hut block broken drops nothing: builders put it back for free, so a drop would be endless blocks.
        var level = helper.getLevel();
        BlockPos hutAt = null;
        net.minecraft.world.level.block.state.BlockState hutState = null;
        for (var p : steps) {
            BlockPos at = dev.primordia.neoforge.work.Building.posOf(order.get(), p);
            var want = dev.primordia.neoforge.work.Building.stateOf(p.block());
            if (p.isAir() || at.equals(wallAt) || want.isEmpty() || want.get().hasBlockEntity()
                    || dev.primordia.neoforge.work.Building.costOf(want.get()) == net.minecraft.world.item.Items.AIR) continue;
            hutAt = at;
            hutState = want.get();
            break;
        }
        helper.assertTrue(hutAt != null, "The hut has a plain block");
        level.setBlockAndUpdate(hutAt, hutState);
        helper.assertTrue(dev.primordia.neoforge.work.Building.freeBuildingBlock(level, hutAt, hutState), "It is a free hut's block");
        level.destroyBlock(hutAt, true, chief);
        var box = new net.minecraft.world.phys.AABB(hutAt).inflate(2);
        helper.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box).isEmpty(), "Broken, it drops nothing");
        helper.assertFalse(dev.primordia.neoforge.work.Building.freeBuildingBlock(level, hutAt, Blocks.DIAMOND_BLOCK.defaultBlockState()),
                "A block the hut doesn't want there still drops");
        level.setBlockAndUpdate(hutAt, Blocks.AIR.defaultBlockState());

        helper.assertTrue(TribeHuts.cancel(chief, t.id(), order.get().id()), "The chief cancels");
        helper.assertTrue(TribeSavedData.get(server).get(t.id()).orElseThrow().food() == 100, "Cancelling gives the food back");
        unclaim(helper, t);
        cleanUp(helper, t);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tribe_huts")
    public static void totemStoresPayAndHutsFinish(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerPlayer chief = TestPlayers.mock(helper);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 1, kin);
        helper.setBlock(new BlockPos(1, 1, 3), Blocks.CHEST);
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) helper.getBlockEntity(new BlockPos(1, 1, 3));
        chest.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 5));
        var o = new dev.primordia.core.work.WorkOrder(UUID.randomUUID(), Owner.settlement(t.id()), "primordia:den",
                t.totem().dim(), t.totem().x() + 30, t.totem().y(), t.totem().z(), 0, false);
        var store = dev.primordia.neoforge.work.Building.storeFor(helper.getLevel(), o);
        helper.assertTrue(store.count("minecraft:oak_slab") == 5, "Planks beside the Totem pay for slabs, far from the site");
        helper.assertTrue(store.take("minecraft:oak_slab", 2) == 2 && chest.getItem(0).getCount() == 3, "and are taken");
        var cards = TribeHuts.cards(server, t.id());
        helper.assertTrue(cards.size() == dev.primordia.core.tribe.HutKind.PLANNED.size() && cards.get(0).need().isEmpty() && cards.get(0).food() == dev.primordia.core.tribe.HutKind.DEN.food(), "Cards ask for food only");

        targets(helper, t, Roles.GUARD, 1);
        TribeRoles.recheck(server, t);
        helper.assertTrue(role(helper, t, kin.get(0)).equals(Roles.IDLE) && kin.get(0).tribeTool().isEmpty(), "No guards, and no tools, before a Watch Post");
        double before = TribeRoles.skill(kin.get(0), Roles.GUARD);
        TribeWorkData.get(server).put(TribeWorkData.get(server).of(t).withHut(new dev.primordia.core.tribe.HutPlan(HutKind.WATCH_POST, o.id(), false)));
        TribeHuts.finish(server, t, new dev.primordia.core.tribe.HutPlan(HutKind.WATCH_POST, o.id(), false));
        helper.assertTrue(role(helper, t, kin.get(0)).equals(Roles.GUARD) && kin.get(0).work.job() == Job.GUARD, "A finished Watch Post unlocks guards");
        helper.assertTrue(TribeRoles.skill(kin.get(0), Roles.GUARD) > before, "and its shields help them");
        helper.assertTrue(kin.get(0).tribeTool().equals("tribe_shield"), "The guard carries the shield: " + kin.get(0).tribeTool());
        helper.assertTrue(kin.get(0).getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR) >= dev.primordia.core.tribe.TribeCombatRules.SHIELD_ARMOUR,
                "and the shield is armour in a fight");
        Tribe now = TribeSavedData.get(server).get(t.id()).orElseThrow();
        helper.assertTrue(now.finishedHuts() == 1 && TribeHuts.cards(server, t.id()).get(2).built() == 1, "Counted as built");
        cleanUp(helper, now);
        helper.succeed();
    }

    /** Kin grow into the body designed for their job, an eighth of the way at a time, and it holds through a save. */
    @GameTest(template = "floor", batch = "tribe_bodies")
    public static void kinGrowIntoTheBodyOfTheirJob(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerPlayer chief = TestPlayers.mock(helper);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe bare = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 3, kin);
        var body = kin.get(0).genome().orElseThrow();
        Tribe t = new Tribe(bare.id(), bare.chief(), bare.name(), bare.totem(), new ChiefCopy(body, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 0, bare.members(), 0, 0, 0,
                TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, 3);
        var parts = dev.primordia.neoforge.data.PartDataLoader.INSTANCE;
        var design = dev.primordia.core.genome.GenomeEdits.addPart(body, parts.get("primordia:horn").or(() -> parts.all().values().stream().filter(d -> d.stats().attack() > 0).findFirst()).orElseThrow());
        var bodies = dev.primordia.core.tribe.JobBodies.NONE.with(dev.primordia.core.tribe.JobBodies.Plan.FIGHTER, design);
        // One of another line is left as it is.
        var other = Presets.ALL.get("hexapod").apply(UUID.randomUUID());
        kin.get(2).setGenome(other);
        long now = helper.getLevel().getGameTime();
        for (CreatureEntity c : kin) JobBodyData.grow(c, t, Roles.HUNTER, bodies);
        helper.assertTrue(dev.primordia.core.tribe.JobBodies.alike(kin.get(0).genome().orElseThrow(), body), "Nothing changes at once");
        kin.get(0).setHealth(kin.get(0).getMaxHealth() * 0.5f);
        JobBodyData.forTestsAge(kin.get(0), now - dev.primordia.core.tribe.BodyMorph.DAY / 2);
        JobBodyData.grow(kin.get(0), t, Roles.HUNTER, bodies);
        helper.assertTrue(kin.get(0).getPersistentData().contains(JobBodyData.TAG), "Halfway through the day it is still growing");
        helper.assertTrue(Math.abs(kin.get(0).getHealth() / kin.get(0).getMaxHealth() - 0.5) < 0.05, "and as hurt as it was: " + kin.get(0).getHealth());
        JobBodyData.forTestsAge(kin.get(0), now - dev.primordia.core.tribe.BodyMorph.DAY);
        JobBodyData.grow(kin.get(0), t, Roles.HUNTER, bodies);
        helper.assertTrue(dev.primordia.core.tribe.JobBodies.alike(kin.get(0).genome().orElseThrow(), design) && !kin.get(0).getPersistentData().contains(JobBodyData.TAG), "After a day it has the design");
        helper.assertTrue(kin.get(0).genome().orElseThrow().id().equals(body.id()), "under the tribe's own line");
        helper.assertTrue(kin.get(2).genome().orElseThrow().equals(other), "Somebody from elsewhere keeps their body");
        // Between jobs it keeps the body; as a worker it goes back to the chief's.
        JobBodyData.grow(kin.get(0), t, Roles.IDLE, bodies);
        helper.assertTrue(!kin.get(0).getPersistentData().contains(JobBodyData.TAG), "Idle, it stays a fighter");
        JobBodyData.grow(kin.get(0), t, Roles.GATHERER, bodies);
        JobBodyData.forTestsAge(kin.get(0), now - dev.primordia.core.tribe.BodyMorph.DAY);
        JobBodyData.grow(kin.get(0), t, Roles.GATHERER, bodies);
        helper.assertTrue(dev.primordia.core.tribe.JobBodies.alike(kin.get(0).genome().orElseThrow(), body), "A gatherer without a design has the chief's body");
        // Kept in the world's data.
        JobBodyData data = JobBodyData.get(server);
        data.forTestsPut(t.id(), bodies);
        JobBodyData again = JobBodyData.load(data.save(new net.minecraft.nbt.CompoundTag(), server.registryAccess()), server.registryAccess());
        helper.assertTrue(again.forTestsOf(t.id()).equals(bodies), "Saved and loaded");
        JobBodyData.forget(server, t.id());
        cleanUp(helper, bare);
        helper.succeed();
    }

    /** A design is paid for against the chief's body with nothing spent on it, by the Totem only, and never gives DNA out. */
    @GameTest(template = "floor", batch = "tribe_bodies")
    public static void aDesignCostsWhatItAddsAndMintsNothing(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerPlayer chief = TestPlayers.mock(helper);
        var plan = dev.primordia.core.tribe.JobBodies.Plan.WORKER;
        Tribe bare = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 1, new ArrayList<>());
        var own = Presets.ALL.get("starter").apply(chief.getUUID());
        own = new dev.primordia.core.genome.Genome(own.format(), own.id(), own.name(), own.author(), own.segments(), own.spineLength(), own.parts(), own.paint(), own.generation(), 500, own.build());
        dev.primordia.neoforge.form.Forms.set(chief, java.util.Optional.of(own));
        Tribe t = new Tribe(bare.id(), bare.chief(), bare.name(), bare.totem(), new ChiefCopy(own, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 0, bare.members(), 0, 0, 0,
                TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, 1);
        TribeSavedData.get(server).put(t);
        chief.moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(Tribes.totemPos(t).above()));
        var parts = dev.primordia.neoforge.data.PartDataLoader.INSTANCE;
        var mouth = own.parts().stream().filter(pl -> parts.get(pl.partId()).orElseThrow().slot().is(dev.primordia.core.part.PartSlot.MOUTH)).findFirst().orElseThrow();
        // Everything but the mouth taken off a copy: nothing was spent on it, so nothing comes back.
        var less = own;
        for (int i = own.parts().size() - 1; i >= 0; i--) if (!own.parts().get(i).equals(mouth) && !parts.get(own.parts().get(i).partId()).orElseThrow().slot().is(dev.primordia.core.part.PartSlot.LEG))
            less = dev.primordia.core.genome.GenomeEdits.removePart(less, i);
        Evolution.set(chief, Evolution.get(chief).withDna(1000));
        var r = JobBodyData.save(chief, plan, less);
        helper.assertTrue(r.ok() && Evolution.get(chief).dna() == 1000, "Parts copied from the chief are worth nothing: " + r + ", " + Evolution.get(chief).dna());
        var design = JobBodyData.of(server, t.id()).design(plan).orElseThrow();
        helper.assertTrue(design.dnaSpent() == 0 && design.parts().equals(less.parts()), "Saved with nothing spent");
        r = JobBodyData.save(chief, plan, own);
        int cost = r.cost();
        int now = Evolution.get(chief).dna(); // the day's instinct to evolve may have paid as well
        helper.assertTrue(r.ok() && cost > 0 && JobBodyData.of(server, t.id()).design(plan).orElseThrow().dnaSpent() == cost, "What is put on is paid for: " + r);
        r = JobBodyData.save(chief, plan, less);
        helper.assertTrue(r.ok() && r.cost() <= 0 && -r.cost() <= cost && Evolution.get(chief).dna() == now - r.cost(), "What comes back is at most what was paid: " + r + " after " + cost);
        helper.assertTrue(JobBodyData.of(server, t.id()).design(plan).orElseThrow().dnaSpent() == cost + r.cost(), "and is no longer counted as spent");
        var gone = dev.primordia.core.genome.GenomeEdits.removePart(less, less.parts().indexOf(mouth));
        helper.assertTrue(!JobBodyData.save(chief, plan, gone).ok(), "A body needs a mouth");
        ServerPlayer stranger = TestPlayers.mock(helper);
        helper.assertTrue(!JobBodyData.save(stranger, plan, own).ok() && !JobBodyData.open(stranger, plan), "Only the chief may");
        // A kin itself can't be taken apart for DNA, which it would only grow again.
        CreatureEntity one = (CreatureEntity) helper.getLevel().getEntity(t.members().get(0).id());
        int kept = Evolution.get(chief).dna();
        var at = Tribes.totemPos(t);
        dev.primordia.neoforge.ownership.OwnershipData.get(server).putSettlement(new dev.primordia.core.ownership.Settlement(t.id(), t.name(), t.id(), java.util.Optional.of(chief.getUUID()),
                t.totem().dim(), at.getX(), at.getY(), at.getZ()));
        helper.assertTrue(one.isOwnedBy(chief), "The chief leads this kin");
        var refused = dev.primordia.neoforge.network.SaveGenomePayload.applyEdit(chief, one, less);
        helper.assertTrue(!refused.ok() && refused.message().startsWith("Shape the bodies") && Evolution.get(chief).dna() == kept, "Kin are not edited one by one: " + refused);
        chief.moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(Tribes.totemPos(t).offset(90, 0, 0)));
        helper.assertTrue(!JobBodyData.save(chief, plan, own).ok(), "and only at home");
        JobBodyData.forget(server, t.id());
        cleanUp(helper, bare);
        helper.succeed();
    }

    /** The scene that pictures the bodies for jobs has its tribe, twice over, and every screen it asks for. */
    @GameTest(template = "floor", batch = "tribe_bodies_scene", timeoutTicks = 200)
    public static void thePicturesOfBodiesFindTheirTribe(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3, 1, 3)));
        for (int n = 0; n < 2; n++) {
            JobBodyScene.leave(p);
            helper.assertTrue(Tribes.ledBy(p).isEmpty(), "They lead nobody");
            var totem = JobBodyScene.found(p).orElse(null);
            helper.assertTrue(totem != null && Tribes.ledBy(p).filter(t -> Tribes.totemPos(t).equals(totem)).isPresent(), "A tribe is founded: " + totem);
            Evolution.set(p, Evolution.get(p).withDna(4000));
            Tribes.refreshCopy(p);
            for (var plan : dev.primordia.core.tribe.JobBodies.Plan.values()) helper.assertTrue(JobBodyData.open(p, plan), "The editor opens on a " + plan.id());
            helper.assertTrue(dev.primordia.neoforge.entity.NestBlock.nestNear(p.level(), p.blockPosition()) && Primordia.openSelfEditor(p), "and on the chief's own body");
            helper.assertTrue(p.serverLevel().getBlockEntity(totem) instanceof dev.primordia.neoforge.tribe.TotemBlockEntity be && be.tribe().isPresent(), "The Totem has pages to show");
        }
        JobBodyScene.leave(p);
        helper.succeed();
    }

    /** A world from before bodies for jobs: what the tribe's training had cost is paid back to its chief, once, and a colony's stays. */
    @GameTest(template = "floor", batch = "tribe_bodies")
    public static void oldTrainingIsPaidBackOnce(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerPlayer chief = TestPlayers.mock(helper);
        Tribe t = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 1, new ArrayList<>());
        var old = new net.minecraft.nbt.CompoundTag();
        old.putInt(dev.primordia.neoforge.save.Versioned.FIELD, 2);
        var one = new net.minecraft.nbt.CompoundTag();
        one.putUUID("Tribe", t.id());
        one.putInt("KinTier", 2);
        one.putInt("ColonistTier", 1);
        var ranks = new net.minecraft.nbt.CompoundTag();
        ranks.putInt("hunter", 2);
        ranks.putInt("builder", 1);
        one.put("Mastery", ranks);
        var all = new net.minecraft.nbt.ListTag();
        all.add(one);
        old.put("Tribes", all);
        TribeUpgradeData loaded = TribeUpgradeData.FACTORY.deserializer().apply(old, server.registryAccess());
        // Through another save before anybody is there to be paid.
        loaded = TribeUpgradeData.FACTORY.deserializer().apply(loaded.save(new net.minecraft.nbt.CompoundTag(), server.registryAccess()), server.registryAccess());
        helper.assertTrue(loaded.forTestsState(t.id()).colonistTier() == 1, "The colonists' training stays");
        Evolution.set(chief, Evolution.get(chief).withDna(10));
        int earned = Evolution.get(chief).lifetimeDna();
        loaded.refund(chief, t, true);
        int back = 150 + 250 + 60 + 120 + 60;
        helper.assertTrue(Evolution.get(chief).dna() == 10 + back && Evolution.get(chief).lifetimeDna() == earned, "Paid back, and not counted as earned: " + Evolution.get(chief).dna());
        loaded.refund(chief, t, true);
        loaded = TribeUpgradeData.FACTORY.deserializer().apply(loaded.save(new net.minecraft.nbt.CompoundTag(), server.registryAccess()), server.registryAccess());
        loaded.refund(chief, t, true);
        helper.assertTrue(Evolution.get(chief).dna() == 10 + back, "Once: " + Evolution.get(chief).dna());
        cleanUp(helper, t);
        helper.succeed();
    }

    /** Kin have all of their body's health, and with a Mender's Hut a healer seat heals the others. */
    @GameTest(template = "floor", batch = "tribe_combat")
    public static void kinShareAndTheHealer(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerPlayer chief = TestPlayers.mock(helper);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 2, kin);
        var health = kin.get(0).getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
        double body = health.getBaseValue();
        helper.assertTrue(Math.abs(health.getValue() - body) < 1e-6, "Kin have all of their body's health: " + health.getValue() + " of " + body);
        helper.assertTrue(kin.get(0).getHealth() <= health.getValue(), "and their health fits under it");

        Tribe den = new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), t.food(), t.members(), 1, 0, 1, t.freeHatched(),
                t.nextFreeHatch(), 0, t.foundedDay(), t.joinCounter());
        TribeSavedData.get(server).put(den);
        targets(helper, den, Roles.GATHERER, 2);
        TribeRoles.recheck(server, den);
        helper.assertTrue(TribeCombatRules.healers(TribeSavedData.get(server).get(t.id()).orElseThrow()).isEmpty(),
                "A Den alone gives no healer now (job system step 6)");
        // The Mender's Hut opens the Healer job; a healer seat is filled and carries the staff.
        TribeWorkData.get(server).put(TribeWorkData.get(server).of(den).withHut(new dev.primordia.core.tribe.HutPlan(
                dev.primordia.core.tribe.HutKind.MENDER, java.util.UUID.randomUUID(), true)));
        TribeWorkData.get(server).put(TribeWorkData.get(server).of(den).withTarget(Roles.GATHERER, 1)
                .withTarget(dev.primordia.core.job.JobCatalogue.HEALER, 1));
        TribeRoles.recheck(server, den);
        Tribe now = TribeSavedData.get(server).get(t.id()).orElseThrow();
        helper.assertTrue(TribeCombatRules.healers(now).size() == 1, "One healer seat filled: " + now.members());
        CreatureEntity healer = kin.stream().filter(k -> k.getUUID().equals(TribeCombatRules.healers(now).get(0))).findFirst().orElseThrow();
        CreatureEntity hurt = kin.stream().filter(k -> k != healer).findFirst().orElseThrow();
        helper.assertTrue(healer.tribeTool().equals(TribeCombatRules.HEALER_TOOL), "The healer carries the healer staff: " + healer.tribeTool());
        hurt.setHealth(1);
        int healed = TribeCombat.heal(server, now);
        helper.assertTrue(healed >= 1 && Math.abs((hurt.getHealth() - 1) - TribeCombatRules.healAmount(true)) < 1e-3,
                "The healer heals a hurt member nearby, at the Mender's rate: " + hurt.getHealth());
        cleanUp(helper, den);
        helper.succeed();
    }

    /**
     * Playtest: kin kept attacking a creature the chief had just befriended. A fight that began while it was wild
     * stops once it is a friend, and kin don't pick it straight back up.
     */
    @GameTest(template = "floor", batch = "tribe_allies", timeoutTicks = 100)
    public static void kinStopFightingANewFriend(GameTestHelper helper) {
        ServerPlayer chief = TestPlayers.mock(helper);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 1, kin);
        BlockPos at = helper.absolutePos(TOTEM);
        // As Tribes.found does: the tribe is a settlement the chief leads.
        dev.primordia.neoforge.ownership.OwnershipData.get(helper.getLevel().getServer()).putSettlement(new dev.primordia.core.ownership.Settlement(
                t.id(), "Work Tribe", t.id(), java.util.Optional.of(chief.getUUID()),
                helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()));
        CreatureEntity member = kin.get(0);
        CreatureEntity wild = helper.spawn(Primordia.CREATURE.get(), new BlockPos(5, 1, 5));
        wild.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
        wild.setNoAi(true);
        wild.setInvulnerable(true);
        member.setTarget(wild);
        member.setLastHurtByMob(wild);
        helper.assertTrue(member.getTarget() == wild, "The kin is fighting the wild creature");
        wild.tame(chief); // befriended by the chief
        helper.succeedWhen(() -> {
            helper.assertTrue(member.getTarget() == null, "The kin dropped its new friend as a target: " + member.getTarget());
            helper.assertTrue(member.getLastHurtByMob() != wild, "and won't take it back up for the old hit");
        });
    }

    /** Raiders with torches burn a finished hut: enough of it goes that it stops working until it is repaired. */
    @GameTest(template = "floor", batch = "tribe_huts_fire")
    public static void raidersTorchAHut(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        @SuppressWarnings("removal") ServerPlayer chief = TestPlayers.mock(helper);
        Tribe t = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 0, new ArrayList<>());
        claim(helper, t);
        Tribes.storeFood(server, t.id(), 100);
        helper.assertTrue(TribeHuts.torch(server, t).isEmpty(), "Nothing to burn before a hut stands");
        var order = TribeHuts.stake(chief, new TribeHuts.Stake("larder", t.id(), 0), helper.absolutePos(new BlockPos(4, 1, 4)));
        helper.assertTrue(order.isPresent(), "Staked");
        List<BlockPos> blocks = TribeHuts.hutBlocks(order.get());
        for (BlockPos b : blocks) helper.getLevel().setBlockAndUpdate(b, net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
        var plan = TribeRoles.work(server, t).huts().get(0);
        TribeHuts.finish(server, t, plan);
        t = TribeSavedData.get(server).get(t.id()).orElseThrow();
        helper.assertTrue(t.larders() == 1, "The Larder is up");
        var burnt = TribeHuts.torch(server, t);
        helper.assertTrue(burnt.isPresent() && burnt.get().equals("Larder"), "The Larder burns: " + burnt);
        long gone = blocks.stream().filter(b -> !helper.getLevel().getBlockState(b).is(net.minecraft.world.level.block.Blocks.OAK_PLANKS)).count();
        helper.assertTrue(gone >= blocks.size() * TribeHuts.WRECKED_SHARE, "Enough burnt to wreck it: " + gone + " of " + blocks.size());
        t = TribeSavedData.get(server).get(t.id()).orElseThrow();
        helper.assertTrue(t.larders() == 0 && TribeRoles.work(server, t).huts().get(0).repairing(), "It stops working until repaired");
        helper.assertTrue(TribeHuts.torch(server, t).isEmpty(), "A hut under repair isn't burnt again");
        cleanUp(helper, t);
        helper.succeed();
    }

    /** A standing hut put up at once for a test: its order, its real blocks and the tribe's finished plan. */
    private static dev.primordia.core.work.WorkOrder standing(GameTestHelper helper, Tribe t, HutKind kind, BlockPos rel) {
        var server = helper.getLevel().getServer();
        BlockPos at = helper.absolutePos(rel);
        var o = new dev.primordia.core.work.WorkOrder(UUID.randomUUID(), Owner.settlement(t.id()), kind.blueprint(), t.totem().dim(),
                at.getX(), at.getY(), at.getZ(), 0, true);
        dev.primordia.neoforge.work.WorkData.get(server).board().restore(o);
        dev.primordia.neoforge.work.Building.placeAll(helper.getLevel(), dev.primordia.neoforge.work.Blueprints.get(o.blueprint()).orElseThrow(), at, 0);
        o.next(List.of(), step -> true);
        TribeWorkData.get(server).put(TribeWorkData.get(server).of(t).withHut(new dev.primordia.core.tribe.HutPlan(kind, o.id(), true)));
        dev.primordia.neoforge.tribe.HutLife.refresh();
        return o;
    }

    private static void takeDown(GameTestHelper helper, dev.primordia.core.work.WorkOrder o) {
        dev.primordia.neoforge.work.Building.takeDown(helper.getLevel(), o);
        o.retire();
        dev.primordia.neoforge.tribe.HutLife.refresh();
    }

    /** Logs and stone in the stores each take a quarter off a hut's food, and come back if it is called off. */
    @GameTest(template = "floor", batch = "tribe_huts")
    public static void woodAndStoneLowerAHutsPrice(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        @SuppressWarnings("removal") ServerPlayer chief = TestPlayers.mock(helper);
        Tribe t = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 0, new ArrayList<>());
        claim(helper, t);
        Tribes.storeFood(server, t.id(), 50);
        BlockPos origin = helper.absolutePos(new BlockPos(4, 1, 4));
        TribeHuts.Stake stake = new TribeHuts.Stake("larder", t.id(), 0);
        java.util.function.Supplier<TribeHuts.HutCard> card = () -> TribeHuts.cards(server, t.id()).stream().filter(c -> c.hut().equals("larder")).findFirst().orElseThrow();
        int n = dev.primordia.core.tribe.HutRules.helpItems(HutKind.LARDER);
        chief.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG, 64));
        helper.assertTrue(card.get().food() == 80 && card.get().takes().isEmpty(), "What the chief carries is never counted");
        helper.setBlock(new BlockPos(1, 1, 3), Blocks.CHEST);
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) helper.getBlockEntity(new BlockPos(1, 1, 3));
        chest.setItem(1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BIRCH_LOG, n - 1));
        helper.assertTrue(card.get().food() == 80 && card.get().refusal().isPresent() && TribeHuts.stake(chief, stake, origin).isEmpty(), "One log short, it costs the whole price");
        chest.setItem(2, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG, 3));
        helper.assertTrue(card.get().food() == 60 && card.get().helped() == dev.primordia.core.tribe.HutRules.LOGS, "Any logs count: " + card.get().food());
        helper.assertTrue(card.get().takes().equals((n - 1) + " Birch Log, 1 Oak Log"), "The card names what goes: " + card.get().takes());
        chest.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, n + 5));
        helper.assertTrue(card.get().food() == 40 && card.get().refusal().isEmpty(), "Stone in the stores takes off as much: " + card.get().food());

        var order = TribeHuts.stake(chief, stake, origin);
        helper.assertTrue(order.isPresent(), "Staked for less food than it costs");
        helper.assertTrue(TribeSavedData.get(server).get(t.id()).orElseThrow().food() == 10, "Forty is paid");
        helper.assertTrue(chief.getInventory().countItem(net.minecraft.world.item.Items.OAK_LOG) == 64 && chest.getItem(1).isEmpty() && chest.getItem(2).getCount() == 2
                && chest.getItem(0).getCount() == 5, "and the logs and stone");
        var works = TribeWorkData.get(server).save(new net.minecraft.nbt.CompoundTag(), server.registryAccess());
        helper.assertTrue(TribeWorkData.load(works, server.registryAccess()).of(t).huts().get(0).helped() == 3, "What was put towards it is saved");
        helper.assertTrue(TribeHuts.cancel(chief, t.id(), order.get().id()), "Called off");
        helper.assertTrue(TribeSavedData.get(server).get(t.id()).orElseThrow().food() == 50, "Only the food that was paid comes back");
        helper.assertTrue(chief.getInventory().countItem(net.minecraft.world.item.Items.COBBLESTONE) == n && chief.getInventory().countItem(net.minecraft.world.item.Items.OAK_LOG) == 64 + n, "with the logs and stone");
        chest.clearContent();
        // One that stood and was moved gives back no more food than it can have cost, and no logs or stone.
        var moved = TribeHuts.stake(chief, new TribeHuts.Stake("larder", t.id(), 0, 0, true), origin);
        helper.assertTrue(moved.isPresent() && TribeSavedData.get(server).get(t.id()).orElseThrow().food() == 50, "Staked again for nothing");
        TribeHuts.cancel(chief, t.id(), moved.get().id());
        helper.assertTrue(TribeSavedData.get(server).get(t.id()).orElseThrow().food() == 90 && chief.getInventory().countItem(net.minecraft.world.item.Items.COBBLESTONE) == n, "Moving makes no food of logs");
        unclaim(helper, t);
        cleanUp(helper, t);
        helper.succeed();
    }

    /** A hunter walks to the Armoury and takes its weapon there; with a foe about it has it at once. */
    @GameTest(template = "floor", batch = "tribe_hut_arms", timeoutTicks = 700)
    public static void huntersFetchTheirWeapon(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var level = helper.getLevel();
        level.setDayTime(level.getDayTime() / 24_000 * 24_000 + 3_000);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), Diet.OMNIVORE, 1, kin);
        var o = standing(helper, t, HutKind.ARMOURY, new BlockPos(5, 1, 5));
        TribeWorkData.get(server).put(TribeWorkData.get(server).of(t).withAuto(false).withTarget(Roles.HUNTER, 1).withPin(kin.get(0).getUUID(), Roles.HUNTER));
        CreatureEntity c = kin.get(0);
        TribeRoles.recheck(server, t);
        helper.assertTrue(dev.primordia.neoforge.tribe.TribeTools.held(c).isEmpty(), "Empty-handed until it has been there: " + c.tribeTool());
        helper.assertTrue(!dev.primordia.neoforge.tribe.ArmFetch.kept(c).isEmpty(), "but saved with its weapon");
        c.setTarget(helper.spawn(EntityType.ZOMBIE, new BlockPos(1, 1, 7)));
        dev.primordia.neoforge.tribe.HutLife.forTestsArms(server);
        helper.assertTrue(dev.primordia.neoforge.tribe.TribeTools.held(c).isPresent(), "A foe, and the weapon is in its hands: " + c.tribeTool() + ", " + c.getTarget() + ", " + TribeSavedData.get(server).get(t.id()).orElseThrow().find(c.getUUID()));
        c.getTarget().discard();
        c.setTarget(null);
        c.setTribeTool("");
        BlockPos at = dev.primordia.neoforge.tribe.HutLife.huts(level, t, HutKind.ARMOURY).get(0).floor();
        helper.succeedWhen(() -> {
            TribeRoles.recheck(server, TribeSavedData.get(server).get(t.id()).orElseThrow());
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeTools.held(c).isPresent(), "It has its weapon");
            helper.assertTrue(at.closerToCenterThan(c.position(), 4), "taken at the Armoury: " + c.position() + " from " + at);
            takeDown(helper, o);
            cleanUp(helper, t);
        });
    }

    /** A Den has four straw beds the members sleep in, and a Mender's Hut two for the hurt; a packed-up Den has none. */
    @GameTest(template = "floor", batch = "tribe_hut_beds")
    public static void densAndMendersHaveStrawBeds(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var level = helper.getLevel();
        @SuppressWarnings("removal") ServerPlayer chief = TestPlayers.mock(helper);
        Tribe t = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 0, new ArrayList<>());
        helper.assertTrue(dev.primordia.neoforge.tribe.HutLife.beds(level, t).isEmpty(), "No beds before a Den");
        helper.assertTrue(dev.primordia.neoforge.tribe.HutLife.mendSpot(level, t, 0).isEmpty(), "Nowhere to rest before a Mender's Hut");
        var den = standing(helper, t, HutKind.DEN, new BlockPos(4, 1, 4));
        var beds = dev.primordia.neoforge.tribe.HutLife.beds(level, t);
        helper.assertTrue(beds.size() == TribeRules.POPULATION_PER_DEN, "A bed for each member the Den makes room for: " + beds.size());
        for (var b : beds)
            helper.assertTrue(level.getBlockState(BlockPos.containing(b)).is(dev.primordia.neoforge.tribe.TribePaint.STRAW_BED.get()), "Each bed is a straw bed");
        takeDown(helper, den);
        TribeWorkData.get(server).put(TribeWorkData.get(server).of(t).withoutHut(den.id()));
        dev.primordia.neoforge.tribe.HutLife.refresh();
        helper.assertTrue(dev.primordia.neoforge.tribe.HutLife.beds(level, t).isEmpty(), "A Den that is gone lends no beds");

        var mender = standing(helper, t, HutKind.MENDER, new BlockPos(4, 1, 4));
        var a = dev.primordia.neoforge.tribe.HutLife.mendSpot(level, t, 0);
        var b = dev.primordia.neoforge.tribe.HutLife.mendSpot(level, t, 1);
        helper.assertTrue(a.isPresent() && b.isPresent() && !a.get().equals(b.get()), "Two hurt members get a straw bed each");
        helper.assertTrue(level.getBlockState(BlockPos.containing(a.get())).is(dev.primordia.neoforge.tribe.TribePaint.STRAW_BED.get()), "in the Mender's Hut");
        takeDown(helper, mender);
        cleanUp(helper, t);
        helper.succeed();
    }

    /** A Watch Post shoots at monsters in range and not at anything else, and the tribe's guards hold its foot. */
    @GameTest(template = "floor", batch = "tribe_hut_watch", timeoutTicks = 200)
    public static void aWatchPostShootsAndGuardsHoldIt(GameTestHelper helper) {
        // The zombie stands past the test's own floor, often in the next chunk: until that chunk's entities have loaded,
        // nothing added there can be found, and the post had nothing to shoot at.
        var level = helper.getLevel();
        var chunk = new net.minecraft.world.level.ChunkPos(helper.absolutePos(new BlockPos(4, 1, 4)).offset(7, 0, 0));
        boolean held = level.setChunkForced(chunk.x, chunk.z, true);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(level.areEntitiesLoaded(chunk.toLong())
                && level.isPositionEntityTicking(chunk.getWorldPosition()), "Waiting for the ground to load")).thenExecute(() -> {
            try {
                watchPostShoots(helper);
            } finally {
                if (held) level.setChunkForced(chunk.x, chunk.z, false);
            }
        }).thenSucceed();
    }

    private static void watchPostShoots(GameTestHelper helper) {
        var level = helper.getLevel();
        @SuppressWarnings("removal") ServerPlayer chief = TestPlayers.mock(helper);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 1, kin);
        BlockPos totem = dev.primordia.neoforge.tribe.Tribes.totemPos(t);
        // Under the test's roof this would be a camp under cover, whose first guard holds the way in (TribeBaseGameTests).
        for (int y = totem.getY() + 2; y < totem.getY() + 40; y++) level.setBlockAndUpdate(totem.atY(y), Blocks.AIR.defaultBlockState());
        helper.assertFalse(dev.primordia.neoforge.tribe.CampGround.covered(level, totem), "The Totem stands in the open");
        helper.assertTrue(dev.primordia.neoforge.tribe.HutLife.guardPost(level, t, kin.get(0).getUUID()).equals(totem), "Guards hold the Totem before a Watch Post");
        var post = standing(helper, t, HutKind.WATCH_POST, new BlockPos(4, 1, 4));
        var places = dev.primordia.neoforge.tribe.HutLife.huts(level, t, HutKind.WATCH_POST);
        helper.assertTrue(places.size() == 1, "The Watch Post is found");
        var place = places.get(0);
        BlockPos held = dev.primordia.neoforge.tribe.HutLife.guardPost(level, t, kin.get(0).getUUID());
        helper.assertTrue(!held.equals(totem) && held.distManhattan(place.base()) <= 3, "then the foot of the Watch Post: " + held);

        int range = dev.primordia.neoforge.tribe.HutLife.POST_RANGE;
        helper.assertTrue(dev.primordia.neoforge.tribe.HutLife.shootFrom(level, place, range, 3).isEmpty(), "Nothing to shoot at");
        BlockPos out = helper.absolutePos(new BlockPos(4, 1, 4)).offset(7, 0, 0);
        level.setBlockAndUpdate(out.below(), Blocks.STONE.defaultBlockState());
        var cow = net.minecraft.world.entity.EntityType.COW.create(level);
        cow.moveTo(out.getX() + 0.5, out.getY(), out.getZ() + 0.5);
        cow.setNoAi(true);
        level.addFreshEntity(cow);
        helper.assertTrue(dev.primordia.neoforge.tribe.HutLife.shootFrom(level, place, range, 3).isEmpty(), "A cow is not shot at");
        cow.discard();
        var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        zombie.moveTo(out.getX() + 0.5, out.getY(), out.getZ() + 0.5);
        zombie.setNoAi(true);
        level.addFreshEntity(zombie);
        var shot = dev.primordia.neoforge.tribe.HutLife.shootFrom(level, place, range, 3);
        helper.assertTrue(shot.isPresent() && shot.get() == zombie, "A zombie in range is");
        var arrows = level.getEntitiesOfClass(net.minecraft.world.entity.projectile.Arrow.class, new net.minecraft.world.phys.AABB(place.top()).inflate(6),
                dev.primordia.neoforge.tribe.HutLife::isPostArrow);
        helper.assertTrue(arrows.size() == 1 && arrows.get(0).getY() > zombie.getY() + 3, "by an arrow from the top of the post");
        helper.assertTrue(dev.primordia.neoforge.tribe.HutLife.foe(zombie) && !dev.primordia.neoforge.tribe.HutLife.foe(kin.get(0)) && !dev.primordia.neoforge.tribe.HutLife.foe(chief),
                "Its arrows only ever hurt foes");
        zombie.moveTo(out.getX() + 0.5 + range, out.getY(), out.getZ() + 0.5);
        helper.assertTrue(dev.primordia.neoforge.tribe.HutLife.shootFrom(level, place, range, 3).isEmpty(), "Out of range, it holds");
        arrows.forEach(net.minecraft.world.entity.Entity::discard);
        zombie.discard();
        level.setBlockAndUpdate(out.below(), Blocks.AIR.defaultBlockState());
        takeDown(helper, post);
        cleanUp(helper, t);
    }

    /** The chief packs a finished hut up and stakes it again: no food, no blocks left behind, and it works again when it stands. */
    @GameTest(template = "floor", batch = "tribe_huts_move")
    public static void aHutIsPackedUpAndStakedAgain(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        @SuppressWarnings("removal") ServerPlayer chief = TestPlayers.mock(helper);
        Tribe t = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 0, new ArrayList<>());
        claim(helper, t);
        Tribes.storeFood(server, t.id(), 100);
        BlockPos at = helper.absolutePos(new BlockPos(4, 1, 4));
        var staked = TribeHuts.stake(chief, new TribeHuts.Stake("larder", t.id(), 0, 1), at);
        helper.assertTrue(staked.isPresent(), "Staked");
        var order = staked.get();
        var bp = dev.primordia.neoforge.work.Blueprints.get(order.blueprint()).orElseThrow();
        dev.primordia.neoforge.work.Building.placeAll(helper.getLevel(), bp, at, order.turns());
        TribeHuts.finish(server, t, TribeRoles.work(server, t).huts().get(0));
        t = TribeSavedData.get(server).get(t.id()).orElseThrow();
        helper.assertTrue(t.larders() == 1, "The Larder is up");
        int food = t.food();
        List<BlockPos> blocks = TribeHuts.hutBlocks(order);
        helper.assertTrue(TribeHuts.hutAt(server, t, helper.getLevel(), blocks.get(0)).isPresent(), "Its blocks are known as the Larder's");

        var stake = TribeHuts.packUp(chief, t.id(), order.id());
        helper.assertTrue(stake.isPresent(), "Packed up");
        TribeHuts.Stake s = stake.get().get(TribeHuts.STAKE.get());
        helper.assertTrue(s.paid() && s.hut().equals("larder") && s.style() == 1 && s.turns() == order.turns(), "The stake is the same hut, style and facing, paid: " + s);
        helper.assertTrue(blocks.stream().allMatch(b -> helper.getLevel().getBlockState(b).isAir()), "No block is left behind");
        t = TribeSavedData.get(server).get(t.id()).orElseThrow();
        helper.assertTrue(t.larders() == 0 && TribeRoles.work(server, t).huts().isEmpty(), "The tribe has no Larder while it is packed");
        helper.assertTrue(order.status() == dev.primordia.core.work.WorkOrder.Status.CANCELLED, "The old order is closed");

        var again = TribeHuts.stake(chief, s, at);
        helper.assertTrue(again.isPresent(), "Staked again");
        helper.assertTrue(TribeSavedData.get(server).get(t.id()).orElseThrow().food() == food, "for no food");
        var plan = TribeRoles.work(server, t).huts().get(0);
        helper.assertTrue(!plan.done() && plan.repairing(), "It goes up as a repair, so the first-build reward is not paid twice");
        TribeHuts.finish(server, t, plan);
        t = TribeSavedData.get(server).get(t.id()).orElseThrow();
        helper.assertTrue(t.larders() == 1, "and it works again when it stands");
        again.get().retire();
        cleanUp(helper, t);
        helper.succeed();
    }

    /** A trader at a rival's camp is seen to set its load down before it turns for home. */
    @GameTest(template = "floor", batch = "tribe_trader_gives", timeoutTicks = 300)
    public static void aTraderSetsItsLoadDown(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        long was = helper.getLevel().getDayTime(), day = was - Math.floorMod(was, 24_000L) + 1_000;
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), Diet.OMNIVORE, 1, kin);
        CreatureEntity trader = kin.get(0);
        t = new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), 500, List.of(new TribeMember(trader.getUUID(), TribeMember.Kind.KIN, Roles.TRADER, 1)),
                0, 1, 0, t.freeHatched(), t.nextFreeHatch(), 0, 0, 1);
        TribeSavedData.get(server).put(t);
        UUID tid = t.id();
        dev.primordia.neoforge.tribe.TraderWalk.forTestsSend(t, trader, UUID.randomUUID(), trader.blockPosition().east(2));
        boolean[] seen = new boolean[2];
        helper.onEachTick(() -> {
            helper.getLevel().setDayTime(day);
            seen[0] |= trader.activity() == dev.primordia.core.anim.Activity.GIVE;
            seen[1] |= !helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.Display.BlockDisplay.class, trader.getBoundingBox().inflate(3)).isEmpty();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(seen[0], "It holds its load out, not " + trader.activity() + " " + dev.primordia.neoforge.job.Activities.of(trader.getUUID()));
            helper.assertTrue(seen[1], "and sets it down");
            helper.assertTrue(trader.activity() != dev.primordia.core.anim.Activity.GIVE && !dev.primordia.neoforge.tribe.Rivals.forTestsTraderAway(trader.getUUID()), "then it is done");
            helper.getLevel().setDayTime(was);
            cleanUp(helper, TribeSavedData.get(server).get(tid).orElseThrow());
        });
    }

    /** One of a road crew digs at its road head, with a breather now and then. */
    @GameTest(template = "floor", batch = "tribe_road_digs", timeoutTicks = 400)
    public static void aRoadCrewDigs(GameTestHelper helper) {
        alone(helper);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), Diet.OMNIVORE, 1, kin);
        CreatureEntity c = kin.get(0);
        TribeSavedData.get(helper.getLevel().getServer()).remove(t.id()); // no tribe's goals: only the crew's
        BlockPos head = c.blockPosition().east(2);
        // It begins with a dig, whatever its id: nothing here brings one back who strolls out of reach or goes after something before it.
        c.tickCount = 280 + 56 - Math.floorMod(c.getId() * 37, 280);
        boolean[] seen = new boolean[2];
        helper.onEachTick(() -> {
            if (helper.getTick() % 5 == 0) dev.primordia.neoforge.civ.road.RoadLayer.dig(c, head);
            if (c.activity() == dev.primordia.core.anim.Activity.PAVE) seen[0] = true;
            else if (seen[0]) seen[1] = true;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(seen[0] && seen[1], "It digs and rests: " + seen[0] + ", " + seen[1]);
            unclaim(helper, t);
        });
    }

    /**
     * Playtest 0.25.8: "the traders should ask the player for the items to send to the tribes". The chief hands a
     * Trader the load a rival asks for and it counts; the camp's fires don't burn its members; and a rival's member
     * reads as its tribe's on the look card, with the instruments it listens to.
     */
    @GameTest(template = "floor", batch = "tribe_trader_hand")
    public static void chiefHandsATraderALoad(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        @SuppressWarnings("removal") ServerPlayer chief = TestPlayers.mock(helper);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 1, kin);
        CreatureEntity trader = kin.get(0);
        t = new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), t.food(), List.of(new TribeMember(trader.getUUID(), TribeMember.Kind.KIN, Roles.TRADER, 1)),
                0, 1, 0, t.freeHatched(), t.nextFreeHatch(), 0, 0, 1);
        TribeSavedData.get(server).put(t);
        dev.primordia.core.tribe.RivalTribe r = dev.primordia.neoforge.tribe.Rivals.appear(server, t).get(0);
        dev.primordia.neoforge.faction.Relations.change(server, dev.primordia.core.faction.Side.tribe(r.tribe()), dev.primordia.core.faction.Side.tribe(r.id()), 100);
        var ask = r.askToday(dev.primordia.neoforge.clock.WorldClock.day(server));
        var item = switch (ask) {
            case MEAT -> net.minecraft.world.item.Items.BEEF;
            case FISH -> net.minecraft.world.item.Items.COD;
            case BERRIES -> net.minecraft.world.item.Items.SWEET_BERRIES;
            case CROPS -> net.minecraft.world.item.Items.WHEAT;
            case WOOD -> net.minecraft.world.item.Items.OAK_LOG;
            case STONE -> net.minecraft.world.item.Items.COBBLESTONE;
            case WOOL -> net.minecraft.world.item.Items.WHITE_WOOL;
            case BONES -> net.minecraft.world.item.Items.BONE;
            case WATER -> net.minecraft.world.item.Items.WATER_BUCKET;
        };
        int load = dev.primordia.core.tribe.RivalRules.handLoad(ask);
        chief.getInventory().clearContent();
        if (ask == dev.primordia.core.tribe.RivalRules.Ask.WATER) for (int i = 0; i < load; i++) chief.getInventory().setItem(i, new net.minecraft.world.item.ItemStack(item));
        else chief.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(item, load - 1));
        if (ask != dev.primordia.core.tribe.RivalRules.Ask.WATER) {
            helper.assertTrue(dev.primordia.neoforge.tribe.Rivals.giveTrader(chief, trader, chief.getInventory().getItem(0)), "The Trader answers a short load");
            helper.assertTrue(chief.getInventory().getItem(0).getCount() == load - 1, "A short load isn't taken");
            chief.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(item, load));
        }
        helper.assertTrue(dev.primordia.neoforge.tribe.Rivals.giveTrader(chief, trader, chief.getInventory().getItem(0)), "The Trader takes a full load");
        helper.assertTrue(!chief.getInventory().contains(new net.minecraft.world.item.ItemStack(item)), "The load left the chief's inventory");
        var after = dev.primordia.neoforge.tribe.RivalSavedData.get(server).get(r.id()).orElseThrow();
        helper.assertTrue(after.trade().deliveries() == dev.primordia.core.tribe.TradeDeals.Kind.LOAD.worth || dev.primordia.neoforge.tribe.Rivals.forTestsTraderAway(trader.getUUID()),
                "The load counts, or is on the road: " + after.trade().deliveries());
        helper.assertTrue(!dev.primordia.neoforge.tribe.Rivals.giveTrader(chief, trader, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND)),
                "Anything else is left to the usual click");
        // The camp's fires don't burn its members.
        helper.assertTrue(TribeCombat.campfireSafe(trader), "A member is safe at the fire");
        float health = trader.getHealth();
        trader.hurt(helper.getLevel().damageSources().campfire(), 2);
        helper.assertTrue(trader.getHealth() == health, "A campfire doesn't hurt a member: " + trader.getHealth());
        // The tribe's kin and a rival's members read as their tribe's on the look card.
        chief.setPos(trader.getX(), trader.getY(), trader.getZ() + 1);
        var look = dev.primordia.neoforge.network.LookQueryPayload.answer(chief, trader.getId()).orElseThrow();
        helper.assertTrue(look.tribe().equals(t.name()) && look.rival().isEmpty(), "Kin read as the tribe's: " + look);
        dev.primordia.neoforge.tribe.Rivals.forTestsForget(server, t.id(), trader.getUUID());
        cleanUp(helper, t);
        helper.succeed();
    }

    /**
     * Playtest 0.25.10: every kept creature has its own name, its species stays known, no two members of a tribe
     * share a name, a Name Tag renames one, and the name survives a save.
     */
    @GameTest(template = "floor", batch = "tribe_names", timeoutTicks = 200)
    public static void kinHaveTheirOwnNames(GameTestHelper helper) {
        @SuppressWarnings("removal") ServerPlayer chief = TestPlayers.mock(helper);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 3, kin);
        helper.runAfterDelay(110, () -> {
            java.util.Set<String> names = new java.util.HashSet<>();
            for (CreatureEntity c : kin) {
                helper.assertTrue(!c.givenName().isEmpty() && c.getName().getString().equals(c.givenName()), "Kin are named: " + c.getName().getString());
                helper.assertTrue(!c.speciesName().isEmpty() && !c.speciesName().equals(c.givenName()), "The species is still known: " + c.speciesName());
                names.add(c.givenName());
            }
            helper.assertTrue(names.size() == 3, "No two share a name: " + names);
            CreatureEntity one = kin.get(0);
            var tag = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.NAME_TAG);
            tag.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Pebble"));
            chief.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, tag);
            one.mobInteract(chief, net.minecraft.world.InteractionHand.MAIN_HAND);
            helper.assertTrue(one.givenName().equals("Pebble") && one.getName().getString().equals("Pebble"), "A Name Tag renames it: " + one.getName().getString());
            var saved = new net.minecraft.nbt.CompoundTag();
            one.addAdditionalSaveData(saved);
            one.setGivenName("");
            one.readAdditionalSaveData(saved);
            helper.assertTrue(one.givenName().equals("Pebble") && one.getName().getString().equals("Pebble"), "The name is saved: " + one.getName().getString());
            cleanUp(helper, t);
            helper.succeed();
        });
    }

    /**
     * Playtest 0.25.10: "why do every tribe kin have the same stats?". Kin with the same body differ by their
     * talent, and time in a job raises that job's skill.
     */
    @GameTest(template = "floor", batch = "tribe_talent")
    public static void kinDifferByTalentAndPractice(GameTestHelper helper) {
        @SuppressWarnings("removal") ServerPlayer chief = TestPlayers.mock(helper);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 6, kin);
        java.util.Set<java.util.Map<String, Double>> seen = new java.util.HashSet<>();
        for (CreatureEntity c : kin) seen.add(TribeRoles.skills(c));
        helper.assertTrue(seen.size() > 1, "Kin with one body no longer share every skill");
        CreatureEntity one = kin.get(0);
        String gift = dev.primordia.core.tribe.KinTalent.gift(one.getUUID(), dev.primordia.core.tribe.RoleSkills.TALENTS);
        String other = dev.primordia.core.tribe.RoleSkills.JOBS.stream().filter(j -> !j.equals(gift)
                && !j.equals(dev.primordia.core.tribe.KinTalent.flaw(one.getUUID(), dev.primordia.core.tribe.RoleSkills.TALENTS))).findFirst().orElseThrow();
        helper.assertTrue(TribeRoles.skill(one, gift) > TribeRoles.skill(one, other) - 1e-9 || TribeRoles.skill(one, gift) >= 1.5 - 1e-9, "Its gift lifts that job");
        double before = TribeRoles.skill(one, other);
        TribeRoles.forTestsPractice(one, other, dev.primordia.core.tribe.KinTalent.PRACTICE_FULL_TICKS);
        double after = TribeRoles.skill(one, other);
        helper.assertTrue(after > before || before >= 1.5 - 1e-9, "Practice raises the job's skill: " + before + " to " + after);
        cleanUp(helper, t);
        helper.succeed();
    }
}
