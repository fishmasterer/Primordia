package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.war.Offers;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.faction.Side;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.CityTroops;
import dev.primordia.neoforge.civ.war.Recruits;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.RecruitsActionPayload;
import dev.primordia.neoforge.network.PartyHudPayload;
import dev.primordia.neoforge.network.ShortcutPayload;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.neoforge.network.RecruitsPayload;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.RivalSavedData;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

/** Hiring troops in cities, villages and tribes ({@link Recruits}). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public class RecruitGameTests {
    /** Someone with a town and an empty party, and somebody to speak to. */
    record Place(ServerPlayer p, Tribe tribe, Town town, UUID species, Entity speaker) {
        void act(boolean force, RecruitsActionPayload.Pick... picks) {
            Recruits.act(p, new RecruitsActionPayload(force, List.of(picks)));
        }

        int troops() {
            return Armies.of(p).map(x -> x.roster().size()).orElse(0);
        }

        int fund() {
            return Money.fund(p.server, town.id());
        }

        /** A city of theirs with so many citizens: under 24 it is a village. */
        RivalCity city(int citizens, int relation) {
            int x = town.hall().x(), z = town.hall().z();
            RivalCity c = new RivalCity(UUID.randomUUID(), "Dunhollow", species, 0, RivalTrait.BUILDER, town.hall().dim(), x + 40, town.hall().y(), z, 2, 2, citizens,
                    citizens < 24 ? List.of(TownBuilding.HOUSE) : java.util.Arrays.stream(TownBuilding.District.values()).map(d -> java.util.Arrays.stream(TownBuilding.values()).filter(b -> b.district == d).findFirst().orElseThrow()).toList(), Stockpile.of(Map.of(Resource.FOOD, 500L), Stockpile.DEFAULT_CAP), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
            var data = RivalCityData.get(p.server);
            data.put(c);
            data.addToAtlas(town.id(), c.id());
            data.put(data.standing(c.id(), town.id(), 0).metNow());
            stand(c, relation);
            return c;
        }

        void stand(RivalCity c, int relation) {
            RivalCities.addRelation(p.server, c.id(), town.id(), relation - RivalCities.relation(p.server, c, town), "test");
        }
    }

    static Place place(GameTestHelper helper, String name) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), name).orElseThrow();
        var body = Presets.ALL.get("starter").apply(UUID.randomUUID());
        SpeciesRegistry.get(p.server).ensureWild(body, body.name());
        Entity speaker = EntityType.ARMOR_STAND.create(helper.getLevel());
        speaker.moveTo(p.getX() + 1, p.getY(), p.getZ());
        helper.getLevel().addFreshEntity(speaker);
        return new Place(p, tribe, town, body.id(), speaker);
    }

    private static RecruitsActionPayload.Pick pick(Offers o, String who, int slot) {
        return new RecruitsActionPayload.Pick(who, slot, o.of(who).get(slot).troop());
    }

    static void done(GameTestHelper helper, Place at, UUID... places) {
        SaveCorpusWriter.snapshot(at.p.server);
        at.speaker.discard();
        for (UUID id : places) RivalCityData.get(at.p.server).forgetCity(id);
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }

    /** Troops are hired from a city's people: the better one stands with it the more of them, the fund pays, and they join the party at once with food. */
    @GameTest(template = "floor", batch = "recruits_city", timeoutTicks = 100)
    public static void aCityOffersTroops(GameTestHelper helper) {
        Place at = place(helper, "Hirewell");
        RivalCity c = at.city(45, 5);
        Recruits.openCity(at.p, c, at.speaker);
        Offers o = Recruits.forTestsOffers(at.p, c.id(), false);
        helper.assertTrue(o.by().size() == (c.size() == dev.primordia.core.civ.CitySize.VILLAGE ? 2 : 4), "Everyone who speaks for it offers troops: " + o);
        helper.assertTrue(o.by().values().stream().allMatch(l -> !l.getFirst().troop().isEmpty()), "and each has somebody: " + o);
        RecruitsPayload sent = Recruits.view(at.p, c.id(), false);
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        RecruitsPayload.STREAM_CODEC.encode(buf, sent);
        RecruitsPayload got = RecruitsPayload.STREAM_CODEC.decode(buf);
        helper.assertTrue(got.voices().equals(sent.voices()) && got.party().equals(sent.party()) && got.numbers().equals(sent.numbers()) && got.stop().equals(sent.stop()), "The screen gets all of it");
        helper.assertTrue(sent.voices().stream().map(RecruitsPayload.Voice::name).distinct().count() == sent.voices().size(), "Everyone has a name of their own");
        helper.assertTrue(sent.voices().getFirst().slots().stream().map(RecruitsPayload.Slot::needs).toList().equals(List.of(0, 10, 30)), "One place is open to anyone, and the others are not yet");

        int price = sent.voices().getFirst().slots().getFirst().price();
        Money.charge(at.p.server, at.town.id(), at.fund(), MoneyRules.WAGES);
        at.act(false, pick(o, "chief", 0));
        helper.assertTrue(at.troops() == 0, "Nobody comes for nothing");
        Money.earnFund(at.p.server, at.town.id(), 1_000_000, MoneyRules.WAGES);
        int fund = at.fund();
        at.act(false, pick(o, "chief", 1));
        helper.assertTrue(at.troops() == 0 && at.fund() == fund, "The second place needs a standing of 10");
        at.act(false, new RecruitsActionPayload.Pick("chief", 0, "nobody"));
        helper.assertTrue(at.troops() == 0 && at.fund() == fund, "Nobody is hired who isn't there");
        at.act(false, pick(o, "chief", 0));
        Party party = Armies.of(at.p).orElseThrow();
        var hired = party.roster().stacks().getFirst();
        helper.assertTrue(party.roster().size() == Offers.BAND && at.fund() == fund - price && price > 0, "Three are hired, and the fund pays " + price);
        helper.assertTrue(hired.species().equals(at.species) && hired.home().equals(new Claimant(Claimant.CITY, c.id())) && hired.troop().orElseThrow().id().equals(o.of("chief").getFirst().troop()), "of the city's own people: " + hired);
        helper.assertTrue(party.food() == 3 * RosterRules.eats(Offers.BAND), "They bring food for three days: " + party.food());
        var corner = dev.primordia.neoforge.hud.PartyHud.build(at.p);
        helper.assertTrue(corner.troops() == Offers.BAND && corner.fit() == Offers.BAND && corner.most() == Armies.most(at.p, at.town.id()) && corner.days() == RosterRules.days(party.food(), party.mouths()) && corner.near(),
                "The corner of the screen tells of them: " + corner);
        PartyHudPayload.STREAM_CODEC.encode(buf, corner);
        helper.assertTrue(PartyHudPayload.STREAM_CODEC.decode(buf).equals(corner), "and all of it arrives");
        for (ShortcutPayload.To to : ShortcutPayload.To.values()) dev.primordia.neoforge.civ.Shortcuts.open(at.p, to); // away from the Hall, and with no hero
        at.act(false, pick(o, "chief", 0));
        helper.assertTrue(at.troops() == Offers.BAND, "They can't be hired twice");
        helper.assertTrue(Recruits.forTestsOffers(at.p, c.id(), false).of("chief").getFirst().troop().isEmpty() && Recruits.forTestsReads(at.p.server), "Its place is empty until dawn, and all of it is saved");

        at.stand(c, 35);
        Offers now = Recruits.forTestsOffers(at.p, c.id(), false);
        helper.assertTrue(Recruits.view(at.p, c.id(), false).voices().getFirst().slots().stream().allMatch(s -> s.needs() == 0), "A friend is offered all of them");
        RecruitsActionPayload.Pick[] all = now.by().entrySet().stream().flatMap(e -> IntStream.range(0, Offers.SLOTS).filter(i -> !e.getValue().get(i).troop().isEmpty()).mapToObj(i -> pick(now, e.getKey(), i)))
                .limit(9).toArray(RecruitsActionPayload.Pick[]::new); // a party of 30 has room for nine more threes
        at.act(false, all);
        helper.assertTrue(at.troops() == Offers.BAND * (1 + all.length) && all.length > 1, "Take all takes " + all.length + ": " + at.troops());

        at.stand(c, -60);
        helper.assertTrue(Recruits.view(at.p, c.id(), false).stop().equals("hostile"), "Nobody serves an enemy");
        at.speaker.moveTo(at.p.getX() + 30, at.p.getY(), at.p.getZ());
        at.stand(c, 35);
        at.act(false, pick(now, "chief", 1));
        helper.assertTrue(at.troops() == Offers.BAND * (1 + all.length), "Nobody is hired from afar");
        done(helper, at, c.id());
    }

    /** A city that lost troops takes one of those who wait with each of its voices a dawn, so there are fewer to hire, and none it hadn't. */
    @GameTest(template = "floor", batch = "recruits_garrison", timeoutTicks = 100)
    public static void aCityFillsItsGarrisonFromItsVoices(GameTestHelper helper) {
        Place at = place(helper, "Refillwell");
        var server = at.p.server;
        RivalCity c = at.city(45, 5);
        int voices = Recruits.forTestsOffers(at.p, c.id(), false).by().size(), full = c.roster().size();
        long wait = waiting(at, c);
        helper.assertTrue(voices == 4 && full == c.resting() && full > 6, "A city of " + full);
        RivalCity whole = CityTroops.dawn(server, c, 1);
        helper.assertTrue(whole.roster().size() == full && waiting(at, c) == wait, "One that lacks nobody takes nobody");
        long today = dev.primordia.neoforge.clock.WorldClock.day(server);
        RivalCity robbed = whole;
        for (int i = 0; i < 6; i++) robbed = robbed.withRoster(robbed.roster().fell(robbed.roster().garrison().getFirst().id(), true, today, today));
        RivalCity one = CityTroops.dawn(server, robbed, 1);
        helper.assertTrue(robbed.roster().size() == full - 6 && one.roster().size() == full - 5 && waiting(at, c) == wait - 1, "One a dawn: " + one.roster().size() + " of " + full);
        helper.assertTrue(one.roster().garrison().stream().allMatch(s -> s.species().equals(at.species) && s.troop().filter(t -> t.tier() == s.rank().tier()).isPresent()), "All of them are troops of its people: " + one.roster().garrison());
        RivalCity later = one;
        for (int i = 0; i < 3; i++) later = CityTroops.dawn(server, later, 2);
        helper.assertTrue(later.roster().size() == full && later.guards(today) == full, "It is whole again and takes no more: " + later.roster().size());
        helper.assertTrue(CityTroops.dawn(server, one, 0).equals(one), "Nothing happens before a dawn");
        RivalCity shaken = robbed.beaten(robbed.lastDay());
        helper.assertTrue(CityTroops.dawn(server, shaken, 1).roster().size() == full - 6, "Nobody joins a city that has just been beaten");
        // Held by a town: whoever waits first at each voice is left for it.
        RivalCityData.get(server).put(RivalCityData.get(server).standing(c.id(), at.town.id(), 0).withHeld(Optional.of(new CityStanding.Held(HeldKind.OCCUPIED, 0, false, true))));
        var first = Recruits.forTestsOffers(at.p, c.id(), false).by().values().stream().map(l -> l.getFirst().troop()).toList();
        RivalCity bare = robbed.withGarrison(List.of());
        helper.assertTrue(CityTroops.dawn(server, bare, 12).roster().size() == 0, "Nobody hires in a city that was only just taken");
        RivalCityData.get(server).put(RivalCityData.get(server).standing(c.id(), at.town.id(), 0).withHeld(Optional.of(new CityStanding.Held(HeldKind.OCCUPIED, -20, false, true))));
        dev.primordia.neoforge.civ.war.HeldCities.forTestsLimit(server, c.id(), at.town.id(), 0);
        helper.assertTrue(CityTroops.dawn(server, bare, 12).roster().size() == 0, "nor where the town lets it cost nothing");
        dev.primordia.neoforge.civ.war.HeldCities.forTestsLimit(server, c.id(), at.town.id(), 5000);
        helper.assertTrue(CityTroops.dawn(server, bare, 12).roster().size() > 0, "Its governor hires within the limit");
        helper.assertTrue(Recruits.forTestsOffers(at.p, c.id(), false).by().values().stream().map(l -> l.getFirst().troop()).toList().equals(first) && waiting(at, c) == first.stream().filter(t -> !t.isEmpty()).count(), "The first of each stays for its holder: " + first);
        done(helper, at, c.id());
    }

    private static long waiting(Place at, RivalCity c) {
        return Recruits.forTestsOffers(at.p, c.id(), false).by().values().stream().flatMap(List::stream).filter(s -> !s.troop().isEmpty()).count();
    }

    /** A city that came over in peace asks half, and a village taken by force gives its troops for nothing once a day, and remembers it. */
    @GameTest(template = "floor", batch = "recruits_held", timeoutTicks = 100)
    public static void aHeldPlaceAsksLess(GameTestHelper helper) {
        Place at = place(helper, "Holdwell");
        var data = RivalCityData.get(at.p.server);
        RivalCity friend = at.city(8, 40), beaten = at.city(8, 40);
        int whole = Recruits.view(at.p, friend.id(), false).voices().getFirst().slots().getFirst().price();
        data.put(data.standing(friend.id(), at.town.id(), 0).withHeld(Optional.of(new CityStanding.Held(HeldKind.KINDRED, 0, false, true))));
        data.put(data.standing(beaten.id(), at.town.id(), 0).withHeld(Optional.of(new CityStanding.Held(HeldKind.OCCUPIED, 0, false, true))));
        RecruitsPayload cheap = Recruits.view(at.p, friend.id(), false), taken = Recruits.view(at.p, beaten.id(), false);
        helper.assertTrue(cheap.voices().size() == 2 && !cheap.force() && Math.abs(cheap.voices().getFirst().slots().getFirst().price() * 2 - whole) <= 1, "Half of " + whole + ": " + cheap.voices().getFirst().slots().getFirst().price());
        helper.assertTrue(taken.force(), "A beaten village can be made to");
        int there = (int) Recruits.forTestsOffers(at.p, beaten.id(), false).by().values().stream().flatMap(List::stream).filter(s -> !s.troop().isEmpty()).count();
        Recruits.openCity(at.p, friend, at.speaker);
        at.act(true);
        helper.assertTrue(at.troops() == 0, "A friend can't");
        Recruits.openCity(at.p, beaten, at.speaker);
        int relation = RivalCities.relation(at.p.server, beaten, at.town), fund = at.fund();
        at.act(true);
        helper.assertTrue(at.troops() == Offers.BAND * there && there > 2 && at.fund() == fund, "All of " + there + " places come for nothing: " + at.troops());
        helper.assertTrue(RivalCities.relation(at.p.server, beaten, at.town) == relation - Offers.FORCE, "and it thinks less of the town");
        helper.assertTrue(!Recruits.view(at.p, beaten.id(), false).force(), "Once a day");
        RivalCity big = at.city(45, 40);
        data.put(data.standing(big.id(), at.town.id(), 0).withHeld(Optional.of(new CityStanding.Held(HeldKind.OCCUPIED, 0, false, true))));
        helper.assertTrue(!Recruits.view(at.p, big.id(), false).force(), "Never in a city");
        done(helper, at, friend.id(), beaten.id(), big.id());
    }

    /** A tribe's chief offers its warriors to a town that isn't its enemy. */
    @GameTest(template = "floor", batch = "recruits_tribe", timeoutTicks = 100)
    public static void aTribeOffersTroops(GameTestHelper helper) {
        Place at = place(helper, "Tribewell");
        BlockPos abs = helper.absolutePos(new BlockPos(2, 1, 2));
        RivalTribe r = RivalTribe.appear(UUID.randomUUID(), at.tribe.id(), 0, "Ash", 3, at.species, Diet.OMNIVORE, 0, new Tribe.Totem(at.tribe.totem().dim(), abs.getX(), abs.getY(), abs.getZ()), 6);
        RivalSavedData.get(at.p.server).put(r);
        Money.earnFund(at.p.server, at.town.id(), 1_000_000, MoneyRules.WAGES);
        Recruits.openTribe(at.p, r, at.speaker);
        RecruitsPayload view = Recruits.view(at.p, r.id(), true);
        helper.assertTrue(view.voices().size() == 1 && view.voices().getFirst().role().equals("chief") && view.stop().isEmpty() && !view.force(), "Its chief offers them: " + view.stop());
        Offers o = Recruits.forTestsOffers(at.p, r.id(), true);
        at.act(false, pick(o, "chief", 0));
        helper.assertTrue(at.troops() == Offers.BAND && Troop.byId(o.of("chief").getFirst().troop()).isPresent(), "and three come along");
        Recruits.beaten(at.p.server, r.id(), at.town.id());
        helper.assertTrue(Recruits.view(at.p, r.id(), true).force() && Recruits.forTestsReads(at.p.server), "Beaten in a raid, it can be made to give them");
        done(helper, at);
    }

    /** A free tribe faces nobody: each town stands with it by its own deeds, and only who beat it may force it. */
    @GameTest(template = "floor", batch = "recruits_tribe_towns", timeoutTicks = 100)
    public static void aFreeTribeTellsTownsApart(GameTestHelper helper) {
        Place one = place(helper, "Firsthome"), two = place(helper, "Otherhome");
        var server = one.p.server;
        BlockPos abs = helper.absolutePos(new BlockPos(2, 1, 2));
        RivalTribe r = RivalTribe.free(UUID.randomUUID(), "Ash", 3, one.species, Diet.OMNIVORE, 0, new Tribe.Totem(one.tribe.totem().dim(), abs.getX(), abs.getY(), abs.getZ()), 6);
        RivalSavedData.get(server).put(r);
        Relations.change(server, Side.tribe(one.town.id()), Side.tribe(r.id()), 40);
        int mine = Relations.get(server, Side.tribe(one.town.id()), Side.tribe(r.id())).meter(), theirs = Relations.get(server, Side.tribe(two.town.id()), Side.tribe(r.id())).meter();
        helper.assertTrue(needs(one, r).getLast() == 0 && needs(two, r).getLast() > 0, "Only the town it likes has its last place open: " + mine + ", " + theirs);

        Recruits.beaten(server, r.id(), two.town.id());
        helper.assertTrue(!Recruits.view(one.p, r.id(), true).force() && Recruits.view(two.p, r.id(), true).force(), "Only the town that beat it may force it");
        Recruits.openTribe(two.p, r, two.speaker);
        two.act(true);
        helper.assertTrue(two.troops() > 0 && one.troops() == 0, "They go with that town");
        helper.assertTrue(Relations.get(server, Side.tribe(two.town.id()), Side.tribe(r.id())).meter() == theirs - Offers.FORCE
                && Relations.get(server, Side.tribe(one.town.id()), Side.tribe(r.id())).meter() == mine, "and that town alone answers for it");

        // What is kept for a tribe that is gone goes when the next place's day is made up.
        RivalSavedData.get(server).remove(r.id());
        RivalCity c = one.city(8, 0);
        Recruits.forTestsOffers(one.p, c.id(), false);
        helper.assertTrue(!Recruits.forTestsKeeps(server, r.id()) && Recruits.forTestsKeeps(server, c.id()), "Nothing is kept for a tribe that is gone");
        done(helper, two);
        done(helper, one, c.id());
    }

    private static List<Integer> needs(Place at, RivalTribe r) {
        return Recruits.view(at.p, r.id(), true).voices().getFirst().slots().stream().map(RecruitsPayload.Slot::needs).toList();
    }

    /** A city's tavern keeper: who looks for work, soldiers for hire once in a while, and a buyer for captives. */
    @GameTest(template = "floor", batch = "tavern", timeoutTicks = 100)
    public static void aTavernHasSoldiersForHire(GameTestHelper helper) {
        Place at = place(helper, "Alewick");
        ServerPlayer p = at.p();
        var server = p.server;
        RivalCity c = at.city(45, 20);
        var data = RivalCityData.get(server);
        helper.assertTrue(dev.primordia.neoforge.civ.rival.CityPlanning.forTestsShow(server, c.id()).isEmpty(), "Nothing before the city stands");
        data.setShown(c.id(), 0, dev.primordia.core.civ.CitySize.TOWN.ordinal() + 1);
        int ward = dev.primordia.neoforge.civ.rival.CityPlanning.forTestsShow(server, c.id()).orElseThrow();
        String id = dev.primordia.core.civ.CityGrid.WARDS.get(ward).id();
        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCityWorld.jobs(server, c, dev.primordia.core.civ.CitySize.TOWN).contains(Map.entry(id, "Tavern keeper")), "Its keeper is at work");
        var keeper = new net.minecraft.world.entity.decoration.ArmorStand(helper.getLevel(), p.getX(), p.getY(), p.getZ());
        helper.getLevel().addFreshEntity(keeper);
        keeper.getPersistentData().putUUID(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_CITY, c.id());
        keeper.getPersistentData().putString(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_ROLE, "worker:" + id);

        Money.forget(server, p.getUUID(), at.town().id());
        var band = Recruits.band(p, c, at.town()).orElseThrow();
        int before = Armies.of(p).map(x -> x.roster().size()).orElse(0);
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, keeper.getId(), "folk:band");
        helper.assertTrue(Armies.of(p).map(x -> x.roster().size()).orElse(0) == before && Recruits.band(p, c, at.town()).isPresent(), "Nobody for nothing");
        Money.earnFund(server, at.town().id(), band.price() + 10, MoneyRules.WAGES);
        int fund = Money.fund(server, at.town().id());
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, keeper.getId(), "folk:band");
        helper.assertTrue(Armies.of(p).map(x -> x.roster().size()).orElse(0) == before + band.count() && Money.fund(server, at.town().id()) == fund - band.price(), "All of them join, for their price: " + band);
        helper.assertTrue(Recruits.band(p, c, at.town()).isEmpty(), "Once");
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, keeper.getId(), "folk:news");
        helper.assertTrue(dev.primordia.neoforge.civ.hero.HeroDesk.waiting(p).isPresent(), "And somebody looks for work, whom the keeper can speak for");
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, keeper.getId(), "folk:hero");
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, keeper.getId(), "folk:captives");
        keeper.discard();
        data.setShown(c.id(), 0, 0);
        done(helper, at, c.id());
    }

    /** The gang's leader in a city's back street: a job for any town, and thugs who come into the yard for a fight. */
    @GameTest(template = "floor", batch = "gang", timeoutTicks = 100)
    public static void aGangLeaderHasJobsAndTrouble(GameTestHelper helper) {
        Place at = place(helper, "Mudwick");
        ServerPlayer p = at.p();
        var server = p.server;
        RivalCity c = at.city(45, 20);
        var data = RivalCityData.get(server);
        data.setShown(c.id(), 0, dev.primordia.core.civ.CitySize.TOWN.ordinal() + 1);
        int tavern = dev.primordia.neoforge.civ.rival.CityPlanning.forTestsShow(server, c.id()).orElseThrow();
        int ward = dev.primordia.neoforge.civ.rival.CityPlanning.shownBackStreet(server, c.id()).orElseThrow();
        String id = dev.primordia.core.civ.CityGrid.WARDS.get(ward).id();
        helper.assertTrue(ward != tavern && dev.primordia.neoforge.civ.rival.RivalCityWorld.jobs(server, c, dev.primordia.core.civ.CitySize.TOWN).contains(Map.entry(id, "Gang leader")), "The leader is there");
        var leader = new net.minecraft.world.entity.decoration.ArmorStand(helper.getLevel(), p.getX(), p.getY(), p.getZ());
        helper.getLevel().addFreshEntity(leader);
        leader.getPersistentData().putUUID(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_CITY, c.id());
        leader.getPersistentData().putString(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_ROLE, "worker:" + id);
        Money.forget(server, p.getUUID(), at.town().id());
        var was = server.getWorldData().getDifficulty();
        server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
        var kinds = new java.util.HashSet<dev.primordia.core.civ.rival.GangRules.Kind>();
        for (int n = 0; n < 40 && kinds.size() < 2; n++) {
            var job = dev.primordia.neoforge.civ.rival.CityGang.job(server, c, at.town()).orElseThrow();
            int fund = Money.fund(server, at.town().id());
            if (kinds.add(job.kind())) {
                if (job.kind() == dev.primordia.core.civ.rival.GangRules.Kind.BRING) {
                    dev.primordia.neoforge.civ.rival.CityTalk.act(p, leader.getId(), "folk:gang_give");
                    helper.assertTrue(Money.fund(server, at.town().id()) == fund, "Nothing for nothing");
                    p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(job.item())), job.count()));
                    dev.primordia.neoforge.civ.rival.CityTalk.act(p, leader.getId(), "folk:gang_give");
                } else {
                    dev.primordia.neoforge.civ.rival.CityTalk.act(p, leader.getId(), "folk:gang_fight");
                    var thugs = dev.primordia.neoforge.civ.rival.CityGang.forTestsThugs(at.town().id());
                    helper.assertTrue(thugs.size() == 3, "Three come for one: " + thugs.size());
                    dev.primordia.neoforge.civ.rival.CityGang.forTestsStep(server);
                    helper.assertTrue(Money.fund(server, at.town().id()) == fund, "Not before they are beaten");
                    thugs.forEach(net.minecraft.world.entity.LivingEntity::kill);
                    dev.primordia.neoforge.civ.rival.CityGang.forTestsStep(server);
                }
                helper.assertTrue(Money.fund(server, at.town().id()) > fund, "The fund is paid for " + job);
                helper.assertTrue(dev.primordia.neoforge.civ.rival.CityGang.job(server, c, at.town()).isEmpty(), "Once in a few days");
            }
            var towns = dev.primordia.neoforge.civ.TownSavedData.get(server);
            for (int d = 0, w = (int) dev.primordia.core.civ.rival.CityMissions.window(towns.onlineDays(at.town().id())); d < 30 && dev.primordia.core.civ.rival.CityMissions.window(towns.onlineDays(at.town().id())) == w; d++) towns.tickOnlineDay(at.town().id());
        }
        helper.assertTrue(kinds.size() == 2, "Both kinds came up");
        server.setDifficulty(was, true);
        leader.discard();
        data.setShown(c.id(), 0, 0);
        done(helper, at, c.id());
    }

    /** A city's jailer gives the town its people back for their price. */
    @GameTest(template = "floor", batch = "city_jail", timeoutTicks = 100)
    public static void aJailerSellsTheTownItsPeopleBack(GameTestHelper helper) {
        Place at = place(helper, "Barwick");
        ServerPlayer p = at.p();
        var server = p.server;
        RivalCity c = at.city(45, 20);
        var data = RivalCityData.get(server);
        data.setShown(c.id(), 0, dev.primordia.core.civ.CitySize.TOWN.ordinal() + 1);
        dev.primordia.neoforge.civ.rival.CityPlanning.forTestsShow(server, c.id());
        int ward = dev.primordia.neoforge.civ.rival.CityPlanning.shown(server, c.id(), dev.primordia.core.civ.CityWards.Kind.JAIL).orElseThrow();
        String id = dev.primordia.core.civ.CityGrid.WARDS.get(ward).id();
        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCityWorld.jobs(server, c, dev.primordia.core.civ.CitySize.TOWN).contains(Map.entry(id, "Jailer")), "The jailer is there");
        dev.primordia.neoforge.civ.rival.CityPlanning.forTestsShow(server, c.id());
        helper.assertTrue(dev.primordia.neoforge.civ.rival.CityPlanning.shown(server, c.id(), dev.primordia.core.civ.CityWards.Kind.JAIL).orElseThrow() == ward, "And the jail stays where it is");
        var jailer = new net.minecraft.world.entity.decoration.ArmorStand(helper.getLevel(), p.getX(), p.getY(), p.getZ());
        helper.getLevel().addFreshEntity(jailer);
        jailer.getPersistentData().putUUID(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_CITY, c.id());
        jailer.getPersistentData().putString(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_ROLE, "worker:" + id);
        Money.forget(server, p.getUUID(), at.town().id());
        dev.primordia.neoforge.civ.war.CityCaptives.forTestsHold(server, c, at.town(), 6);
        int price = dev.primordia.neoforge.civ.war.CityCaptives.price(server, c.id(), at.town().id());
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, jailer.getId(), "folk:free");
        helper.assertTrue(dev.primordia.neoforge.civ.war.CityCaptives.held(server, c.id(), at.town().id()) == 6, "Nobody for nothing");
        Money.earnFund(server, at.town().id(), price, MoneyRules.WAGES);
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, jailer.getId(), "folk:free");
        helper.assertTrue(dev.primordia.neoforge.civ.war.CityCaptives.held(server, c.id(), at.town().id()) == 0 && dev.primordia.neoforge.civ.war.Garrisons.of(server, at.town().id()).roster().size() == 6, "All six are home");
        jailer.discard();
        data.setShown(c.id(), 0, 0);
        done(helper, at, c.id());
    }

    /** Lords a town holds sit in the jail of a city of its own, and are ransomed at the jailer or let go in their cell. */
    @GameTest(template = "floor", batch = "city_jail_lords", timeoutTicks = 100)
    public static void lordsATownHoldsSitInItsJail(GameTestHelper helper) {
        Place at = place(helper, "Lockwick");
        ServerPlayer p = at.p();
        var server = p.server;
        RivalCity c = at.city(45, 20), one = at.city(400, 20), two = at.city(800, 20);
        var data = RivalCityData.get(server);
        data.setShown(c.id(), 0, dev.primordia.core.civ.CitySize.TOWN.ordinal() + 1);
        dev.primordia.neoforge.civ.rival.CityPlanning.forTestsShow(server, c.id());
        dev.primordia.neoforge.civ.rival.RivalCities.join(server, c.id(), at.town().id(), dev.primordia.core.civ.rival.HeldKind.OCCUPIED, 50);
        for (RivalCity x : List.of(one, two)) dev.primordia.neoforge.civ.war.LordCaptives.take(server, x.id(), at.town());
        helper.assertTrue(dev.primordia.neoforge.civ.war.LordCaptives.held(server, at.town().id()).size() == 2, "Both are held");
        java.util.function.Supplier<List<Entity>> cells = () -> {
            for (int i = 0; i < 2; i++) dev.primordia.neoforge.civ.rival.RivalCityWorld.forTestsHall(helper.getLevel(), c);
            return List.copyOf(dev.primordia.neoforge.civ.rival.RivalCityWorld.folk(server, c.id()).stream().filter(e -> e.getPersistentData().getString(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_ROLE).startsWith("cell:")).toList());
        };
        var in = cells.get();
        helper.assertTrue(in.size() == 2 && in.get(0).distanceTo(in.get(1)) > 2, "Each in a cell of their own: " + in.size());

        int ward = dev.primordia.neoforge.civ.rival.CityPlanning.shown(server, c.id(), dev.primordia.core.civ.CityWards.Kind.JAIL).orElseThrow();
        var jailer = new net.minecraft.world.entity.decoration.ArmorStand(helper.getLevel(), p.getX(), p.getY(), p.getZ());
        helper.getLevel().addFreshEntity(jailer);
        jailer.getPersistentData().putUUID(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_CITY, c.id());
        jailer.getPersistentData().putString(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_ROLE, "worker:" + dev.primordia.core.civ.CityGrid.WARDS.get(ward).id());
        // What a button is called fits on the wire, both ways: an id too long would throw the player off the server.
        var talk = new dev.primordia.neoforge.network.CityTalkPayload(1, c.id().toString(), net.minecraft.network.chat.Component.literal("?"), net.minecraft.network.chat.Component.literal("?"), List.of(),
                dev.primordia.neoforge.civ.rival.WarTalk.peace(p, one, at.town()));
        helper.assertTrue(talk.actions().stream().anyMatch(a -> a.id().equals("captive:ransom:" + one.id())), "Their own side pays for them");
        var wire = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), server.registryAccess());
        dev.primordia.neoforge.network.CityTalkPayload.STREAM_CODEC.encode(wire, talk);
        helper.assertTrue(dev.primordia.neoforge.network.CityTalkPayload.STREAM_CODEC.decode(wire).actions().equals(talk.actions()), "The page arrives whole");
        for (var a : talk.actions()) {
            var pressed = new dev.primordia.neoforge.network.CityTalkActionPayload(1, a.id());
            dev.primordia.neoforge.network.CityTalkActionPayload.STREAM_CODEC.encode(wire, pressed);
            helper.assertTrue(dev.primordia.neoforge.network.CityTalkActionPayload.STREAM_CODEC.decode(wire).equals(pressed), "and so does a press");
        }
        int had = Money.fund(server, at.town().id());
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, jailer.getId(), "captive:ransom:" + one.id());
        helper.assertTrue(Money.fund(server, at.town().id()) > had && !dev.primordia.neoforge.civ.war.LordCaptives.captive(server, one.id()), "Ransomed at the jailer");
        in = cells.get();
        helper.assertTrue(in.size() == 1, "and gone from the cell: " + in.size());
        p.moveTo(in.get(0).position());
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, in.get(0).getId(), "captive:free:" + two.id());
        helper.assertTrue(!dev.primordia.neoforge.civ.war.LordCaptives.captive(server, two.id()) && cells.get().isEmpty(), "Let go in the cell");
        jailer.discard();
        dev.primordia.neoforge.civ.rival.RivalCityWorld.forTestsHide(server, c.id());
        dev.primordia.neoforge.civ.war.LordCaptives.forTestsForget(server, java.util.Set.of(one.id(), two.id()));
        data.setShown(c.id(), 0, 0);
        done(helper, at, c.id(), one.id(), two.id());
    }
}
