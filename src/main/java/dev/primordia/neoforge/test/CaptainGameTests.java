package dev.primordia.neoforge.test;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.hero.Duty;
import dev.primordia.core.civ.hero.ErrandTuning;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroBook;
import dev.primordia.core.civ.hero.HeroErrand;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityRace;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.CityTroubles;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.roam.CaravanRules;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.vehicle.FirstVehicle;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.PartyDraft;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.civ.war.UnseenFight;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.field.FieldForce;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.civ.hero.Captains;
import dev.primordia.neoforge.civ.hero.Duties;
import dev.primordia.neoforge.civ.hero.HeroDesk;
import dev.primordia.neoforge.civ.hero.HeroFights;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.rival.Caravans;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.PlayerCaravans;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.TradeRoutes;
import dev.primordia.neoforge.civ.rival.Troubles;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.vehicle.VehicleSavedData;
import dev.primordia.neoforge.civ.war.Defences;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.PartyOrders;
import dev.primordia.neoforge.civ.war.RivalArmies;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.nest.Fainting;
import dev.primordia.neoforge.skill.Skills;
import dev.primordia.neoforge.skill.Talents;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import net.minecraft.world.item.ItemStack;

import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Heroes away on a duty: {@link Captains} who lead a party of their own, and governors. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class CaptainGameTests {
    private CaptainGameTests() {}

    private static final Troop FOOT = Troop.all().stream().filter(t -> t.first() && t.lands().isEmpty() && t.role().group() == Troop.Group.LINE).findFirst().orElseThrow();

    /** A player at their Hall with so many troops around them and a hero beside them. */
    private record Place(GameTestHelper helper, ServerPlayer p, Town town, CreatureEntity hero) {
        UUID id() {
            return hero.getUUID();
        }

        MinecraftServer server() {
            return p.server;
        }

        Hero now() {
            return Heroes.get(p.server, id()).orElseThrow();
        }

        Optional<Party> party() {
            return Captains.party(p.server, id());
        }

        int own() {
            return Armies.of(p).map(x -> x.roster().size()).orElse(0);
        }

        /** Hands the captain so many of the player's troops. */
        boolean hand(int n) {
            Squad s = Armies.of(p).orElseThrow().roster().stacks().getFirst();
            return PartyOrders.settle(p, town, id(), List.of(new PartyDraft.Step(PartyDraft.What.MOVE, true, s.species(), PartyDraft.kind(s), "", n)));
        }

        RivalCity foes(int citizens) {
            UUID species = UUID.randomUUID();
            SpeciesRegistry.get(p.server).player(UUID.randomUUID(), species, Presets.ALL.get("starter").apply(species), Presets.ALL.get("starter").apply(species), "Foes", "civilization");
            RivalCity c = new RivalCity(UUID.randomUUID(), "Foeholm", species, 0xC83A32, RivalTrait.BUILDER, town.hall().dim(), town.hall().x() + 4000, town.hall().y(), town.hall().z(), 1, 1, citizens,
                    List.of(TownBuilding.HOUSE), Stockpile.EMPTY, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
            RivalCityData.get(p.server).put(c);
            return c;
        }

        RivalArmies.Army send(RivalCity c, double x, double z) {
            UUID a = RivalArmies.forTestsSend(p.server, c.id(), town.id(), x, z);
            return RivalArmies.near(helper.getLevel(), x, z, 8).stream().filter(o -> o.id().equals(a)).findFirst().orElseThrow();
        }

        void done(UUID... cities) {
            for (UUID c : cities) RivalCityData.get(p.server).forgetCity(c);
            Garrisons.forget(p.server, town.id());
            HeroGameTests.done(helper, p, hero);
        }
    }

    private static Place place(GameTestHelper helper, String name, int troops) {
        ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        Town t = HeroGameTests.town(helper, p, name);
        CreatureEntity c = HeroGameTests.companion(helper, p);
        helper.assertTrue(Heroes.name(p, c), "A hero");
        p.moveTo(t.hall().x() + 3, t.hall().y(), t.hall().z() + 3);
        c.moveTo(p.position());
        if (troops > 0) {
            var body = Presets.ALL.get("starter").apply(p.getUUID());
            Garrisons.look(p.server, body);
            Squad s = Squad.levies(UUID.randomUUID(), troops, body.id(), new Claimant(Claimant.SETTLEMENT, t.id())).withTroop(FOOT);
            Garrisons.forTestsPut(p.server, t.id(), Roster.NONE.with(s));
            helper.assertTrue(PartyOrders.settle(p, t, List.of(new PartyDraft.Step(PartyDraft.What.MOVE, false, s.species(), PartyDraft.kind(s), "", troops))), "They set out");
        }
        return new Place(helper, p, t, c);
    }

    /** A hero takes some of their player's troops and leads them: nobody is lost or made on the way there or back, and the hero is in one place only. */
    @GameTest(template = "floor", batch = "captain_lead", timeoutTicks = 200)
    public static void aHeroLeadsASecondParty(GameTestHelper helper) {
        Place at = place(helper, "Captainton", 12);
        var server = at.server();
        int food = Armies.of(at.p).orElseThrow().food();
        helper.assertTrue(at.hand(5), "Five go with them");
        Party theirs = at.party().orElseThrow();
        helper.assertTrue(theirs.roster().size() == 5 && at.own() == 7, "Five and seven: " + theirs.roster().size() + " and " + at.own());
        helper.assertTrue(theirs.food() + Armies.of(at.p).orElseThrow().food() == food, "They share the food, and none is made");
        helper.assertTrue(at.now().duty().equals(Duty.FOLLOW) && at.hero.isRemoved() && CreatureStorage.get(server).stored(at.p.getUUID(), at.id()).isPresent(), "The hero is away at the head of them");
        helper.assertTrue(Heroes.forTestsAgain(server).equals(Heroes.book(server)) && Armies.forTestsReads(server), "Both are kept by a save");
        helper.assertTrue(HeroDesk.view(at.p, at.id()).isPresent(), "Their page still opens");

        CreatureEntity second = HeroGameTests.companion(helper, at.p);
        second.moveTo(at.p.position());
        helper.assertTrue(Heroes.name(at.p, second), "Another hero");
        Squad s = Armies.of(at.p).orElseThrow().roster().stacks().getFirst();
        helper.assertTrue(!PartyOrders.settle(at.p, at.town, second.getUUID(), List.of(new PartyDraft.Step(PartyDraft.What.MOVE, true, s.species(), PartyDraft.kind(s), "", 1))) && at.own() == 7, "Only one leads a party");
        ServerPlayer other = TestPlayers.mock(helper);
        helper.assertTrue(!Duties.give(other, at.id(), Duty.guard(0, 0).asked()) && at.now().duty().equals(Duty.FOLLOW), "Nobody else tells them what to do");

        // Whoever is far away changes no troops with them.
        Armies.forTestsPut(server, theirs.at(at.p.getX() + 500, at.p.getZ()));
        helper.assertTrue(!at.hand(1) && at.own() == 7, "Not from far off");
        Armies.forTestsPut(server, theirs);
        s = theirs.roster().stacks().getFirst();
        helper.assertTrue(PartyOrders.settle(at.p, at.town, at.id(), List.of(new PartyDraft.Step(PartyDraft.What.MOVE, false, s.species(), PartyDraft.kind(s), "", 5))), "All five come back");
        helper.assertTrue(at.own() == 12 && at.party().isEmpty() && Armies.all(server).stream().noneMatch(x -> x.leader().id().equals(at.id())), "Twelve again, and no party without troops");
        helper.assertTrue(at.now().duty().equals(Duty.NONE) && helper.getLevel().getEntity(at.id()) instanceof CreatureEntity, "The hero walks beside their player again");
        second.discard();
        helper.getLevel().getEntity(at.id()).discard();
        at.done();
    }

    /** A captain whose body is made for a place fetches from there what a city asked for, and the town only hands it in. */
    @GameTest(template = "floor", batch = "captain_fetch", timeoutTicks = 200)
    public static void aCaptainFetchesWhatACityAskedFor(GameTestHelper helper) {
        Place at = place(helper, "Sendton", 12);
        var server = at.server();
        helper.assertTrue(at.hand(5), "Five go with them");
        RivalCity c = RivalCityData.get(server).get(RivalCities.ensureRing(server, at.town).getFirst()).orElseThrow();
        int x = at.town.hall().x() + 900, z = at.town.hall().z();
        var spot = new net.minecraft.core.BlockPos(x, 64, z);
        var fetch = dev.primordia.core.civ.rival.CityMissions.Kind.FETCH;
        var m = dev.primordia.neoforge.civ.rival.CityAsks.forTestsTake(server, at.town, c, fetch, "high|minecraft:apple", spot);
        helper.assertTrue(dev.primordia.neoforge.civ.rival.GapAsks.fetches(server, at.town, at.now()).containsValue(spot), "It is among their duties");
        helper.assertTrue(Duties.give(at.p, at.id(), Duty.guard(x, z).asked()), "They are sent there");
        dev.primordia.neoforge.civ.rival.GapAsks.step(server, at.town, m);
        helper.assertTrue(at.p.getInventory().countItem(Items.APPLE) == 0, "On the way");
        Armies.forTestsPut(server, at.party().orElseThrow().at(x - 10, z));
        dev.primordia.neoforge.civ.rival.GapAsks.step(server, at.town, m);
        helper.assertTrue(at.p.getInventory().countItem(Items.APPLE) == 8, "There: " + at.p.getInventory().countItem(Items.APPLE));
        helper.assertTrue(dev.primordia.neoforge.civ.rival.GapAsks.fetches(server, at.town, at.now()).isEmpty(), "Once");
        at.done();
    }

    /** They go where they are told, whether or not anyone is near, come home when told, and taking them out of Storage calls them back. */
    @GameTest(template = "floor", batch = "captain_go", timeoutTicks = 200)
    public static void captainsGoWhereTheyAreTold(GameTestHelper helper) {
        Place at = place(helper, "Taskton", 13);
        var server = at.server();
        helper.assertTrue(at.hand(7), "Seven go, one more than the town feeds for nothing");
        int x = at.town.hall().x() + 3_000, z = at.town.hall().z();
        helper.assertTrue(Duties.give(at.p, at.id(), Duty.guard(x, z).asked()) && at.now().duty().equals(Duty.guard(x, z)), "Guard a spot");
        helper.assertTrue(!Duties.give(at.p, at.id(), Duty.of(Duty.Kind.PATROL, UUID.randomUUID()).asked()), "No road to nowhere");
        Armies.forTestsPut(server, at.party().orElseThrow().at(x - 1_000, z).withFood(0, 0));
        Armies.forTestsTick(server);
        helper.assertTrue(at.party().orElseThrow().x() < x - 1_000, "With no food left they walk home for more");
        Armies.forTestsPut(server, at.party().orElseThrow().at(x - 1_000, z).withFood(100, 0));
        for (int i = 0; i < 40; i++) Armies.forTestsTick(server);
        double left = at.party().orElseThrow().from(x, z);
        helper.assertTrue(left < 1_000 && at.now().value(Skill.SCOUTING) > 0, "They walk there by themselves and learn the way: " + left);
        helper.assertTrue(Duties.give(at.p, at.id(), "home") && at.party().isEmpty(), "Home");
        int serve = Garrisons.of(server, at.town.id()).roster().size();
        Armies.all(server).stream().filter(q -> q.leader().id().equals(at.id())).findFirst().ifPresent(q -> Armies.forTestsPut(server, q.at(at.town.hall().x() + 1, at.town.hall().z() + 1)));
        Armies.forTestsTick(server);
        helper.assertTrue(Garrisons.of(server, at.town.id()).roster().size() == serve + 7 || serve == 7, "Their troops are the garrison's: " + Garrisons.of(server, at.town.id()).roster().size());
        helper.assertTrue(at.now().duty().equals(Duty.NONE), "and they are free: " + at.now().duty());

        CreatureEntity back = helper.getLevel().getEntity(at.id()) instanceof CreatureEntity c ? c : CreatureStorage.release(at.p, at.id(), helper.getLevel(), at.p.blockPosition().below());
        back.moveTo(at.p.position());
        helper.assertTrue(at.hand(4), "Out again with four");
        CreatureEntity out = CreatureStorage.release(at.p, at.id(), helper.getLevel(), at.p.blockPosition().below());
        Heroes.forTestsStep(at.p);
        helper.assertTrue(at.now().duty().equals(Duty.NONE) && at.party().isEmpty(), "Taken out of Storage, they lead nobody");
        helper.assertTrue(Armies.all(server).stream().filter(q -> q.town().equals(at.town.id())).mapToInt(q -> q.roster().size()).sum() + Garrisons.of(server, at.town.id()).roster().size() == 13, "Nobody is lost by it");
        out.discard();
        at.done();
    }

    /** A captain who keeps a place goes for a weaker army near it, leaves a stronger one alone, and beaten is hurt for a day but never lost. */
    @GameTest(template = "floor", batch = "captain_fight", timeoutTicks = 200)
    public static void captainsFightByThemselves(GameTestHelper helper) {
        Place at = place(helper, "Guardton", 20);
        var server = at.server();
        helper.assertTrue(at.hand(14), "Fourteen go");
        int x = at.town.hall().x() + 3_000, z = at.town.hall().z();
        Duties.give(at.p, at.id(), Duty.guard(x, z).asked());
        Armies.forTestsPut(server, at.party().orElseThrow().at(x, z));
        RivalCity weak = at.foes(4);
        weak = weak.withGarrison(List.of(weak.roster().garrison().getFirst().withSize(5)));
        dev.primordia.neoforge.civ.rival.RivalCityData.get(server).put(weak);
        RivalArmies.Army raid = at.send(weak, x + 10, z);
        long fund = dev.primordia.neoforge.money.Money.fund(server, at.town.id());
        int there = RivalArmies.number(server, raid.id());
        Armies.forTestsTick(server);
        helper.assertTrue(at.party().isPresent() && RivalArmies.number(server, raid.id()) < there, "They fight whoever comes there: " + RivalArmies.number(server, raid.id()) + " of " + there);
        helper.assertTrue(at.now().value(Skill.CLAWS) > 0 && at.party().orElseThrow().roster().stacks().getFirst().xp() > 0, "and learn from it, all of them");
        helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, at.town.id()) > fund, "Their town has what was found on the fallen");
        int took = at.party().orElseThrow().captives().size(), missing = there - RivalCityData.get(server).get(weak.id()).orElseThrow().roster().garrison().stream().mapToInt(Squad::size).sum();
        helper.assertTrue(took <= 7 && took <= missing, "Whoever they took is missing there: " + took + " of " + missing);
        Armies.fought(server, at.party().orElseThrow(), Armies.Outcome.WON);
        helper.assertTrue(dev.primordia.neoforge.tribe.KinStories.of(server, at.id()).deeds().stream().anyMatch(d -> d.kind() == dev.primordia.core.tribe.KinStory.Kind.WON_BATTLE), "A battle won is told of them");

        RivalCity strong = at.foes(200);
        strong = strong.withGarrison(java.util.Collections.nCopies(5, strong.roster().garrison().getFirst()).stream().map(s -> new dev.primordia.core.civ.war.Squad(UUID.randomUUID(), s.rank(), s.troop(), 8, List.of(), s.species(), s.home(), 0, 0)).toList());
        dev.primordia.neoforge.civ.rival.RivalCityData.get(server).put(strong);
        Armies.forTestsPut(server, at.party().orElseThrow().at(x, z));
        RivalArmies.Army host = at.send(strong, x - 40, z);
        there = RivalArmies.number(server, host.id());
        helper.assertTrue(there > 20, "A host: " + there);
        Armies.forTestsTick(server);
        helper.assertTrue(at.party().isPresent() && RivalArmies.number(server, host.id()) == there, "They start no fight they would lose");
        double far = Math.hypot(at.party().orElseThrow().x() - host.x(), at.party().orElseThrow().z() - host.z());
        for (int i = 0; i < 3; i++) Armies.forTestsTick(server);
        double now40 = Math.hypot(at.party().orElseThrow().x() - host.x(), at.party().orElseThrow().z() - host.z());
        helper.assertTrue(now40 > far && now40 > 45, "They run from it: " + far + ", then " + now40);
        int before = at.party().orElseThrow().roster().size();
        Captains.forTestsFight(server, at.id(), host, 0);
        helper.assertTrue(at.party().isEmpty() && at.now().duty().equals(Duty.NONE), "Beaten, their troops go home");
        helper.assertTrue(Fainting.recovers(server, at.p.getUUID(), at.id()) && CreatureStorage.get(server).stored(at.p.getUUID(), at.id()).isEmpty(), "and the hero is hurt for a day");
        int now = Armies.all(server).stream().filter(q -> q.leader().id().equals(at.id())).mapToInt(q -> q.roster().size()).sum();
        helper.assertTrue(now <= before && now >= before - Math.ceil(before * UnseenFight.LOSERS_FALL), "None but those who fell are dead: " + now + " of " + before);
        at.done(weak.id(), strong.id());
    }

    /** Two captains near each other take on together whom neither would alone, and both have their part in it. */
    @GameTest(template = "floor", batch = "captain_together", timeoutTicks = 200)
    public static void captainsFightTogether(GameTestHelper helper) {
        Place at = place(helper, "Pairton", 24);
        var server = at.server();
        helper.assertTrue(at.hand(8), "Eight go");
        int x = at.town.hall().x() + 3_000, z = at.town.hall().z();
        Duties.give(at.p, at.id(), Duty.guard(x, z).asked());
        Party one = at.party().orElseThrow().at(x, z).withFood(100, 0);
        Armies.forTestsPut(server, one);
        RivalCity city = at.foes(60);
        RivalArmies.Army raid = at.send(city, x + 20, z);
        int there = RivalArmies.number(server, raid.id()), more = Math.max(8, 2 * there);
        helper.assertTrue(there >= 8, "As many as they are, or more: " + there);
        Armies.forTestsTick(server);
        helper.assertTrue(at.party().isPresent() && RivalArmies.number(server, raid.id()) == there, "Alone they let them be");

        CreatureEntity second = HeroGameTests.companion(helper, at.p);
        second.moveTo(at.p.position());
        helper.assertTrue(Heroes.name(at.p, second), "Another hero");
        Heroes.forTestsPut(server, Heroes.get(server, second.getUUID()).orElseThrow().on(Duty.guard(x, z)));
        Squad s = one.roster().stacks().getFirst();
        Party two = new Party(UUID.randomUUID(), at.town.id(), new Party.Leader(Party.Leader.Kind.COMPANION, second.getUUID()),
                Roster.NONE.with(new Squad(UUID.randomUUID(), s.rank(), s.troop(), more, List.of(), s.species(), s.home(), 0, 0)), Party.State.MARCH, one.dim(), x, z, 100, 0, 0, dev.primordia.core.civ.war.Captives.NONE);
        Armies.forTestsPut(server, two);
        RivalArmies.Army now = RivalArmies.get(server, raid.id()).orElseThrow();
        Armies.forTestsPut(server, at.party().orElseThrow().at(now.x() - 10, now.z()));
        Armies.forTestsPut(server, two.at(now.x() - 10, now.z()));
        Armies.forTestsTick(server);
        helper.assertTrue(RivalArmies.number(server, raid.id()) < there, "Together they fight");
        helper.assertTrue(at.now().value(Skill.CLAWS) > 0 && Heroes.get(server, second.getUUID()).orElseThrow().value(Skill.CLAWS) > 0, "and both learn from it");
        Armies.all(server).stream().filter(q -> q.town().equals(at.town.id())).forEach(q -> helper.assertTrue(q.captives().size() <= q.roster().size() / 2, "Nobody holds more than they can guard"));
        second.discard();
        at.done(city.id());
    }

    /** On a battlefield a copy of a hero leads a group with the hero's own skills. What it learns is the hero's, and knocked out the hero is hurt, but there is only ever one of them. */
    @GameTest(template = "floor", batch = "hero_field", timeoutTicks = 60000)
    public static void aHeroFightsOnABattlefield(GameTestHelper helper) {
        Place at = place(helper, "Heroton", 6);
        var server = at.server();
        at.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        at.p.setOnGround(true);
        var body = Presets.ALL.get("starter").apply(UUID.randomUUID());
        Skills.set(server, at.p.getUUID(), Skill.TACTICS, 300);
        for (Talent t : List.of(Talent.CLEAR_ORDERS, Talent.STAND_TOGETHER, Talent.GRAND_PLAN)) helper.assertTrue(Talents.choose(at.p, t), "Theirs to choose: " + t);
        FieldForce own = FieldForce.of(at.p, body, 0x3F6FD8).orElseThrow();
        helper.assertTrue(own.count() == 6 && own.heroes().size() == 1 && own.heroes().getFirst().id().equals(at.id()), "Six, and a hero who is none of them");
        helper.assertTrue(Fields.fight(at.p, dev.primordia.core.field.FieldLand.SNOW, own,
                FieldForce.sample(body, 0xC83A32, dev.primordia.core.battle.Plan.Nature.city(3), 8, 4)) == Fields.Answer.COMING, "They may go");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(at.p.level() instanceof FieldLevel, "Brought there")).thenExecuteAfter(20, () -> {
            List<CreatureEntity> made = new java.util.ArrayList<>();
            for (var e : ((FieldLevel) at.p.level()).getAllEntities()) if (e instanceof CreatureEntity c && Armies.madeHere(c)) made.add(c);
            List<CreatureEntity> copies = made.stream().filter(c -> c.knownAs().equals(at.id())).toList();
            helper.assertTrue(made.size() == 7 && copies.size() == 1 && !copies.getFirst().getUUID().equals(at.id()), "The six and a copy of the hero: " + made.size() + ", " + copies.size());
            helper.assertTrue(Heroes.with(at.p).stream().anyMatch(h -> h.id().equals(at.id())), "The hero's talents count there");
            helper.assertTrue(at.hero.isAlive() && !at.hero.isRemoved() || at.hero.isRemoved() && at.hero.getRemovalReason() == net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK, "The hero's own creature is where it was");
            Fields.soundHorn(at.p);
        }).thenExecuteAfter(2, () -> {
            CreatureEntity mine = null, theirs = null;
            for (var e : ((FieldLevel) at.p.level()).getAllEntities()) if (e instanceof CreatureEntity c && !c.knownAs().equals(at.id())) {
                if (Armies.madeHere(c)) mine = c;
                else theirs = c;
            }
            helper.assertTrue(mine != null && theirs != null, "Both sides stand there");
            double given = asked(theirs, mine), taken = asked(mine, theirs);
            helper.assertTrue(Math.abs(given - 116) < 0.1 && Math.abs(taken - 97) < 0.1, "Their troops hit harder and take less by the player's Tactics: " + given + ", " + taken);
        }).thenWaitUntil(() -> helper.assertTrue(Fields.decided(at.p) && Fields.leave(at.p), "It ends")).thenExecuteAfter(20, () -> {
            helper.assertTrue(at.now().value(Skill.CLAWS) > 0, "The hero learnt from it");
            boolean fell = HeroFights.forTestsFell(at.id()) || Fainting.recovers(server, at.p.getUUID(), at.id());
            Heroes.forTestsStep(at.p);
            boolean here = helper.getLevel().getEntity(at.id()) instanceof CreatureEntity c && c.isAlive();
            helper.assertTrue(here != Fainting.recovers(server, at.p.getUUID(), at.id()) && here != fell, "Knocked out they are hurt for a day, and beside their player otherwise: " + fell + ", " + here);
            HeroGameTests.done(helper, at.p, at.hero);
        });
    }

    /** What is left of a blow of 100 once everything that has a say in it was asked. */
    private static double asked(CreatureEntity to, CreatureEntity by) {
        var e = new net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent(to, new net.neoforged.neoforge.common.damagesource.DamageContainer(by.damageSources().mobAttack(by), 100));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(e);
        return e.isCanceled() ? 0 : e.getAmount();
    }

    /** A stronger army that comes near a captain catches them, but not while their player is off, and then it doesn't make them go anywhere either. */
    @GameTest(template = "floor", batch = "captain_caught", timeoutTicks = 200)
    public static void nobodyCatchesACaptainWhosePlayerIsOff(GameTestHelper helper) {
        Place at = place(helper, "Offton", 24);
        var server = at.server();
        helper.assertTrue(at.hand(3), "Three go");
        int x = at.town.hall().x() + 3_000, z = at.town.hall().z();
        Duties.give(at.p, at.id(), Duty.guard(x, z).asked());
        Party p = at.party().orElseThrow().at(x, z).withFood(100, 0);
        Armies.forTestsPut(server, p);
        RivalCity city = at.foes(60);
        RivalArmies.Army raid = at.send(city, x + 8, z);
        helper.assertTrue(RivalArmies.number(server, raid.id()) >= 8, "Far too many for three");
        Hero mine = at.now();
        Heroes.forTestsPut(server, new Hero(mine.id(), UUID.randomUUID(), mine.kind(), mine.name(), mine.sheet(), mine.fought(), mine.pay(), mine.unpaid(), mine.duty(), mine.setOut(), mine.heart()));
        helper.assertTrue(Captains.heads(server, p, at.town) == null, "They stay where they are");
        Captains.meets(server, p, at.town);
        helper.assertTrue(Armies.get(server, p.id()).equals(java.util.Optional.of(p)), "and nobody touches them");
        Heroes.forTestsPut(server, mine);
        helper.assertTrue(Captains.heads(server, p, at.town) != null, "With their player on they run");
        Captains.meets(server, p, at.town);
        helper.assertTrue(Armies.get(server, p.id()).map(o -> Armies.number(server, o) < 3 && o.state() == Party.State.HOME).orElse(true), "and are caught");
        at.done(city.id());
    }

    /** With a third hurt a captain on guard goes home, is well at dawn, takes others of the garrison for those who fell, and leaves their captives in the Jail. */
    @GameTest(template = "floor", batch = "captain_mend", timeoutTicks = 200)
    public static void captainsGoHomeToMend(GameTestHelper helper) {
        Place at = place(helper, "Mendton", 12);
        var server = at.server();
        helper.assertTrue(at.hand(8) && at.now().setOut() == 8, "Eight set out: " + at.now().setOut());
        int x = at.town.hall().x() + 3_000, z = at.town.hall().z();
        Duties.give(at.p, at.id(), Duty.guard(x, z).asked());
        Party away = at.party().orElseThrow().at(x, z).withFood(100, 0);
        UUID stack = away.roster().stacks().getFirst().id();
        Armies.forTestsPut(server, away);
        Armies.forTestsTick(server);
        helper.assertTrue(at.party().orElseThrow().x() == x, "Well, they keep their place");
        for (int i = 0; i < 4; i++) Armies.fell(server, away, stack, i == 0);
        Armies.forTestsTick(server);
        helper.assertTrue(at.party().orElseThrow().x() < x, "One is dead and three are hurt: they walk home");

        var body = Presets.ALL.get("starter").apply(at.p.getUUID());
        Squad more = Squad.levies(UUID.randomUUID(), 20, body.id(), new Claimant(Claimant.SETTLEMENT, at.town.id())).withTroop(FOOT);
        Garrisons.forTestsPut(server, at.town.id(), Roster.NONE.with(more));
        int spares = dev.primordia.core.civ.war.PartyWits.spares(20, Garrisons.most(server, at.town.id()));
        at.p.moveTo(at.p.getX() + 600, at.p.getY(), at.p.getZ()); // no banner walks in the world while nobody is near
        Armies.forTestsPut(server, at.party().orElseThrow().at(at.town.hall().x() + 30, z));
        Armies.forTestsTick(server);
        helper.assertTrue(at.party().orElseThrow().roster().size() == 7 + Math.min(1, spares) && Garrisons.of(server, at.town.id()).roster().size() == 20 - Math.min(1, spares), "One of the garrison goes along, and nobody is made: " + at.party().orElseThrow().roster().size());
        for (int i = 0; i < 20; i++) Armies.forTestsTick(server);
        helper.assertTrue(Armies.number(server, at.party().orElseThrow()) < at.party().orElseThrow().roster().size() && Captains.athome(at.party().orElseThrow(), at.town), "They stay until they are well");
        Garrisons.dawn(server, at.town);
        helper.assertTrue(Armies.number(server, at.party().orElseThrow()) == at.party().orElseThrow().roster().size(), "All are well at dawn");
        for (int i = 0; i < 20; i++) Armies.forTestsTick(server);
        helper.assertTrue(!Captains.athome(at.party().orElseThrow(), at.town), "and off they go again");
        at.p.moveTo(at.p.getX() - 600, at.p.getY(), at.p.getZ());
        at.done();
    }

    /** A hero leads a caravan of their player's: it trades and pays, comes in when it is called with all it has, or is taken with its hero beaten. */
    @GameTest(template = "floor", batch = "captain_caravan", timeoutTicks = 200)
    public static void aHeroLeadsACaravan(GameTestHelper helper) {
        Place at = place(helper, "Caravanton", 0);
        var server = at.server();
        RivalCity city = at.foes(24), other = at.foes(24);
        RivalCityData.get(server).put(other.at(other.x() + 300, other.y(), other.z()));
        var keeper = new net.minecraft.world.entity.decoration.ArmorStand(helper.getLevel(), at.p.getX(), at.p.getY(), at.p.getZ());
        String small = "caravan:buy:small:" + at.id();
        Money.forget(server, at.p.getUUID(), at.town.id());
        PlayerCaravans.forTestsPress(at.p, city, at.town, keeper, small);
        helper.assertTrue(at.now().duty().equals(Duty.NONE) && !at.hero.isRemoved(), "Without money nobody goes");
        int price = dev.primordia.core.civ.CivTuning.money(CaravanRules.price(false));
        Money.earn(at.p, 2 * price, "test");
        PlayerCaravans.forTestsPress(at.p, city, at.town, keeper, "caravan:buy:small:nonsense");
        PlayerCaravans.forTestsPress(at.p, city, at.town, keeper, small);
        PlayerCaravans.forTestsPress(at.p, city, at.town, keeper, small);
        UUID id = at.now().duty().of();
        helper.assertTrue(at.now().duty().kind() == Duty.Kind.CARAVAN && at.hero.isRemoved() && Money.balance(at.p) == price, "One is out, once, with the hero: " + Money.balance(at.p));
        Roamer r = Roamers.get(server, id).orElseThrow();
        helper.assertTrue(r.roster().size() == CaravanRules.guards(city.level(), false) && Caravans.trade(server, id).money() == CaravanRules.price(false), "With its guards and what was paid");
        helper.assertTrue(Heroes.forTestsAgain(server).equals(Heroes.book(server)), "The duty is kept by a save");
        var registries = helper.getLevel().registryAccess();
        var saved = Markets.Data.get(server).save(new net.minecraft.nbt.CompoundTag(), registries);
        helper.assertTrue(saved.getCompound("Caravans").getCompound(id.toString()).hasUUID("Owner") && Markets.Data.FACTORY.deserializer().apply(saved, registries).save(new net.minecraft.nbt.CompoundTag(), registries).equals(saved), "And whose it is");

        Caravans.dawn(server, Roamers.all(server));
        double wages = PlayerCaravans.forTestsWages(r);
        helper.assertTrue(wages > 0 && Math.abs(Caravans.trade(server, id).money() - (2_900 - wages)) < 1e-6 && Money.balance(at.p) == price + dev.primordia.core.civ.CivTuning.money(100), "A tenth of what is over, and wages: " + Caravans.trade(server, id));
        helper.assertTrue(Math.abs(Caravans.trade(server, id).owner().orElseThrow().own() - 2_900) < 1e-6 && dev.primordia.neoforge.skill.Skills.value(server, at.p.getUUID(), Skill.TRADING) == 0, "That was the player's own money, and no trade profit");
        Roamers.forTestsTick(server);
        helper.assertTrue(PlayerCaravans.out(server, id), "It trades: " + PlayerCaravans.report(server, id).getString());

        int had = Money.balance(at.p);
        helper.assertTrue(Duties.give(at.p, at.id(), "call_in") && PlayerCaravans.ending(server, id), "It is called in");
        for (int i = 0; i < 200 && PlayerCaravans.out(server, id); i++) Roamers.forTestsTick(server);
        helper.assertTrue(!PlayerCaravans.out(server, id) && Money.balance(at.p) > had + 1_000 && at.now().duty().equals(Duty.NONE), "It came in with what it had: " + (Money.balance(at.p) - had));
        helper.assertTrue(CreatureStorage.get(server).stored(at.p.getUUID(), at.id()).isPresent(), "Too far off, the hero waits in Storage");

        // Taken on the road, all is lost and the hero is beaten.
        var again = CreatureStorage.release(at.p, at.id(), helper.getLevel(), at.p.blockPosition().below());
        helper.assertTrue(again != null, "The hero is out again");
        UUID next = PlayerCaravans.buy(at.p, city, at.town, at.id(), false).orElseThrow();
        had = Money.balance(at.p);
        Caravans.carriedOff(server, Roamers.get(server, next).orElseThrow());
        helper.assertTrue(at.now().duty().equals(Duty.NONE) && Money.balance(at.p) == had && Caravans.trade(server, next).owner().isEmpty(), "Nothing comes back");
        Roamers.forTestsForget(server, java.util.Set.of(city.id(), other.id()));
        Money.forget(server, at.p.getUUID(), at.town.id());
        at.done(city.id(), other.id());
    }

    /** A hero governs the town they live in or a city it holds: that place alone has something of it, and loses it with them. */
    @GameTest(template = "floor", batch = "captain_govern", timeoutTicks = 200)
    public static void heroesGovernPlaces(GameTestHelper helper) {
        Place at = place(helper, "Governton", 0);
        var server = at.server();
        UUID town = at.town.id();
        Heroes.forTestsPut(server, at.now().withSkill(Skill.PROVIDING, 240));
        helper.assertTrue(Heroes.choose(at.p, at.id(), Talent.BOOKKEEPER), "One who keeps the books");
        RivalCity city = at.foes(30), free = at.foes(30);
        RivalCityData data = RivalCityData.get(server);
        for (RivalCity c : List.of(city, free)) data.addToAtlas(town, c.id());
        data.put(data.standing(city.id(), town, 0).won(new CityStanding.Held(dev.primordia.core.civ.rival.HeldKind.PARTNER, 0, false, true), 60));
        helper.assertTrue(data.existing(city.id(), town).filter(CityStanding::holds).isPresent(), "The town holds a city");
        helper.assertTrue(!dev.primordia.neoforge.civ.CivLessons.seenTo(server, at.town, city), "Nobody has seen to it");
        String there = Duty.of(Duty.Kind.GOVERN, city.id()).asked();
        helper.assertTrue(!Duties.give(at.p, at.id(), Duty.of(Duty.Kind.GOVERN, free.id()).asked()), "Not a city that isn't theirs");
        helper.assertTrue(!Duties.give(at.p, at.id(), Duty.of(Duty.Kind.GOVERN, town).asked()), "nor the town, unless they live in it");
        helper.assertTrue(Heroes.loyalty(server, at.town, city.id()) == 0 && Heroes.income(server, at.town, city.id()) == 0, "Nothing before");
        helper.assertTrue(Duties.give(at.p, at.id(), there) && Heroes.governorOf(server, at.town, city.id()).orElseThrow().id().equals(at.id()), "They govern it");
        helper.assertTrue(dev.primordia.neoforge.civ.CivLessons.seenTo(server, at.town, city), "So it was seen to");
        var told = dev.primordia.neoforge.civ.hero.HeroDesk.view(at.p, at.id()).orElseThrow().story();
        helper.assertTrue(told.stream().anyMatch(d -> d.kind() == dev.primordia.core.tribe.KinStory.Kind.GOVERNED && d.about().equals(city.name()))
                && told.stream().anyMatch(d -> d.kind() == dev.primordia.core.tribe.KinStory.Kind.BECAME_HERO), "and their page tells of it: " + told);
        helper.assertTrue(Heroes.loyalty(server, at.town, city.id()) > 0 && Heroes.income(server, at.town, city.id()) > 0, "It has something of it");
        helper.assertTrue(Heroes.loyalty(server, at.town, town) == 0 && Heroes.income(server, at.town, town) == 0, "and nowhere else");
        helper.assertTrue(at.hero.isRemoved(), "They are away there");
        var sheet = dev.primordia.neoforge.civ.rival.CitySheets.view(at.p, at.town, city.id()).orElseThrow().getCompound("Governor");
        helper.assertTrue(sheet.getString("Name").equals(at.now().name()) && sheet.getInt("Loyalty") > 0 && sheet.getInt("Income") > 0 && sheet.getUUID("Place").equals(city.id())
                && sheet.getBoolean("May") && sheet.getBoolean("Heroes"), "The city's sheet shows them: " + sheet);
        helper.assertTrue(dev.primordia.neoforge.civ.TownSheets.view(at.p, at.town).getCompound("Governor").getString("Name").isEmpty(), "The town's shows nobody");

        CreatureEntity kin = HeroGameTests.member(helper, at.p, TribeMember.Kind.KIN, false);
        helper.assertTrue(Heroes.raise(at.p, kin.getUUID()) && Duties.give(at.p, kin.getUUID(), Duty.of(Duty.Kind.GOVERN, town).asked()), "One who lives in the town governs that");
        helper.assertTrue(Heroes.governorOf(server, at.town, town).orElseThrow().id().equals(kin.getUUID()) && !kin.isRemoved(), "and stays in it");

        int lone = dev.primordia.neoforge.civ.Moods.rows(server, at.town).stream().filter(r -> r.source() == dev.primordia.core.civ.mood.TownMood.Source.LEISURE).findFirst().orElseThrow().value() - Heroes.loyalty(server, at.town, town);
        Heroes.forTestsPut(server, Heroes.get(server, kin.getUUID()).orElseThrow().withSkill(Skill.PROVIDING, 300));
        helper.assertTrue(dev.primordia.neoforge.civ.Moods.rows(server, at.town).stream().filter(r -> r.source() == dev.primordia.core.civ.mood.TownMood.Source.LEISURE).anyMatch(r -> r.value() == lone + 2), "The town is happier");
        data.put(data.standing(city.id(), town, 0).released(0));
        helper.assertTrue(Heroes.governorOf(server, at.town, city.id()).isEmpty() && Heroes.loyalty(server, at.town, city.id()) == 0, "A lost city has none");
        Heroes.forTestsStep(at.p);
        helper.assertTrue(at.now().duty().equals(Duty.NONE), "They are free again");
        kin.discard();
        at.done(city.id(), free.id());
    }

    /** A captain on a road drives off the robbers who come for its caravans; on another road they don't. */
    @GameTest(template = "floor", batch = "captain_patrol", timeoutTicks = 200)
    public static void aPatrolDrivesRobbersOff(GameTestHelper helper) {
        Place at = place(helper, "Roadton", 30);
        var server = at.server();
        helper.assertTrue(at.hand(16), "Sixteen go");
        RivalCity one = at.foes(30), two = at.foes(30);
        Heroes.forTestsPut(server, at.now().on(Duty.of(Duty.Kind.PATROL, one.id())));
        helper.assertTrue(!Captains.drivesOff(server, at.town, two.id()), "Nobody keeps that road");
        helper.assertTrue(Captains.drivesOff(server, at.town, one.id()), "This one is kept");
        helper.assertTrue(at.now().value(Skill.CLAWS) > 0, "They learn from it");
        double before = at.party().orElseThrow().x();
        for (int i = 0; i < 40; i++) Armies.forTestsTick(server);
        helper.assertTrue(TownSavedData.get(server).get(at.town.id()).isPresent() && at.party().orElseThrow().x() != before, "They walk it");
        at.done(one.id(), two.id());
    }

    /** A city's market keeper is out of food: a player who brings some is thanked, and a hero who is sent does it for them. */
    @GameTest(template = "floor", batch = "captain_help", timeoutTicks = 200)
    public static void aCityInTroubleIsHelped(GameTestHelper helper) {
        Place at = place(helper, "Helpford", 0);
        MinecraftServer server = at.server();
        RivalCity c = at.foes(12);
        var data = RivalCityData.get(server);
        var hungry = new CityTroubles.Trouble(CityTroubles.Kind.HUNGER, CityTroubles.ITSELF, "minecraft:wheat", 32, 2);
        var thin = new CityTroubles.Trouble(CityTroubles.Kind.GUARDS, CityTroubles.ITSELF, "minecraft:iron_ingot", 12, 0);
        UUID town = at.town.id();
        var keeper = new net.minecraft.world.entity.decoration.ArmorStand(helper.getLevel(), at.p.getX(), at.p.getY(), at.p.getZ());
        helper.getLevel().addFreshEntity(keeper);
        try {
            keeper.getPersistentData().putString(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_ROLE, dev.primordia.neoforge.civ.rival.RivalCityWorld.KEEPER);
            keeper.getPersistentData().putUUID(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_CITY, c.id());
            Troubles.forTestsPut(server, c.id(), List.of(hungry, thin));
            double safe = dev.primordia.neoforge.civ.rival.Safety.of(server, c), stock = dev.primordia.neoforge.civ.rival.Markets.stock(server, c, "minecraft:wheat");
            int fund = Money.fund(server, town), likes = dev.primordia.neoforge.civ.rival.RivalCities.relation(server, c, at.town);
            at.p.getInventory().clearContent();
            at.p.getInventory().add(new ItemStack(Items.WHEAT, 31));
            dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, keeper.getId(), Troubles.GIVE);
            helper.assertTrue(Troubles.of(server, c.id()).open().size() == 2 && at.p.getInventory().countItem(Items.WHEAT) == 31, "One short is not enough");
            at.p.getInventory().add(new ItemStack(Items.WHEAT, 9));
            dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, keeper.getId(), Troubles.GIVE);
            var now = Troubles.of(server, c.id());
            helper.assertTrue(now.open().equals(List.of(thin)) && now.thanks(dev.primordia.neoforge.clock.WorldClock.day(server)).orElseThrow().town().orElseThrow().equals(town), "The market keeper is helped: " + now);
            helper.assertTrue(at.p.getInventory().countItem(Items.WHEAT) == 8 && dev.primordia.neoforge.civ.rival.Markets.stock(server, c, "minecraft:wheat") == stock + 2, "What was brought is on the shelves");
            helper.assertTrue(Money.fund(server, town) > fund && dev.primordia.neoforge.civ.rival.RivalCities.relation(server, c, at.town) > likes && dev.primordia.neoforge.civ.rival.Safety.of(server, c) == safe + hungry.drag(0),
                    "It pays, likes the town more and is safer");

            // Its captain needs iron. A hero takes some there.
            data.put(data.get(c.id()).orElseThrow().withGarrison(List.of(Squad.levies(UUID.randomUUID(), 1, c.species(), new Claimant(Claimant.CITY, c.id())))));
            String asked = Duty.help(c.id(), CityTroubles.Kind.GUARDS, 0).asked();
            Money.charge(server, town, Money.fund(server, town), "debug");
            helper.assertTrue(!Duties.give(at.p, at.id(), asked) && at.now().duty().equals(Duty.NONE), "Somebody has to pay for the iron");
            Money.earnFund(server, town, 5_000, "debug");
            helper.assertTrue(!Duties.give(at.p, at.id(), Duty.help(c.id(), CityTroubles.Kind.RAID, 0).asked()), "Nothing they weren't asked for");
            Heroes.forTestsPut(server, at.now().withSkill(dev.primordia.core.skill.Skill.LEADING, 100));
            helper.assertTrue(Duties.give(at.p, at.id(), asked) && at.hero.isRemoved() && Money.fund(server, town) == 5_000 - Troubles.price(server), "They set out with it");
            Heroes.forTestsStep(at.p);
            Duty away = at.now().duty();
            helper.assertTrue(away.kind() == Duty.Kind.HELP && away.z() == dev.primordia.neoforge.clock.WorldClock.day(server) + CityTroubles.days(100), "They are away for some days: " + away);
            helper.assertTrue(!Duties.give(at.p, at.id(), asked), "One thing at a time");
            Heroes.forTestsPut(server, at.now().on(Duty.help(c.id(), CityTroubles.Kind.GUARDS, 0)));
            Heroes.forTestsStep(at.p);
            RivalCity after = data.get(c.id()).orElseThrow();
            helper.assertTrue(at.now().duty().equals(Duty.NONE) && Troubles.of(server, c.id()).open().isEmpty() && after.roster().size() == 1 + CityTroubles.recruits(after.resting()), "The city has new guards: " + after.roster().size());
            helper.assertTrue(dev.primordia.neoforge.civ.rival.CityVoices.lean(server, c.id(), town, dev.primordia.core.civ.rival.Voice.Role.CAPTAIN) > 0, "and its captain remembers whose hero it was");
        } finally {
            keeper.discard();
            at.done(c.id());
        }
        helper.succeed();
    }

    /** A hero is sent to a city: they trade there each dawn for the town, pull back a rival at a city it holds, guard it, and come home. */
    @GameTest(template = "floor", batch = "captain_sent", timeoutTicks = 200)
    public static void aHeroIsSentToACity(GameTestHelper helper) {
        Place at = place(helper, "Sendham", 0);
        MinecraftServer server = at.server();
        var data = RivalCityData.get(server);
        UUID town = at.town.id();
        RivalCity free = at.foes(20), ours = at.foes(20);
        try {
            Money.earnFund(server, town, 50_000, "debug");
            data.addToAtlas(town, free.id());
            data.addToAtlas(town, ours.id());
            String trade = Duty.errand(HeroErrand.TRADE, free.id(), 0).asked();
            helper.assertTrue(!Duties.give(at.p, at.id(), trade) && !Heroes.canSend(server, at.town, ours.id()), "Nobody is sent from a town alone");
            data.put(data.standing(ours.id(), town, 0).won(new CityStanding.Held(dev.primordia.core.civ.rival.HeldKind.PARTNER, 0, false, true), 60));
            helper.assertTrue(Heroes.canSend(server, at.town, ours.id()) && !Heroes.canSend(server, at.town, free.id()), "With two cities one can go, but there is no route to the free one");
            helper.assertTrue(dev.primordia.neoforge.civ.CivLessons.sendable(at.p, at.town, ours.id()), "The tracker names them");
            RivalCities.addRelation(server, free.id(), town, 60, "a test");
            helper.assertTrue(TradeRoutes.open(at.p, free.id()), "The route opens");
            helper.assertTrue(!Duties.give(at.p, at.id(), trade), "Not without goods");

            var plot = new CityPlan.Plot(CityPlan.Quarter.NORTH_EAST, 1, 0);
            TownSavedData.get(server).addBuilding(town, new TownBuilding.Placed(TownBuilding.MARKET, plot, UUID.randomUUID(), true));
            var spot = dev.primordia.neoforge.civ.TownBuildings.origin(new net.minecraft.core.BlockPos(at.town.hall().x(), at.town.hall().y(), at.town.hall().z()), plot, at.town.hall().y()).above();
            helper.getLevel().setBlockAndUpdate(spot, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
            var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) helper.getLevel().getBlockEntity(spot);
            chest.setItem(0, new ItemStack(Items.SAND, 40));

            // Three dawns of trade, each paid for, and one to come home.
            helper.assertTrue(Duties.give(at.p, at.id(), trade) && at.hero.isRemoved(), "They set out");
            helper.assertTrue(!Heroes.canSend(server, at.town, ours.id()), "One at a time from two cities");
            helper.assertTrue(!dev.primordia.neoforge.civ.CivLessons.sendable(at.p, at.town, ours.id()), "and no more once one is there");
            helper.assertTrue(Heroes.errand(server, at.town, free.id()).filter(e -> e.bar() == Bar.TRADE && e.days() == 3).isPresent(), "Others can see it");
            int fund = Money.fund(server, town);
            Heroes.townDawn(server, town);
            helper.assertTrue(data.race(free.id()).at(Bar.TRADE, town) > 0 && chest.getItem(0).getCount() == 29 && TradeRoutes.doneToday(server, free.id(), town) == 1, "A small delivery: " + data.race(free.id()) + ", " + chest.getItem(0));
            helper.assertTrue(dev.primordia.neoforge.civ.CivLessons.done(at.p, dev.primordia.core.civ.CivLesson.ROUTE), "Goods a hero sold are goods that went without them");
            helper.assertTrue(at.now().duty().x() == 2 && Money.fund(server, town) != fund && at.now().value(Skill.TRADING) > 0, "Two days are left, and they learnt: " + at.now());
            HeroBook again = Heroes.forTestsAgain(server);
            helper.assertTrue(again.heroes().get(at.id()).duty().equals(at.now().duty()), "It is saved");
            Heroes.townDawn(server, town);
            Heroes.townDawn(server, town);
            helper.assertTrue(at.now().duty().equals(Duty.errand(HeroErrand.TRADE, free.id(), 0)) && Heroes.errand(server, at.town, free.id()).isEmpty(), "Their time is up: " + at.now().duty());
            helper.assertTrue(!Duties.give(at.p, at.id(), trade), "First they walk home");
            Heroes.townDawn(server, town);
            helper.assertTrue(at.now().duty().equals(Duty.NONE), "Home again");

            // At a city of the town's own the same pulls back who is winning it.
            data.setRace(ours.id(), CityRace.NONE.set(Bar.TRADE, free.id(), 7_000).set(Bar.SWAY, free.id(), 5_000));
            chest.setItem(0, new ItemStack(Items.SAND, 64));
            Heroes.forTestsPut(server, at.now().on(Duty.errand(HeroErrand.TRADE, ours.id(), 3)));
            CreatureStorage.get(server); // they are in it, or beside their player again: put them away
            if (at.p.serverLevel().getEntity(at.id()) instanceof CreatureEntity c) CreatureStorage.store(at.p, c, true);
            Heroes.townDawn(server, town);
            int fell = data.race(ours.id()).at(Bar.TRADE, free.id());
            // 8 times 4 crates over 2 cities plus 6, and half as much again since it wants sand: 6 points, or up to twice that where the town is liked.
            helper.assertTrue(fell <= 6_400 && fell >= 5_800 && data.race(ours.id()).at(Bar.TRADE, town) == 0, "The lead falls and the town takes none at home: " + fell);

            // A stage vehicle does the same for the people.
            String play = Duty.errand(HeroErrand.PERFORM, ours.id(), 0).asked();
            Heroes.forTestsPut(server, at.now().on(Duty.NONE));
            helper.assertTrue(!Duties.give(at.p, at.id(), play), "Not without a stage vehicle");
            var fleet = VehicleSavedData.get(server);
            var looks = dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT;
            var stage = dev.primordia.core.civ.vehicle.VehicleDesign.framed(FirstVehicle.Frame.STAGE.whole(looks));
            fleet.addVehicle(town, UUID.randomUUID(), "Stage", fleet.share(town, VehicleSavedData.entry(stage, "", null, 0)).orElseThrow().id());
            helper.assertTrue(Duties.give(at.p, at.id(), play), "With one they go");
            Heroes.townDawn(server, town);
            helper.assertTrue(data.race(ours.id()).at(Bar.SWAY, free.id()) < 5_000, "Its people are won back: " + data.race(ours.id()));

            // Alone they win nobody over where more drift back.
            helper.assertTrue(dev.primordia.neoforge.civ.vehicle.Preaching.heroMoves(server, ours, at.town, 1) > 0 && dev.primordia.neoforge.civ.vehicle.Preaching.heroMoves(server, free, at.town, 0.1) < 0, "Only at home does nobody drift back");

            // Called back they are home at the next dawn; on guard they count among the Defenders.
            helper.assertTrue(Duties.give(at.p, at.id(), "relieve") && at.now().duty().x() == 0, "Called back");
            Heroes.townDawn(server, town);
            int before = Defences.ofCity(server, ours.id());
            helper.assertTrue(at.now().duty().equals(Duty.NONE) && Duties.give(at.p, at.id(), Duty.errand(HeroErrand.KEEP, ours.id(), 0).asked()), "And sent to guard");
            helper.assertTrue(Defences.ofCity(server, ours.id()) >= before + 3, "It is better defended: " + before + " to " + Defences.ofCity(server, ours.id()));

            // Where the town is disliked it can go wrong.
            RivalCities.addRelation(server, free.id(), town, -90, "a test");
            Heroes.forTestsPut(server, at.now().on(Duty.errand(HeroErrand.TRADE, free.id(), 3)));
            ErrandTuning.use(ErrandTuning.read(java.util.Map.of("cold_city_cut_short", 1.0), new java.util.ArrayList<>()));
            Heroes.townDawn(server, town);
            helper.assertTrue(at.now().duty().equals(Duty.NONE) && Fainting.recovers(server, at.p.getUUID(), at.id()), "They come home hurt: " + at.now().duty() + " at " + RivalCities.relation(server, free, at.town));
            helper.getLevel().setBlockAndUpdate(spot, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        } finally {
            ErrandTuning.use(ErrandTuning.USUAL);
            at.done(free.id(), ours.id());
        }
        helper.succeed();
    }

    /** At home a hero takes soldiers of the garrison along, as many as the player says, and goes straight where they are sent. */
    @GameTest(template = "floor", batch = "captain_out", timeoutTicks = 200)
    public static void aHeroSetsOutWithSoldiersFromHome(GameTestHelper helper) {
        Place at = place(helper, "Outham", 0);
        MinecraftServer server = at.server();
        UUID town = at.town.id();
        var body = Presets.ALL.get("starter").apply(at.p.getUUID());
        Garrisons.look(server, body);
        Garrisons.forTestsPut(server, town, Roster.NONE.with(Squad.levies(UUID.randomUUID(), 10, body.id(), new Claimant(Claimant.SETTLEMENT, town)).withTroop(FOOT)));
        String there = Duty.guard(at.town.hall().x() + 60, at.town.hall().z()).asked();
        helper.assertTrue(!Duties.give(at.p, at.id(), "lead:0:" + there) && !Duties.give(at.p, at.id(), "lead:-4:" + there) && !Duties.give(at.p, at.id(), "lead:4:govern") && !Duties.give(at.p, at.id(), "lead:4"), "Only some soldiers, and only a captain's duty");
        helper.assertTrue(at.party().isEmpty() && Garrisons.of(server, town).roster().size() == 10, "Nobody has left");
        helper.assertTrue(Duties.give(at.p, at.id(), "lead:7:" + there) && at.hero.isRemoved(), "They set out");
        helper.assertTrue(at.party().orElseThrow().roster().size() == 7 && Garrisons.of(server, town).roster().size() == 3 && at.now().setOut() == 7, "Seven go and three stay: " + at.party());
        helper.assertTrue(at.now().duty().asked().equals(there), "Straight there: " + at.now().duty());
        helper.assertTrue(!Duties.give(at.p, at.id(), "lead:3:" + there), "One party each");
        at.done();
        helper.succeed();
    }
}
