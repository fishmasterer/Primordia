package dev.primordia.neoforge.test;

import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.FishingRules;
import dev.primordia.core.tribe.MusicRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.tribe.Firepit;
import dev.primordia.neoforge.tribe.Fishers;
import dev.primordia.neoforge.tribe.FoodPile;
import dev.primordia.neoforge.tribe.RivalMusic;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.TribeWorkData;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Spore's camp tools (brief T-b): the fisher, the firepit, the food pile and the instrument stands. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TribeCampGameTests {
    private TribeCampGameTests() {}

    private static final BlockPos TOTEM = new BlockPos(1, 1, 1);

    private static void clear(GameTestHelper helper) {
        for (int x = 0; x < 9; x++) for (int y = 1; y < 5; y++) for (int z = 0; z < 9; z++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
    }

    /** A plant-eating tribe with a Larder (which opens the Fisher), {@code n} kin and this much food. */
    private static Tribe tribe(GameTestHelper helper, UUID chief, int n, int food, List<CreatureEntity> out) {
        clear(helper);
        BlockPos at = helper.absolutePos(TOTEM);
        UUID id = UUID.randomUUID();
        List<TribeMember> members = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1 + i, 1, 2));
            c.setGenome(Presets.ALL.get("starter").apply(chief));
            Ownership.assign(c, Owner.settlement(id));
            members.add(new TribeMember(c.getUUID(), TribeMember.Kind.KIN, Roles.IDLE, i + 1));
            out.add(c);
        }
        Tribe t = new Tribe(id, chief, "Camp Tribe", new Tribe.Totem(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new ChiefCopy(null, Diet.HERBIVORE, Set.of(), StageGoals.Style.KINDRED), food, members, 0, 1, 0, TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, n);
        TribeSavedData.get(helper.getLevel().getServer()).put(t);
        return t;
    }

    private static void targets(GameTestHelper helper, Tribe t, String role, int n) {
        TribeWorkData d = TribeWorkData.get(helper.getLevel().getServer());
        var w = d.of(t);
        for (String r : JobCatalogue.tribeIds()) w = w.withTarget(r, 0);
        // A finished Larder plan: it stocks the fisher's spear.
        d.put(w.withAuto(false).withTarget(role, n).withHut(new dev.primordia.core.tribe.HutPlan(dev.primordia.core.tribe.HutKind.LARDER, new UUID(4, 4), true, false)));
    }

    private static Tribe now(GameTestHelper helper, Tribe t) {
        return TribeSavedData.get(helper.getLevel().getServer()).get(t.id()).orElseThrow();
    }

    /** A member who drives a vehicle leaves its job to whoever is left, and has it again once it climbs down. */
    @GameTest(template = "floor", batch = "tribe_driver", timeoutTicks = 400)
    public static void aDriverLeavesItsJobWhileItDrives(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        var chief = TestPlayers.mock(helper);
        Tribe t = tribe(helper, chief.getUUID(), 1, 100, kin);
        CreatureEntity c = kin.get(0);
        targets(helper, t, dev.primordia.core.sim.Roles.GATHERER, 1);
        TribeRoles.recheck(server, t);
        helper.assertTrue(TribeRoles.roleOf(now(helper, t), c.getUUID()).equals(dev.primordia.core.sim.Roles.GATHERER), "It gathers");
        var v = dev.primordia.neoforge.civ.vehicle.Vehicles.spawn(helper.getLevel(), helper.absolutePos(new BlockPos(5, 1, 5)), dev.primordia.core.civ.vehicle.VehicleDesign.of("Test",
                dev.primordia.core.civ.vehicle.VehiclePart.CART, List.of(dev.primordia.core.civ.vehicle.VehiclePart.WHEELS), dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT), null, 0);
        var no = dev.primordia.neoforge.civ.vehicle.Drivers.send(c, v, chief);
        helper.assertTrue(no.isEmpty(), "It can drive");
        helper.succeedWhen(() -> {
            helper.assertTrue(c.getVehicle() == v, "It climbs in");
            helper.assertTrue(TribeRoles.roleOf(now(helper, t), c.getUUID()).equals(dev.primordia.core.sim.Roles.IDLE), "Nobody counts it as a gatherer now");
            c.stopRiding();
            TribeRoles.recheck(server, now(helper, t));
            helper.assertTrue(TribeRoles.roleOf(now(helper, t), c.getUUID()).equals(dev.primordia.core.sim.Roles.GATHERER), "Back on its feet it gathers again");
            v.discard();
            c.discard();
            TribeSavedData.get(server).remove(t.id());
            clear(helper);
        });
    }

    /**
     * A gatherer with nothing ripe about finds a pond (3 by 3, 2 deep), fishes it out and brings the catch to the store. The spot holds a day's
     * catch, so with all but one catch already taken it soon runs dry and the fisher goes home with what it has.
     */
    @GameTest(template = "floor", batch = "tribe_camp", timeoutTicks = 900)
    public static void fisherBringsFish(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        // Its working day: at dusk a fisher goes to the fire and then to bed, whatever hour the tests before this one left.
        long now = helper.getLevel().getDayTime();
        helper.getLevel().setDayTime(now - Math.floorMod(now, 24_000L) + 1_000);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, TestPlayers.mock(helper).getUUID(), 1, 0, kin);
        Fishers.reset();
        // A pond at x 3..5, z 3..5, two deep, in a stone rim, all on the 7 by 7 floor.
        for (int x = 0; x <= 6; x++) for (int z = 0; z <= 6; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        for (int x = 2; x <= 6; x++) for (int z = 2; z <= 6; z++) for (int y = 1; y <= 2; y++)
            helper.setBlock(new BlockPos(x, y, z), x == 2 || x == 6 || z == 2 || z == 6 ? Blocks.STONE : Blocks.WATER);
        BlockPos middle = helper.absolutePos(new BlockPos(4, 2, 4));
        helper.assertTrue(Fishers.spot(helper.getLevel(), middle), "The pond is a fishing spot");
        helper.assertFalse(Fishers.spot(helper.getLevel(), helper.absolutePos(new BlockPos(3, 2, 4))), "Its edge is not: stone stands beside it");
        Fishers.take(helper.getLevel(), middle, FishingRules.DAY_CATCH - FishingRules.PER_CATCH);
        kin.get(0).teleportTo(helper.absolutePos(new BlockPos(1, 1, 4)).getX() + 0.5, helper.absolutePos(new BlockPos(1, 1, 4)).getY(), helper.absolutePos(new BlockPos(1, 1, 4)).getZ() + 0.5);
        targets(helper, t, JobCatalogue.FISHER, 1);
        TribeRoles.recheck(server, t);
        helper.assertTrue(TribeRoles.roleOf(now(helper, t), kin.get(0).getUUID()).equals(dev.primordia.core.sim.Roles.GATHERER), "A tribe's fisher is a gatherer now");
        boolean[] spear = new boolean[1];
        var first = Fishers.forTestsFind(kin.get(0), now(helper, t));
        helper.assertTrue(first.isPresent() && first.get().equals(middle), "The fisher picks the pond beside it: " + first.map(helper::relativePos) + " from " + helper.relativeVec(kin.get(0).position()));
        java.util.Set<dev.primordia.core.anim.Activity> seen = java.util.EnumSet.noneOf(dev.primordia.core.anim.Activity.class);
        helper.onEachTick(() -> {
            spear[0] |= kin.get(0).tribeTool().equals("tribe_fishing_spear");
            seen.add(kin.get(0).activity());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(Fishers.left(helper.getLevel(), middle) == 0, "The pond is fished out for today: " + Fishers.left(helper.getLevel(), middle)
                    + " left; the fisher at " + helper.relativeVec(kin.get(0).position()) + " is " + dev.primordia.neoforge.job.Activities.of(kin.get(0).getUUID()));
            helper.assertTrue(now(helper, t).food() > 0, "The catch reached the store: fisher at " + helper.relativeVec(kin.get(0).position())
                    + " is " + dev.primordia.neoforge.job.Activities.of(kin.get(0).getUUID()));
            helper.assertTrue(spear[0], "It held the fishing spear while it fished");
            helper.assertTrue(seen.contains(dev.primordia.core.anim.Activity.FISH) && seen.contains(dev.primordia.core.anim.Activity.CATCH), "It was seen to fish and to hold up its catch: " + seen);
            TribeSavedData.get(server).remove(t.id());
        });
    }

    /** The firepit takes two logs at dusk and is stoked for the dawn meal; without them it is only a hearth. A camp without one gets one. */
    @GameTest(template = "floor", batch = "tribe_camp")
    public static void firepitBurnsLogs(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), 1, 50, kin);
        helper.setBlock(new BlockPos(2, 1, 1), Blocks.CHEST);
        Container chest = (Container) helper.getBlockEntity(new BlockPos(2, 1, 1));
        chest.setItem(0, new ItemStack(Items.OAK_LOG, 1));
        helper.assertFalse(Firepit.lit(server, t), "A firepit never fed is out");
        Firepit.forTestsDusk(server, helper.getLevel(), t);
        helper.assertFalse(Firepit.lit(server, t), "One log is not enough");
        helper.assertTrue(chest.getItem(0).getCount() == 1, "and none is taken");
        chest.setItem(1, new ItemStack(Items.SPRUCE_LOG, 2));
        Firepit.forTestsDusk(server, helper.getLevel(), t);
        helper.assertTrue(Firepit.lit(server, t), "With three logs it burns tonight");
        int left = chest.getItem(0).getCount() + chest.getItem(1).getCount();
        helper.assertTrue(left == 1, "and two are burnt: " + left + " left");
        BlockPos fire = null;
        for (BlockPos p : BlockPos.betweenClosed(helper.absolutePos(new BlockPos(0, 0, 0)), helper.absolutePos(new BlockPos(5, 3, 5))))
            if (helper.getLevel().getBlockState(p).getBlock() instanceof CampfireBlock) fire = p.immutable();
        helper.assertTrue(fire != null, "A camp with no campfire gets a firepit beside the Totem");
        helper.assertTrue(helper.getLevel().getBlockState(fire).getValue(CampfireBlock.LIT), "and it is lit");
        Firepit.forTestsDusk(server, helper.getLevel(), t);
        helper.assertFalse(Firepit.lit(server, t), "Out of logs the next dusk, it is no longer stoked");
        helper.assertTrue(helper.getLevel().getBlockState(fire).getValue(CampfireBlock.LIT), "but it still burns as a hearth (prowlers, the dusk ring)");
        helper.assertTrue(TribeRules.mealHeal(2, true) > TribeRules.mealHeal(2, false), "A lit firepit's dawn meal heals more");
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }

    /** The food pile shows the store by tenths at the Larder and shrinks when food is taken (as raiders do). */
    @GameTest(template = "floor", batch = "tribe_camp")
    public static void pileShrinksWhenRaided(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), 1, 300, kin);
        BlockPos floor = helper.absolutePos(new BlockPos(5, 1, 5));
        FoodPile.showAt(helper.getLevel(), t, floor, 300);
        helper.assertTrue(FoodPile.blocks(helper.getLevel(), t).size() == TribeRules.PILE_BLOCKS, "A full store: a full pile");
        Tribes.takeFood(server, t.id(), 150);
        FoodPile.showAt(helper.getLevel(), now(helper, t), floor, 300);
        int half = FoodPile.blocks(helper.getLevel(), t).size();
        helper.assertTrue(half == TribeRules.PILE_BLOCKS / 2, "Raided down to half, the pile is half: " + half);
        BlockPos moved = helper.absolutePos(new BlockPos(2, 1, 5));
        FoodPile.showAt(helper.getLevel(), now(helper, t), moved, 300);
        helper.assertTrue(FoodPile.blocks(helper.getLevel(), t).stream().allMatch(d -> d.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(moved)) < 1.5),
                "A Larder rebuilt elsewhere takes its pile along");
        FoodPile.showAt(helper.getLevel(), now(helper, t), null, 300);
        helper.assertTrue(FoodPile.blocks(helper.getLevel(), t).isEmpty(), "No Larder, no pile");
        FoodPile.showAt(helper.getLevel(), now(helper, t), floor, 300);
        TribeSavedData.get(server).remove(t.id());
        FoodPile.forTestsOrphans(server);
        helper.assertTrue(FoodPile.blocks(helper.getLevel(), t).isEmpty(), "A tribe that is gone leaves no pile behind");
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }

    /** With kin playing along, kin with a stand at home play that instrument's notes in each call for the chief. */
    @GameTest(template = "floor", batch = "tribe_camp")
    public static void bandAnswersFromItsStand(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        var p = TestPlayers.mock(helper);
        Tribe t = tribe(helper, p.getUUID(), 1, 0, kin);
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        List<RivalTribe> rivals = dev.primordia.neoforge.tribe.Rivals.appear(server, t);
        RivalTribe r = rivals.get(0);
        BlockPos camp = helper.absolutePos(new BlockPos(3, 1, 3));
        r = new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(),
                new Tribe.Totem(t.totem().dim(), camp.getX(), camp.getY(), camp.getZ()),
                r.members(), r.size(), r.food(), true, 0, 0, null, null, null, null);
        RivalSavedData.get(server).put(r);
        helper.setBlock(new BlockPos(3, 1, 3), Primordia.RIVAL_TOTEM.get());
        var H = MusicRules.Instrument.HORN;
        // Kin with a Horn Stand play the horn's notes the chief misses: a horn-heavy bar passes on the band's notes.
        var thunder = dev.primordia.core.tribe.RhythmRules.byName("Thunder");
        int carried = thunder.carried(EnumSet.of(H));
        helper.assertTrue(carried == 2 && !dev.primordia.core.tribe.RhythmRules.passes(carried, 0, thunder.noteCount())
                && dev.primordia.core.tribe.RhythmRules.passes(carried + 2, 0, thunder.noteCount()), "The band carries the horn; the chief plays the rest");
        RivalMusic.reset();
        RivalMusic.forTestsRun(server, p.getUUID(), r.id(), 4);
        RivalMusic.forTestsBand(r.id(), 1);
        for (int i = 0; i < 4; i++) RivalMusic.forTestsAnswer(p, true);
        helper.assertFalse(RivalMusic.forTestsRunning(r.id()), "Four answered: the performance is over");
        helper.assertTrue(RivalSavedData.get(server).get(r.id()).orElseThrow().trials().passed() == 1, "and it counts");
        RivalMusic.reset();
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }

    // ---- the Tribe extras ---------------------------------------------------------------------------------------
    // A batch of their own: their ponds and Fishers.reset() would otherwise sit beside fisherBringsFish and refill its pond.

    /** Kin moved to the west edge, and a pond 3 by 4 and 2 deep inside a stone rim east of the Totem. Returns its top centre blocks, nearest the kin first. */
    private static List<BlockPos> pond(GameTestHelper helper, List<CreatureEntity> kin) {
        for (int i = 0; i < kin.size(); i++) {
            BlockPos at = helper.absolutePos(new BlockPos(0, 1, i));
            kin.get(i).teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        }
        for (int x = 2; x <= 6; x++) for (int z = 1; z <= 6; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            for (int y = 1; y <= 2; y++) helper.setBlock(new BlockPos(x, y, z), x == 2 || x == 6 || z == 1 || z == 6 ? Blocks.STONE : Blocks.WATER);
        }
        return List.of(helper.absolutePos(new BlockPos(4, 2, 3)), helper.absolutePos(new BlockPos(4, 2, 4)));
    }

    /** The chief pins a spot (up to three); a pinned spot is where the fisher goes first; stone can't be pinned. */
    @GameTest(template = "floor", batch = "tribe_extras")
    public static void pinnedSpotComesFirst(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), 1, 0, kin);
        Fishers.reset();
        List<BlockPos> centres = pond(helper, kin);
        targets(helper, t, JobCatalogue.FISHER, 1);
        BlockPos far = centres.get(centres.size() - 1);
        var before = Fishers.forTestsFind(kin.get(0), now(helper, t));
        helper.assertTrue(before.isPresent() && !before.get().equals(far), "Unpinned, the fisher takes the nearest bank: " + before.map(helper::relativePos));
        helper.assertTrue(Fishers.pin(server, helper.getLevel(), t, helper.absolutePos(new BlockPos(0, 0, 6))) == Fishers.Pin.NOT_WATER, "Stone is no fishing spot");
        helper.assertTrue(Fishers.pin(server, helper.getLevel(), t, far) == Fishers.Pin.PINNED, "The pond's far side is pinned");
        var after = Fishers.forTestsFind(kin.get(0), now(helper, t));
        helper.assertTrue(after.isPresent() && after.get().equals(far), "and the fisher goes there first: " + after.map(helper::relativePos));
        helper.assertTrue(TribeWorkData.get(server).of(t).gear().pins().size() == 1, "One pin is saved with the tribe");
        helper.assertTrue(Fishers.pin(server, helper.getLevel(), t, far) == Fishers.Pin.UNPINNED, "Pinning it again unpins it");
        helper.assertTrue(TribeWorkData.get(server).of(t).gear().pins().isEmpty(), "and the pin is gone");
        var g = TribeWorkData.get(server).of(t).gear().togglePin(new dev.primordia.core.tribe.TribeGear.Spot("minecraft:overworld", 1_000, 60, 0))
                .togglePin(new dev.primordia.core.tribe.TribeGear.Spot("minecraft:overworld", 2_000, 60, 0))
                .togglePin(new dev.primordia.core.tribe.TribeGear.Spot("minecraft:overworld", 3_000, 60, 0));
        TribeWorkData.get(server).put(TribeWorkData.get(server).of(t).withGear(g));
        helper.assertTrue(Fishers.pin(server, helper.getLevel(), t, far) == Fishers.Pin.FULL, "A fourth pin is refused");
        var saved = TribeWorkData.readGear(TribeWorkData.writeGearForTests(g));
        helper.assertTrue(saved.pins().equals(g.pins()), "Pins save and load");
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }

    /** With Auto on, a Larder and water in reach, a tribe sets no fisher apart: its gatherers fish. A pin from before becomes theirs. */
    @GameTest(template = "floor", batch = "tribe_extras")
    public static void autoLeavesFishingToGatherers(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), 5, 100, kin);
        Fishers.reset();
        pond(helper, kin);
        TribeWorkData d = TribeWorkData.get(server);
        d.put(d.of(t).withAuto(true).withHut(new dev.primordia.core.tribe.HutPlan(dev.primordia.core.tribe.HutKind.LARDER, new UUID(4, 4), true, false)));
        helper.assertTrue(Fishers.spotsInReach(helper.getLevel(), t) >= 1, "The pond counts as a spot in reach");
        d.put(d.of(t).withPin(kin.get(1).getUUID(), JobCatalogue.FISHER));
        TribeSavedData.get(server).put(now(helper, t).withRole(kin.get(0).getUUID(), JobCatalogue.FISHER));
        TribeRoles.recheck(server, now(helper, t));
        helper.assertTrue(d.of(t).targets().getOrDefault(JobCatalogue.FISHER, 0) == 0, "Auto asks for no fisher: " + d.of(t).targets());
        helper.assertTrue(now(helper, t).members().stream().noneMatch(m -> dev.primordia.core.job.JobFold.INTO.containsKey(m.role())), "nobody holds a job the tribe lost: " + now(helper, t).members());
        helper.assertTrue(d.of(t).pins().get(kin.get(1).getUUID()).equals(dev.primordia.core.sim.Roles.GATHERER), "the pinned fisher is a pinned gatherer: " + d.of(t).pins());
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }

    /** A Smoke Rack over a stoked firepit keeps what a full store turns away, and tops up a short dusk meal. */
    @GameTest(template = "floor", batch = "tribe_extras")
    public static void smokeRackKeepsAndFeeds(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), 2, 0, kin);
        TribeWorkData d = TribeWorkData.get(server);
        helper.assertTrue(dev.primordia.neoforge.tribe.SmokeRack.keep(server, t, 20) == 0, "No rack, nothing smoked");
        d.put(d.of(t).withHut(new dev.primordia.core.tribe.HutPlan(dev.primordia.core.tribe.HutKind.SMOKE_RACK, new UUID(5, 5), true, false)));
        helper.assertTrue(dev.primordia.neoforge.tribe.SmokeRack.keep(server, t, 20) == 0, "A rack over a cold firepit smokes nothing");
        d.put(d.of(t).withGear(d.of(t).gear().withFueled(dev.primordia.neoforge.clock.WorldClock.day(server))));
        helper.assertTrue(dev.primordia.neoforge.tribe.SmokeRack.keep(server, t, 100) == dev.primordia.core.tribe.SmokeRules.CAP, "Stoked, it keeps up to its cap");
        int need = TribeRules.UPKEEP_PER_MEMBER * t.population();
        Tribe fed = dev.primordia.neoforge.tribe.SmokeRack.forTestsBeforeMeal(server, now(helper, t));
        helper.assertTrue(fed.food() == need, "An empty store's meal is made up from the rack: " + fed.food() + " of " + need);
        helper.assertTrue(d.of(t).gear().smoked() == dev.primordia.core.tribe.SmokeRules.CAP - need / dev.primordia.core.tribe.SmokeRules.FEEDS,
                "each smoked point going twice as far: " + d.of(t).gear().smoked() + " left");
        helper.assertTrue(!fed.dusk().tribe().starving(), "so nobody goes hungry");
        Tribes.storeFood(server, t.id(), need);
        helper.assertTrue(dev.primordia.neoforge.tribe.SmokeRack.forTestsBeforeMeal(server, now(helper, t)).food() == need
                && d.of(t).gear().smoked() == dev.primordia.core.tribe.SmokeRules.CAP - need / dev.primordia.core.tribe.SmokeRules.FEEDS, "A full store leaves the rack alone");
        // The Larder does this work since, and what an old rack kept is still the tribe's.
        int kept = d.of(t).gear().smoked();
        d.put(d.of(t).withoutHut(new UUID(5, 5)));
        helper.assertTrue(dev.primordia.neoforge.tribe.SmokeRack.keep(server, t, 10) == 0 && d.of(t).gear().smoked() == kept, "With neither, nothing more is smoked and nothing lost");
        d.put(d.of(t).withHut(new dev.primordia.core.tribe.HutPlan(dev.primordia.core.tribe.HutKind.LARDER, new UUID(5, 6), true, false)));
        helper.assertTrue(dev.primordia.neoforge.tribe.SmokeRack.keep(server, t, 100) > 0 && d.of(t).gear().smoked() == dev.primordia.core.tribe.SmokeRules.CAP, "A Larder smokes too");
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }

    /** At its tenth kill a hunter's weapon gets a name, shown on its member card. */
    @GameTest(template = "floor", batch = "tribe_extras")
    public static void tenthHuntNamesTheWeapon(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), 1, 0, kin);
        CreatureEntity hunter = kin.get(0);
        for (int i = 0; i < dev.primordia.core.tribe.NamedWeapons.HUNTS - 1; i++) dev.primordia.neoforge.tribe.TribeGoals.forTestsHunted(server, now(helper, t), hunter);
        var card = TribeRoles.workers(server, now(helper, t), List.of(Roles.HUNTER)).get(0);
        helper.assertTrue(card.weapon().isEmpty(), "Nine kills: no name yet");
        dev.primordia.neoforge.tribe.TribeGoals.forTestsHunted(server, now(helper, t), hunter);
        card = TribeRoles.workers(server, now(helper, t), List.of(Roles.HUNTER)).get(0);
        helper.assertTrue(card.weapon().startsWith(dev.primordia.core.tribe.NamedWeapons.name(hunter.getUUID())), "The tenth names it: " + card.weapon());
        var saved = TribeWorkData.readGear(TribeWorkData.writeGearForTests(TribeWorkData.get(server).of(t).gear()));
        helper.assertTrue(saved.huntsOf(hunter.getUUID()) == dev.primordia.core.tribe.NamedWeapons.HUNTS, "The count saves and loads");
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }
}
