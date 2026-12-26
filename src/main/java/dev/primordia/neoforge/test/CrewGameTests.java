package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.crew.CrewShares;
import dev.primordia.core.companion.OrderWheel.Entry;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Crews;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.entity.CreatureEntity;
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
            helper.assertFalse(TribeRoles.setShare(p, tribe.id(), JobCatalogue.HAULER, 4), "A tribe without a town has no crews");
            Town town = Towns.found(p, hall, "Crewford").orElseThrow();
            UUID id = town.id();
            helper.assertTrue(TribeRoles.setShare(p, id, JobCatalogue.HAULER, 4), "The leader sets a share");
            helper.assertTrue(TribeRoles.work(p.server, now(p, id)).auto(), "Setting a share turns Auto on");
            long many = at(now(p, id), JobCatalogue.HAULER);
            TribeRoles.setShare(p, id, JobCatalogue.HAULER, 0);
            helper.assertTrue(many >= 1 && at(now(p, id), JobCatalogue.HAULER) == 0, "Four blocks of haulers was " + many + ", none is none");
            helper.assertTrue(at(now(p, id), Roles.IDLE) == 0, "The rest take other work");

            CreatureEntity lead = friends.get(0);
            String crew = CrewShares.group(Roles.GATHERER);
            helper.assertFalse(TribeRoles.setLeader(p, id, crew, UUID.randomUUID()), "A stranger can't lead");
            helper.assertTrue(TribeRoles.setLeader(p, id, crew, lead.getUUID()), "A friend can");
            helper.assertTrue(TribeRoles.roleOf(now(p, id), lead.getUUID()).equals(Roles.GATHERER), "It works where it leads");
            double with = TribeRoles.skill(lead, Roles.GATHERER), bonus = Crews.bonus(id, Roles.GATHERER);
            helper.assertTrue(bonus >= CrewShares.LEAD_LEAST && bonus <= CrewShares.LEAD_MOST && with > TribeRoles.skills(lead).get(Roles.GATHERER), "The crew works better: " + bonus);
            helper.assertTrue(Crews.view(p.server, now(p, id)).crews().stream().anyMatch(c -> c.job().equals(Roles.GATHERER) && c.leader().filter(lead.getUUID()::equals).isPresent()),
                    "The Jobs page shows who leads");

            helper.assertTrue(TribeRoles.setLeader(p, id, CrewShares.group(Roles.HUNTER), lead.getUUID()), "It moves to another crew");
            helper.assertTrue(Crews.leaders(p.server, now(p, id)).size() == 1 && Crews.bonus(id, Roles.GATHERER) == 0, "And leads only one");

            SaveCorpusWriter.snapshot(p.server); // shares and a leader, before they are taken away again
            // Saved and read back.
            var data = p.serverLevel().getServer().overworld().getDataStorage().computeIfAbsent(Crews.Data.FACTORY, Crews.Data.NAME);
            var back = Crews.Data.FACTORY.deserializer().apply(data.save(new net.minecraft.nbt.CompoundTag(), p.registryAccess()), p.registryAccess());
            helper.assertTrue(back.get().equals(data.get()) && back.get().towns().get(id).leaders().get(CrewShares.group(Roles.HUNTER)).equals(lead.getUUID()),
                    "Shares and leaders are saved");

            helper.assertTrue(TribeRoles.setTarget(p, id, Roles.GATHERER, 1) && TribeRoles.work(p.server, now(p, id)).isLocked(Roles.GATHERER), "A number of your own is held");
            TribeRoles.setLeader(p, id, CrewShares.group(Roles.HUNTER), null);
            helper.assertTrue(Crews.leaders(p.server, now(p, id)).isEmpty(), "Nobody leads any more");
            for (String job : dev.primordia.core.tribe.RoleSkills.JOBS) TribeRoles.setTarget(p, id, job, 0);
            helper.assertTrue(at(now(p, id), Roles.IDLE) == 6, "Every number held at nothing leaves them free");
            TribeRoles.putToWork(p, id);
            helper.assertTrue(at(now(p, id), Roles.IDLE) == 0, "Put them to work gives each a job");
        } finally {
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
        helper.assertTrue(home.living().equals(List.of(cook.getUUID())) && home.free() == home.places() - 1 && !home.word().isEmpty(), "A friend moves in: " + home);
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
