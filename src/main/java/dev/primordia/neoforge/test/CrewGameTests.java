package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.crew.CrewGoals;
import dev.primordia.core.civ.crew.CrewShares;
import dev.primordia.core.civ.crew.Specialty;
import dev.primordia.core.companion.OrderWheel.Entry;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Crews;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.job.JobToday;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.CrewOrders;
import dev.primordia.neoforge.tribe.TribeGoals;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A town's crews: shares set on the Jobs page, and befriended creatures who lead them ({@link Crews}). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class CrewGameTests {
    private CrewGameTests() {}

    private static Tribe now(ServerPlayer p, UUID id) {
        return TribeSavedData.get(p.server).get(id).orElseThrow();
    }

    private static long at(Tribe t, String job) {
        return t.members().stream().filter(m -> m.role().equals(job)).count();
    }

    @GameTest(template = "floor", batch = "town_crews", timeoutTicks = 100)
    public static void aTownSharesItsHandsOutAndAFriendLeadsACrew(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        var hall = TownGameTests.hall(helper, p);
        List<CreatureEntity> friends = new ArrayList<>();
        try {
            for (int i = 0; i < 6; i++) {
                CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1 + i % 3, 1, 1 + i / 3));
                c.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
                c.tame(p);
                friends.add(c);
                helper.assertTrue(Tribes.adopt(p, c), "Friend " + i + " joins");
            }
            Town town = Towns.found(p, hall, "Crewford").orElseThrow();
            UUID id = town.id();
            // Shares as a world from before citizens chose their work has them.
            Crews.share(p.server, id, JobCatalogue.HAULER, 4);
            TribeRoles.recheck(p.server, now(p, id));
            long many = at(now(p, id), JobCatalogue.HAULER);
            Crews.share(p.server, id, JobCatalogue.HAULER, 0);
            TribeRoles.recheck(p.server, now(p, id));
            helper.assertTrue(many >= 1 && at(now(p, id), JobCatalogue.HAULER) == 0, "Four blocks of haulers was " + many + ", none is none");
            helper.assertTrue(at(now(p, id), Roles.IDLE) == 0, "The rest take other work");

            CreatureEntity lead = friends.get(0);
            String crew = CrewShares.group(Roles.GATHERER);
            helper.assertFalse(TribeRoles.setLeader(p, id, crew, UUID.randomUUID()), "A stranger can't lead");
            helper.assertTrue(TribeRoles.setLeader(p, id, crew, lead.getUUID()), "A friend can");
            helper.assertTrue(TribeRoles.roleOf(now(p, id), lead.getUUID()).equals(Roles.GATHERER), "It works where it leads");
            double with = TribeRoles.skill(lead, Roles.GATHERER), bonus = Crews.bonus(p.server, id, Roles.GATHERER);
            helper.assertTrue(bonus >= CrewShares.LEAD_LEAST && bonus <= CrewShares.LEAD_MOST && with > TribeRoles.skills(lead).get(Roles.GATHERER), "The crew works better: " + bonus);
            helper.assertTrue(Crews.view(p.server, now(p, id)).crews().stream().anyMatch(c -> c.job().equals(Roles.GATHERER) && c.leader().filter(lead.getUUID()::equals).isPresent()),
                    "The Jobs page shows who leads");

            helper.assertTrue(TribeRoles.setLeader(p, id, CrewShares.group(Roles.HUNTER), lead.getUUID()), "It moves to another crew");
            helper.assertTrue(Crews.leaders(p.server, now(p, id)).size() == 1 && Crews.bonus(p.server, id, Roles.GATHERER) == 0, "And leads only one");

            SaveCorpusWriter.snapshot(p.server); // shares and a leader, before they are taken away again
            // Saved and read back.
            var data = p.serverLevel().getServer().overworld().getDataStorage().computeIfAbsent(Crews.Data.FACTORY, Crews.Data.NAME);
            var back = Crews.Data.FACTORY.deserializer().apply(data.save(new net.minecraft.nbt.CompoundTag(), p.registryAccess()), p.registryAccess());
            helper.assertTrue(back.get().equals(data.get()) && back.get().towns().get(id).leaders().get(CrewShares.group(Roles.HUNTER)).equals(lead.getUUID()),
                    "Shares and leaders are saved");

            helper.assertFalse(TribeRoles.setTarget(p, id, Roles.GATHERER, 1) || TribeRoles.setAuto(p, id, false), "Nobody sets a town's numbers any more");
            TribeRoles.setLeader(p, id, CrewShares.group(Roles.HUNTER), null);
            helper.assertTrue(Crews.leaders(p.server, now(p, id)).isEmpty(), "Nobody leads any more");
            var work = dev.primordia.neoforge.tribe.TribeWorkData.get(p.server);
            for (String job : dev.primordia.core.tribe.RoleSkills.JOBS) work.put(work.of(now(p, id)).withChiefTarget(job, 0));
            TribeRoles.recheck(p.server, now(p, id));
            helper.assertTrue(at(now(p, id), Roles.IDLE) == 6, "Numbers held in an older world are kept");
            helper.assertTrue(Crews.view(p.server, now(p, id)).crews().stream().allMatch(c -> c.asked() == dev.primordia.neoforge.network.TownCrewsPayload.Crew.YOURS), "and shown as the player's own");
            helper.assertTrue(TribeRoles.letChoose(p, id), "One button lets go of them all");
            helper.assertTrue(at(now(p, id), Roles.IDLE) == 0 && Crews.of(p.server, id).shares().isEmpty() && work.of(now(p, id)).locked().isEmpty(), "Everyone finds work again");
        } finally {
            friends.forEach(CreatureEntity::discard);
            TownGameTests.cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    /** The day's goal, what a met one gives, and the speciality a crew earns with ten of them. */
    /** Citizens find their work from the buildings, and the player gives a job only to those they know by name. */
    @GameTest(template = "floor", batch = "town_crews", timeoutTicks = 100)
    public static void citizensFillTheJobsTheBuildingsAskFor(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        var hall = TownGameTests.hall(helper, p);
        CreatureEntity friend = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 1, 1));
        List<UUID> came = new ArrayList<>();
        try {
            friend.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
            friend.tame(p);
            helper.assertTrue(Tribes.adopt(p, friend), "A friend joins");
            UUID id = Towns.found(p, hall, "Workford").orElseThrow().id();
            Tribes.storeFood(p.server, id, 500);
            var before = now(p, id).members().stream().map(m -> m.id()).toList();
            var houses = dev.primordia.neoforge.civ.TownSavedData.get(p.server);
            for (int i = 1; i < 4; i++) houses.addBuilding(id, new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.HOUSE, dev.primordia.core.civ.CityPlan.plots(2).get(i), UUID.randomUUID(), true));
            for (int i = 0; i < 9; i++) Tribes.moveIn(p.server, id, "", helper.absolutePos(new BlockPos(1 + i % 3, 1, 1 + i / 3)));
            now(p, id).members().stream().map(m -> m.id()).filter(m -> !before.contains(m)).forEach(came::add);
            helper.assertTrue(!came.isEmpty() && came.stream().noneMatch(m -> TribeRoles.known(now(p, id), m)), "Newcomers move in, whom nobody knows by name: " + came.size());
            TribeRoles.recheck(p.server, now(p, id));
            helper.assertTrue(at(now(p, id), JobCatalogue.MINER) == 0 && at(now(p, id), Roles.IDLE) == 0, "Nobody mines without a Works, and nobody is idle");

            houses.addBuilding(id, new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.WORKS, dev.primordia.core.civ.CityPlan.plots(2).get(0), UUID.randomUUID(), true));
            TribeRoles.recheck(p.server, now(p, id));
            helper.assertTrue(at(now(p, id), JobCatalogue.MINER) == 3 && at(now(p, id), JobCatalogue.HAULER) == 2, "A Works fills its five places: " + TribeRoles.work(p.server, now(p, id)).targets());

            helper.assertFalse(TribeRoles.pin(p, id, came.get(0), Roles.BUILDER), "A newcomer isn't given a job");
            helper.assertTrue(TribeRoles.pin(p, id, friend.getUUID(), JobCatalogue.MINER) && TribeRoles.roleOf(now(p, id), friend.getUUID()).equals(JobCatalogue.MINER), "A friend is");
            helper.assertTrue(at(now(p, id), JobCatalogue.MINER) == 3, "and the others fill in round them");
            var work = dev.primordia.neoforge.tribe.TribeWorkData.get(p.server);
            work.put(work.of(now(p, id)).withPin(came.get(0), Roles.BUILDER));
            TribeRoles.recheck(p.server, now(p, id));
            helper.assertTrue(work.of(now(p, id)).pins().keySet().equals(java.util.Set.of(friend.getUUID())), "A job an older world gave a newcomer is let go");
        } finally {
            came.forEach(c -> { if (helper.getLevel().getEntity(c) != null) helper.getLevel().getEntity(c).discard(); });
            friend.discard();
            TownGameTests.cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_crews", timeoutTicks = 100)
    public static void aCrewMeetsGoalsAndEarnsASpeciality(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        var hall = TownGameTests.hall(helper, p);
        var world = p.server.overworld();
        long was = world.getDayTime();
        List<CreatureEntity> friends = new ArrayList<>();
        try {
            for (int i = 0; i < 2; i++) {
                CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1 + i, 1, 1));
                c.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
                c.tame(p);
                friends.add(c);
                Tribes.adopt(p, c);
            }
            Town town = Towns.found(p, hall, "Goalford").orElseThrow();
            UUID id = town.id();
            CreatureEntity lead = friends.get(0);
            long day = (was / 24_000 + 1) * 24_000;
            world.setDayTime(day + 13_000);
            helper.assertTrue(TribeRoles.setLeader(p, id, CrewShares.group(Roles.HUNTER), lead.getUUID()), "It leads the hunters");
            helper.assertFalse(TribeRoles.setGoal(p, id, Roles.HUNTER), "No goal after dusk");
            world.setDayTime(day + 1_000);
            helper.assertFalse(TribeRoles.setGoal(p, id, Roles.GUARD), "Guards have no goals");
            helper.assertFalse(TribeRoles.specialise(p, id, "trappers"), "A speciality has to be earned");
            for (int i = 1; i <= CrewGoals.FULL; i++) {
                helper.assertTrue(TribeRoles.setGoal(p, id, Roles.HUNTER), "Goal " + i + " is set");
                helper.assertFalse(TribeRoles.setGoal(p, id, Roles.HUNTER), "One goal a day");
                int target = Crews.today(p.server, id).orElseThrow().target();
                JobToday.add(p.server, id, Roles.HUNTER, target - 1);
                helper.assertFalse(Crews.today(p.server, id).orElseThrow().met(), "Not quite there");
                JobToday.add(p.server, id, Roles.HUNTER, 1);
                helper.assertTrue(Crews.today(p.server, id).orElseThrow().met(), "Met");
                double before = i == 1 ? Crews.bonus(p.server, id, Roles.HUNTER) : 0;
                world.setDayTime(day + i * 24_000L + 1_000);
                helper.assertTrue(Crews.better(p.server, id, Roles.HUNTER), "The next day it works better");
                if (i == 1) helper.assertTrue(Math.abs(Crews.bonus(p.server, id, Roles.HUNTER) - before - CrewGoals.NEXT_DAY) < 1e-9, "By a tenth");
            }
            var aim = Crews.view(p.server, now(p, id)).crews().stream().filter(c -> c.job().equals(Roles.HUNTER)).findFirst().orElseThrow().aim();
            helper.assertTrue(aim.goals() == CrewGoals.FULL && aim.state().equals("open") && aim.target() > 0, "The Jobs page shows it: " + aim);
            helper.assertTrue(TribeRoles.specialise(p, id, "trappers"), "It picks one");
            helper.assertFalse(TribeRoles.specialise(p, id, "trackers"), "And keeps it");
            TribeRoles.setLeader(p, id, CrewShares.group(Roles.HUNTER), null);
            TribeRoles.setLeader(p, id, CrewShares.group(Roles.HUNTER), friends.get(1).getUUID());
            CreatureEntity hunter = friends.get(1);
            helper.assertTrue(Crews.has(hunter, Specialty.TRAPPERS), "Whoever leads");
            SaveCorpusWriter.snapshot(p.server);

            var pig = helper.spawn(net.minecraft.world.entity.EntityType.PIG, new BlockPos(3, 1, 3));
            helper.assertTrue(TribeGoals.prey(hunter, pig), "Trappers hunt a lone animal, which other hunters leave");
            pig.hurt(world.damageSources().mobAttack(hunter), 1_000);
            helper.assertTrue(pig.isAlive() && pig.getHealth() == pig.getMaxHealth(), "They let it go");
            helper.assertFalse(TribeGoals.prey(hunter, pig), "And leave it alone for a while");
            pig.discard();

            BlockPos soil = helper.absolutePos(new BlockPos(3, 1, 3));
            world.setBlockAndUpdate(soil, net.minecraft.world.level.block.Blocks.FARMLAND.defaultBlockState());
            world.setBlockAndUpdate(soil.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            TribeGoals.sow(world, soil.above().east(2), (net.minecraft.world.level.block.CropBlock) net.minecraft.world.level.block.Blocks.CARROTS);
            helper.assertTrue(world.getBlockState(soil.above()).is(net.minecraft.world.level.block.Blocks.CARROTS), "Planters sow bare farmland beside a crop");
            world.removeBlock(soil.above(), false);
            world.removeBlock(soil, false);
        } finally {
            world.setDayTime(was);
            friends.forEach(CreatureEntity::discard);
            TownGameTests.cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    /** The order wheel in a town: a crew is called, works at a spot, goes home with the guards left on their posts, and goes back to work. */
    @GameTest(template = "floor", batch = "town_crews", timeoutTicks = 300)
    public static void aCrewTakesOrdersFromTheWheel(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        var hall = TownGameTests.hall(helper, p);
        List<CreatureEntity> friends = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1 + i, 1, 1));
            c.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
            c.tame(p);
            friends.add(c);
            helper.assertTrue(Tribes.adopt(p, c), "Friend " + i + " joins");
        }
        UUID id = Towns.found(p, hall, "Crewford").orElseThrow().id();
        CreatureEntity cook = friends.get(0), guard = friends.get(1);
        var roles = java.util.Map.of(cook.getUUID(), Roles.GATHERER, guard.getUUID(), Roles.GUARD, friends.get(2).getUUID(), Roles.HUNTER);
        var work = dev.primordia.neoforge.tribe.TribeWorkData.get(p.server); // put there straight: a new town has no Watch Post to open the guards
        roles.forEach((who, job) -> work.put(work.of(now(p, id)).withPin(who, job)));
        TribeRoles.recheck(p.server, now(p, id));
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(Primordia.BONE_WHISTLE.get()));

        var crews = dev.primordia.neoforge.tribe.TownPeople.build(p);
        helper.assertTrue(crews.crews().get("food") == 2 && crews.crews().get("guards") == 1 && crews.crews().get("friends") == 3, "The wheel counts its crews: " + crews.crews());
        helper.assertTrue(crews.tags().size() == 3 && crews.tags().stream().anyMatch(t -> t.entityId() == guard.getId() && t.job().equals(Roles.GUARD)), "Friends wear tags with their jobs");

        // A House on the People page: its name, who lives there, and moving a friend in.
        var plot = dev.primordia.core.civ.CityPlan.plots(2).get(0);
        dev.primordia.neoforge.civ.TownSavedData.get(p.server).addBuilding(id, new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.HOUSE, plot, UUID.randomUUID(), true));
        var totem = now(p, id).totem();
        helper.getLevel().setBlockAndUpdate(new BlockPos(totem.x(), totem.y(), totem.z()), Primordia.TOTEM.get().defaultBlockState());
        ((dev.primordia.neoforge.tribe.TotemBlockEntity) helper.getLevel().getBlockEntity(new BlockPos(totem.x(), totem.y(), totem.z()))).setTribe(id);
        act(p, totem, dev.primordia.neoforge.network.TotemActionPayload.HOME, cook.getUUID() + "|" + plot.key());
        var home = Crews.view(p.server, now(p, id)).homes().get(0);
        helper.assertTrue(home.living().size() == 1 && home.living().getFirst().id().equals(cook.getUUID()) && home.free() == home.places() - 1 && !home.word().isEmpty(), "A friend moves in: " + home);
        var hallAt = dev.primordia.neoforge.civ.TownSavedData.get(p.server).get(id).orElseThrow().hall();
        BlockPos middle = home.place().middle(), door = home.place().door();
        helper.assertTrue(middle.getX() - hallAt.x() == plot.minX() + 3 && middle.getZ() - hallAt.z() == plot.minZ() + 3
                && door.getX() - middle.getX() == 5 * plot.front()[0] && door.getZ() - middle.getZ() == 5 * plot.front()[1], "The page knows where the House stands and where its front is: " + home.place());
        var wire = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        var sent = Crews.view(p.server, now(p, id));
        dev.primordia.neoforge.network.TownCrewsPayload.STREAM_CODEC.encode(wire, sent);
        helper.assertTrue(dev.primordia.neoforge.network.TownCrewsPayload.STREAM_CODEC.decode(wire).homes().equals(sent.homes()), "The Houses are the same after the network");
        act(p, totem, dev.primordia.neoforge.network.TotemActionPayload.CALL, "home:" + plot.key());
        helper.assertTrue(CrewOrders.called(cook) && !CrewOrders.called(guard), "Calling a House calls those who live there");
        act(p, totem, dev.primordia.neoforge.network.TotemActionPayload.FIND, cook.getUUID().toString());
        helper.assertTrue(cook.hasEffect(net.minecraft.world.effect.MobEffects.GLOWING), "Found, it glows");

        order(p, Entry.WORK_HERE, "food");
        helper.assertTrue(CrewOrders.spot(cook).isPresent() && !CrewOrders.called(cook) && CrewOrders.spot(guard).isEmpty(), "Only the food crew works there");
        order(p, Entry.COME_ALONG, "food");
        helper.assertTrue(TribeGoals.follows(cook) && !TribeGoals.follows(guard) && CrewOrders.spot(cook).isEmpty(), "A new order takes the old one's place");
        order(p, Entry.GO_HOME, "all");
        helper.assertTrue(CrewOrders.called(cook) && !TribeGoals.follows(cook) && !CrewOrders.called(guard), "The guards stay out when all go home");
        order(p, Entry.WORK_HERE, "all");
        helper.assertTrue(CrewOrders.called(cook), "An order a group doesn't take changes nothing");
        order(p, Entry.BACK_TO_WORK, "all");
        helper.assertFalse(TribeGoals.away(cook), "Back to work");
        cook.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(8, 1, 8)));
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1, 1.5)));
        order(p, Entry.GATHER_ROUND, "friends");
        helper.assertTrue(CrewOrders.called(cook) && CrewOrders.called(guard), "Friends are called whatever their job");
        helper.succeedWhen(() -> {
            helper.assertTrue(cook.distanceTo(p) < 6, "It comes: " + cook.distanceTo(p));
            friends.forEach(CreatureEntity::discard);
            TownGameTests.cleanUp(helper, tribe);
        });
    }

    private static void act(ServerPlayer p, dev.primordia.core.tribe.Tribe.Totem at, int action, String text) {
        Tribes.action(p, new BlockPos(at.x(), at.y(), at.z()), action, text);
    }

    private static void order(ServerPlayer p, Entry e, String crew) {
        dev.primordia.neoforge.network.WhistleOrderPayload.give(p, e, crew);
    }
}
