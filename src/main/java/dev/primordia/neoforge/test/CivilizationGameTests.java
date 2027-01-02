package dev.primordia.neoforge.test;

import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.Leaders;
import dev.primordia.neoforge.civ.war.Clans;
import dev.primordia.core.civ.clan.Standing;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.CityBargain;
import dev.primordia.core.civ.rival.ChiefTalk;
import dev.primordia.core.civ.rival.CityDealings;
import dev.primordia.core.civ.rival.CityDemands;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.WarMap;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Bargains;
import dev.primordia.neoforge.civ.rival.Atlas;
import dev.primordia.neoforge.civ.rival.CityLooks;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.CityTalk;
import dev.primordia.neoforge.civ.rival.Dealings;
import dev.primordia.neoforge.civ.rival.Demands;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.core.civ.rival.WayIn;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.neoforge.civ.rival.Opinions;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.RivalMinds;
import dev.primordia.neoforge.civ.rival.WarMaps;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.OpenAtlasPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Rival cities that stand together under one ruler ({@code docs/civilizations.md}). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class CivilizationGameTests {
    private CivilizationGameTests() {}

    /** Far from every other test's cities. */
    private static final int AWAY = 60000;

    static Town town(GameTestHelper helper, UUID leader, int x) {
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2)).offset(x, 0, 0);
        Town t = new Town(UUID.randomUUID(), leader, "Wheelby", new Town.Hall(helper.getLevel().dimension().location().toString(), hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
        TownSavedData.get(helper.getLevel().getServer()).put(t);
        return t;
    }

    static RivalCity city(GameTestHelper helper, Town t, String name, int x, int citizens) {
        return city(helper, t, name, x, citizens, RivalTrait.BUILDER, 0);
    }

    private static RivalCity city(GameTestHelper helper, Town t, String name, int x, int citizens, RivalTrait trait, int colour) {
        BlockPos c = helper.absolutePos(new BlockPos(2, 1, 2)).offset(AWAY + x, 0, 0);
        RivalCity city = new RivalCity(UUID.randomUUID(), name, UUID.randomUUID(), colour, trait, helper.getLevel().dimension().location().toString(), c.getX(), c.getY(), c.getZ(), 2, 2, citizens,
                List.of(TownBuilding.HOUSE), Stockpile.of(Map.of(Resource.FOOD, 500L), Stockpile.DEFAULT_CAP), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        var data = RivalCityData.get(helper.getLevel().getServer());
        data.put(city);
        data.addToAtlas(t.id(), city.id());
        data.put(data.standing(city.id(), t.id(), 0).metNow());
        return city;
    }

    static void cleanUp(GameTestHelper helper, Town t) {
        var server = helper.getLevel().getServer();
        SaveCorpusWriter.snapshot(server); // no-op unless writing the save corpus
        TownSavedData.get(server).remove(t.id());
        var data = RivalCityData.get(server);
        for (UUID id : List.copyOf(data.atlas(t.id()))) {
            RivalCityWorld.forget(server, id);
            RivalActs.Data.get(server).forget(id);
        }
        data.forgetTown(t.id());
    }

    private static int relation(GameTestHelper helper, RivalCity c, Town t) {
        return RivalCities.relation(helper.getLevel().getServer(), c, t);
    }

    @GameTest(template = "floor", batch = "civilizations_found")
    public static void anOldWorldsCitiesAreGroupedOnce(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY);
        try {
            List<RivalCity> cities = new ArrayList<>();
            for (int i = 0; i < 8; i++) cities.add(city(helper, t, "City " + i, 200 * i, 10 + i));
            var data = RivalCityData.get(server);
            RivalCity held = cities.get(0), a = cities.get(6), b = cities.get(7);
            RivalCities.join(server, held.id(), t.id(), HeldKind.JOINED, 60);
            data.put(data.standing(a.id(), t.id(), 0).withTreaty(true));
            Civilizations.ensure(server, cities);
            helper.assertTrue(Civilizations.of(server, held.id()).isEmpty() && Civilizations.isSeat(server, held.id()), "A city a town holds already is left out");
            List<Civilization> made = cities.stream().skip(1).map(c -> Civilizations.of(server, c.id()).orElseThrow()).distinct().toList();
            helper.assertTrue(made.size() == 3 && made.stream().mapToInt(c -> c.members().size()).sum() == 7, "The other 7 make three: " + made);
            helper.assertTrue(Civilizations.together(server, a.id(), b.id()) && Civilizations.seat(server, a.id()).equals(b.id()), "The two at the end stand together, the larger rules");
            helper.assertTrue(Dealings.treaty(server, a.id(), t.id()) && Dealings.treaty(server, b.id(), t.id()) && !data.standing(a.id(), t.id(), 0).treaty(),
                    "The treaty one of them had is the ruler's now, and holds for both");

            RivalCity late = city(helper, t, "Late", 3000, 90), later = city(helper, t, "Later", 3100, 10);
            cities.addAll(List.of(late, later));
            Civilizations.ensure(server, cities);
            helper.assertTrue(cities.stream().skip(1).limit(7).map(c -> Civilizations.of(server, c.id()).orElseThrow()).distinct().toList().equals(made), "Nobody is grouped twice");
            helper.assertTrue(Civilizations.of(server, late.id()).filter(c -> c.cities().size() == 2 && c.has(later.id())).isPresent(), "Cities that come later make their own");

            var saved = Civilizations.Data.KIND.get(server).save(new CompoundTag(), helper.getLevel().registryAccess());
            var back = Civilizations.Data.FACTORY.deserializer().apply(saved, helper.getLevel().registryAccess());
            helper.assertTrue(back.get().all().equals(Civilizations.all(server)) && back.get().apart().contains(held.id()), "All of it is saved");
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** A ruler dies, and the lords choose the next: what was agreed goes along (docs/clans.md). */
    @GameTest(template = "floor", batch = "civilizations_opinion")
    public static void aNationHasOneMind(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY);
        try {
            List<RivalCity> all = new ArrayList<>();
            for (int i = 0; i < 4; i++) all.add(city(helper, t, "City " + i, 150 * i, 10 + i));
            RivalCity far = city(helper, t, "Far", 9000, 30);
            // An old world: a number for each city, and the cities in no civilization yet.
            Opinions.forTestsOld(server, t.id(), Map.of(all.get(0).id(), -60, all.get(1).id(), 25, far.id(), 40));
            helper.assertTrue(Opinions.of(server, all.get(0).id(), t.id()) == -60 && Opinions.of(server, all.get(1).id(), t.id()) == 25, "Alone, each keeps its own");
            Civilizations.ensure(server, all);
            Civilizations.ensure(server, List.of(far));
            Civilization v = Civilizations.of(server, all.get(0).id()).orElseThrow();
            helper.assertTrue(v.cities().size() >= 2 && !v.has(far.id()), "The near ones stand together: " + v);
            int with = v.has(all.get(1).id()) ? -17 : -60;
            for (UUID c : v.cities()) helper.assertTrue(Opinions.of(server, c, t.id()) == with, "One mind, the average of those that had met the town: " + Opinions.of(server, c, t.id()) + " for " + with);
            helper.assertTrue(Opinions.of(server, v.id(), t.id()) == with && Opinions.of(server, far.id(), t.id()) == 40, "Asked by the civilization's id too; the far one keeps its own");

            UUID one = v.cities().get(0), two = v.cities().get(1);
            Opinions.change(server, one, t.id(), 10);
            helper.assertTrue(Opinions.of(server, two, t.id()) == with + 10, "A deed done to one is known to all");
            RivalCities.addRelation(server, two, t.id(), 5, "test");
            helper.assertTrue(Opinions.of(server, one, t.id()) == with + 15 && Opinions.apiece(server, v.cities(), far.id()).size() == 1 && Opinions.apiece(server, v.cities(), one).isEmpty(), "and counts once");

            // Its capital moves, and the mind stays.
            Civilizations.crown(server, v.id(), v.cities().stream().filter(c -> !c.equals(v.capital())).findFirst().orElseThrow());
            helper.assertTrue(Opinions.of(server, v.id(), t.id()) == with + 15, "Another capital, the same mind");

            // A town takes one: it goes on from what they all thought, by itself.
            RivalCities.join(server, one, t.id(), HeldKind.JOINED, 60);
            helper.assertTrue(Civilizations.of(server, one).isEmpty(), "Out of its civilization");
            int took = Opinions.of(server, one, t.id()), rest = Opinions.of(server, two, t.id());
            helper.assertTrue(took == with + 15 && rest == with + 15, "Both as before: " + took + ", " + rest);
            Opinions.change(server, one, t.id(), 30);
            helper.assertTrue(Opinions.of(server, two, t.id()) == rest, "What the town does for its own is nothing to the rest");
            helper.assertTrue(dev.primordia.neoforge.faction.Relations.data(server).sides(dev.primordia.core.faction.Side.CITY).isEmpty(), "No city has a number of its own: one written by mistake would be averaged away at the next load");
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "civilizations_defenders")
    public static void aCitysDefendersAndItsThreeWays(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY);
        try {
            RivalCity c = city(helper, t, "Defended", 0, 20);
            var made = dev.primordia.neoforge.civ.war.Defences.city(server, c.id()).orElseThrow();
            int all = dev.primordia.neoforge.civ.war.Defences.ofCity(server, c.id());
            helper.assertTrue(made.soldiers() == c.guards(0) && made.citizens() == 20 && all == made.sum() && all >= c.guards(0) + 1, "Its garrison and a few of its people: " + made + ", " + all);
            helper.assertTrue(dev.primordia.neoforge.civ.war.Defences.of(server, t.id()) >= 0 && dev.primordia.neoforge.civ.war.Defences.ofCity(server, t.id()) == 0, "A town is no city");
            helper.assertTrue(dev.primordia.neoforge.civ.war.Defences.holds(server, t.id()).isEmpty(), "No raid is announced");
            // Who is laid up defends nothing.
            RivalCityData.get(server).put(c.withHurt(3, 99999, 0));
            helper.assertTrue(dev.primordia.neoforge.civ.war.Defences.ofCity(server, c.id()) < all, "Fewer while three are hurt");
            var ways = dev.primordia.neoforge.civ.rival.WaysIn.of(server, c.id(), t.id());
            helper.assertTrue(ways.get(Bar.FORCE) == WayIn.SHUT, "A town with no soldiers has no way in by Force: " + ways);
            setRelation(helper, c, t, 30);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.WaysIn.of(server, c.id(), t.id()).get(Bar.TRADE) == WayIn.OPEN, "A friend may trade");
            setRelation(helper, c, t, -30);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.WaysIn.of(server, c.id(), t.id()).get(Bar.TRADE) == WayIn.SHUT, "Who it dislikes may not");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.WaysIn.of(server, UUID.randomUUID(), t.id()).values().stream().allMatch(w -> w == WayIn.SHUT), "No such city");
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "civilizations_crown")
    public static void lordsChooseWhoRules(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY);
        try {
            List<RivalCity> cities = new ArrayList<>();
            for (int i = 0; i < 3; i++) cities.add(city(helper, t, "City " + i, 200 * i, 10 + i));
            Civilizations.ensure(server, cities);
            Civilization v = Civilizations.of(server, cities.get(0).id()).orElseThrow();
            helper.assertTrue(v.cities().size() >= 2, "They stand together: " + v);
            var data = RivalCityData.get(server);
            UUID was = v.capital(), next = v.cities().stream().filter(id -> !id.equals(was)).findFirst().orElseThrow();
            data.put(data.standing(was, t.id(), 0).withTreaty(true));

            // The old family is the strongest: it goes on.
            Clans.forTestsStanding(server, was, new Standing(9000, 200));
            Clans.forTestsStanding(server, next, new Standing(60, 200));
            Leaders.forTestsFall(server, was);
            helper.assertTrue(Civilizations.seat(server, next).equals(was) && Clans.forTestsVotes(server).stream().anyMatch(x -> x.crown() && x.side().equals(v.id())), "The heir rules until they vote");
            Clans.forTestsVote(server);
            helper.assertTrue(Civilizations.seat(server, next).equals(was) && Clans.forTestsVotes(server).stream().noneMatch(x -> x.side().equals(v.id())), "And goes on ruling");

            // Another is by far the strongest now.
            UUID side = RealmWars.side(server, was);
            Clans.forTestsStanding(server, was, new Standing(60, 200));
            for (UUID id : v.cities()) if (!id.equals(was)) Clans.forTestsStanding(server, id, new Standing(id.equals(next) ? 9000 : 60, 200));
            Leaders.forTestsFall(server, was);
            Clans.forTestsVote(server);
            helper.assertTrue(v.cities().stream().allMatch(id -> Civilizations.seat(server, id).equals(next)), "The crown goes to the strongest");
            helper.assertTrue(Dealings.treaty(server, was, t.id()) && data.standing(next, t.id(), 0).treaty() && !data.standing(was, t.id(), 0).treaty(), "The treaty is the new ruler's");
            helper.assertTrue(RealmWars.side(server, was).equals(side) && Civilizations.of(server, was).orElseThrow().reign() == v.reign() + 1, "It is the same side, under its next ruler");
        } finally {
            Leaders.forTestsForget(server, java.util.Set.copyOf(RivalCityData.get(server).atlas(t.id())));
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "civilizations_fall")
    public static void aCapitalFallsAndTheNextCityRules(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY), other = town(helper, UUID.randomUUID(), AWAY + 100);
        try {
            RivalCity a = city(helper, t, "Fernhaven", 0, 40), b = city(helper, t, "Holt", 200, 20), c = city(helper, t, "Oldmoor", 400, 10);
            var data = RivalCityData.get(server);
            for (RivalCity x : List.of(a, b, c)) data.addToAtlas(other.id(), x.id());
            Civilizations.ensure(server, List.of(a, b, c));
            UUID civ = Civilizations.of(server, a.id()).orElseThrow().id();
            helper.assertTrue(Civilizations.isSeat(server, a.id()) && Civilizations.together(server, a.id(), c.id()), "Three cities, the largest rules");
            data.put(data.standing(a.id(), other.id(), 0).withTreaty(true));
            RivalActs.Data.get(server).putNemesis(a.id(), t.id(), 5, 1);
            RivalActs.Data.get(server).putNemesis(c.id(), a.id(), 5, 1);
            helper.assertTrue(RivalMinds.nemesis(server, b.id()).filter(t.id()::equals).isPresent(), "Its nemesis is theirs");

            RivalCities.join(server, a.id(), t.id(), HeldKind.OCCUPIED, 60);
            helper.assertTrue(Civilizations.of(server, a.id()).isEmpty() && Civilizations.seat(server, c.id()).equals(b.id()) && Civilizations.of(server, b.id()).orElseThrow().reign() == 1, "The capital is won, so the next city rules");
            helper.assertTrue(Dealings.treaty(server, c.id(), other.id()) && Dealings.treaty(server, b.id(), other.id()) && !data.standing(a.id(), other.id(), 0).treaty(), "Its treaties carry on");
            helper.assertTrue(RivalMinds.nemesis(server, c.id()).filter(t.id()::equals).isPresent(), "And so does the grudge");

            RivalCities.leave(server, a.id(), t.id(), 0, "test");
            helper.assertTrue(Civilizations.of(server, a.id()).filter(v -> v.id().equals(civ)).isPresent() && Civilizations.seat(server, a.id()).equals(b.id()), "Free again, it comes home under the new ruler");

            for (RivalCity x : List.of(a, b, c)) RivalCities.join(server, x.id(), t.id(), HeldKind.JOINED, 60);
            helper.assertTrue(Civilizations.all(server).stream().anyMatch(v -> v.id().equals(civ) && v.fallen() && v.lost().size() == 3), "With no city left it has fallen, and is remembered");
            RivalCities.leave(server, c.id(), t.id(), 0, "test");
            helper.assertTrue(Civilizations.of(server, c.id()).isEmpty() && Civilizations.isSeat(server, c.id()) && !Dealings.treaty(server, c.id(), other.id()), "A city freed after that stands alone, with no old treaty");
        } finally {
            cleanUp(helper, other);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "civilizations_deal")
    public static void aRulerDealsForAllItsCities(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY);
        try {
            RivalCity a = city(helper, t, "Fernhaven", 0, 60), b = city(helper, t, "Holt", 100, 20);
            RivalCity x = city(helper, t, "Oldmoor", 600, 40), y = city(helper, t, "Reedvale", 700, 10);
            Civilizations.ensure(server, List.of(a, b, x, y));
            helper.assertTrue(Civilizations.together(server, a.id(), b.id()) && Civilizations.together(server, x.id(), y.id()) && !Civilizations.together(server, b.id(), x.id()), "Two civilizations of two");
            for (RivalCity c : List.of(a, b, x, y)) RivalActs.Data.get(server).putNemesis(c.id(), null, 100, 1);

            RivalCities.addRelation(server, b.id(), t.id(), 200, "test");
            helper.assertTrue(!war(p, b, t, x) && Dealings.pact(server, b.id(), t.id()).isEmpty(), "A city that isn't the capital makes no pact");
            RivalCities.addRelation(server, a.id(), t.id(), 200, "test");
            helper.assertTrue(war(p, a, t, x), "The ruler agrees");
            helper.assertTrue(Dealings.pact(server, b.id(), t.id()).filter(o -> o.id().equals(x.id())).isPresent() && Dealings.treaty(server, b.id(), t.id()), "What the ruler agrees holds for its other city");
            RivalCities.join(server, x.id(), t.id(), HeldKind.JOINED, 60);
            helper.assertTrue(Dealings.pact(server, a.id(), t.id()).filter(o -> o.id().equals(y.id())).isPresent(), "The pact goes on against the cities that are left");
            RivalCities.join(server, y.id(), t.id(), HeldKind.JOINED, 60);
            helper.assertTrue(Dealings.pact(server, a.id(), t.id()).isEmpty() && Dealings.treaty(server, a.id(), t.id()), "And ends with the last of them; the treaty stays");

            int ruler = relation(helper, a, t);
            RivalCities.attacked(server, b.id(), t.id());
            helper.assertTrue(!Dealings.treaty(server, a.id(), t.id()) && relation(helper, a, t) <= ruler - 50 + 10, "Besieging one of them breaks the ruler's treaty: " + ruler + " to " + relation(helper, a, t));
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "civilizations_raid")
    public static void aCityNeverRaidsItsOwn(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY + 5000);
        try {
            RivalCity a = city(helper, t, "Ironwatch", 0, 60).withTrait(RivalTrait.MARTIAL), b = city(helper, t, "Holt", 100, 10);
            RivalCityData.get(server).put(a);
            Civilizations.ensure(server, List.of(a, b));
            RivalActs.act(server, a, WorldClock.day(server));
            helper.assertTrue(RivalCityData.get(server).get(b.id()).orElseThrow().amount(Resource.FOOD) == 500, "Its own neighbour is left alone");
            RivalMinds.forTestsDawn(server, a);
            helper.assertTrue(RivalMinds.nemesis(server, a.id()).filter(b.id()::equals).isEmpty(), "And is never its nemesis");
            RivalCity c = city(helper, t, "Oldmoor", 200, 10);
            RivalActs.act(server, a, WorldClock.day(server) + 3);
            helper.assertTrue(RivalCityData.get(server).get(c.id()).orElseThrow().amount(Resource.FOOD) < 500 && RivalCityData.get(server).get(b.id()).orElseThrow().amount(Resource.FOOD) == 500, "It goes for a stranger instead");
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    private static void setRelation(GameTestHelper helper, RivalCity c, Town t, int to) {
        RivalCities.addRelation(helper.getLevel().getServer(), c.id(), t.id(), to - relation(helper, c, t), "test");
    }

    @GameTest(template = "floor", batch = "civilizations_tribute")
    public static void aTownDemandsTributeOfAWeakerSide(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY), other = town(helper, UUID.randomUUID(), AWAY + 100);
        try {
            RivalCity big = city(helper, t, "Bigholm", 0, 200), a = city(helper, t, "Fernhaven", 300, 12), b = city(helper, t, "Holt", 400, 8);
            RivalCity x = city(helper, t, "Oldmoor", 700, 10), h = city(helper, t, "Farcry", 900, 4, RivalTrait.HERMIT, 0);
            var data = RivalCityData.get(server);
            var towns = TownSavedData.get(server);
            Civilizations.ensure(server, List.of(a, b));
            for (RivalCity c : List.of(a, x)) RivalActs.Data.get(server).putNemesis(c.id(), null, 100, 1);
            helper.assertFalse(Demands.canDemand(server, a, t), "A small town demands nothing");
            RivalCities.join(server, big.id(), t.id(), HeldKind.JOINED, 60);
            helper.assertTrue(Demands.canDemand(server, a, t) && Demands.canDemand(server, x, t), "With a strong city of its own it can");
            helper.assertFalse(Demands.canDemand(server, b, t) || Demands.canDemand(server, h, t) || Demands.canDemand(server, big, t), "Only of a ruler, never of a Hermit or its own city");
            data.addToAtlas(other.id(), x.id());
            RivalCities.join(server, x.id(), other.id(), HeldKind.JOINED, 60);
            helper.assertFalse(Demands.canDemand(server, x, t) || Demands.canName(server, x, t), "Never of a city another town holds");
            RivalCities.leave(server, x.id(), other.id(), 0, "test");
            data.put(data.standing(a.id(), t.id(), 0).withTreaty(true));
            helper.assertFalse(Demands.canDemand(server, a, t), "Nor under a treaty");
            data.put(data.standing(a.id(), t.id(), 0).withTreaty(false));

            // The day and the ids, new each run, decide the answer, so ask until each has been heard: 60 days were at times too few.
            boolean paid = false, refused = false;
            for (int i = 0; i < 400 && !(paid && refused); i++) {
                // From the fourth demand on people call the town stingy, which its ruler minds besides: each demand is looked at alone.
                dev.primordia.neoforge.civ.rival.TownNames.forTestsPut(server, t.id(), dev.primordia.core.civ.rival.TownName.NONE);
                setRelation(helper, a, t, 0);
                setRelation(helper, b, t, 0);
                int fund = Money.fund(server, t.id()), sum = Demands.tribute(server, a), ofB = relation(helper, b, t);
                long food = data.get(a.id()).orElseThrow().amount(Resource.FOOD);
                var r = Demands.demand(p, a, t).orElseThrow();
                helper.assertTrue(relation(helper, a, t) == -10 && !Demands.canDemand(server, a, t) && !Demands.canDemand(server, x, t), "It thinks 10 less of the town, which has made its demand for today");
                if (r == ChiefTalk.Reply.PAYS) {
                    paid = true;
                    helper.assertTrue(sum > 0 && Money.fund(server, t.id()) == fund + sum && data.get(a.id()).orElseThrow().amount(Resource.FOOD) < food, "It pays " + sum + " from its stock");
                    helper.assertTrue(relation(helper, b, t) == ofB - 10, "Its other city thinks what its ruler does, and no less");
                    helper.assertTrue(Demands.leftBe(server, b.id(), t.id()) && !Demands.canName(server, a, t), "The town leaves all of its side be");
                    Money.earn(p, CityDealings.gifts().get(0), "test");
                    helper.assertTrue(Dealings.gift(p, a, t, 0).isEmpty() && !Dealings.takesGifts(server, a, t) && Dealings.takesGifts(server, b, t), "Its ruler takes no gift to make up for it");
                    BlockPos gate = new BlockPos(a.x(), a.y(), a.z());
                    p.moveTo(gate.getX(), gate.getY(), gate.getZ());
                    helper.assertFalse(Sieges.declare(p, gate, true) || Sieges.on(server, a.id()).isPresent(), "No siege on it");
                    for (int d = 0; d < 3; d++) towns.tickOnlineDay(t.id());
                    helper.assertTrue(!Demands.leftBe(server, a.id(), t.id()) && !Demands.canDemand(server, a, t) && Demands.canDemand(server, x, t), "After three days that is over, but it isn't asked again yet");
                    for (int d = 0; d < 3; d++) towns.tickOnlineDay(t.id());
                } else {
                    refused = true;
                    helper.assertTrue(Money.fund(server, t.id()) == fund && !Demands.leftBe(server, a.id(), t.id()), "Refused, nothing is paid");
                    helper.assertTrue(data.standing(a.id(), t.id(), 0).progress(CityDealings.ROUTE, CityDemands.GRUDGE) == 1, "and it bears a grudge");
                    RivalActs.Data.get(server).putNemesis(a.id(), null, 0, 1);
                    RivalMinds.forTestsDawn(server, a);
                    helper.assertTrue(data.standing(a.id(), t.id(), 0).progress(CityDealings.ROUTE, CityDemands.GRUDGE) == 0, "until it has chosen its nemesis");
                    RivalActs.Data.get(server).putNemesis(a.id(), null, 100, 1);
                    for (int d = 0; d < 6; d++) towns.tickOnlineDay(t.id());
                }
                data.put(data.get(a.id()).orElseThrow().withStock(Stockpile.of(Map.of(Resource.FOOD, 500L), Stockpile.DEFAULT_CAP)));
                helper.assertTrue(Demands.canDemand(server, a, t), "Six days on it can be asked again");
            }
            helper.assertTrue(paid && refused, "Some days it pays and some it doesn't");
        } finally {
            cleanUp(helper, other);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "civilizations_embargo")
    public static void aCityStopsItsTradeWithYourEnemy(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY);
        try {
            RivalCity c = city(helper, t, "Fernhaven", 0, 20), m = city(helper, t, "Oldmoor", 200, 20, RivalTrait.MERCHANT, 0);
            var acts = RivalActs.Data.get(server);
            acts.forTestsPartner(m.id(), c.id());
            for (RivalCity o : List.of(c, m)) acts.putNemesis(o.id(), null, 100, 1);
            setRelation(helper, c, t, 0);
            setRelation(helper, m, t, 0);
            helper.assertTrue(!ends(p, c, t, m) && acts.trades(c.id(), m.id()), "Only against an enemy of the town's");
            setRelation(helper, m, t, -40);
            setRelation(helper, c, t, -20);
            helper.assertTrue(!ends(p, c, t, m), "Not by a city that dislikes the town");
            setRelation(helper, c, t, 0);
            Money.earnFund(server, t.id(), 5000, "test");
            int fund = Money.fund(server, t.id()), price = CityBargain.embargo(0);
            helper.assertTrue(ends(p, c, t, m) && !acts.trades(c.id(), m.id()) && Money.fund(server, t.id()) == fund - price, "It stops, for " + price);
            RivalActs.act(server, m, WorldClock.day(server));
            helper.assertFalse(acts.trades(c.id(), m.id()), "The Merchant finds no way back to it");
            for (int d = 0; d < CityDemands.embargoDays(); d++) TownSavedData.get(server).tickOnlineDay(t.id());
            acts.forTestsPartner(m.id(), c.id());
            RivalActs.act(server, m, WorldClock.day(server));
            helper.assertTrue(acts.trades(c.id(), m.id()), "until five days have passed");
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** Asks for a war beside the town at the table, at the city's price. */
    static boolean war(ServerPlayer p, RivalCity c, Town t, RivalCity on) {
        return promise(p, c, t, "war:" + on.id());
    }

    /** The same for an end to its trade with another. */
    private static boolean ends(ServerPlayer p, RivalCity c, Town t, RivalCity with) {
        return promise(p, c, t, "embargo:" + with.id());
    }

    private static boolean promise(ServerPlayer p, RivalCity c, Town t, String id) {
        return Bargains.forTestsLook(p, c, t).promises().stream().filter(x -> x.id().equals(id)).anyMatch(x -> Bargains.forTestsDeal(p, c, t, Math.max(0, x.price()), 0, Map.of(), List.of(id)));
    }

    /** The bargaining table: a fair deal changes hands whole, an unfair one not at all, and a promise binds the city. */
    @GameTest(template = "floor", batch = "civilizations_bargain")
    public static void aDealIsStruckAtTheTable(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY);
        try {
            RivalCity c = city(helper, t, "Fernhaven", 0, 20), m = city(helper, t, "Oldmoor", 200, 20, RivalTrait.MERCHANT, 0);
            var acts = RivalActs.Data.get(server);
            acts.forTestsPartner(m.id(), c.id());
            for (RivalCity o : List.of(c, m)) acts.putNemesis(o.id(), null, 100, 1);
            setRelation(helper, m, t, -40);
            setRelation(helper, c, t, 40);
            Money.earnFund(server, t.id(), 9000, "test");
            String wheat = "minecraft:wheat";
            p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT, 64));

            var look = Bargains.forTestsLook(p, c, t);
            var trade = look.promises().stream().filter(x -> x.kind() == dev.primordia.neoforge.network.BargainPayload.Kind.END).findFirst().orElseThrow();
            int price = CityBargain.embargo(40), fund = Money.fund(server, t.id());
            helper.assertTrue(look.asks() && look.gift() && look.demands() == 0 && trade.price() == price && trade.with().equals(m.name()) && look.promises().size() == 1, "The table, with no war on one it trades with: " + look);
            var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), helper.getLevel().registryAccess());
            dev.primordia.neoforge.network.BargainPayload.STREAM_CODEC.encode(buf, look);
            helper.assertTrue(dev.primordia.neoforge.network.BargainPayload.STREAM_CODEC.decode(buf).equals(look) && buf.readableBytes() == 0, "It arrives whole");

            var ends = List.of(trade.id());
            helper.assertTrue(!Bargains.forTestsDeal(p, c, t, price - 1, 0, Map.of(), ends) && acts.trades(c.id(), m.id()) && Money.fund(server, t.id()) == fund, "A credit short, and nothing happens");
            helper.assertTrue(!Bargains.forTestsDeal(p, c, t, price, 0, Map.of(), List.of(trade.id(), trade.id())) && !Bargains.forTestsDeal(p, c, t, 9000, 0, Map.of(), List.of("war:" + c.id())), "Nor for what isn't on offer");
            helper.assertTrue(!Bargains.forTestsDeal(p, c, t, 0, look.purse() + 1, Map.of(wheat, -4), List.of()), "Nor for more than it has to spend");
            helper.assertTrue(Bargains.forTestsDeal(p, c, t, price, 0, Map.of(wheat, -1), ends), "Fair, and a crate on top");
            helper.assertTrue(!acts.trades(c.id(), m.id()) && Money.fund(server, t.id()) == fund - price && p.getInventory().countItem(net.minecraft.world.item.Items.WHEAT) == 48, "Everything changed hands");

            look = Bargains.forTestsLook(p, c, t);
            helper.assertTrue(!look.asks() && look.promises().isEmpty() && !Bargains.forTestsDeal(p, c, t, 9000, 0, Map.of(wheat, 1), List.of()), "It has bargained enough for now");
            int was = relation(helper, c, t);
            helper.assertTrue(look.gift() && Bargains.forTestsDeal(p, c, t, 1000, 0, Map.of(), List.of()) && relation(helper, c, t) == was + 10 && !Bargains.forTestsDeal(p, c, t, 1000, 0, Map.of(), List.of()), "But a gift a day it takes");
            for (int d = 0; d < 3; d++) TownSavedData.get(server).tickOnlineDay(t.id());
            look = Bargains.forTestsLook(p, c, t);
            var war = look.promises().stream().filter(x -> x.kind() == dev.primordia.neoforge.network.BargainPayload.Kind.WAR).findFirst().orElseThrow();
            helper.assertTrue(look.asks() && war.with().equals(m.name()), "Three days later it bargains again, and would fight one it no longer trades with: " + look.promises());
            helper.assertTrue(Bargains.forTestsDeal(p, c, t, Math.max(0, war.price()), 0, Map.of(), List.of(war.id())) && Dealings.pact(server, c.id(), t.id()).filter(x -> x.id().equals(m.id())).isPresent(), "A war is bargained for");

            // Tribute it demands is met with goods and credits, and nothing can be asked for.
            RivalCities.putProgress(server, c.id(), t.id(), dev.primordia.core.civ.rival.CityDealings.ROUTE, dev.primordia.core.civ.rival.CityDealings.DEMAND, 500);
            RivalCities.putProgress(server, c.id(), t.id(), dev.primordia.core.civ.rival.CityDealings.ROUTE, dev.primordia.core.civ.rival.CityDealings.DEMAND_LEFT, 3);
            look = Bargains.forTestsLook(p, c, t);
            helper.assertTrue(look.demands() == 500 && !look.asks() && !Bargains.forTestsDeal(p, c, t, 499, 0, Map.of(), List.of()) && !Bargains.forTestsDeal(p, c, t, 5000, 0, Map.of(wheat, 1), List.of()), "Not a credit less: " + look);
            helper.assertTrue(Bargains.forTestsDeal(p, c, t, 499, 0, Map.of(wheat, -1), List.of()) && Bargains.forTestsLook(p, c, t).demands() == 0, "Paid, part of it in wheat");
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** At the last trade rank a ruler sells a city at the table, and takes one of the town's for it. */
    @GameTest(template = "floor", batch = "civilizations_buy_city")
    public static void aRulerSellsACity(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY);
        try {
            RivalCity a = city(helper, t, "Fernhaven", 0, 30), b = city(helper, t, "Holt", 300, 10), far = city(helper, t, "Oldmoor", 900, 10);
            Civilizations.ensure(server, List.of(a, b));
            RivalCities.join(server, far.id(), t.id(), HeldKind.OCCUPIED, 60);
            for (RivalCity c : List.of(a, b)) setRelation(helper, c, t, 0);
            helper.assertTrue(sale(p, a, t).isEmpty(), "Nobody sells a city to a trader without a name");
            dev.primordia.neoforge.civ.rival.Markets.forTestsProfit(server, p.getUUID(), 12_000);
            helper.assertTrue(sale(p, b, t).isEmpty(), "Only the ruler does");
            var all = sale(p, a, t);
            helper.assertTrue(all.keySet().equals(java.util.Set.of("city:" + a.id(), "city:" + b.id(), "ours:" + far.id())), "The ruler's two, and the town's one: " + all);
            int price = all.get("city:" + b.id()), ours = all.get("ours:" + far.id());
            helper.assertTrue(price > 100_000 && ours > 0, "Each at a high price: " + all + " beside " + RivalCityData.get(server).all().stream().map(x -> x.name() + " " + x.x()).toList());
            Money.earnFund(server, t.id(), price, "test");
            int fund = Money.fund(server, t.id());
            helper.assertTrue(!Bargains.forTestsDeal(p, a, t, price - 1, 0, Map.of(), List.of("city:" + b.id())) && RivalCities.holder(server, b.id()).isEmpty() && Money.fund(server, t.id()) == fund, "Not a credit under it");
            helper.assertTrue(!Bargains.forTestsDeal(p, a, t, 0, 0, Map.of(), List.of("ours:" + far.id())), "And no city is given away for nothing");
            int rest = Math.max(0, price - ours);
            helper.assertTrue(Bargains.forTestsDeal(p, a, t, rest, 0, Map.of(), List.of("city:" + b.id(), "ours:" + far.id())), "One for the other, and money for the rest");
            helper.assertTrue(Money.fund(server, t.id()) == fund - rest && RivalCities.holder(server, b.id()).filter(t.id()::equals).isPresent(), "Paid, and the town holds it");
            helper.assertTrue(RivalCityData.get(server).existing(b.id(), t.id()).orElseThrow().held().orElseThrow().kind() == HeldKind.PARTNER, "won by trade");
            helper.assertTrue(RivalCities.holder(server, far.id()).isEmpty() && Civilizations.together(server, far.id(), a.id()) && !Civilizations.together(server, b.id(), a.id()), "and the ruler has the other");
        } finally {
            dev.primordia.neoforge.civ.rival.Markets.forTestsProfit(server, p.getUUID(), 0);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** However a town won a city, its people build there as at home, strangers don't, and what they change is remembered (playtest 28 Dec). */
    @GameTest(template = "floor", batch = "civilizations_build_there")
    public static void aTownBuildsInACityItHolds(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), other = TestPlayers.mock(helper);
        var server = p.server;
        var level = helper.getLevel();
        Town t = town(helper, p.getUUID(), AWAY + 40_000), rival = town(helper, other.getUUID(), AWAY + 43_000);
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        var ref = dev.primordia.neoforge.claim.Claims.chunk(level.dimension(), at);
        var before = dev.primordia.neoforge.claim.Claims.ownerAt(server, level.dimension(), at);
        helper.assertTrue(before.isEmpty(), "Free ground: " + before);
        try {
            for (HeldKind kind : HeldKind.values()) {
                RivalCity c = city(helper, t, "Holt " + kind, 40_300 + 200 * kind.ordinal(), 10);
                var land = RivalCityWorld.claimant(c.id());
                dev.primordia.neoforge.claim.Claims.claim(server, ref, land, 0, null);
                level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                p.gameMode.destroyBlock(at);
                helper.assertTrue(level.getBlockState(at).is(net.minecraft.world.level.block.Blocks.STONE) && !dev.primordia.neoforge.civ.rival.CityHands.touched(server, c.id(), at), kind + ": not theirs yet");
                RivalCities.join(server, c.id(), t.id(), kind, 60);
                for (var act : dev.primordia.core.claim.ClaimAction.values()) {
                    helper.assertTrue(dev.primordia.neoforge.claim.Claims.may(p, level.dimension(), at, act), kind + ": its holder may " + act);
                    helper.assertFalse(dev.primordia.neoforge.claim.Claims.may(other, level.dimension(), at, act), kind + ": another town may not " + act);
                }
                p.gameMode.destroyBlock(at);
                helper.assertTrue(level.getBlockState(at).isAir(), kind + ": broken");
                helper.assertTrue(dev.primordia.neoforge.civ.rival.CityHands.touched(server, c.id(), at) && dev.primordia.neoforge.civ.rival.CityHands.column(server, c.id(), at.getX(), at.getZ())
                        && !dev.primordia.neoforge.civ.rival.CityHands.touched(server, c.id(), at.above()), kind + ": and remembered");
                dev.primordia.neoforge.claim.Claims.unclaim(server, ref, land);
            }
        } finally {
            dev.primordia.neoforge.claim.Claims.ownerAt(server, level.dimension(), at).ifPresent(o -> dev.primordia.neoforge.claim.Claims.unclaim(server, ref, o));
            cleanUp(helper, t);
            cleanUp(helper, rival);
        }
        helper.succeed();
    }

    /** A governor stands still while a player bargains, so that Offer is heard however long they think (playtest 28 Dec), and goes on once the player has. */
    @GameTest(template = "floor", batch = "civilizations_listens", timeoutTicks = 400)
    public static void aGovernorStaysWhileYouBargain(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY + 20_000); // clear of the other tests' cities: how near others are is part of a price
        RivalCity a = city(helper, t, "Fernhaven", 20_000, 30), b = city(helper, t, "Holt", 20_300, 10);
        Civilizations.ensure(server, List.of(a, b));
        for (RivalCity c : List.of(a, b)) setRelation(helper, c, t, 0);
        dev.primordia.neoforge.civ.rival.Markets.forTestsProfit(server, p.getUUID(), 12_000);
        String holt = "city:" + b.id();
        int price = sale(p, a, t).get(holt);
        Money.earnFund(server, t.id(), price, "test");
        BlockPos from = helper.absolutePos(new BlockPos(1, 1, 1)), to = helper.absolutePos(new BlockPos(4, 1, 4));
        // Anyone who walks will do for the governor, whose city is far off.
        var chief = helper.spawn(net.minecraft.world.entity.EntityType.PIG, new BlockPos(1, 1, 1));
        chief.getPersistentData().putUUID(RivalCityWorld.TAG_CITY, a.id());
        chief.getPersistentData().putString(RivalCityWorld.TAG_ROLE, "chief");
        p.teleportTo(helper.getLevel(), from.getX() + 0.5, from.getY(), from.getZ() + 2.5, 0, 0);
        Bargains.show(p, a, t, chief);
        var stood = new net.minecraft.world.phys.Vec3[1];
        helper.runAfterDelay(20, () -> stood[0] = chief.position());
        for (int i = 21; i < 120; i += 5) helper.runAfterDelay(i, () -> chief.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1));
        helper.runAfterDelay(125, () -> {
            helper.assertTrue(chief.position().distanceTo(stood[0]) < 1, "They stay: " + stood[0] + " -> " + chief.position());
            var here = chief.position();
            chief.setPos(here.add(0, 0, 12));
            Bargains.forTestsOffer(p, chief, price, List.of(holt));
            helper.assertTrue(RivalCities.holder(server, b.id()).isEmpty() && Money.fund(server, t.id()) == price, "Nobody deals with someone out of earshot");
            chief.setPos(here);
            Bargains.forTestsOffer(p, chief, price, List.of(holt));
            helper.assertTrue(RivalCities.holder(server, b.id()).filter(t.id()::equals).isPresent() && Money.fund(server, t.id()) == 0, "The offer is heard");
            p.teleportTo(helper.getLevel(), p.getX(), p.getY(), p.getZ() + 5, 0, 0);
        });
        helper.runAfterDelay(130, () -> chief.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1));
        helper.runAfterDelay(133, () -> {
            boolean goes = !chief.getNavigation().isDone();
            chief.discard();
            dev.primordia.neoforge.civ.rival.Markets.forTestsProfit(server, p.getUUID(), 0);
            cleanUp(helper, t);
            helper.assertTrue(goes, "And they go on once the player has left");
            helper.succeed();
        });
    }

    /** The Journal's Rulers tab: only what the town has met, and the rest as a number. */
    @GameTest(template = "floor", batch = "civilizations_rulers")
    public static void theJournalTellsOfTheRulersATownHasMet(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Rulers.page(p).isEmpty(), "Nothing without a town");
        Town t = town(helper, p.getUUID(), AWAY);
        RivalCityData data = RivalCityData.get(server);
        UUID keep = UUID.randomUUID();
        java.util.Set<UUID> ids = new java.util.HashSet<>();
        try {
            RivalCity a = city(helper, t, "Fernhaven", 0, 60), b = city(helper, t, "Holt", 100, 20), x = city(helper, t, "Oldmoor", 6000, 40), y = city(helper, t, "Reedvale", 6100, 10);
            for (RivalCity c : List.of(a, b, x, y)) ids.add(c.id());
            for (RivalCity c : List.of(b, x, y)) data.put(dev.primordia.core.civ.rival.CityStanding.fresh(c.id(), t.id(), 0));
            Civilizations.ensure(server, List.of(a, b, x, y));
            data.put(new RivalCity(keep, "Tradekeep", b.species(), b.colour(), b.trait(), b.dim(), b.x() + 200, b.y(), b.z() + 200, b.level(), b.level(), b.citizens(),
                    b.buildings(), b.stock(), 0, -1, b.wants(), b.speciality(), b.wantsDay(), b.lastDay(), false).newCastle());
            data.setLord(keep, b.id());
            dev.primordia.neoforge.civ.war.RealmWars.forTestsWar(server, a.id(), x.id());
            setRelation(helper, a, t, 40);
            helper.assertTrue(dev.primordia.neoforge.civ.war.RealmWars.atWar(server, a.id(), x.id()), "The two sides are at war");

            var page = dev.primordia.neoforge.civ.rival.Rulers.page(p);
            helper.assertTrue(page.realms().size() == 1 && page.leaders().size() == 1, "One civilization and one ruler are known: " + page);
            var realm = page.realms().get(0);
            var ruler = page.leaders().get(0);
            helper.assertTrue(realm.unmet() == 1 && realm.ruler().equals(a.id().toString()) && realm.places().size() == 1 && realm.wars().foes().isEmpty() && realm.wars().unmet() == 1, "The rest is only counted: " + realm);
            for (String secret : List.of("Holt", "Tradekeep", "Oldmoor", "Reedvale", dev.primordia.neoforge.civ.war.Leaders.name(server, x.id()) + ",", Civilizations.of(server, x.id()).orElseThrow().name()))
                helper.assertFalse(page.toString().contains(secret), secret + " is told of unmet: " + page);
            helper.assertTrue(ruler.rules().equals(realm.name()) && ruler.name().equals(dev.primordia.neoforge.civ.war.Leaders.name(server, a.id())) && ruler.relation() == 40 && !ruler.why().isEmpty(), "Who rules it, and what they think: " + ruler);

            for (RivalCity c : List.of(b, x)) data.put(data.standing(c.id(), t.id(), 0).metNow());
            page = dev.primordia.neoforge.civ.rival.Rulers.page(p);
            realm = page.realm(realm.id()).orElseThrow();
            var lord = page.leader(b.id().toString()).orElseThrow();
            helper.assertTrue(page.realms().size() == 2 && !lord.ruler() && lord.realm().equals(realm.id()) && lord.places().stream().anyMatch(k -> k.name().equals("Tradekeep")), "A lord and his castle once his city is met: " + lord);
            helper.assertTrue(realm.places().size() == 3 && realm.unmet() == 0 && realm.wars().unmet() == 0 && realm.wars().foes().get(0).id().equals(Civilizations.of(server, x.id()).orElseThrow().id().toString()), "The enemy by name: " + realm);

            var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            var sent = new dev.primordia.neoforge.network.SyncRulersPayload(page);
            dev.primordia.neoforge.network.SyncRulersPayload.STREAM_CODEC.encode(buf, sent);
            helper.assertTrue(dev.primordia.neoforge.network.SyncRulersPayload.STREAM_CODEC.decode(buf).equals(sent) && buf.readableBytes() == 0, "It arrives whole");

            RivalCities.join(server, b.id(), t.id(), HeldKind.JOINED, 60);
            Civilizations.ensure(server, List.of(a, b, x, y));
            page = dev.primordia.neoforge.civ.rival.Rulers.page(p);
            helper.assertTrue(page.leader(b.id().toString()).isEmpty() && page.realm(realm.id()).orElseThrow().lost().equals(List.of("Holt")), "A city the town won has no lord, and is lost to its civilization: " + page);
        } finally {
            dev.primordia.neoforge.civ.war.RealmWars.forTestsForget(server, ids);
            dev.primordia.neoforge.civ.war.Leaders.forTestsForget(server, ids);
            RivalCityWorld.forget(server, keep);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** Its castles lie on the table too, at far less, and one sold to a ruler goes to one of their lords. */
    @GameTest(template = "floor", batch = "civilizations_buy_castle")
    public static void aRulerSellsACastle(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY);
        RivalCityData data = RivalCityData.get(server);
        java.util.UUID first = java.util.UUID.randomUUID(), second = java.util.UUID.randomUUID();
        try {
            RivalCity a = city(helper, t, "Fernhaven", 0, 30), b = city(helper, t, "Holt", 300, 10);
            Civilizations.ensure(server, List.of(a, b));
            for (RivalCity c : List.of(a, b)) setRelation(helper, c, t, 0);
            for (java.util.UUID id : List.of(first, second)) {
                RivalCity like = id.equals(first) ? a : b;
                data.put(new RivalCity(id, "Tradekeep " + (id.equals(first) ? "One" : "Two"), like.species(), like.colour(), like.trait(), like.dim(), like.x() + 200, like.y(), like.z() + 200, like.level(), like.level(), like.citizens(),
                        like.buildings(), like.stock(), 0, -1, like.wants(), like.speciality(), like.wantsDay(), like.lastDay(), false).newCastle());
                data.setLord(id, like.id());
            }
            RivalCities.join(server, second, t.id(), HeldKind.OCCUPIED, 60);
            dev.primordia.neoforge.civ.rival.Markets.forTestsProfit(server, p.getUUID(), 12_000);
            var all = sale(p, a, t);
            helper.assertTrue(all.keySet().equals(java.util.Set.of("city:" + a.id(), "city:" + b.id(), "city:" + first, "ours:" + second)), "The ruler's cities and their lords' castle, and the town's own: " + all);
            int price = all.get("city:" + first), rest = Math.max(0, price - all.get("ours:" + second));
            helper.assertTrue(price > 0 && price < all.get("city:" + a.id()), "A castle is worth less than the city beside it: " + all);
            Money.earnFund(server, t.id(), price, "test");
            helper.assertTrue(Bargains.forTestsDeal(p, a, t, rest, 0, Map.of(), List.of("city:" + first, "ours:" + second)), "One for the other, and money for the rest");
            helper.assertTrue(RivalCities.holder(server, first).filter(t.id()::equals).isPresent() && data.lord(first).isEmpty(), "The town holds the one");
            helper.assertTrue(RivalCities.holder(server, second).isEmpty() && data.lord(second).filter(l -> l.equals(a.id()) || l.equals(b.id())).isPresent(), "and a lord of the ruler's the other: " + data.lord(second));
        } finally {
            dev.primordia.neoforge.civ.rival.Markets.forTestsProfit(server, p.getUUID(), 0);
            for (java.util.UUID id : List.of(first, second)) RivalCityWorld.forget(server, id);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** The cities that could change hands at a table, with what the ruler counts them as. */
    private static Map<String, Integer> sale(ServerPlayer p, RivalCity c, Town t) {
        Map<String, Integer> out = new java.util.HashMap<>();
        for (var x : Bargains.forTestsLook(p, c, t).promises()) if (x.id().startsWith("city:") || x.id().startsWith("ours:")) out.put(x.id(), x.price());
        return out;
    }

    /** One ruler to a capital: while they lead their troops on the roads, a governor stands by its bell. Other cities have a governor either way. */
    @GameTest(template = "floor", batch = "civilizations_ruler_away")
    public static void aGovernorStandsInWhileTheRulerIsOut(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY);
        try {
            RivalCity a = city(helper, t, "Fernhaven", 0, 30), b = city(helper, t, "Holt", 300, 10);
            Civilizations.ensure(server, List.of(a, b));
            String ruler = "Ruler of " + Civilizations.of(server, a.id()).orElseThrow().name();
            helper.assertTrue(Civilizations.chief(server, a).equals(ruler) && Civilizations.chief(server, b).equals("Governor of Holt"), "At home: " + Civilizations.chief(server, a) + ", " + Civilizations.chief(server, b));
            var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(a.species());
            for (RivalCity c : List.of(a, b)) dev.primordia.neoforge.species.SpeciesRegistry.get(server).player(UUID.randomUUID(), c.species(), body, body, body.name(), "TRIBAL");
            var bell = RivalCityWorld.spawn(helper.getLevel(), a, "chief", helper.absolutePos(new net.minecraft.core.BlockPos(2, 1, 2)));
            var other = RivalCityWorld.spawn(helper.getLevel(), b, "chief", helper.absolutePos(new net.minecraft.core.BlockPos(3, 1, 3)));
            bell.refreshBelonging(); // as every creature does each second: they belong to no tribe
            helper.assertTrue(dev.primordia.core.look.Dress.unpack(bell.dress(), 0).job() == dev.primordia.core.look.Dress.Job.RULER && other.dress() == 0, "The ruler has a cloak and crown, a governor hasn't: " + bell.dress() + " " + other.dress());
            helper.assertTrue(dev.primordia.core.look.Dress.unpack(bell.dress(), 0).face() == Civilizations.look(server, a.id()) && Civilizations.look(server, a.id()) != Civilizations.look(server, b.id()), "The ruler has a look of their own");
            p.teleportTo(helper.getLevel(), bell.getX(), bell.getY() + 1, bell.getZ(), 0, 0);
            String[] read = java.util.stream.Stream.of(bell, other).map(c -> dev.primordia.neoforge.network.LookQueryPayload.answer(p, c.getId()).orElseThrow().role()).toArray(String[]::new);
            helper.assertTrue(read[0].equals("ruler") && read[1].equals("chief"), "And reads as one: " + String.join(", ", read));
            bell.discard();
            other.discard();
            var lord = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, a.id(), a.x() + 60, a.z());
            helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.who(server, lord).getString().endsWith(ruler), "The ruler leads the troops: " + dev.primordia.neoforge.civ.war.Roamers.who(server, lord).getString());
            helper.assertTrue(Civilizations.chief(server, a).equals("Governor of Fernhaven"), "And a governor keeps the capital: " + Civilizations.chief(server, a));
            dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, java.util.Set.of(a.id(), b.id()));
            helper.assertTrue(Civilizations.chief(server, a).equals(ruler), "Back home: " + Civilizations.chief(server, a));
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "civilizations_enemy")
    public static void aTownNamesAnEnemy(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY);
        try {
            RivalCity a = city(helper, t, "Fernhaven", 0, 30), b = city(helper, t, "Holt", 100, 10), foe = city(helper, t, "Oldmoor", 500, 20), none = city(helper, t, "Reedvale", 900, 20);
            Civilizations.ensure(server, List.of(a, b));
            var acts = RivalActs.Data.get(server);
            for (RivalCity c : List.of(a, none)) acts.putNemesis(c.id(), null, 100, 1);
            acts.putNemesis(foe.id(), a.id(), 100, 1);
            for (RivalCity c : List.of(a, b, foe, none)) setRelation(helper, c, t, -5);
            helper.assertTrue(!war(p, foe, t, a), "Nobody goes to war for a town it thinks little of");
            // By the chief's own buttons, asked twice.
            var stand = new net.minecraft.world.entity.decoration.ArmorStand(helper.getLevel(), p.getX(), p.getY(), p.getZ());
            helper.getLevel().addFreshEntity(stand);
            stand.getPersistentData().putUUID(RivalCityWorld.TAG_CITY, a.id());
            stand.getPersistentData().putString(RivalCityWorld.TAG_ROLE, "chief");
            for (String page : List.of(CityTalk.DEMANDS, CityTalk.ENEMY, CityTalk.BACK)) CityTalk.act(p, stand.getId(), page);
            helper.assertTrue(Demands.named(server, t).isEmpty(), "Looking at the page names nobody");
            CityTalk.act(p, stand.getId(), CityTalk.ENEMY_YES);
            stand.discard();
            helper.assertTrue(Demands.named(server, t).filter(c -> c.id().equals(a.id())).isPresent(), "The town has an enemy");
            helper.assertTrue(relation(helper, a, t) == -25 && relation(helper, b, t) == -25 && relation(helper, foe, t) == 5 && relation(helper, none, t) == -5,
                    "Its whole side thinks 20 less, its enemies 10 more, others the same: " + relation(helper, a, t) + " " + relation(helper, b, t) + " " + relation(helper, foe, t) + " " + relation(helper, none, t));
            helper.assertTrue(!Demands.canName(server, none, t) && Demands.name(p, none, t).isEmpty(), "One at a time");
            acts.putNemesis(a.id(), null, 0, 1);
            RivalMinds.forTestsDawn(server, a);
            setRelation(helper, foe, t, 0);
            boolean stands = false;
            for (int i = 0; i < CityDemands.enemyDays(); i++) {
                helper.assertTrue(Demands.named(server, t).isPresent(), "Still named on day " + i);
                if (!stands) stands = Bargains.forTestsLook(p, foe, t).promises().stream().anyMatch(x -> x.kind() == dev.primordia.neoforge.network.BargainPayload.Kind.WAR && x.with().equals(a.name()));
                TownSavedData.get(server).tickOnlineDay(t.id());
            }
            helper.assertTrue(stands, "Its enemy hears the town out, though it has no love for it");
            helper.assertTrue(Demands.named(server, t).isEmpty() && relation(helper, b, t) == -5, "It passes");
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "civilizations_arranged")
    public static void aTestCommandArrangesEachDealing(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY + 9000);
        try {
            RivalCity big = city(helper, t, "Bigholm", 3000, 200), a = city(helper, t, "Fernhaven", 9000, 60), b = city(helper, t, "Oldmoor", 9200, 60);
            helper.assertTrue(Demands.arrange(server, t, "tribute").isEmpty(), "Too small a town for tribute");
            RivalCities.join(server, big.id(), t.id(), HeldKind.JOINED, 60);
            helper.assertTrue(Demands.arrange(server, t, "tribute").filter(s -> s.startsWith("Fernhaven at")).isPresent() && Demands.canDemand(server, RivalCityData.get(server).get(a.id()).orElseThrow(), t), "Tribute");
            helper.assertTrue(Demands.arrange(server, t, "embargo").isPresent(), "Embargo");
            Money.earnFund(server, t.id(), 5000, "test");
            helper.assertTrue(ends(p, a, t, b), "It can be asked for");
            helper.assertTrue(Demands.arrange(server, t, "enemy").filter(s -> s.startsWith("Oldmoor at")).isPresent() && Demands.canName(server, b, t), "Enemy");
            int was = relation(helper, a, t);
            helper.assertTrue(Demands.name(p, b, t).isPresent() && relation(helper, a, t) == was + 10, "Its enemy likes that");
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "civilizations_war_map")
    public static void theWarMapShowsSidesSiegesAndPlans(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY);
        try {
            RivalCity a = city(helper, t, "Fernhaven", 0, 60), b = city(helper, t, "Holt", 100, 20);
            RivalCity x = city(helper, t, "Oldmoor", 600, 40), y = city(helper, t, "Reedvale", 700, 10);
            var data = RivalCityData.get(server);
            for (RivalCity c : List.of(b, x, y)) data.put(dev.primordia.core.civ.rival.CityStanding.fresh(c.id(), t.id(), 0));
            Civilizations.ensure(server, List.of(a, b, x, y));
            var war = Atlas.view(p).orElseThrow().war();
            helper.assertTrue(war.nations().size() == 1 && war.nations().get(0).lines().contains("Ruled from Fernhaven.") && war.nations().toString().contains("1 you haven't met")
                    && !war.toString().contains("Holt") && war.due().isEmpty(), "Only what the town has met: " + war);

            Sieges.forTestsDeclared(server, a.id(), t.id(), t.hall().dim(), new BlockPos(a.x(), a.y(), a.z()));
            helper.assertTrue(Sieges.over(helper.getLevel(), new net.minecraft.world.phys.Vec3(a.x(), a.y(), a.z())) && !Sieges.over(helper.getLevel(), new net.minecraft.world.phys.Vec3(x.x(), x.y(), x.z())), "The siege is over that city's ground alone");
            war = Atlas.view(p).orElseThrow().war();
            helper.assertTrue(war.due().size() == 1 && war.due().get(0).x() == a.x() && war.nations().get(0).lines().stream().anyMatch(l -> l.endsWith(" You besiege Fernhaven.")), "The siege is on it: " + war);

            helper.assertFalse(WarMaps.pin(p, 5, 5, " \u00a7a "), "An empty plan is none");
            helper.assertTrue(WarMaps.pin(p, a.x(), a.z(), "Siege here at dusk"), "A plan is pinned");
            var pin = WarMaps.pins(server, t.id()).get(0);
            UUID friend = UUID.randomUUID();
            helper.assertTrue(WarMaps.unseen(server, t.id(), friend).equals(List.of(pin)) && WarMaps.unseen(server, t.id(), p.getUUID()).isEmpty(), "It is news to the others only");
            while (WarMaps.pins(server, t.id()).size() < WarMap.PINS) WarMaps.pin(p, 0, 0, "More");
            helper.assertFalse(WarMaps.pin(p, 0, 0, "One too many"), "The map is full");
            WarMaps.unpin(p, WarMaps.pins(server, t.id()).get(1).id());
            helper.assertTrue(WarMaps.write(p, Integer.MAX_VALUE, 0, "Far off"), "A plan from the screen");
            helper.assertTrue(WarMaps.pins(server, t.id()).get(WarMap.PINS - 1).x() <= helper.getLevel().getWorldBorder().getMaxX(), "stays inside the world");
            WarMaps.unpin(p, WarMaps.pins(server, t.id()).get(WarMap.PINS - 1).id());
            helper.assertFalse(WarMaps.write(p, 0, 0, "Again"), "and the next one waits a moment");

            var view = Atlas.view(p).orElseThrow().onWar(true);
            var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            OpenAtlasPayload.STREAM_CODEC.encode(buf, view);
            var got = OpenAtlasPayload.STREAM_CODEC.decode(buf);
            helper.assertTrue(got.war().equals(view.war()) && got.onWar() && buf.readableBytes() == 0, "It arrives whole");
            var saved = WarMaps.Data.KIND.get(server).save(new CompoundTag(), helper.getLevel().registryAccess());
            helper.assertTrue(WarMaps.Data.FACTORY.deserializer().apply(saved, helper.getLevel().registryAccess()).get().equals(WarMaps.Data.KIND.get(server).get()), "And is saved");

            helper.assertTrue(WarMaps.unpin(p, pin.id()) && !WarMaps.pins(server, t.id()).contains(pin) && !WarMaps.unpin(p, pin.id()), "Taken down, once");
        } finally {
            Sieges.Data.get(server).all().stream().filter(s -> s.town.equals(t.id())).toList().forEach(s -> Sieges.forTestsForget(server, s.city));
            cleanUp(helper, t);
            WarMaps.Data.KIND.get(server).forget(t.id());
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "civilizations_look")
    public static void aCityWearsItsCapitalsLook(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        var level = helper.getLevel();
        Town t = town(helper, p.getUUID(), AWAY);
        try {
            RivalCity a = city(helper, t, "Ironwatch", 0, 60, RivalTrait.MARTIAL, 0xC03030), b = city(helper, t, "Holt", 100, 20, RivalTrait.DEVOUT, 0x3050C0);
            String capital = CityLooks.own(level, a), alone = CityLooks.own(level, b);
            Civilizations.ensure(server, List.of(a, b));
            helper.assertTrue(!alone.equals(capital) && CityLooks.own(level, b).equals(capital) && CityLooks.own(level, a).equals(capital), "Both in the capital's look and colour: " + CityLooks.own(level, b));
            helper.assertTrue(CityLooks.look(server, b, 0) == dev.primordia.core.civ.TownForms.look(alone), "But it stands as it was built until its people change it");
            for (RivalCity c : List.of(a, b)) RivalCities.join(server, c.id(), t.id(), HeldKind.JOINED, 60);
            RivalCities.leave(server, b.id(), t.id(), 0, "test");
            helper.assertTrue(CityLooks.own(level, b).equals(alone), "Alone after its civilization fell, it goes back to its founders'");
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }
}
