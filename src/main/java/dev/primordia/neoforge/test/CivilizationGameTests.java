package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.CityDealings;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.Dealings;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.RivalMinds;
import dev.primordia.neoforge.clock.WorldClock;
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

    private static Town town(GameTestHelper helper, UUID leader, int x) {
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2)).offset(x, 0, 0);
        Town t = new Town(UUID.randomUUID(), leader, "Wheelby", new Town.Hall(helper.getLevel().dimension().location().toString(), hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
        TownSavedData.get(helper.getLevel().getServer()).put(t);
        return t;
    }

    private static RivalCity city(GameTestHelper helper, Town t, String name, int x, int citizens) {
        BlockPos c = helper.absolutePos(new BlockPos(2, 1, 2)).offset(AWAY + x, 0, 0);
        RivalCity city = new RivalCity(UUID.randomUUID(), name, UUID.randomUUID(), 0, RivalTrait.BUILDER, helper.getLevel().dimension().location().toString(), c.getX(), c.getY(), c.getZ(), 2, 2, citizens,
                List.of(TownBuilding.HOUSE), Stockpile.of(Map.of(Resource.FOOD, 500L), Stockpile.DEFAULT_CAP), 0, 0, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        var data = RivalCityData.get(helper.getLevel().getServer());
        data.put(city);
        data.addToAtlas(t.id(), city.id());
        data.put(data.standing(city.id(), t.id(), 0).metNow());
        return city;
    }

    private static void cleanUp(GameTestHelper helper, Town t) {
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
            helper.assertTrue(Dealings.askPact(p, b, t, x.id()).isEmpty() && Dealings.pact(server, b.id(), t.id()).isEmpty(), "A city that isn't the capital makes no pact");
            // The town's online day decides the answer, so ask on days until the ruler agrees.
            for (int i = 0; i < 30 && Dealings.pact(server, a.id(), t.id()).isEmpty(); i++) {
                RivalCities.addRelation(server, a.id(), t.id(), 200, "test");
                Dealings.askPact(p, a, t, x.id());
                TownSavedData.get(server).tickOnlineDay(t.id());
            }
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
}
