package dev.primordia.neoforge.test;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Rival tribes in the world: appearing as the tribe grows, saving, and the rival Totem. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class RivalGameTests {
    private RivalGameTests() {}

    private static Tribe tribe(GameTestHelper helper, int members) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        Tribe t = Tribe.found(UUID.randomUUID(), UUID.randomUUID(), "Test Tribe",
                new Tribe.Totem(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new ChiefCopy(null, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 0, 0, 0);
        List<TribeMember> list = new java.util.ArrayList<>();
        for (int i = 0; i < members; i++) list.add(new TribeMember(UUID.randomUUID(), TribeMember.Kind.KIN, "idle", i));
        // Two Dens' worth of room, so a test tribe can reach the 8 that releases the later rivals.
        t = new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), t.food(), list, 2, 0, 0, t.freeHatched(),
                t.nextFreeHatch(), 0, t.foundedDay(), members);
        TribeSavedData.get(helper.getLevel().getServer()).put(t);
        return t;
    }

    @GameTest(template = "floor", batch = "rivals")
    public static void rivalsAllSettleAtFounding(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe big = tribe(helper, 3);
        List<RivalTribe> all = Rivals.appear(server, big);
        helper.assertTrue(all.size() == 5 && all.get(0).members() == 6 && !all.get(0).placed(), "five rivals at founding, the first of 6, camps not built yet");
        helper.assertTrue(all.get(2).size() == 10 && all.get(4).size() == 12, "the last of 12");
        helper.assertTrue(Rivals.appear(server, big).size() == 5, "no extra rivals on a second check");
        double d = Math.hypot(all.get(1).camp().x() - big.totem().x(), all.get(1).camp().z() - big.totem().z());
        helper.assertTrue(d >= 150 && d <= 400, "camp 150 to 400 blocks away, was " + d);
        helper.assertTrue(Rivals.board(server, big.id()).total() == 5 && Rivals.board(server, big.id()).needed() == 3
                && Rivals.board(server, big.id()).won() == 0, "board 0 of 3 needed, 5 nearby");
        helper.succeed();
    }

    /** Gifts count three a day, and never carry the relation to an alliance on their own. */
    @GameTest(template = "floor", batch = "rivals")
    public static void giftsAreLimited(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        RivalTribe r = Rivals.appear(server, tribe(helper, 1)).get(0);
        int before = Rivals.meter(server, r);
        int counted = 0;
        for (int i = 0; i < 6; i++)
            if (Rivals.giveGift(server, RivalSavedData.get(server).get(r.id()).orElseThrow(), 4) != dev.primordia.core.tribe.RivalRules.GiftTaken.TOO_MANY) counted++;
        helper.assertTrue(counted == dev.primordia.core.tribe.RivalRules.GIFTS_PER_DAY, "three a day, counted " + counted);
        helper.assertTrue(Rivals.giftsLeft(server, r) == 0, "none left today");
        int after = Rivals.meter(server, r);
        helper.assertTrue(after <= Math.max(before, dev.primordia.core.tribe.RivalRules.GIFT_METER_CAP), "meter " + before + " -> " + after);
        helper.succeed();
    }

    /** A rival tribe's members (its chief too) are won with the tribe, never befriended one by one. */
    @GameTest(template = "floor", batch = "rivals")
    public static void rivalMembersCantBeBefriended(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        RivalTribe r = Rivals.appear(server, tribe(helper, 1)).get(0);
        var c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 1, 2));
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID()));
        c.getPersistentData().putUUID("PrimordiaRival", r.id());
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalCamps.unwonMember(c), "a member of a rival not yet won");
        @SuppressWarnings("removal") var p = TestPlayers.mock(helper);
        c.befriendBy(p);
        helper.assertFalse(c.isTame(), "won't join the player one by one");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "rivals")
    public static void rivalSavesAndLoads(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        RivalTribe r = Rivals.appear(server, tribe(helper, 1)).get(0).deliver(3, 0).rival().gift().rival();
        CompoundTag tag = RivalSavedData.FACTORY.constructor().get().save(new CompoundTag(), server.registryAccess());
        RivalSavedData d = RivalSavedData.FACTORY.constructor().get();
        d.put(r);
        CompoundTag saved = d.save(new CompoundTag(), server.registryAccess());
        RivalSavedData back = RivalSavedData.FACTORY.deserializer().apply(saved, server.registryAccess());
        helper.assertTrue(back.get(r.id()).orElseThrow().equals(r), "rival round-trips through NBT");
        helper.assertTrue(tag.getList("Rivals", 10).isEmpty(), "empty data saves empty");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "rivals")
    public static void breakingTheTotemAndDefeatingTheChiefConquers(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, 1);
        BlockPos camp = new BlockPos(3, 1, 3);
        BlockPos abs = helper.absolutePos(camp);
        RivalTribe r = Rivals.appear(server, t).get(0);
        r = new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(),
                new Tribe.Totem(t.totem().dim(), abs.getX(), abs.getY(), abs.getZ()), r.members(), r.size(), r.food(),
                true, 0, 0, null, null, null, null);
        RivalSavedData.get(server).put(r);
        helper.setBlock(camp, Primordia.RIVAL_TOTEM.get());
        Rivals.totemBroken(helper.getLevel(), abs, null);
        helper.setBlock(camp, Blocks.AIR);
        UUID id = r.id();
        helper.assertTrue(!RivalSavedData.get(server).get(id).orElseThrow().totemStanding(), "Totem down");
        helper.assertFalse(RivalSavedData.get(server).get(id).orElseThrow().won(), "not won with the chief home");
        Rivals.chiefDefeated(server, id);
        RivalTribe won = RivalSavedData.get(server).get(id).orElseThrow();
        helper.assertTrue(won.wonBy().orElseThrow() == RivalTribe.Route.RAID, "conquered by raid");
        helper.assertTrue(RivalSavedData.get(server).takeOwed(t.chief()) == 150, "offline chief is owed 150 DNA");
        helper.succeed();
    }

    /** The rival Totem stands two blocks tall, and either half going takes the other. */
    @GameTest(template = "floor")
    public static void rivalTotemHasTwoHalves(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        dev.primordia.neoforge.tribe.RivalTotemBlock.place(helper.getLevel(), at);
        // This failed in CI on main (0.26) with something already above the Totem, most likely a rival camp that the
        // background planner built beside another test's tribe; the planner no longer runs on the test server.
        helper.assertTrue(helper.getLevel().getBlockState(at.above()).is(Primordia.RIVAL_TOTEM.get()),
                "upper half placed, found " + helper.getLevel().getBlockState(at.above()));
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalTotemBlock.base(helper.getLevel().getBlockState(at.above()), at.above()).equals(at),
                "the upper half points at the lower");
        helper.getLevel().destroyBlock(at.above(), false);
        helper.assertTrue(helper.getLevel().getBlockState(at).isAir(), "breaking the top takes the Totem down");
        helper.succeed();
    }

    /** Every block every camp kit, mood and turn asks for is a real block with real states. */
    @GameTest(template = "floor")
    public static void campPlansUseRealBlocks(GameTestHelper helper) {
        java.util.Set<String> bad = new java.util.TreeSet<>();
        for (var b : dev.primordia.core.tribe.CampPlan.ALL)
            for (var m : dev.primordia.core.tribe.CampPlan.Mood.values())
                for (int k = 0; k < 4; k++)
                    for (String block : dev.primordia.core.tribe.CampPlan.turned(dev.primordia.core.tribe.CampPlan.camp(b, "light_blue", 3, m), k).values())
                        if (dev.primordia.neoforge.work.Building.stateOf(block).isEmpty()) bad.add(block);
        helper.assertTrue(bad.isEmpty(), "unknown blocks: " + bad);
        helper.assertTrue(dev.primordia.neoforge.work.Building.stateOf(dev.primordia.core.tribe.CampPlan.TOTEM_UPPER)
                .map(s -> s.is(Primordia.RIVAL_TOTEM.get())).orElse(false), "the Totem's halves resolve");
        helper.succeed();
    }

    /** A rival with its camp at {@code camp} in the test area, wild species registered. */
    private static RivalTribe rivalAt(GameTestHelper helper, Tribe t, BlockPos camp) {
        var server = helper.getLevel().getServer();
        BlockPos abs = helper.absolutePos(camp);
        RivalTribe r = Rivals.appear(server, t).get(0);
        r = new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(),
                new Tribe.Totem(t.totem().dim(), abs.getX(), abs.getY(), abs.getZ()), r.members(), r.size(), r.food(),
                true, 0, 0, null, null, null, null);
        RivalSavedData.get(server).put(r);
        helper.setBlock(camp, Primordia.RIVAL_TOTEM.get());
        return r;
    }

    @GameTest(template = "floor", batch = "rivals", timeoutTicks = 200)
    public static void campShowsChiefAndGuardsNearAPlayer(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        RivalTribe r = rivalAt(helper, tribe(helper, 1), new BlockPos(3, 1, 3));
        var p = TestPlayers.mock(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1, 1, 1)));
        helper.succeedWhen(() -> {
            var near = helper.getLevel().getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class,
                    new net.minecraft.world.phys.AABB(helper.absolutePos(new BlockPos(3, 1, 3))).inflate(8),
                    c -> dev.primordia.neoforge.tribe.RivalCamps.rivalOf(c).filter(r.id()::equals).isPresent());
            helper.assertTrue(near.size() == 1 + Math.min(6, r.members()), "chief and guards shown, saw " + near.size());
            helper.assertTrue(near.stream().filter(dev.primordia.neoforge.tribe.RivalCamps::isChief).count() == 1, "one chief");
            helper.assertTrue(near.stream().allMatch(c -> c.groupOwner().isPresent()), "group owned, so Spawnlings are safe");
        });
    }

    @GameTest(template = "floor", batch = "rivals")
    public static void raidAnnouncesAndCanBeCalledOff(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, 1);
        RivalTribe r = rivalAt(helper, t, new BlockPos(3, 1, 3));
        dev.primordia.neoforge.tribe.RivalRaids.reset();
        dev.primordia.neoforge.tribe.RivalRaids.start(server, t, r, 600);
        var view = dev.primordia.neoforge.tribe.RivalRaids.view(server, t.id());
        helper.assertTrue(view.incoming() && view.secondsLeft() > 0 && view.rival().equals(r.name()), "raid banner shows");
        helper.runAfterDelay(20, () -> {
            // the chief is offline, so the raid is called off
            helper.assertTrue(dev.primordia.neoforge.tribe.RivalRaids.raidOn(t.id()).isEmpty(), "called off without the chief");
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "rivals")
    public static void favouriteFoodPassesATrial(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, 1);
        RivalTribe r = rivalAt(helper, t, new BlockPos(3, 1, 3));
        // Find a seed whose first trial is the favourite food.
        long seed = 0;
        while (dev.primordia.core.tribe.RivalRules.trialOn(r.diet() == Diet.NONE ? Diet.OMNIVORE : r.diet(), seed, 0) != dev.primordia.core.tribe.RivalRules.Trial.FAVOURITE_FOOD) seed++;
        r = new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), seed, r.species(),
                r.diet() == Diet.NONE ? Diet.OMNIVORE : r.diet(), r.colour(), r.camp(), r.members(), r.size(), r.food(),
                true, 0, 0, null, null, null, null);
        RivalSavedData.get(server).put(r);
        var stack = new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.tribe.RivalTrials.favouriteFood(r));
        Rivals.trialPassed(server, r.id());
        helper.assertTrue(RivalSavedData.get(server).get(r.id()).orElseThrow().trials().passed() == 1, "a passed trial counts");
        helper.assertTrue(!stack.isEmpty(), "favourite food resolves to a real item");
        helper.succeed();
    }

    /** Closing the world takes the chief away, which calls a rival raid off. */
    @GameTest(template = "floor", batch = "restart_rival_raid")
    public static void aRivalRaidIsCalledOffWhenTheWorldCloses(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, 1);
        RivalTribe r = rivalAt(helper, t, new BlockPos(3, 1, 3));
        dev.primordia.neoforge.tribe.RivalRaids.reset();
        dev.primordia.neoforge.tribe.RivalRaids.start(server, t, r, 600);
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalRaids.raidOn(t.id()).isPresent(), "A raid is on its way");
        dev.primordia.neoforge.tribe.RivalRaids.stopping(server);
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalRaids.raidOn(t.id()).isEmpty(), "Called off");
        helper.succeed();
    }

    /** Closing the world takes the player away, which cancels a trial with no penalty. */
    @GameTest(template = "floor", batch = "restart_rival_trial")
    public static void aRivalTrialIsCancelledWhenTheWorldCloses(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, 1);
        RivalTribe r = rivalAt(helper, t, new BlockPos(3, 1, 3));
        long retry = r.trials().retryAt();
        dev.primordia.neoforge.tribe.RivalTrials.forTestsRun(server, t.chief(), r.id());
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalTrials.forTestsRunning(r.id()), "A trial is under way");
        dev.primordia.neoforge.tribe.RivalTrials.stopping(server);
        helper.assertTrue(!dev.primordia.neoforge.tribe.RivalTrials.forTestsRunning(r.id()), "Cancelled");
        helper.assertTrue(RivalSavedData.get(server).get(r.id()).orElseThrow().trials().retryAt() == retry, "Not counted as failed");
        helper.succeed();
    }

}
