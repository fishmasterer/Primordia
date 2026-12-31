package dev.primordia.neoforge.test;

import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.Meal;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.CrewRights;
import dev.primordia.core.voyage.ship.CrewWork.Job;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.network.OpenCreaturesPayload;
import dev.primordia.neoforge.voyage.AboardBodies;
import dev.primordia.neoforge.voyage.Berths;
import dev.primordia.neoforge.voyage.Galleys;
import dev.primordia.neoforge.voyage.Hangars;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.Rested;
import dev.primordia.neoforge.voyage.ShipBox;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.SickBays;
import dev.primordia.neoforge.voyage.Turrets;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.UUID;

/** Creatures that crew a ship ({@code docs/ship-interiors.md}, "Shipmates"): never lost, never two of one, and what each job does. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public class ShipmateGameTests {
    private ShipmateGameTests() {}

    /** Practised at everything, so that a creature can have any job. */
    private static final Map<String, Integer> DAYS = Map.of(Roles.GUARD, 40, Roles.GATHERER, 40, Roles.BUILDER, 40, JobCatalogue.HAULER, 40, JobCatalogue.SCOUT, 40, JobCatalogue.HEALER, 40);

    /** A creature of a player's, packed into their storage. */
    private static UUID stored(GameTestHelper helper, ServerPlayer p, String name) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 4));
        c.setGenome(NestWorkGameTests.worker(p.getUUID()));
        c.tame(p);
        c.setNoAi(true);
        c.setGivenName(name);
        c.work.setDays(DAYS);
        UUID id = c.getUUID();
        helper.assertTrue(CreatureStorage.store(p, c, true), name + " goes to storage");
        return id;
    }

    static ShipLayout with(ShipLayout d, String module, Rooms.Piece piece) {
        int had = Rooms.of(d).all(piece).size();
        for (int y = 0; y < ShipClass.C.high; y++) for (int z = 0; z < ShipClass.C.length; z++) for (int x = 0; x < ShipClass.C.wide; x++) {
            if (d.at(x, y, z).isPresent()) continue;
            ShipLayout more = d.place(new ShipLayout.Placed(module, x, y, z));
            if (more.modules().size() > d.modules().size() && Rooms.of(more).all(piece).size() > had) return more;
        }
        throw new IllegalStateException("Nowhere for a " + module);
    }

    private static ShipLayout home() {
        return with(with(ShipLayout.starter(Hull.DART), "quarters", Rooms.Piece.NEST), "galley", Rooms.Piece.STOVE);
    }

    private static int plot(ServerPlayer p) {
        return Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow().plot();
    }

    private static boolean has(ServerPlayer p, UUID id) {
        return CreatureStorage.get(p.server).of(p.getUUID()).stream().filter(t -> t.getUUID("UUID").equals(id)).count() == 1;
    }

    private static List<UUID> crew(ServerPlayer p, int plot) {
        Berths.forTestsForget(plot);
        return Berths.mates(p.server, plot).stream().map(Berths.Mate::id).toList();
    }

    /** They come aboard from storage and stay there all the while; saved with the ship; and every way out of the ship leaves the creature where it was, once. */
    @GameTest(template = "floor", batch = "shipmates_safe", timeoutTicks = 200, skyAccess = true)
    public static void aShipmateIsNeverLostWithItsShip(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p, guest = TestPlayers.mock(helper);
        try {
            y.ship.discard();
            ShipLayout home = home();
            ShipEntity s = ShipTools.forTestsShip(p, y.level, y.pad.above(), home.withName("Tern"));
            s.setNoGravity(true);
            helper.assertTrue(Interiors.enter(p, s), "In");
            int plot = plot(p);
            UUID pip = stored(helper, p, "Pip"), moss = stored(helper, p, "Moss"), third = stored(helper, p, "Fern");
            helper.assertTrue(Berths.forTestsAdd(p, pip).isEmpty() && Berths.forTestsAdd(p, moss).isEmpty(), "Two come aboard");
            helper.assertTrue(Berths.forTestsAdd(p, third).filter("voyage.mate.full"::equals).isPresent(), "A small ship takes two");
            helper.assertTrue(Berths.forTestsAdd(p, pip).isPresent() && Berths.forTestsAdd(p, UUID.randomUUID()).isPresent(), "Nobody twice, and nobody who isn't theirs");
            helper.assertTrue(has(p, pip) && has(p, moss) && CreatureStorage.get(p.server).size(p.getUUID()) == 3, "They are still in storage, once");
            var jobs = Berths.mates(p.server, plot).stream().map(Berths.Mate::job).toList();
            helper.assertTrue(jobs.get(0).isPresent() && jobs.get(1).isPresent() && !jobs.get(0).equals(jobs.get(1)), "Each has a job of its own: " + jobs);

            // A full ship: one from ashore takes a job, and whoever had it goes home for the bunk. Two aboard trade.
            Job first = jobs.get(0).orElseThrow(), other = jobs.get(1).orElseThrow();
            helper.assertTrue(Berths.forTestsGive(p, third, first).isEmpty() && crew(p, plot).equals(List.of(moss, third)) && has(p, pip), "Fern takes Pip's job and bunk: " + crew(p, plot));
            helper.assertTrue(Berths.forTestsGive(p, moss, first).isEmpty() && Berths.mates(p.server, plot).stream().map(Berths.Mate::job).toList().equals(List.of(Optional.of(first), Optional.of(other))), "Moss and Fern trade");
            dev.primordia.neoforge.voyage.headquarters.HeadquartersData.get(p.server).train(moss, first);
            Berths.forTestsForget(plot);
            helper.assertTrue(Berths.mates(p.server, plot).get(0).pips() == 3, "A Stage makes one as good as can be at its job");
            helper.assertTrue(Berths.forTestsGive(p, moss, first).isPresent() && Berths.forTestsGive(p, UUID.randomUUID(), first).isPresent() && crew(p, plot).equals(List.of(moss, third)), "Nothing changes for one that has it, or that isn't theirs");
            helper.assertTrue(Berths.forTestsHome(p, third).isEmpty() && Berths.forTestsAdd(p, pip).isEmpty() && CreatureStorage.get(p.server).size(p.getUUID()) == 3, "Pip is back, and everyone is in storage, once");

            // Saved with the ship.
            Voyage.Data again = Voyage.forTestsReload(p.server);
            helper.assertTrue(again.rooms(plot).berths().size() == 2 && again.rooms(plot).berths().equals(Voyage.Data.get(p.server).rooms(plot).berths()), "Saved: " + again.rooms(plot).berths());

            // What walks the rooms is a likeness: one of each, never saved, and nothing hurts it.
            helper.assertTrue(AboardBodies.forTestsIn(plot).size() == 2, "Two likenesses");
            for (CreatureEntity b : AboardBodies.forTestsIn(plot)) {
                helper.assertTrue(!b.shouldBeSaved() && !b.getUUID().equals(pip) && !b.getUUID().equals(moss) && !b.isTame(), "A likeness, never saved");
                helper.assertTrue(!b.hurt(b.damageSources().playerAttack(p), 100) && !b.canBeLeashed() && !b.isPushable(), "Nothing hurts, leads or pushes it");
                Interiors.forTestsSecond(p);
                p.teleportTo((ServerLevel) p.level(), b.getX(), b.getY(), b.getZ(), 0, 0);
                var known = dev.primordia.neoforge.network.LookQueryPayload.answer(p, b.getId()).orElseThrow();
                helper.assertTrue(known.rival().equals("crew") && !known.role().isEmpty(), "The look card says who it is: " + known);
                helper.assertTrue(b.mobInteract(p, InteractionHand.MAIN_HAND).consumesAction() && b.isAlive() && !b.isTame(), "Use only says hello");
            }
            Berths.forTestsSecond(p.server, plot);
            helper.assertTrue(AboardBodies.forTestsIn(plot).size() == 2, "And there are never more");

            // Others: theirs come aboard only while they may, and nobody else sends mine home.
            Hangars.setCrew(p, CrewRights.MINE.withCrew(CrewRights.Access.NAMED).with(guest.getUUID(), "guest"));
            helper.assertTrue(Berths.forTestsHome(p, moss).isEmpty() && crew(p, plot).equals(List.of(pip)) && has(p, moss), "Moss goes home to storage");
            UUID theirs = stored(helper, guest, "Bracken");
            Vec3 at = p.position();
            guest.teleportTo((ServerLevel) p.level(), at.x, at.y, at.z, 0, 0);
            helper.assertTrue(Berths.forTestsAdd(guest, theirs).isEmpty() && crew(p, plot).size() == 2, "A named guest's creature comes aboard");
            helper.assertTrue(Berths.forTestsHome(guest, pip).isPresent(), "A guest doesn't send the owner's home");
            Hangars.setCrew(p, CrewRights.MINE);
            helper.assertTrue(crew(p, plot).equals(List.of(pip)) && has(guest, theirs), "The right taken back, theirs is home, and still theirs");

            // Taken out of storage at a Nest, it is off the ship.
            helper.assertTrue(Berths.forTestsAdd(p, moss).isEmpty(), "Moss again");
            CreatureEntity out = CreatureStorage.release(p, moss, y.level, y.pad);
            helper.assertTrue(out != null && crew(p, plot).equals(List.of(pip)), "One let out of storage no longer crews the ship");
            out.discard();

            // Fewer bunks: the last to come go home.
            helper.assertTrue(Berths.forTestsAdd(p, third).isEmpty() && crew(p, plot).size() == 2, "Fern comes");
            Voyage.Data d = Voyage.Data.get(p.server);
            ShipLayout bare = ShipLayout.starter(Hull.DART).withName("Tern");
            d.putShip(d.ship(p.getUUID()).orElseThrow().withDesign(bare));
            helper.assertTrue(crew(p, plot).isEmpty() && has(p, pip) && has(p, third), "A ship without bunks has nobody, and both are in storage");
            d.putShip(d.ship(p.getUUID()).orElseThrow().withDesign(home.withName("Tern")));
            helper.assertTrue(Berths.forTestsAdd(p, pip).isEmpty(), "Pip comes back");

            // Crippled, it is all as it was; empty of players nobody walks there, and it can be scrapped.
            s.hurt(y.level.damageSources().generic(), 10000);
            helper.assertTrue(s.crippled() && crew(p, plot).equals(List.of(pip)) && has(p, pip), "A crippled ship keeps its crew");
            guest.teleportTo(y.level, y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 6.5, 0, 0);
            Interiors.leave(p, true);
            helper.assertTrue(Interiors.forTestsLeftInside(p.server, plot).isEmpty(), "Shipmates don't keep a ship from being scrapped: " + Interiors.forTestsLeftInside(p.server, plot));
            Berths.forTestsSecond(p.server, plot);
            helper.assertTrue(AboardBodies.forTestsIn(plot).isEmpty(), "Nobody walks an empty ship");
            helper.assertTrue(has(p, pip) && has(p, third) && CreatureStorage.get(p.server).size(p.getUUID()) == 2, "Everyone is in storage, once");
            s.discard();
        } finally {
            guest.teleportTo(y.level, y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 6.5, 0, 0);
            y.cleanUp();
        }
        helper.succeed();
    }

    /** The box at a ship: from beside it and from inside, every move leaves each creature in one place, and it refuses what it should. */
    @GameTest(template = "floor", batch = "shipmates_box", timeoutTicks = 200, skyAccess = true)
    public static void theBoxAtAShipLosesAndDoublesNobody(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p, guest = TestPlayers.mock(helper);
        List<CreatureEntity> out = new ArrayList<>();
        int pack = OpenCreaturesPayload.PACK, aboard = OpenCreaturesPayload.NEST, box = OpenCreaturesPayload.STORAGE;
        try {
            y.ship.discard();
            ShipEntity s = ShipTools.forTestsShip(p, y.level, y.pad.above(), home().withName("Tern"));
            s.setNoGravity(true);
            helper.assertTrue(Interiors.enter(p, s), "In");
            int plot = plot(p);
            UUID pip = stored(helper, p, "Pip"), moss = stored(helper, p, "Moss"), fern = stored(helper, p, "Fern");

            // Inside: aboard, out to walk along, and back into the box.
            helper.assertTrue(ShipBox.forTestsMove(p, plot, pip, aboard, null).isEmpty() && ShipBox.forTestsMove(p, plot, moss, aboard, null).isEmpty(), "Two come aboard");
            helper.assertTrue(ShipBox.forTestsMove(p, plot, fern, aboard, null).equals(Optional.of("voyage.mate.full")), "The bunks are taken");
            var rows = ShipBox.forTestsRows(p, plot).orElseThrow();
            helper.assertTrue(rows.size() == 3 && rows.stream().filter(r -> r.place() == aboard).map(OpenCreaturesPayload.Row::id).toList().equals(List.of(pip, moss)), "Each is listed once: " + rows);
            helper.assertTrue(ShipBox.forTestsMove(p, plot, pip, pack, null).isEmpty() && crew(p, plot).equals(List.of(moss)) && !has(p, pip), "Pip walks along, off the crew and out of storage");
            out.addAll(theirs(p, pip));
            helper.assertTrue(out.size() == 1 && Interiors.plotOf(out.get(0)) == plot, "There is one Pip, in the rooms");
            helper.assertTrue(ShipBox.forTestsMove(p, plot, pip, pack, null).isPresent() && theirs(p, pip).size() == 1, "Asked for twice, there is still one");
            helper.assertTrue(ShipBox.forTestsMove(p, plot, fern, pack, pip).isEmpty() && has(p, pip) && theirs(p, pip).isEmpty() && theirs(p, fern).size() == 1, "Fern goes along and Pip rests for it");
            helper.assertTrue(!crew(p, plot).contains(pip), "Back in the box, Pip isn't aboard again by an old note");
            out.addAll(theirs(p, fern));
            helper.assertTrue(ShipBox.forTestsMove(p, plot, UUID.randomUUID(), pack, null).isPresent() && ShipBox.forTestsMove(p, plot, pip, OpenCreaturesPayload.WILD, null).isPresent() && has(p, pip), "Nobody unknown, and nobody is let go here");
            helper.assertTrue(ShipBox.forTestsMove(p, plot, fern, aboard, null).isEmpty() && crew(p, plot).equals(List.of(moss, fern)) && theirs(p, fern).isEmpty() && has(p, fern), "Out of the party and aboard");
            helper.assertTrue(ShipBox.forTestsMove(p, plot, fern, box, null).isEmpty() && crew(p, plot).equals(List.of(moss)) && has(p, fern), "And into the box");

            // One too big for the rooms stays in the box while the player is inside.
            CreatureEntity huge = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 4));
            huge.setGenome(NestWorkGameTests.worker(p.getUUID()));
            huge.tame(p);
            huge.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE).addPermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "test_huge"), 7, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
            UUID big = huge.getUUID();
            CreatureStorage.store(p, huge, true);
            helper.assertTrue(ShipBox.forTestsMove(p, plot, big, pack, null).equals(Optional.of("voyage.box.too_big")) && has(p, big) && theirs(p, big).isEmpty(), "Too big for the rooms");

            // From beside the landed ship, and not from far off, for a stranger or in the air.
            Interiors.leave(p, false);
            s.setOnGround(true);
            p.teleportTo(y.level, s.getX(), s.getY(), s.getZ() + 4, 0, 0);
            helper.assertTrue(ShipBox.forTestsMove(p, plot, moss, pack, null).isEmpty() && theirs(p, moss).size() == 1 && theirs(p, moss).get(0).level() == y.level && crew(p, plot).isEmpty(), "Moss gets off beside the ship");
            out.addAll(theirs(p, moss));
            guest.teleportTo(y.level, p.getX(), p.getY(), p.getZ(), 0, 0);
            helper.assertTrue(ShipBox.forTestsRows(guest, plot).isEmpty() && ShipBox.forTestsMove(guest, plot, moss, box, null).isPresent(), "It isn't a stranger's to use");
            // Those left outside can be brought in by one who has gone in already.
            helper.assertTrue(Interiors.enter(p, s) && s.onGround(), "In again");
            helper.assertTrue(CreatureEntity.packSize(p) == 1, "One who waits outside still takes a place in the party: " + CreatureEntity.packSize(p));
            Optional<String> why = ShipBox.forTestsMove(p, plot, moss, aboard, null);
            helper.assertTrue(why.isEmpty() && theirs(p, moss).isEmpty() && has(p, moss) && crew(p, plot).equals(List.of(moss)), "Moss is fetched from outside: " + why + crew(p, plot));
            Interiors.leave(p, false);
            p.teleportTo(y.level, s.getX(), s.getY(), s.getZ() + 4, 0, 0);
            s.setOnGround(false);
            helper.assertTrue(ShipBox.forTestsRows(p, plot).isEmpty(), "Not under a ship in the air");
            s.setOnGround(true);
            p.teleportTo(y.level, s.getX(), s.getY(), s.getZ() + 60, 0, 0);
            helper.assertTrue(ShipBox.forTestsRows(p, plot).isEmpty(), "Not from far off");
            helper.assertTrue(CreatureStorage.get(p.server).size(p.getUUID()) == 4, "All four are in storage, once: " + CreatureStorage.get(p.server).size(p.getUUID()));
            s.discard();
        } finally {
            out.forEach(CreatureEntity::discard);
            guest.teleportTo(y.level, y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 6.5, 0, 0);
            y.cleanUp();
        }
        helper.succeed();
    }

    /** Every living body with this id, in any world. */
    private static List<CreatureEntity> theirs(ServerPlayer p, UUID id) {
        List<CreatureEntity> all = new ArrayList<>();
        for (ServerLevel l : p.server.getAllLevels()) if (l.getEntity(id) instanceof CreatureEntity c && c.isAlive()) all.add(c);
        return all;
    }

    /** Meals from the Larder, which the cook fills; the medic, the engineer and the loader; and a player at a station takes the creature's place. */
    @GameTest(template = "floor", batch = "shipmates_work", timeoutTicks = 200, skyAccess = true)
    public static void shipmatesDoTheirJobs(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        List<ItemEntity> thrown = new ArrayList<>();
        try {
            y.ship.discard();
            ShipEntity s = ShipTools.forTestsShip(p, y.level, y.pad.above(), with(home(), "sick_bay", Rooms.Piece.MEDIC).withName("Tern"));
            s.setNoGravity(true);
            helper.assertTrue(Interiors.enter(p, s), "In");
            int plot = plot(p);
            UUID pip = stored(helper, p, "Pip"), moss = stored(helper, p, "Moss");
            helper.assertTrue(Berths.forTestsAdd(p, pip).isEmpty() && Berths.forTestsAdd(p, moss).isEmpty(), "Two aboard");
            // One who has a duty elsewhere can't crew a ship as well.
            UUID busy = stored(helper, p, "Busy");
            var hero = dev.primordia.core.civ.hero.Hero.named(busy, p.getUUID(), dev.primordia.core.civ.hero.Hero.Kind.COMPANION, "Busy");
            dev.primordia.neoforge.civ.hero.Heroes.forTestsPut(p.server, hero.on(dev.primordia.core.civ.hero.Duty.of(dev.primordia.core.civ.hero.Duty.Kind.GOVERN, UUID.randomUUID())));
            helper.assertTrue(Berths.forTestsAdd(p, busy).orElse("").equals("voyage.mate.on_duty") && !Berths.aboard(p.server, busy) && Berths.aboard(p.server, pip), "A governor doesn't crew a ship");
            Berths.forTestsJob(p.server, plot, pip, "cook");
            Berths.forTestsJob(p.server, plot, moss, "medic");
            Berths.forTestsFed(p.server, plot, true);
            int cook = Berths.pips(s, Job.COOK), medic = Berths.pips(s, Job.MEDIC);
            helper.assertTrue(cook > 1 && medic > 1 && Berths.pips(s, Job.LOADER) == 0, "Practised hands: " + cook + ", " + medic);
            Berths.forTestsJob(p.server, plot, moss, "cook");
            helper.assertTrue(Berths.mates(p.server, plot).get(1).job().isEmpty() && Berths.pips(s, Job.COOK) == cook, "One cook");
            Berths.forTestsJob(p.server, plot, moss, "medic");

            // A new day with nothing to eat: each works as the least would, and nothing worse. Then the cook brings food from the hold.
            Berths.forTestsFed(p.server, plot, false);
            helper.assertTrue(Berths.pips(s, Job.COOK) == 1 && Berths.pips(s, Job.MEDIC) == 1, "Hungry, but at work");
            Berths.forTestsSecond(p.server, plot); // nothing to eat yet
            dev.primordia.neoforge.skill.Skills.set(p.server, p.getUUID(), dev.primordia.core.skill.Skill.LEADING, 150);
            Berths.forTestsSecond(p.server, plot);
            helper.assertTrue(Berths.pips(s, Job.COOK) == Math.max(1, cook - 1), "Well led, hunger costs them one pip: " + Berths.pips(s, Job.COOK) + " of " + cook);
            dev.primordia.neoforge.skill.Skills.set(p.server, p.getUUID(), dev.primordia.core.skill.Skill.LEADING, 0);
            Berths.forTestsSecond(p.server, plot);
            s.bay().setItem(0, new ItemStack(Items.GOLDEN_APPLE, 5));
            s.bay().setItem(1, new ItemStack(Items.BREAD, 40));
            Berths.forTestsSecond(p.server, plot);
            var larder = Voyage.Data.get(p.server).rooms(plot).larder();
            int bread = larder.stream().filter(i -> i.is(Items.BREAD)).mapToInt(ItemStack::getCount).sum();
            helper.assertTrue(bread == 16 && s.bay().getItem(1).getCount() == 24 && s.bay().getItem(0).getCount() == 5, "The cook fills the Larder with plain food: " + bread);
            Berths.forTestsSecond(p.server, plot);
            bread = larder.stream().filter(i -> i.is(Items.BREAD)).mapToInt(ItemStack::getCount).sum() + s.bay().getItem(1).getCount();
            helper.assertTrue(bread == 38 && Berths.pips(s, Job.COOK) == cook, "Two meals are eaten, and they work as well as they can: " + bread);
            Berths.forTestsSecond(p.server, plot);
            helper.assertTrue(larder.stream().filter(i -> i.is(Items.BREAD)).mapToInt(ItemStack::getCount).sum() + s.bay().getItem(1).getCount() == 38, "One meal a day");

            p.setHealth(10);
            SickBays.forTestsForget(p);
            SickBays.forTestsTend(s, p);
            helper.assertTrue(p.getHealth() > 11, "The medic mends more than the Sick bay alone: " + p.getHealth());

            // One of its owner's that fainted is well in half the time while the Sick bay works, and not while the ship is crippled.
            UUID fern = stored(helper, p, "Fern");
            dev.primordia.neoforge.nest.Fainting.hurt(p.server, p.getUUID(), fern);
            Voyage.Data d = Voyage.Data.get(p.server);
            d.putShip(d.ship(p.getUUID()).orElseThrow().withCrippled(true));
            dev.primordia.neoforge.nest.Fainting.pass(p.server, dev.primordia.core.nest.Recovery.TICKS / 2);
            helper.assertTrue(dev.primordia.neoforge.nest.Fainting.recovers(p.server, p.getUUID(), fern), "Half a day is not enough by itself");
            d.putShip(d.ship(p.getUUID()).orElseThrow().withCrippled(false));
            dev.primordia.neoforge.nest.Fainting.pass(p.server, dev.primordia.core.nest.Recovery.TICKS / 4);
            helper.assertTrue(!dev.primordia.neoforge.nest.Fainting.recovers(p.server, p.getUUID(), fern), "The Sick bay does the other half in a quarter");

            // The engineer mends what is knocked out, until a player sits down there.
            Berths.forTestsJob(p.server, plot, moss, "engineer");
            helper.assertTrue(Berths.pips(s, Job.ENGINEER) > 1, "An engineer");
            s.knock(PowerSystem.ENGINES);
            helper.assertTrue(s.knocked(PowerSystem.ENGINES) > 0, "Knocked out");
            if (s.stationSeat() >= 0 && s.works(s.stationSeat())) {
                helper.assertTrue(p.startRiding(s, true), "Aboard");
                helper.assertTrue(s.takeSeat(p, s.stationSeat()), "In the engineer's seat");
                helper.assertTrue(Berths.pips(s, Job.ENGINEER) == 0, "A player at the engine station takes its place");
                p.stopRiding();
                helper.assertTrue(Berths.pips(s, Job.ENGINEER) > 1, "And it goes back to work after them");
            }

            // The loader stows what whoever may open the hold throws down by the landed ship, and nothing else.
            Berths.forTestsJob(p.server, plot, pip, "loader");
            s.setOnGround(true);
            Vec3 by = s.position().add(s.getBbWidth() / 2 + 1.5, 0.3, 0);
            for (int i = 0; i < 2; i++) {
                ItemEntity e = new ItemEntity(y.level, by.x, by.y, by.z, new ItemStack(i == 0 ? Items.COBBLESTONE : Items.DIRT, 20), 0, 0, 0);
                if (i == 0) e.setThrower(p);
                y.level.addFreshEntity(e);
                thrown.add(e);
            }
            Berths.forTestsSecond(p.server, plot);
            int stones = 0, dirt = 0;
            for (int i = 0; i < s.bay().getContainerSize(); i++) {
                if (s.bay().getItem(i).is(Items.COBBLESTONE)) stones += s.bay().getItem(i).getCount();
                if (s.bay().getItem(i).is(Items.DIRT)) dirt += s.bay().getItem(i).getCount();
            }
            helper.assertTrue(stones == 20 && dirt == 0 && thrown.get(0).isRemoved() && thrown.get(1).isAlive(), "What was thrown is in the hold: " + stones + ", " + dirt);
            Interiors.leave(p, true);
            s.bay().clearContent();
            s.discard();
        } finally {
            thrown.forEach(ItemEntity::discard);
            y.cleanUp();
        }
        helper.succeed();
    }

    /** They walk to their stations over the deck, round what a player has put there, and run to them when the ship is hit. */
    @GameTest(template = "floor", batch = "shipmates_walk", timeoutTicks = 200, skyAccess = true)
    public static void shipmatesWalkToTheirStations(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        y.ship.discard();
        ShipEntity s = ShipTools.forTestsShip(p, y.level, y.pad.above(), home().withName("Tern"));
        s.setNoGravity(true);
        helper.assertTrue(Interiors.enter(p, s), "In");
        int plot = plot(p);
        UUID pip = stored(helper, p, "Pip");
        helper.assertTrue(Berths.forTestsAdd(p, pip).isEmpty(), "Aboard");
        Berths.forTestsJob(p.server, plot, pip, "cook");
        CreatureEntity b = AboardBodies.forTestsIn(plot).iterator().next();
        ServerLevel in = (ServerLevel) p.level();
        try {
            s.forTestsHit(); // everyone to their stations, whatever the hour
            walk(helper, p, b, plot, Rooms.Piece.STOVE);
            BlockPos stove = AboardBodies.forTestsPiece(b).orElseThrow();
            helper.assertTrue(b.position().distanceTo(Vec3.atBottomCenterOf(stove)) < 4, "The cook stands by the stove");
            Berths.forTestsJob(p.server, plot, pip, "lookout");
            Vec3 was = b.position();
            walk(helper, p, b, plot, Rooms.Piece.DASH);
            helper.assertTrue(b.position().distanceTo(was) > 3, "As lookout it walks to the cockpit: " + b.aboard().forTestsSays());

            // A player's block where it stands, and one in its way: it goes round them, and never through.
            BlockPos on = b.blockPosition();
            in.setBlockAndUpdate(on, Blocks.STONE.defaultBlockState());
            Berths.forTestsSecond(p.server, plot);
            for (int i = 0; i < 60; i++) b.tick();
            helper.assertTrue(!b.blockPosition().equals(on), "It makes way for a block: " + b.aboard().forTestsSays());
            in.setBlockAndUpdate(on, Blocks.AIR.defaultBlockState());

            Interiors.leave(p, true);
            Berths.forTestsSecond(p.server, plot);
            helper.assertTrue(b.isRemoved(), "Gone when nobody is inside");
            s.discard();
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /** Runs a likeness until it stands at a piece; on the way it takes small steps and is never in a wall. */
    private static void walk(GameTestHelper helper, ServerPlayer p, CreatureEntity b, int plot, Rooms.Piece to) {
        Berths.forTestsSecond(p.server, plot);
        for (int i = 0; i < 400; i++) {
            if (AboardBodies.forTestsPiece(b).filter(at -> Interiors.pieceAt(p.server, at) == to).isPresent()) return;
            Vec3 was = b.position();
            b.tick(); // nothing ticks round a player who is only made up
            helper.assertTrue(b.position().distanceTo(was) < 0.5 && Interiors.forTestsInRoom(p.server, b.position()), "A step in a room, at " + b.position() + ": " + b.aboard().forTestsSays());
        }
        throw new net.minecraft.gametest.framework.GameTestAssertException("Never got to a " + to + ": " + b.aboard().forTestsSays());
    }

    /** With a pilot and nobody at the guns, the gunner has the turrets fire back at who is after the ship, never at who isn't. */
    @GameTest(template = "floor", batch = "shipmates_guns", timeoutTicks = 200, skyAccess = true)
    public static void theGunnerFiresBack(GameTestHelper helper) {
        ShipLayout armed = with(ShipToolsGameTests.withTurret(ShipToolsGameTests.dart(ShipPart.PULSE_CANNON)), "quarters", Rooms.Piece.NEST);
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, armed);
        Voyage.forTestsSetPad(r.level, r.town.id(), helper.absolutePos(new BlockPos(80, 1, 0)));
        try {
            r.p.stopRiding();
            helper.assertTrue(Interiors.enter(r.p, r.ship), "In");
            UUID pip = stored(helper, r.p, "Pip");
            helper.assertTrue(Berths.forTestsAdd(r.p, pip).isEmpty(), "Aboard");
            Berths.forTestsJob(r.p.server, plot(r.p), pip, "gunner");
            Interiors.leave(r.p, true);
            helper.assertTrue(r.p.startRiding(r.ship, true) && r.ship.getControllingPassenger() == r.p, "At the helm");
            r.ship.positionRider(r.p);
            Mob husk = r.spawn(EntityType.HUSK, 3, 8, 16);
            husk.setNoGravity(true);
            helper.assertTrue(!Turrets.forTestsVolley(r.ship) && husk.getHealth() == husk.getMaxHealth(), "It never starts a fight");
            husk.setTarget(r.p);
            helper.assertTrue(husk.getTarget() == r.p, "The husk is after the pilot, not " + husk.getTarget());
            helper.assertTrue(Turrets.forTestsVolley(r.ship), "It fires back at one that is after the pilot: helm " + r.ship.getControllingPassenger() + ", energy " + ShipTools.energy(r.ship)
                    + ", gunner " + Berths.pips(r.ship, Job.GUNNER) + ", husk " + husk + " hit " + husk.invulnerableTime);
            helper.assertTrue(husk.getHealth() < husk.getMaxHealth(), "And hits it");
            Berths.forTestsJob(r.p.server, plot(r.p), pip, "");
            husk.invulnerableTime = 0;
            Turrets.forTestsForget(r.ship);
            helper.assertTrue(!Turrets.forTestsVolley(r.ship), "Off duty, it doesn't");
        } finally {
            r.cleanUp();
        }
        helper.succeed();
    }

    /** A meal at the stove comes out of the hold, whole or not at all, and the last one eaten is the one that counts. */
    @GameTest(template = "floor", batch = "ship_meals", timeoutTicks = 200) // alone: a yard takes away the chests round it, other tests' too
    public static void aMealIsCookedFromTheHold(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        y.ship.discard();
        ShipEntity s = ShipTools.forTestsShip(p, y.level, y.pad.above(), home().withName("Kettle"));
        s.setNoGravity(true);
        try {
            helper.assertTrue(Interiors.enter(p, s), "In");
            BlockPos stove = BlockPos.betweenClosedStream(Interiors.forTestsBounds(plot(p))).filter(b -> p.level().getBlockState(b).is(Interiors.STOVE.get())).findFirst().orElseThrow().immutable();
            p.teleportTo(stove.getX() + 0.5, stove.getY() + 1, stove.getZ() + 0.5);
            var bay = s.bay();
            bay.setItem(0, new ItemStack(Items.COOKED_BEEF, 1));
            bay.setItem(1, new ItemStack(Items.POTATO, 5));
            Galleys.forTestsCook(p, Meal.STEW);
            helper.assertTrue(Galleys.eaten(p).isEmpty() && bay.getItem(0).getCount() == 1 && bay.getItem(1).getCount() == 5, "With too little meat nothing is spent");
            var larder = BlockPos.betweenClosedStream(Interiors.forTestsBounds(plot(p))).filter(b -> p.level().getBlockState(b).is(Interiors.LARDER.get()))
                    .map(b -> (Interiors.PanelBlockEntity) p.level().getBlockEntity(b)).findFirst().orElseThrow();
            helper.assertTrue(!larder.laid(), "And nothing stands on the Larder");
            bay.setItem(2, new ItemStack(Items.COOKED_CHICKEN, 3));
            Galleys.forTestsCook(p, Meal.STEW);
            helper.assertTrue(Galleys.eaten(p).equals(List.of(Meal.STEW)) && bay.getItem(0).isEmpty() && bay.getItem(2).getCount() == 2 && bay.getItem(1).getCount() == 3, "Two kinds of meat make a stew");
            helper.assertTrue(larder.laid() && larder.stove().equals(java.util.Optional.of(stove)), "A pot, a plate and a mug are left on the Larder and the stove");
            var seen = new Interiors.PanelBlockEntity(larder.getBlockPos(), larder.getBlockState());
            seen.setLevel(p.level());
            seen.loadWithComponents(larder.getUpdateTag(p.registryAccess()), p.registryAccess());
            helper.assertTrue(seen.laid(), "Players' games are told");
            Galleys.forTestsCook(p, Meal.STEW);
            helper.assertTrue(bay.getItem(2).getCount() == 2, "The same meal isn't eaten twice");
            bay.setItem(3, new ItemStack(Items.HONEY_BOTTLE, 1));
            bay.setItem(4, new ItemStack(Items.SWEET_BERRIES, 2));
            Galleys.forTestsCook(p, Meal.TEA);
            helper.assertTrue(Galleys.eaten(p).equals(List.of(Meal.TEA)) && bay.getItem(3).is(Items.GLASS_BOTTLE) && bay.getItem(4).isEmpty(), "The tea takes the stew's place, and its bottle is back in the hold");
            Galleys.forTestsSecond(p);
            helper.assertTrue(!Galleys.eaten(p).isEmpty(), "Aboard it waits for the landing");
            // The Galley's add-ons, wherever they stand aboard.
            ServerLevel rooms = p.serverLevel();
            List<BlockPos> free = Interiors.forTestsFree(p.server, plot(p)).stream().filter(b -> rooms.getBlockState(b).isAir()).toList();
            int i = 0;
            for (var a : dev.primordia.core.voyage.ship.AddOn.values()) rooms.setBlockAndUpdate(free.get(i++), dev.primordia.neoforge.voyage.AddOns.BLOCKS.get(a).get().defaultBlockState());
            bay.setItem(5, new ItemStack(Items.COOKED_BEEF, 1));
            int potatoes = bay.getItem(1).getCount(), meat = bay.getItem(2).getCount();
            Galleys.forTestsCook(p, Meal.STEW);
            helper.assertTrue(Galleys.eaten(p).equals(List.of(Meal.STEW, Meal.TEA)), "With a spice rack both count: " + Galleys.eaten(p));
            helper.assertTrue(bay.getItem(1).getCount() == potatoes - 1 && bay.getItem(2).getCount() + bay.getItem(5).getCount() == meat, "With a stock pot it takes half");
            helper.assertTrue(p.getData(Primordia.EATEN).again(), "With a cold box it lasts for two landings");
            for (int landing = 1; landing <= 2; landing++) {
                var on = p.getData(Primordia.EATEN);
                p.setData(Primordia.EATEN, new Galleys.Eaten(on.meal(), true, on.second(), on.again())); // out on a world
                Galleys.forTestsSecond(p);
                helper.assertTrue(Galleys.eaten(p).size() == (landing == 1 ? 2 : 0), "After landing " + landing + ": " + Galleys.eaten(p));
            }
            for (Meal m : Meal.values()) for (Meal.Need n : m.needs)
                helper.assertTrue(y.level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ITEM)
                        .getTag(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "meal/" + n.id())))
                        .filter(t -> t.size() > 0).isPresent(), "Something counts as " + n.id());
        } finally {
            s.discard();
            y.cleanUp();
        }
        helper.succeed();
    }

    /** Each kind of furniture counts once, and sleeping or eating among enough of them leaves one rested. */
    @GameTest(template = "floor", batch = "ship_comfort", timeoutTicks = 200) // alone: a yard takes away the chests round it, other tests' too
    public static void aFurnishedShipLeavesYouRested(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        y.ship.discard();
        ShipEntity s = ShipTools.forTestsShip(p, y.level, y.pad.above(), home().withName("Hearth"));
        s.setNoGravity(true);
        try {
            helper.assertTrue(Interiors.enter(p, s), "In");
            ServerLevel in = (ServerLevel) p.level();
            helper.assertTrue(Rested.forTestsKinds(p).isEmpty(), "What a ship comes with isn't furniture: " + Rested.forTestsKinds(p));
            List<BlockPos> free = Interiors.forTestsFree(p.server, plot(p)).stream().filter(b -> in.getBlockState(b).isAir()).limit(8).toList();
            var put = List.of(Blocks.LANTERN, Blocks.TORCH, Blocks.OAK_STAIRS, Blocks.BOOKSHELF, Blocks.CHEST, Blocks.JUKEBOX, Blocks.CRAFTING_TABLE);
            for (int i = 0; i < 3; i++) in.setBlock(free.get(i), put.get(i).defaultBlockState(), 2);
            helper.assertTrue(Rested.forTestsKinds(p).size() == 2, "Two lamps are one kind: " + Rested.forTestsKinds(p));
            Rested.forTestsRest(p);
            helper.assertTrue(Rested.level(p) == 0, "Two kinds are too few");
            for (int i = 3; i < put.size(); i++) in.setBlock(free.get(i), put.get(i).defaultBlockState(), 2);
            Rested.forTestsRest(p);
            helper.assertTrue(Rested.forTestsKinds(p).size() == 6 && Rested.level(p) == 2, "Six kinds, the second level: " + Rested.forTestsKinds(p) + " " + Rested.level(p));
            p.setHealth(5);
            p.heal(2);
            helper.assertTrue(Math.abs(p.getHealth() - 7.4f) < 0.01, "It heals more: " + p.getHealth());
            var food = p.getFoodData();
            food.setExhaustion(1);
            Rested.forTestsHunger(p);
            food.setExhaustion(2);
            Rested.forTestsHunger(p);
            helper.assertTrue(Math.abs(food.getExhaustionLevel() - 1.8f) < 0.01, "And tires less: " + food.getExhaustionLevel());
            Rested.forTestsHunger(p);
            helper.assertTrue(Math.abs(food.getExhaustionLevel() - 1.8f) < 0.01, "but nothing is given back for standing still");
        } finally {
            p.removeAllEffects();
            s.discard();
            y.cleanUp();
        }
        helper.succeed();
    }
}
