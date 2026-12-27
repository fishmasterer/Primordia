package dev.primordia.neoforge.test;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.crew.CrewShares;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.TownSquad;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.field.FieldForce;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.GuardPosts;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A town's squads in the world ({@link Garrisons}): who serves, what they cost, and what a fight does to them. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class GarrisonGameTests {
    private GarrisonGameTests() {}

    /** A town with this many citizens, guards first, none of them loaded unless a test spawns them. */
    private record Place(ServerPlayer p, Tribe tribe, Town town, List<UUID> citizens) {
        Garrisons.Garrison garrison() {
            return Garrisons.of(p.server, town.id());
        }

        TownSquad squad(int i) {
            return garrison().squads().get(i);
        }

        void barracks(int column) {
            TownSavedData.get(p.server).addBuilding(town.id(), new TownBuilding.Placed(TownBuilding.BARRACKS,
                    new CityPlan.Plot(CityPlan.Quarter.SOUTH_WEST, column, 0), UUID.randomUUID(), true));
        }

        void fund(int n) {
            Money.forget(p.server, p.getUUID(), town.id());
            if (n > 0) Money.earnFund(p.server, town.id(), n, dev.primordia.core.money.MoneyRules.WAGES);
        }

        String role(UUID id) {
            return TribeSavedData.get(p.server).get(town.id()).orElseThrow().members().stream().filter(m -> m.id().equals(id)).map(TribeMember::role).findFirst().orElse("gone");
        }
    }

    private static Place place(GameTestHelper helper, String name, int guards, int others) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), name).orElseThrow();
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < guards + others; i++) ids.add(UUID.randomUUID());
        Place at = new Place(p, tribe, town, ids);
        enlist(at, ids, guards);
        Garrisons.forget(p.server, town.id()); // as in a world from before there were squads
        return at;
    }

    private static void enlist(Place at, List<UUID> ids, int guards) {
        Tribe now = TribeSavedData.get(at.p.server).get(at.town.id()).orElseThrow();
        List<TribeMember> members = new ArrayList<>(now.members());
        for (UUID id : ids) members.add(new TribeMember(id, TribeMember.Kind.KIN, members.size() - now.members().size() < guards ? Roles.GUARD : Roles.IDLE, members.size() + 1));
        var people = new dev.primordia.core.tribe.ChiefCopy(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(at.p.getUUID()), now.copy().diet(), now.copy().abilityTags(), now.copy().style());
        TribeSavedData.get(at.p.server).put(new Tribe(now.id(), now.chief(), now.name(), now.totem(), people, now.food(), members, now.dens(), now.larders(),
                now.claimRadius(), now.freeHatched(), now.nextFreeHatch(), now.starvingDays(), now.foundedDay(), now.joinCounter()));
    }

    /** In a world from before there were squads, a town's guards become squads of Guards, and whoever finds no Barracks waits for one. */
    @GameTest(template = "floor", batch = "garrison_old", timeoutTicks = 100)
    public static void oldGuardsBecomeSquads(GameTestHelper helper) {
        Place at = place(helper, "Oldwall", 12, 40);
        at.barracks(1);
        GuardPosts.forTestsMan(helper.getLevel(), at.town);
        helper.assertTrue(at.garrison().squads().size() == 1 && at.squad(0).squad().rank() == Squad.Rank.GUARD && at.squad(0).members().size() == 8, "Eight guards fill the Barracks as Guards");
        helper.assertTrue(at.garrison().veteran().size() == 4 && at.role(at.citizens.get(11)).equals(Roles.GUARD), "Four go on guarding without a squad");

        at.barracks(2);
        GuardPosts.forTestsMan(helper.getLevel(), at.town);
        helper.assertTrue(at.garrison().squads().size() == 2 && at.squad(1).members().size() == 4 && at.squad(1).squad().rank() == Squad.Rank.GUARD && at.garrison().veteran().isEmpty(),
                "The next Barracks takes them in as Guards: " + at.garrison());

        helper.assertTrue(Garrisons.read(Garrisons.write(at.town.id(), at.garrison())).equals(at.garrison()), "All of it is read as it was written");
        var torn = Garrisons.write(at.town.id(), at.garrison());
        var first = torn.getList("Squads", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
        first.putString("Home", "?");
        first.remove("Species");
        helper.assertTrue(Garrisons.read(torn).squads().get(0).squad().home().equals(at.squad(0).squad().home()) && Garrisons.read(torn).squads().get(0).members().equals(at.squad(0).members())
                && Garrisons.read(torn).squads().get(0).squad().rank() == at.squad(0).squad().rank(), "One with its home torn out is of its town again, and loses nobody");
        first.remove("Id");
        helper.assertTrue(Garrisons.read(torn).squads().size() == at.garrison().squads().size() && Garrisons.read(torn).equals(Garrisons.read(torn)), "and one without a name gets one, always the same");
        SaveCorpusWriter.snapshot(at.p.server);
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }

    /** A new Barracks starts with Levies. One citizen joins a day, up to a quarter of the town, and they drill until they can be Guards. */
    @GameTest(template = "floor", batch = "garrison_new", timeoutTicks = 100)
    public static void aBarracksFillsAndDrills(GameTestHelper helper) {
        Place at = place(helper, "Newwall", 0, 12);
        Garrisons.forTestsLand(at.town.id(), ""); // the floor is plains: this is about the common troops
        GuardPosts.forTestsMan(helper.getLevel(), at.town); // seen before it has a Barracks
        at.barracks(1);
        at.fund(10_000);
        int most = dev.primordia.core.civ.war.SquadRules.most(TribeSavedData.get(at.p.server).get(at.town.id()).orElseThrow().population());
        Garrisons.dawn(at.p.server, at.town);
        helper.assertTrue(at.squad(0).squad().rank() == Squad.Rank.LEVY && at.squad(0).members().size() == 1, "One Levy on the first day");
        for (int i = 0; i < 2; i++) Garrisons.dawn(at.p.server, at.town);
        helper.assertTrue(at.squad(0).squad().xp() == 300 && Garrisons.ready(at.p.server, at.town.id()) == 0, "One drilled for a day and then two: " + at.squad(0).squad().xp());
        for (int i = 0; i < 40 && Garrisons.ready(at.p.server, at.town.id()) == 0; i++) Garrisons.dawn(at.p.server, at.town);
        helper.assertTrue(at.squad(0).squad().rank() == Squad.Rank.LEVY && at.squad(0).squad().xp() >= 2400 && Garrisons.ready(at.p.server, at.town.id()) == 1, "In the end they are ready, and it is the player who upgrades them");
        for (int i = 0; i < 4; i++) Garrisons.dawn(at.p.server, at.town);
        helper.assertTrue(at.squad(0).members().size() == most, "A quarter of the town serves, no more: " + at.squad(0).members().size() + " of " + most);

        String id = at.squad(0).id().toString();
        Troop first = at.squad(0).squad().troop().orElseThrow(), next = first.next().get(0);
        String upgrade = "upgrade|" + id + "|" + next.id();
        helper.assertTrue(first.first(), "Its members' body made it " + first.id());
        helper.assertFalse(Garrisons.act(TestPlayers.mock(helper), at.town.id(), upgrade), "A stranger gives no orders here");
        helper.assertFalse(Garrisons.act(at.p, at.town.id(), "upgrade|" + id + "|knights") || Garrisons.act(at.p, at.town.id(), "nonsense"), "Nonsense is refused");
        helper.assertFalse(Garrisons.act(at.p, at.town.id(), upgrade), "No part of the next tier has been found");
        java.util.function.Supplier<dev.primordia.neoforge.network.TownArmyPayload> view = () -> Garrisons.view(at.p, TribeSavedData.get(at.p.server).get(at.town.id()).orElseThrow());
        helper.assertTrue(view.get().squads().size() == 1 && view.get().squads().get(0).troop().equals(first.id()) && view.get().serving() == most && view.get().most() == most
                && view.get().squads().get(0).next().get(0).stops().equals(java.util.List.of("part")), "The Army page shows it all");
        String part = dev.primordia.neoforge.data.PartDataLoader.INSTANCE.all().values().stream().filter(d -> dev.primordia.core.civ.war.TroopTypes.found(next, List.of(d.id()), dev.primordia.neoforge.data.PartDataLoader.INSTANCE))
                .findFirst().orElseThrow().id();
        for (int i = 0; i < 2; i++) dev.primordia.neoforge.progress.Progression.unlockPart(at.p, part); // the second find is what refines it
        at.fund(1);
        helper.assertFalse(Garrisons.act(at.p, at.town.id(), upgrade), "It costs more than that");
        at.fund(10_000);
        int price = view.get().squads().get(0).next().get(0).price();
        helper.assertTrue(Garrisons.act(at.p, at.town.id(), upgrade) && at.squad(0).squad().troop().orElseThrow() == next && at.squad(0).squad().rank() == Squad.Rank.GUARD, "Now they are " + next.id());
        helper.assertTrue(price > 0 && Money.fund(at.p.server, at.town.id()) == 10_000 - price, "for " + price);
        helper.assertFalse(Garrisons.act(at.p, at.town.id(), upgrade), "Once");
        helper.assertTrue(Garrisons.act(at.p, at.town.id(), "remove|" + id + "|") && at.squad(0).members().size() == most - 1 && !at.squad(0).auto(), "One goes home, and the squad is the player's to fill");
        helper.assertTrue(Garrisons.act(at.p, at.town.id(), "fill|" + id + "|") && at.squad(0).members().size() == most, "which they do");
        helper.assertTrue(Garrisons.act(at.p, at.town.id(), "auto||1") && at.squad(0).auto(), "Every squad fills by itself again with one press");
        helper.assertTrue(Garrisons.act(at.p, at.town.id(), "remove|" + id + "|") && Garrisons.act(at.p, at.town.id(), "fill||") && at.squad(0).members().size() == most, "and one press fills them all");
        var sent = view.get();
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.network.TownArmyPayload.STREAM_CODEC.encode(buf, sent);
        var got = dev.primordia.neoforge.network.TownArmyPayload.STREAM_CODEC.decode(buf);
        helper.assertTrue(got.squads().equals(sent.squads()) && got.able().equals(sent.able()) && got.colour() == sent.colour() && got.bodies().size() == sent.bodies().size() && !buf.isReadable(), "The page arrives as it was sent");
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }

    /** Squads are paid from the town fund at dawn. Three days without, and they stand down until someone raises them again. */
    @GameTest(template = "floor", batch = "garrison_pay", timeoutTicks = 100)
    public static void unpaidSquadsStandDown(GameTestHelper helper) {
        Place at = place(helper, "Paywall", 8, 40);
        at.barracks(1);
        GuardPosts.forTestsMan(helper.getLevel(), at.town);
        int wage = dev.primordia.core.civ.CivTuning.money(60);
        at.fund(wage + 1);
        Garrisons.dawn(at.p.server, at.town);
        helper.assertTrue(Money.fund(at.p.server, at.town.id()) == 1, "Eight Guards cost 60: " + Money.fund(at.p.server, at.town.id()) + " left");
        Garrisons.dawn(at.p.server, at.town);
        helper.assertTrue(Money.fund(at.p.server, at.town.id()) == 1 && Garrisons.unpaid(at.p.server, at.town.id()) == 1, "Nothing is taken when it isn't enough, and the Hall says so");
        Garrisons.dawn(at.p.server, at.town);
        helper.assertTrue(at.garrison().squads().size() == 1, "Two days without pay");
        Garrisons.dawn(at.p.server, at.town);
        helper.assertTrue(at.garrison().squads().isEmpty() && at.garrison().empty().size() == 1, "On the third they stand down");
        helper.assertTrue(at.citizens.stream().noneMatch(c -> at.role(c).equals("gone")), "Nobody is lost");
        Garrisons.dawn(at.p.server, at.town);
        helper.assertTrue(at.garrison().squads().isEmpty(), "The Barracks stays empty");
        helper.assertTrue(Garrisons.act(at.p, at.town.id(), "raise||" + at.garrison().empty().iterator().next()) && at.squad(0).squad().rank() == Squad.Rank.LEVY, "until a new squad is raised, as Levies");
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }

    /** The beaten are out for two days. After a lost fight a quarter of them are gone, and squads learn from every blow they struck, won or lost. */
    @GameTest(template = "floor", batch = "garrison_fight", timeoutTicks = 100)
    public static void fightsHurtAndTeachSquads(GameTestHelper helper) {
        Place at = place(helper, "Fightwall", 8, 40);
        at.barracks(1);
        GuardPosts.forTestsMan(helper.getLevel(), at.town);
        List<UUID> members = List.copyOf(at.squad(0).members().keySet());
        long day = TownSavedData.get(at.p.server).onlineDays(at.town.id());
        double before = Garrisons.defence(at.p.server, at.town).strength();

        for (int i = 0; i < 4; i++) Garrisons.forTestsFell(at.town.id(), members.get(i));
        Garrisons.forTestsStruck(at.p.server, at.town.id(), members.get(5), 1);
        Garrisons.forTestsFought(at.p.server, at.town, true);
        helper.assertTrue(at.squad(0).members().size() == 8 && at.squad(0).squad().fit(day) == 4 && at.squad(0).squad().fit(day + 2) == 8, "A fight won hurts four for two days");
        helper.assertTrue(at.squad(0).squad().xp() == 135 && Garrisons.hurt(at.p.server, at.town.id(), members.get(0)) && !Garrisons.hurt(at.p.server, at.town.id(), members.get(5)), "and it learnt from the one it felled");
        helper.assertTrue(Garrisons.defence(at.p.server, at.town).strength() < before, "The town is weaker meanwhile");

        for (int i = 4; i < 8; i++) Garrisons.forTestsFell(at.town.id(), members.get(i));
        Garrisons.forTestsStruck(at.p.server, at.town.id(), members.get(5), 1);
        Garrisons.forTestsFought(at.p.server, at.town, false);
        helper.assertTrue(at.squad(0).members().size() == 7 && members.stream().filter(m -> at.role(m).equals("gone")).count() == 1, "A fight lost costs one of four");
        helper.assertTrue(at.squad(0).squad().xp() == 270, "and teaches as much");
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }

    /** A squad's rank is in its body, its leader is a befriended creature, and citizens arm only while the alarm lasts. */
    @GameTest(template = "floor", batch = "garrison_alarm", timeoutTicks = 100)
    public static void rankKindAndMilitia(GameTestHelper helper) {
        Place at = place(helper, "Bellwall", 0, 0);
        List<CreatureEntity> bodies = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1 + i % 5, 1, 1 + i / 5));
            c.setGenome(Presets.ALL.get("starter").apply(at.p.getUUID()));
            c.setNoAi(true);
            bodies.add(c);
        }
        List<UUID> ids = bodies.stream().map(CreatureEntity::getUUID).toList();
        enlist(at, ids, 2);
        // As many again who are far away, so that a tenth of the town is someone.
        List<UUID> far = new ArrayList<>();
        for (int i = 0; i < 28; i++) far.add(UUID.randomUUID());
        enlist(at, far, 0);
        at.barracks(1);
        var server = at.p.server;
        GuardPosts.forTestsMan(helper.getLevel(), at.town);
        TownSquad s = at.squad(0);
        helper.assertTrue(s.members().keySet().equals(java.util.Set.copyOf(ids.subList(0, 2))), "The two guards serve");
        CreatureEntity guard = bodies.get(0);
        double plain = guard.getAttributeValue(Attributes.MAX_HEALTH);

        Troop best = Troop.all().stream().filter(t -> t.tier() == 4).max(java.util.Comparator.comparingDouble(Troop::health)).orElseThrow();
        Garrisons.forTestsPut(server, at.town.id(), new Garrisons.Garrison(List.of(s.with(s.squad().withTroop(best))), java.util.Set.of(), java.util.Set.of(), java.util.Set.of()));
        GuardPosts.forTestsMan(helper.getLevel(), at.town);
        double grown = guard.getAttributeValue(Attributes.MAX_HEALTH);
        helper.assertTrue(grown > plain, best.id() + " are tougher: " + plain + " to " + grown);
        var marks = bodies.stream().map(c -> dev.primordia.core.anim.SquadMarks.troop(c.squadMarks())).toList();
        helper.assertTrue(marks.get(0).orElse(null) == best && marks.get(1).orElse(null) == best && bodies.get(0).squadMarks() != bodies.get(1).squadMarks() && marks.get(5).isEmpty(),
                "One of the squad carries its banner, and citizens wear no cloth");

        helper.assertFalse(dev.primordia.neoforge.tribe.TribeRoles.setLeader(at.p, at.town.id(), CrewShares.squad(s.id()), ids.get(5)), "A family member can't lead a squad");

        GuardPosts.soundAlarm(server, at.town.id());
        GuardPosts.forTestsMan(helper.getLevel(), at.town);
        List<CreatureEntity> armed = bodies.stream().filter(c -> Garrisons.militia(at.town.id(), c.getUUID())).toList();
        helper.assertTrue(!armed.isEmpty() && armed.stream().allMatch(c -> c.work.job() == dev.primordia.core.work.Job.GUARD && GuardPosts.kitOf(c).isPresent()), "Citizens take up arms at the bell: " + armed.size());
        guard.setGroupOwner(new dev.primordia.core.ownership.Owner(dev.primordia.core.ownership.Owner.Kind.SETTLEMENT, at.town.id()));
        CreatureEntity foe = helper.spawn(Primordia.CREATURE.get(), new BlockPos(6, 1, 6));
        foe.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
        foe.setNoAi(true);
        foe.hurt(helper.getLevel().damageSources().mobAttack(guard), 12);
        bodies.get(6).hurt(helper.getLevel().damageSources().mobAttack(guard), 12);
        foe.discard();
        helper.assertTrue(at.squad(0).squad().xp() == 0, "What a fight teaches is counted when it is over");
        GuardPosts.forTestsQuiet(at.town.id());
        GuardPosts.forTestsMan(helper.getLevel(), at.town);
        int xp = at.squad(0).squad().xp();
        helper.assertTrue(xp > 0 && xp < 24, "One blow in a skirmish teaches the squad a little: " + xp);
        helper.assertTrue(armed.stream().noneMatch(c -> Garrisons.militia(at.town.id(), c.getUUID()) || c.work.job() == dev.primordia.core.work.Job.GUARD || GuardPosts.kitOf(c).isPresent()), "and lay them down after it");
        bodies.forEach(net.minecraft.world.entity.Entity::discard);
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }

    /** A squad that marches fights on a battlefield as itself: who falls there has fallen, they learn, and beaten they go home. */
    @GameTest(template = "floor", batch = "garrison_battle", timeoutTicks = 60000)
    public static void aMarchingSquadFights(GameTestHelper helper) {
        Place at = place(helper, "Fieldwall", 0, 0);
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1 + i % 5, 1, 1 + i / 5));
            c.setGenome(Presets.ALL.get("starter").apply(at.p.getUUID()));
            c.setNoAi(true);
            c.setGroupOwner(dev.primordia.core.ownership.Owner.settlement(at.town.id()));
            ids.add(c.getUUID());
        }
        enlist(at, ids, 6);
        at.barracks(1);
        var server = at.p.server;
        GuardPosts.forTestsMan(helper.getLevel(), at.town);
        UUID squad = at.squad(0).id();
        var hall = at.town.hall();
        at.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        at.p.moveTo(hall.x() + 3, hall.y(), hall.z() + 3);
        at.p.setOnGround(true);
        helper.assertTrue(Garrisons.act(at.p, at.town.id(), "march|" + squad + "|"), "They set out");
        Party army = Armies.of(at.p).orElseThrow();
        Armies.fought(server, army, Armies.Outcome.DRAWN);
        helper.assertTrue(Armies.of(at.p).orElseThrow().state() == army.state(), "Nobody goes home after a draw");
        var body = Presets.ALL.get("starter").apply(UUID.randomUUID());
        FieldForce own = FieldForce.of(at.p, body, 0x3F6FD8).orElseThrow();
        helper.assertTrue(own.count() == 6, "All six come: " + own.count());
        // Few enough that they stay and fight, and far better: they are beaten.
        helper.assertTrue(Fields.fight(at.p, dev.primordia.core.field.FieldLand.SNOW, own,
                FieldForce.sample(body, 0xC83A32, dev.primordia.core.battle.Plan.Nature.city(3, 0.8), 7, 4)) == Fields.Answer.COMING, "They may go");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(at.p.level() instanceof FieldLevel, "Brought there")).thenExecuteAfter(20, () -> {
            int made = 0;
            for (var e : ((FieldLevel) at.p.level()).getAllEntities()) if (e instanceof CreatureEntity c && Armies.madeHere(c)) made++;
            helper.assertTrue(made == 6, "The six themselves stand on the field: " + made);
            Fields.soundHorn(at.p);
        }).thenWaitUntil(() -> helper.assertTrue(at.p.level() == helper.getLevel(), "It ends")).thenExecute(() -> {
            long hurt = ids.stream().filter(id -> Garrisons.hurt(server, at.town.id(), id)).count(), gone = ids.stream().filter(id -> at.role(id).equals("gone")).count();
            helper.assertTrue(hurt + gone > 0, "Some fell: " + hurt + " hurt, " + gone + " gone, learnt " + at.squad(0).squad().xp());
            helper.assertTrue(at.squad(0).squad().xp() > 0, "They learnt from it");
            helper.assertTrue(Armies.all(server).stream().noneMatch(x -> x.id().equals(army.id()) && x.state() != Party.State.HOME), "Beaten, they go home: " + Armies.all(server).stream().filter(x -> x.id().equals(army.id())).map(x -> x.state().name()).toList()
                    + ", " + hurt + " hurt, " + gone + " gone, learnt " + at.squad(0).squad().xp());
        }).thenSucceed();
    }

    /** An army of six or more of a town at its Hall, its leader beside it, and a rival city's army {@code far} off on its way to that town. */
    private static UUID meet(GameTestHelper helper, Place at, int own, int citizens, int far) {
        var server = at.p.server;
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < own; i++) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1 + i % 5, 1, 1 + i / 5));
            c.setGenome(Presets.ALL.get("starter").apply(at.p.getUUID()));
            c.setNoAi(true);
            c.setGroupOwner(dev.primordia.core.ownership.Owner.settlement(at.town.id()));
            ids.add(c.getUUID());
        }
        enlist(at, ids, own);
        at.barracks(1);
        if (own > 8) at.barracks(2);
        GuardPosts.forTestsMan(helper.getLevel(), at.town);
        var hall = at.town.hall();
        at.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        at.p.moveTo(hall.x() + 3, hall.y(), hall.z() + 3);
        at.p.setOnGround(true);
        for (TownSquad s : at.garrison().squads()) helper.assertTrue(Garrisons.act(at.p, at.town.id(), "march|" + s.id() + "|"), "They set out");
        UUID species = UUID.randomUUID();
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).player(UUID.randomUUID(), species, Presets.ALL.get("starter").apply(species), Presets.ALL.get("starter").apply(species), "Foes", "civilization");
        var city = new dev.primordia.core.civ.rival.RivalCity(UUID.randomUUID(), "Foeholm", species, 0xC83A32, dev.primordia.core.civ.rival.RivalTrait.BUILDER, helper.getLevel().dimension().location().toString(),
                hall.x() + 4000, hall.y(), hall.z(), 1, 1, citizens, List.of(TownBuilding.HOUSE), dev.primordia.core.sim.Stockpile.EMPTY, 0, 0, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        dev.primordia.neoforge.civ.rival.RivalCityData.get(server).put(city);
        // They meet out in the open: a test's own ground has walls and a lid.
        var level = helper.getLevel();
        openGround(level, hall, true);
        double y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, hall.x(), hall.z() + 40);
        at.p.moveTo(hall.x() + 0.5, y, hall.z() + 40.5);
        return dev.primordia.neoforge.civ.war.RivalArmies.forTestsSend(server, city.id(), at.town.id(), at.p.getX() + far, at.p.getZ());
    }

    private static void openGround(net.minecraft.server.level.ServerLevel level, dev.primordia.core.civ.Town.Hall hall, boolean loaded) {
        for (int x = -2; x <= 3; x++) for (int z = -1; z <= 5; z++) level.setChunkForced((hall.x() >> 4) + x, (hall.z() >> 4) + z, loaded);
    }

    /** Neither army nor city is left for the tests after this one. */
    private static void unmeet(GameTestHelper helper, Place at) {
        openGround(helper.getLevel(), at.town.hall(), false);
        var rivals = dev.primordia.neoforge.civ.rival.RivalCityData.get(at.p.server);
        rivals.all().stream().filter(c -> c.name().equals("Foeholm")).map(dev.primordia.core.civ.rival.RivalCity::id).toList().forEach(rivals::forgetCity);
        Garrisons.forget(at.p.server, at.town.id());
        TownGameTests.cleanUp(helper, at.tribe);
        helper.assertTrue(Armies.of(at.p).isEmpty(), "Their army is gone with their town");
    }

    /** Two small armies meet: their leader is asked first, and up to eight a side fight where they stand. Who falls has fallen on both sides. */
    @GameTest(template = "floor", batch = "meeting_small", timeoutTicks = 4800)
    public static void smallArmiesFightWhereTheyMeet(GameTestHelper helper) {
        Place at = place(helper, "Meetwall", 0, 0);
        UUID foes = meet(helper, at, 5, 4, 14);
        var server = at.p.server;
        int before = Armies.number(server, Armies.of(at.p).orElseThrow()), there = foesLeft(server, foes);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).isPresent(), "They talk"))
                .thenExecute(() -> {
                    helper.assertTrue(before == 5 && there >= 1, before + " against " + there);
                    dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).orElseThrow(), "fight!");
                    helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsFightsHere(at.p), "Too few for a battlefield, they fight here");
                }).thenWaitUntil(() -> helper.assertTrue(!dev.primordia.neoforge.civ.field.Meetings.forTestsFightsHere(at.p), "It ends"))
                .thenExecute(() -> {
                    int now = Armies.of(at.p).map(a -> Armies.number(server, a)).orElse(0), left = foesLeft(server, foes);
                    helper.assertTrue(now < before || left < there, "Somebody fell: " + now + " of " + before + ", " + left + " of " + there);
                    helper.assertTrue(at.p.level() == helper.getLevel(), "Nobody went anywhere");
                    helper.assertTrue(helper.getLevel().getEntitiesOfClass(CreatureEntity.class, at.p.getBoundingBox().inflate(60), CreatureEntity::isBattling).isEmpty(), "All are put away again");
                }).thenExecuteAfter(60, () -> {
                    helper.assertTrue(!dev.primordia.neoforge.civ.field.Meetings.forTestsFightsHere(at.p), "They fight only once");
                    helper.assertTrue(!dev.primordia.neoforge.civ.war.RivalArmies.held(foes), "and the others may go on");
                    unmeet(helper, at);
                }).thenSucceed();
    }

    /** Whoever walks away from their own in a fight has lost it, and the raid they stood in the way of goes on. */
    @GameTest(template = "floor", batch = "meeting_left", timeoutTicks = 1200)
    public static void whoLeavesASmallFightLosesIt(GameTestHelper helper) {
        Place at = place(helper, "Leavewall", 0, 0);
        UUID foes = meet(helper, at, 5, 4, 14);
        var server = at.p.server;
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).isPresent(), "They talk"))
                .thenExecute(() -> {
                    dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).orElseThrow(), "fight!");
                    at.p.moveTo(at.p.getX(), at.p.getY(), at.p.getZ() + 100);
                }).thenWaitUntil(() -> helper.assertTrue(!dev.primordia.neoforge.civ.field.Meetings.forTestsFightsHere(at.p) && !dev.primordia.neoforge.civ.war.RivalArmies.held(foes), "It ends"))
                .thenExecute(() -> {
                    helper.assertTrue(Armies.of(at.p).map(a -> a.state() == Party.State.HOME).orElse(true), "The player's army goes home");
                    helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCityData.get(server).all().stream().flatMap(c -> c.roster().army().stream()).anyMatch(a -> a.id().equals(foes) && !a.home()), "Theirs marches on");
                    unmeet(helper, at);
                }).thenSucceed();
    }

    /** A rival's soldier has the health its body gives, as a player's has, and every ready-made body gets fair room in the ranks. */
    @GameTest(template = "floor", batch = "garrison_bodies")
    public static void bodiesAreFairInABattle(GameTestHelper helper) {
        var guard = Troop.all().stream().filter(t -> t.role().group() == Troop.Group.LINE && t.tier() == 1).findFirst().orElseThrow();
        var squad = new dev.primordia.core.civ.war.Squad(UUID.randomUUID(), dev.primordia.core.civ.war.Squad.Rank.at(1), java.util.Optional.of(guard), 8, java.util.List.of(), UUID.randomUUID(), null, 0, 0);
        dev.primordia.neoforge.entity.Presets.ALL.forEach((name, make) -> {
            var body = make.apply(UUID.randomUUID());
            CreatureEntity c = Armies.fighter(helper.getLevel(), UUID.randomUUID(), squad, body, 0).orElseThrow();
            double part = dev.primordia.core.part.StatCalculator.profile(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE).stats().health();
            helper.assertTrue(Math.abs(c.getMaxHealth() - part * guard.health()) < 0.1, name + " has " + c.getMaxHealth() + ", its body gives " + part * guard.health());
            double[] stands = dev.primordia.core.anim.BodyFit.stands(body, c.rig());
            helper.assertTrue(stands[0] > 0.2 && stands[0] < 5 && stands[1] > 0.4 && stands[1] < 8, name + " is " + stands[0] + " wide and " + stands[1] + " long");
            Armies.forget(c);
        });
        helper.succeed();
    }

    /** Two armies large enough go to a battlefield, and the leader comes back to where they met. */
    @GameTest(template = "floor", batch = "meeting_field", timeoutTicks = 24000)
    public static void armiesMeetAndGoToABattlefield(GameTestHelper helper) {
        Place at = place(helper, "Fieldmeet", 0, 0);
        UUID foes = meet(helper, at, 16, 40, 14);
        var server = at.p.server;
        var met = at.p.position();
        int before = Armies.number(server, Armies.of(at.p).orElseThrow()), there = foesLeft(server, foes);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).isPresent(), "They talk"))
                .thenExecute(() -> {
                    helper.assertTrue(before == 16 && there >= 8, before + " against " + there);
                    dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).orElseThrow(), "fight!");
                    helper.assertTrue(Fields.phase(at.p).isPresent(), "They go to a battlefield");
                }).thenWaitUntil(() -> helper.assertTrue(at.p.level() instanceof FieldLevel, "Brought there")).thenExecuteAfter(20, () -> Fields.soundHorn(at.p))
                .thenWaitUntil(() -> helper.assertTrue(at.p.level() == helper.getLevel(), "It ends")).thenExecuteAfter(20, () -> {
                    helper.assertTrue(at.p.position().distanceTo(met) < 3, "Back where they met");
                    int now = Armies.of(at.p).map(a -> Armies.number(server, a)).orElse(0), left = foesLeft(server, foes);
                    // Outnumbered, their commander may lead them off the field before anybody falls. Then they are on their way home.
                    boolean home = dev.primordia.neoforge.civ.rival.RivalCityData.get(server).all().stream().flatMap(c -> c.roster().army().stream()).noneMatch(a -> a.id().equals(foes) && !a.home());
                    helper.assertTrue(left < there || home, "They lost some or left: " + now + " of " + before + ", " + left + " of " + there);
                    helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).isEmpty(), "and nobody asks again at once");
                    helper.assertTrue(!dev.primordia.neoforge.civ.war.RivalArmies.held(foes), "and the others may go on");
                    unmeet(helper, at);
                }).thenSucceed();
    }

    /** Leaving a battlefield is losing, before the horn and after it. The ground is made beside the ticks, which a test server runs far faster: hence the time. */
    @GameTest(template = "floor", batch = "meeting_left_forming", timeoutTicks = 24000)
    public static void whoLeavesBeforeTheHornLoses(GameTestHelper helper) {
        leaveTheField(helper, "Earlyleave", false);
    }

    @GameTest(template = "floor", batch = "meeting_left_battle", timeoutTicks = 24000)
    public static void whoLeavesABattleLoses(GameTestHelper helper) {
        leaveTheField(helper, "Lateleave", true);
    }

    private static void leaveTheField(GameTestHelper helper, String name, boolean horn) {
        Place at = place(helper, name, 0, 0);
        UUID foes = meet(helper, at, 16, 40, 14);
        var server = at.p.server;
        var met = at.p.position();
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).isPresent(), "They talk"))
                .thenExecute(() -> dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).orElseThrow(), "fight!"))
                .thenWaitUntil(() -> helper.assertTrue(at.p.level() instanceof FieldLevel, "Brought there")).thenExecuteAfter(20, () -> {
                    if (horn) Fields.soundHorn(at.p);
                }).thenExecuteAfter(40, () -> at.p.teleportTo(helper.getLevel(), met.x, met.y, met.z, 0, 0))
                .thenWaitUntil(() -> helper.assertTrue(Fields.phase(at.p).isEmpty() && !dev.primordia.neoforge.civ.war.RivalArmies.held(foes), "It ends"))
                .thenExecute(() -> {
                    helper.assertTrue(Armies.of(at.p).map(a -> a.state() == Party.State.HOME).orElse(true), "The player's army goes home");
                    helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCityData.get(server).all().stream().flatMap(c -> c.roster().army().stream()).anyMatch(a -> a.id().equals(foes) && !a.home()), "Theirs marches on");
                    unmeet(helper, at);
                }).thenSucceed();
    }

    private static int foesLeft(net.minecraft.server.MinecraftServer server, UUID army) {
        return dev.primordia.neoforge.civ.war.RivalArmies.units(server, army).stream().mapToInt(dev.primordia.neoforge.civ.war.RivalArmies.Unit::fit).sum();
    }

    /** A squad that marches leaves the world but for one bearer with its number, defends nothing at home meanwhile, and comes back whole. */
    @GameTest(template = "floor", batch = "garrison_march", timeoutTicks = 200)
    public static void aSquadMarchesAndComesHome(GameTestHelper helper) {
        Place at = place(helper, "Marchwall", 0, 0);
        List<CreatureEntity> bodies = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1 + i % 5, 1, 1 + i / 5));
            c.setGenome(Presets.ALL.get("starter").apply(at.p.getUUID()));
            c.setNoAi(true);
            c.setGroupOwner(dev.primordia.core.ownership.Owner.settlement(at.town.id()));
            bodies.add(c);
        }
        List<UUID> ids = bodies.stream().map(CreatureEntity::getUUID).toList();
        enlist(at, ids, 6);
        List<UUID> far = new ArrayList<>();
        for (int i = 0; i < 28; i++) far.add(UUID.randomUUID());
        enlist(at, far, 0);
        at.barracks(1);
        var server = at.p.server;
        var level = helper.getLevel();
        GuardPosts.forTestsMan(level, at.town);
        TownSquad s = at.squad(0);
        helper.assertTrue(s.members().size() == 6, "Six serve: " + s.members().size());
        var hall = at.town.hall();
        at.p.moveTo(hall.x() + 3, hall.y(), hall.z() + 3);
        double before = Garrisons.defence(server, at.town).strength();

        helper.assertFalse(Garrisons.act(TestPlayers.mock(helper), at.town.id(), "march|" + s.id() + "|"), "A stranger takes no squad along");
        helper.assertTrue(Garrisons.act(at.p, at.town.id(), "march|" + s.id() + "|"), "They set out");
        Party army = Armies.of(at.p).orElseThrow();
        helper.assertTrue(bodies.stream().allMatch(c -> c.isRemoved()) && ids.stream().allMatch(id -> level.getEntity(id) == null), "None of them is in the world");
        helper.assertTrue(Armies.units(server, army).size() == 1 && Armies.number(server, army) == 6 && at.squad(0).members().size() == 6, "They are six on the march, and still their town's");
        helper.assertTrue(Garrisons.defence(server, at.town).strength() < before, "The town is weaker without them");
        helper.assertTrue(Garrisons.party(server, at.town).fit() == 0, "Nor can they be sent on a raid from home: " + Garrisons.party(server, at.town).fit());
        double learnt = at.squad(0).squad().xp();
        Garrisons.raid(server, at.town, 5);
        helper.assertTrue(at.squad(0).members().size() == 6 && at.squad(0).squad().xp() == learnt, "A raid from home neither teaches nor hurts them");
        helper.assertTrue(!Garrisons.act(at.p, at.town.id(), "stand_down|" + s.id() + "|") && !Garrisons.act(at.p, at.town.id(), "march|" + s.id() + "|"), "A squad that is out can't be changed");
        helper.assertTrue(Armies.forTestsReads(server), "All of it is read as it was written");
        SaveCorpusWriter.snapshot(server);

        Armies.forTestsTick(server);
        CreatureEntity bearer = Armies.bearer(army.id()).orElse(null);
        helper.assertTrue(bearer != null && bearer.armyFlag() == 6 && !bearer.shouldBeSaved() && !ids.contains(bearer.getUUID()) && !bearer.canBeSeenAsEnemy(), "One bearer walks with the number, and nothing hunts it");
        CreatureEntity old = Primordia.CREATURE.get().create(level);
        old.setUUID(ids.get(0));
        old.moveTo(at.p.position());
        helper.assertFalse(level.addFreshEntity(old), "An old copy of one who marches doesn't come back beside it");

        CreatureEntity f = Armies.fighter(level, army, ids.get(1)).orElseThrow();
        Troop troop = at.squad(0).squad().troop().orElseThrow();
        helper.assertTrue(dev.primordia.core.anim.SquadMarks.troop(f.squadMarks()).orElse(null) == troop && f.getHealth() == f.getMaxHealth() && !f.shouldBeSaved(), "A battle gets a fresh " + troop.id());
        Armies.fell(server, army, ids.get(1), false);
        Armies.fell(server, army, ids.get(2), true);
        Armies.learnt(server, army, s.id(), 50);
        helper.assertTrue(Armies.number(server, army) == 4 && at.squad(0).members().size() == 5 && at.role(ids.get(2)).equals("gone") && Garrisons.hurt(server, at.town.id(), ids.get(1)) && at.squad(0).squad().xp() == 50,
                "One is hurt, one is gone, and they learnt, with no ending needed: " + Armies.number(server, army) + ", " + at.squad(0));

        // Its leader is far ahead: it follows at its own pace. Told to camp, it stays.
        Party behind = army.at(at.p.getX() + 1000, at.p.getZ());
        Armies.forTestsPut(server, behind);
        Armies.bearer(army.id()).ifPresent(net.minecraft.world.entity.Entity::discard);
        Armies.forTestsTick(server);
        double moved = behind.x() - Armies.of(at.p).orElseThrow().x();
        helper.assertTrue(moved > 5 && moved < 20 && Armies.with(at.p).isEmpty(), "It walks after its leader: " + moved);
        Armies.order(at.p, Party.State.CAMP);
        double camp = Armies.of(at.p).orElseThrow().x();
        Armies.forTestsTick(server);
        helper.assertTrue(Armies.of(at.p).orElseThrow().x() == camp, "In camp it stays");

        Armies.forTestsPut(server, Armies.of(at.p).orElseThrow().at(at.p.getX(), at.p.getZ()));
        Armies.order(at.p, Party.State.HOME);
        Armies.forTestsTick(server);
        List<UUID> left = ids.stream().filter(id -> !id.equals(ids.get(2))).toList();
        helper.assertTrue(Armies.of(at.p).isEmpty() && Armies.all(server).isEmpty() && left.stream().allMatch(id -> level.getEntity(id) instanceof CreatureEntity c && c.isAlive()), "Home, all five stand in town again");
        helper.assertTrue(level.getEntity(ids.get(2)) == null, "and the dead one doesn't");
        helper.assertTrue(level.getEntity(ids.get(0)) instanceof CreatureEntity c && c.genome().equals(bodies.get(0).genome()) && c.groupOwner().equals(bodies.get(0).groupOwner()), "as they were");
        helper.assertTrue(Armies.forTestsKept(server, ids.get(0)), "They are kept until their chunk has been saved with them");
        // One who stays behind when the rest set out again is not on the march, though it is still kept.
        level.getEntity(ids.get(3)).discard();
        helper.assertTrue(Garrisons.act(at.p, at.town.id(), "march|" + s.id() + "|"), "They set out again");
        Party again = Armies.of(at.p).orElseThrow();
        helper.assertTrue(!Armies.marching(server, at.town.id(), ids.get(3)) && Armies.marching(server, at.town.id(), ids.get(0)) && Armies.number(server, again) == 3, "without the one who isn't there: " + Armies.number(server, again));
        Armies.order(at.p, Party.State.HOME);
        Armies.forTestsTick(server);
        left = left.stream().filter(id -> !id.equals(ids.get(3))).toList();
        helper.assertTrue(left.stream().allMatch(id -> level.getEntity(id) != null) && !Armies.forTestsKept(server, ids.get(3)), "and home again");
        Armies.forTestsSaved(level);
        helper.assertFalse(left.stream().anyMatch(id -> Armies.forTestsKept(server, id)), "and no longer");
        left.forEach(id -> level.getEntity(id).discard());
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }
}
