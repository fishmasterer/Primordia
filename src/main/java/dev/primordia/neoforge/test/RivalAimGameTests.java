package dev.primordia.neoforge.test;

import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.TownSides;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.AimTuning;
import dev.primordia.core.faction.Side;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalAims.Leaning;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalMove.Stage;
import dev.primordia.core.civ.rival.RivalMove;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Atlas;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.Opinions;
import dev.primordia.neoforge.civ.rival.Races;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.RivalMinds;
import dev.primordia.neoforge.civ.rival.RivalPlans;
import dev.primordia.neoforge.civ.rival.RivalMoves;
import dev.primordia.neoforge.civ.rival.WaysIn;
import dev.primordia.neoforge.civ.rival.RivalRoads;
import dev.primordia.neoforge.civ.rival.RulerVisits;
import dev.primordia.neoforge.civ.rival.Shoring;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Rival cities choosing whom to go for, and raiding, preaching or trading by their leaning. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class RivalAimGameTests {
    private RivalAimGameTests() {}

    /** Far from every other test's cities. */
    private static final int AWAY = 40000;

    private static Town town(GameTestHelper helper, UUID leader, int x) {
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2)).offset(x, 0, 0);
        Town t = new Town(UUID.randomUUID(), leader, "Wheelby", new Town.Hall(helper.getLevel().dimension().location().toString(), hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
        TownSavedData.get(helper.getLevel().getServer()).put(t);
        return t;
    }

    private static RivalCity city(GameTestHelper helper, Town t, String name, RivalTrait trait, int x, int citizens, long food) {
        return city(helper, t, name, trait, x, 0, UUID.randomUUID(), citizens, food);
    }

    private static RivalCity city(GameTestHelper helper, Town t, String name, RivalTrait trait, int x, int z, UUID species, int citizens, long food) {
        BlockPos c = helper.absolutePos(new BlockPos(2, 1, 2)).offset(x, 0, z);
        RivalCity city = new RivalCity(UUID.randomUUID(), name, species, 0, trait, helper.getLevel().dimension().location().toString(), c.getX(), c.getY(), c.getZ(), 2, 2, citizens,
                List.of(TownBuilding.HOUSE), Stockpile.of(Map.of(Resource.FOOD, food), Stockpile.DEFAULT_CAP), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        var data = RivalCityData.get(helper.getLevel().getServer());
        data.put(city);
        data.addToAtlas(t.id(), city.id());
        data.standing(city.id(), t.id(), 0);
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

    /** A town with 4 cities has a match: where no nation has 3, the largest takes in its weakest neighbour, however strong, and then stops. */
    @GameTest(template = "floor", batch = "rival_growth", timeoutTicks = 200)
    public static void aRivalGrowsToMatchTheTown(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Town t = town(helper, UUID.randomUUID(), AWAY + 9000);
        try {
            // Two nations of two cities, as strong as each other, and three cities for the town.
            RivalCity a = city(helper, t, "Fernhaven", RivalTrait.BUILDER, AWAY + 9200, 40, 0), b = city(helper, t, "Holt", RivalTrait.BUILDER, AWAY + 9300, 40, 0);
            RivalCity c = city(helper, t, "Oldmoor", RivalTrait.MERCHANT, AWAY + 9450, 36, 0), d = city(helper, t, "Tarn", RivalTrait.MERCHANT, AWAY + 9550, 36, 0);
            List<RivalCity> won = List.of(city(helper, t, "Ash", RivalTrait.BUILDER, AWAY + 8000, 10, 0), city(helper, t, "Birch", RivalTrait.BUILDER, AWAY + 7900, 10, 0), city(helper, t, "Cedar", RivalTrait.BUILDER, AWAY + 7800, 10, 0));
            Civilizations.ensure(server, List.of(a, b));
            Civilizations.ensure(server, List.of(c, d));
            var acts = RivalActs.Data.get(server);
            long today = WorldClock.day(server);
            RivalActs.forTestsPeer(server, t, today);
            helper.assertTrue(List.of(a, b, c, d).stream().allMatch(x -> acts.pending(x.id()).isEmpty()), "Nobody grows while the town has no other city");

            for (RivalCity x : won) RivalCities.join(server, x.id(), t.id(), HeldKind.JOINED, 100);
            RivalActs.forTestsPeer(server, t, today);
            List<RivalCity> by = List.of(a, b, c, d).stream().filter(x -> acts.pending(x.id()).isPresent()).toList();
            helper.assertTrue(by.size() == 1, "One nation announces it: " + by.size());
            UUID seat = by.get(0).id(), taken = acts.pending(seat).orElseThrow();
            RivalActs.act(server, by.get(0), today + 1);
            helper.assertTrue(acts.absorbedBy(taken).isEmpty(), "Not before the day");
            RivalActs.act(server, by.get(0), today + 2);
            helper.assertTrue(acts.absorbedBy(taken).filter(seat::equals).isPresent() && Civilizations.of(server, seat).orElseThrow().cities().size() == 3, "It has 3 cities on the day");
            RivalActs.forTestsPeer(server, t, today + 3);
            helper.assertTrue(List.of(a, b, c, d).stream().allMatch(x -> acts.pending(x.id()).isEmpty()), "One match is enough");
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** A move against a town's city is chosen, told a day ahead, carried out, seen through and turned back; then its nation leaves two rounds out. */
    @GameTest(template = "floor", batch = "rival_plans", timeoutTicks = 200)
    public static void aMoveIsSeenComingAndGoesThroughItsStages(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY + 12000);
        var acts = RivalActs.Data.get(server);
        List<String> heard = new java.util.ArrayList<>();
        java.util.function.Consumer<dev.primordia.api.event.RivalEvent.Moved> ear = e -> {
            if (e.town.equals(t.id())) heard.add(e.was + ">" + e.now);
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(dev.primordia.api.event.RivalEvent.Moved.class, ear);
        try {
            RivalCity trader = city(helper, t, "Oldmoor", RivalTrait.MERCHANT, AWAY + 12300, 36, 0), won = city(helper, t, "Ash", RivalTrait.BUILDER, AWAY + 12100, 10, 0);
            RivalCities.join(server, won.id(), t.id(), HeldKind.JOINED, 100);
            Opinions.change(server, trader.id(), t.id(), 20 - Opinions.of(server, trader.id(), t.id()));
            RivalPlans.forTestsKnows(server, t.id());
            UUID nation = Races.nation(server, trader.id());
            int[] sent = {0};
            RivalPlans.Carry carts = (s, m, size, storm) -> {
                sent[0] = size;
                Races.push(s, m.target(), m.way(), nation, 6 * size * dev.primordia.core.civ.rival.CityRace.POINT);
                return RivalMoves.Done.LANDED;
            };
            Runnable dawn = () -> {
                TownSavedData.get(server).tickOnlineDay(t.id());
                RivalPlans.newDay(server, t, RivalPlans.Ready.NO, carts);
            };
            dawn.run();
            var eyes = RivalPlans.against(server, t.id());
            helper.assertTrue(eyes.size() == 1 && eyes.get(0).stage() == Stage.EYES && eyes.get(0).days() == 2 && eyes.get(0).target().equals(won.id()) && eyes.get(0).way() == Bar.TRADE && eyes.get(0).takeable(), "Chosen two days ahead: " + eyes);
            helper.assertTrue(atlas(p, trader).move().isEmpty(), "Which the Atlas doesn't tell yet");
            dawn.run();
            helper.assertTrue(RivalPlans.at(server, won.id()).get(0).stage() == Stage.CHOSEN && sent[0] == 0, "Told a day ahead, and nobody has come yet");
            var told = atlas(p, trader);
            helper.assertTrue(told.way() == Bar.TRADE && told.move().filter(m -> m.x() == won.x() && m.z() == won.z() && m.days() == 1 && !m.early() && !m.first() && m.points() == 0).isPresent()
                    && told.places().stream().anyMatch(o -> o.x() == trader.x() && o.z() == trader.z() && o.role() == dev.primordia.neoforge.network.AtlasNationPayload.Role.SEAT), "The Atlas tells of it: " + told);

            // Saved and read back, it is the same move.
            CompoundTag saved = acts.save(new CompoundTag(), helper.getLevel().registryAccess());
            CompoundTag again = RivalActs.Data.FACTORY.deserializer().apply(saved, helper.getLevel().registryAccess()).save(new CompoundTag(), helper.getLevel().registryAccess());
            helper.assertTrue(again.equals(saved), "The saved moves read back the same");

            dawn.run();
            var here = RivalPlans.at(server, won.id()).get(0);
            helper.assertTrue(sent[0] == 2 && here.stage() == Stage.LEADING && here.id().equals(eyes.get(0).id()) && here.days() == 0 && here.left() == 1, "Its carts have come: " + here);
            helper.assertTrue(RivalPlans.against(server, t.id()).size() == 1, "A nation that is busy chooses nothing else");
            var data = RivalCityData.get(server);
            data.setRace(won.id(), data.race(won.id()).defend(Bar.TRADE, 6 * dev.primordia.core.civ.rival.CityRace.POINT));
            helper.assertTrue(Math.abs(RivalPlans.at(server, won.id()).get(0).left() - 0.5) < 0.01, "Half of it is turned back");
            data.setRace(won.id(), data.race(won.id()).without(nation));
            RivalPlans.look(server, t);
            helper.assertTrue(RivalPlans.against(server, t.id()).isEmpty(), "Turned back, it is over");
            helper.assertTrue(heard.equals(List.of("null>EYES", "EYES>CHOSEN", "CHOSEN>LEADING", "LEADING>BEATEN")), "Every stage is told once: " + heard);
            for (int i = 0; i < 4; i++) dawn.run();
            helper.assertTrue(RivalPlans.against(server, t.id()).isEmpty(), "A nation that was beaten there stays away: " + heard);
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(ear);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** The nearest city to one that was taken by force counts more Defenders for a while, and says so on its card. */
    @GameTest(template = "floor", batch = "rival_shoring", timeoutTicks = 200)
    public static void aNeighbourShoresUp(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY + 16000);
        List<Integer> heard = new java.util.ArrayList<>();
        java.util.function.Consumer<dev.primordia.api.event.RivalEvent.Shored> ear = e -> heard.add(e.times);
        try {
            RivalCity near = city(helper, t, "Holt", RivalTrait.BUILDER, AWAY + 16300, 60, 0), far = city(helper, t, "Tarn", RivalTrait.BUILDER, AWAY + 16500, 60, 0), won = city(helper, t, "Ash", RivalTrait.BUILDER, AWAY + 16200, 10, 0);
            int before = dev.primordia.neoforge.civ.war.Defences.ofCity(server, near.id()), other = dev.primordia.neoforge.civ.war.Defences.ofCity(server, far.id());
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(dev.primordia.api.event.RivalEvent.Shored.class, ear);
            RivalCities.join(server, won.id(), t.id(), HeldKind.OCCUPIED, 60);
            var s = Shoring.of(server, near.id()).orElseThrow();
            helper.assertTrue(s.way() == Bar.FORCE && s.times() == 1 && Shoring.of(server, far.id()).isEmpty(), "Only the nearest does: " + s);
            helper.assertTrue(dev.primordia.neoforge.civ.war.Defences.ofCity(server, near.id()) == Math.round(before * 1.15f) && dev.primordia.neoforge.civ.war.Defences.ofCity(server, far.id()) == other, "It counts 15% more Defenders than " + before);
            var data = RivalActs.Data.get(server).save(new CompoundTag(), helper.getLevel().registryAccess());
            helper.assertTrue(data.getCompound("Shores").getCompound(near.id().toString()).getInt("Times") == 1, "It is saved");
            // Its nation's carts take points off whoever leads its Trade.
            Shoring.forTestsPut(server, near.id(), new dev.primordia.core.civ.rival.ShoreRules.Shore(Bar.TRADE, 1, WorldClock.day(server) + 2));
            Races.push(server, near.id(), Bar.TRADE, t.id(), 40 * dev.primordia.core.civ.rival.CityRace.POINT);
            Shoring.forTestsDawn(server);
            int left = RivalCityData.get(server).race(near.id()).lead(Bar.TRADE).orElseThrow().points();
            helper.assertTrue(left == 28, "12 points less a day: " + left);
            Shoring.forTestsPut(server, near.id(), new dev.primordia.core.civ.rival.ShoreRules.Shore(Bar.TRADE, 1, WorldClock.day(server)));
            Shoring.forTestsDawn(server);
            helper.assertTrue(Shoring.of(server, near.id()).isEmpty() && heard.equals(List.of(1, 0)), "Its start and its end are told: " + heard);
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(ear);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** What the Atlas shows of a city's nation, asked for as its list has it. */
    private static dev.primordia.neoforge.network.AtlasNationPayload atlas(ServerPlayer p, RivalCity c) {
        var data = RivalCityData.get(p.server);
        data.put(data.standing(c.id(), RivalCities.townOf(p.server, p.getUUID()).orElseThrow().id(), 0).metNow());
        String name = Races.name(p.server, Races.nation(p.server, c.id())).orElseThrow();
        return dev.primordia.neoforge.civ.rival.Atlas.view(p).orElseThrow().tally().others().stream().filter(n -> n.name().equals(name)).findFirst()
                .flatMap(n -> dev.primordia.neoforge.civ.rival.AtlasNations.view(p, n.name(), n.colour())).orElseThrow();
    }

    /** The ruler stands at the Hall until they have been spoken to, or three days are over, and then goes home. */
    @GameTest(template = "floor", batch = "rival_plans_visit", timeoutTicks = 200)
    public static void aVisitingRulerStandsAtTheHall(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), 0);
        try {
            var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID());
            dev.primordia.neoforge.species.SpeciesRegistry.get(server).ensureWild(body, body.name());
            RivalCity trader = city(helper, t, "Oldmoor", RivalTrait.MERCHANT, 420, 0, body.id(), 36, 0), won = city(helper, t, "Ash", RivalTrait.BUILDER, 300, 10, 0);
            RivalCities.join(server, won.id(), t.id(), HeldKind.JOINED, 100);
            Runnable dawn = () -> {
                TownSavedData.get(server).tickOnlineDay(t.id());
                RivalPlans.newDay(server, t, new RivalPlans.Ready(true, false), (s, m, size, storm) -> RivalMoves.Done.COULD_NOT_GO);
            };
            helper.assertTrue(RulerVisits.forTestsAt(server, t).isEmpty(), "Nobody is there before");
            dawn.run();
            var ruler = RulerVisits.forTestsAt(server, t).orElseThrow();
            helper.assertTrue(RivalCityWorld.cityOf(ruler).filter(trader.id()::equals).isPresent() && Math.hypot(ruler.getX() - t.hall().x(), ruler.getZ() - t.hall().z()) < 12, "The ruler of " + trader.name() + " stands near the Hall: " + ruler.position());
            helper.assertTrue(RulerVisits.forTestsAt(server, t).filter(e -> e == ruler).isPresent(), "And only one of them");
            p.moveTo(ruler.getX() + 200, ruler.getY(), ruler.getZ());
            for (int i = 0; i < RivalPlans.STAYS; i++) dawn.run();
            helper.assertTrue(RivalPlans.visit(server, t.id()).orElseThrow().over() && RivalPlans.firstMove(server, t.id()).isPresent(), "After three days they leave, and the first move comes all the same");
            helper.assertTrue(RulerVisits.forTestsAt(server, t).isEmpty() && ruler.isRemoved(), "They have gone home");
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** After its first city a town gets a ruler's visit, and two dawns after they spoke their nation makes the first move, by the way they spoke of. */
    @GameTest(template = "floor", batch = "rival_plans_first", timeoutTicks = 200)
    public static void aRulerComesBeforeTheFirstMove(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY + 14000);
        try {
            RivalCity trader = city(helper, t, "Oldmoor", RivalTrait.MERCHANT, AWAY + 14300, 36, 0), won = city(helper, t, "Ash", RivalTrait.BUILDER, AWAY + 14100, 10, 0);
            RivalCities.join(server, won.id(), t.id(), HeldKind.JOINED, 100);
            RivalPlans.Carry none = (s, m, size, storm) -> RivalMoves.Done.COULD_NOT_GO;
            java.util.function.Consumer<RivalPlans.Ready> dawn = r -> {
                TownSavedData.get(server).tickOnlineDay(t.id());
                RivalPlans.newDay(server, t, r, none);
            };
            dawn.accept(RivalPlans.Ready.NO);
            helper.assertTrue(RivalPlans.visit(server, t.id()).isEmpty() && RivalPlans.against(server, t.id()).isEmpty(), "Nobody comes while the city's governing is still explained");
            dawn.accept(new RivalPlans.Ready(true, false));
            var visit = RivalPlans.visit(server, t.id()).orElseThrow();
            helper.assertTrue(visit.rulerCity().equals(trader.id()) && visit.city().equals(won.id()) && visit.way() == Bar.TRADE && !visit.over(), "The nearest nation's ruler comes: " + visit);
            dawn.accept(new RivalPlans.Ready(true, false));
            helper.assertTrue(RivalPlans.firstMove(server, t.id()).isEmpty(), "No move before they have spoken");
            RivalPlans.spoken(server, t.id());
            dawn.accept(new RivalPlans.Ready(true, true));
            var first = RivalPlans.firstMove(server, t.id()).orElseThrow();
            helper.assertTrue(RivalPlans.visit(server, t.id()).orElseThrow().over() && first.city().equals(won.id()) && first.way() == Bar.TRADE && first.stage().equals(java.util.Optional.of(Stage.CHOSEN)), "Told the dawn after: " + first);
            dawn.accept(new RivalPlans.Ready(true, true));
            helper.assertTrue(RivalPlans.firstMove(server, t.id()).orElseThrow().over() && RivalPlans.against(server, t.id()).isEmpty(), "It could not go, so it is over for good");
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** At four cities two nations press the town on one day, at two places and by two ways, and stand together from then on. */
    @GameTest(template = "floor", batch = "rival_plans_pair", timeoutTicks = 200)
    public static void twoNationsPressATownOnOneDay(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY + 24000);
        try {
            RivalCity trader = city(helper, t, "Oldmoor", RivalTrait.MERCHANT, AWAY + 24400, 36, 0), preacher = city(helper, t, "Hymnfell", RivalTrait.DEVOUT, AWAY + 24500, 36, 0);
            for (int i = 0; i < 3; i++) RivalCities.join(server, city(helper, t, "Ash" + i, RivalTrait.BUILDER, AWAY + 24100 + 80 * i, 30, 0).id(), t.id(), HeldKind.JOINED, 100);
            Opinions.change(server, trader.id(), t.id(), 20 - Opinions.of(server, trader.id(), t.id()));
            RivalPlans.forTestsKnows(server, t.id());
            List<RivalMove> sent = new java.util.ArrayList<>();
            Runnable dawn = () -> {
                TownSavedData.get(server).tickOnlineDay(t.id());
                RivalPlans.newDay(server, t, new RivalPlans.Ready(true, true), (s, m, size, storm) -> {
                    sent.add(m);
                    return RivalMoves.Done.LANDED;
                });
            };
            dawn.run();
            helper.assertTrue(RivalPlans.against(server, t.id()).isEmpty(), "Nobody moves on the first dawn at four cities");
            dawn.run();
            var two = RivalPlans.against(server, t.id());
            helper.assertTrue(two.size() == 2 && two.stream().allMatch(u -> u.stage() == Stage.CHOSEN && u.days() == 1), "Both are told a day ahead: " + two);
            helper.assertTrue(two.stream().map(RivalPlans.Under::nation).distinct().count() == 2 && two.stream().map(RivalPlans.Under::way).distinct().count() == 2 && two.stream().map(RivalPlans.Under::target).distinct().count() == 2, "Two nations, two ways, two cities: " + two);
            helper.assertTrue(dev.primordia.neoforge.civ.war.RealmPacts.ally(server, trader.id()).isEmpty(), "They aren't allies yet");
            CompoundTag saved = RivalActs.Data.get(server).save(new CompoundTag(), helper.getLevel().registryAccess());
            helper.assertTrue(RivalActs.Data.FACTORY.deserializer().apply(saved, helper.getLevel().registryAccess()).save(new CompoundTag(), helper.getLevel().registryAccess()).equals(saved), "It is saved");
            dawn.run();
            helper.assertTrue(sent.size() == 2, "Both come on the third: " + sent);
            helper.assertTrue(dev.primordia.neoforge.civ.war.RealmPacts.ally(server, trader.id()).equals(java.util.Optional.of(dev.primordia.neoforge.civ.war.RealmWars.side(server, preacher.id()))), "And stand together from then on");
        } finally {
            dev.primordia.neoforge.civ.war.RealmPacts.forTestsNone(server);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** At six cities a ruler with one city left who likes the town comes to ask for a treaty, once, and one who fears it gives the city up. */
    @GameTest(template = "floor", batch = "rival_plans_offer", timeoutTicks = 200)
    public static void aNationWithOneCityLeftComesWithAnOffer(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY + 27000);
        List<String> heard = new java.util.ArrayList<>();
        java.util.function.Consumer<dev.primordia.api.event.RivalEvent.Offered> ear = e -> { if (e.town.equals(t.id())) heard.add(e.offer + " " + e.open + " " + e.agreed); };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(dev.primordia.api.event.RivalEvent.Offered.class, ear);
        try {
            RivalCity friend = city(helper, t, "Oldmoor", RivalTrait.MERCHANT, AWAY + 27700, 36, 0);
            for (int i = 0; i < 5; i++) RivalCities.join(server, city(helper, t, "Ash" + i, RivalTrait.BUILDER, AWAY + 27100 + 80 * i, 30, 0).id(), t.id(), HeldKind.JOINED, 100);
            Opinions.change(server, friend.id(), t.id(), 60 - Opinions.of(server, friend.id(), t.id()));
            RivalPlans.forTestsKnows(server, t.id());
            Runnable dawn = () -> {
                TownSavedData.get(server).tickOnlineDay(t.id());
                RivalPlans.newDay(server, t, new RivalPlans.Ready(true, true), (s, m, size, storm) -> RivalMoves.Done.COULD_NOT_GO);
            };
            dawn.run();
            helper.assertTrue(RivalPlans.offered(server, t.id(), friend.id()).equals(java.util.Optional.of(dev.primordia.core.civ.rival.MoveRules.Offer.TREATY)) && heard.equals(List.of("TREATY true false")), "It asks for a treaty: " + heard + " " + RivalCities.relation(server, friend, t));
            for (int i = 0; i < RivalPlans.STAYS + 1; i++) dawn.run();
            helper.assertTrue(heard.equals(List.of("TREATY true false", "TREATY false false")), "Unanswered, its ruler goes home and doesn't ask again: " + heard);

            heard.clear();
            RivalPlans.forTestsOffer(server, t, friend.id(), dev.primordia.core.civ.rival.MoveRules.Offer.GIVES_IN);
            helper.assertTrue(RivalCities.holder(server, friend.id()).isEmpty(), "Its city isn't the town's at once");
            dawn.run();
            helper.assertTrue(RivalCityData.get(server).existing(friend.id(), t.id()).orElseThrow().held().orElseThrow().kind() == HeldKind.PARTNER && heard.equals(List.of("GIVES_IN true false", "GIVES_IN false true")), "The dawn after it is, as one won by Trade: " + heard);
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(ear);
            dev.primordia.neoforge.civ.war.RealmPacts.forTestsNone(server);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** A world from before keeps everything its cities had in mind, has no moves yet, and a town that holds a city by now gets no introduction. */
    @GameTest(template = "floor", batch = "rival_plans")
    public static void anOlderWorldHasNoMovesYet(GameTestHelper helper) throws Exception {
        CompoundTag old = SaveCorpus.read(SaveCorpus.root().resolve("0.45-hand-built-rival-plans/world/primordia_rival_acts.snbt")), was = old.copy();
        CompoundTag now = RivalActs.Data.FACTORY.deserializer().apply(old, helper.getLevel().registryAccess()).save(new CompoundTag(), helper.getLevel().registryAccess());
        for (String k : List.of("AbsorbedBy", "Festivals", "LastAct", "Minds", "Partner", "Pending")) helper.assertTrue(was.get(k).equals(now.get(k)), k + " is kept: " + now.get(k));
        helper.assertTrue(now.getCompound("Plans").getBoolean("Old") && now.getCompound("Plans").getCompound("Towns").isEmpty(), "And it says it is from before: " + now.get("Plans"));
        helper.succeed();
    }

    private static long food(GameTestHelper helper, RivalCity c) {
        return RivalCityData.get(helper.getLevel().getServer()).get(c.id()).orElseThrow().amount(Resource.FOOD);
    }

    @GameTest(template = "floor", batch = "rival_aims_raid")
    public static void aHawkGoesForTheSideItLikesLeast(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY + 5000); // its Hall is out of reach, its cities aren't
        var acts = RivalActs.Data.get(server);
        long today = WorldClock.day(server);
        try {
            var hawk = city(helper, t, "Ironwatch", RivalTrait.MARTIAL, AWAY, 40, 900);
            var free = city(helper, t, "Fernhaven", RivalTrait.BUILDER, AWAY + 100, 12, 100);
            var one = city(helper, t, "Oldmoor", RivalTrait.BUILDER, AWAY + 200, 12, 100);
            RivalCities.join(server, one.id(), t.id(), HeldKind.JOINED, 60);
            helper.assertTrue(RivalActs.act(server, hawk, today) && food(helper, free) == 80, "The only city a town holds is spared, so it raids the free one: " + food(helper, free) + ", " + food(helper, one));
            helper.assertTrue(food(helper, one) == 100 && acts.lastTarget(hawk.id()).filter(free.id()::equals).isPresent(), "And remembers it");

            var two = city(helper, t, "Reedvale", RivalTrait.BUILDER, AWAY + 300, 12, 100);
            int before = RivalCities.relation(server, hawk, t);
            RivalCities.join(server, two.id(), t.id(), HeldKind.JOINED, 60);
            helper.assertTrue(RivalCities.relation(server, hawk, t) == before - 4, "Another city makes the others like the town a little less");
            RivalCities.addRelation(server, hawk.id(), t.id(), 10, "test"); // a Martial city starts at -10
            TownRaids.forTestsSummon = true;
            try {
                RivalActs.act(server, hawk, today);
                RivalActs.Data.get(server).forget(hawk.id());
                RivalActs.act(server, hawk, today);
                helper.assertTrue(food(helper, one) == 100 && food(helper, two) == 100, "A new town is Peaceful: a city it is neutral with leaves its cities alone");
            } finally {
                TownRaids.forTestsSummon = false;
            }
            RivalCities.addRelation(server, hawk.id(), t.id(), -70, "test");
            RivalActs.Data.get(server).forget(hawk.id());
            TownRaids.forTestsSummon = true; // the test world is Peaceful
            try {
                RivalActs.act(server, hawk, today + 3);
                helper.assertTrue(food(helper, one) == 100 && food(helper, two) == 100, "Disliked, but not at war: players' cities are raided only in a war");
                RivalActs.Data.get(server).forget(hawk.id());
                dev.primordia.neoforge.civ.war.RealmWars.forTestsWar(server, hawk.id(), t.id());
                dev.primordia.neoforge.civ.war.TownSides.forTestsAway(server, t.id(), 0);
                helper.assertTrue(RivalActs.act(server, hawk, today + 3), "It acts again after 3 days");
            } finally {
                TownRaids.forTestsSummon = false;
            }
            helper.assertTrue(food(helper, one) == 80 && food(helper, two) == 100, "Two cities and disliked: now the town's nearest one is raided: " + food(helper, one));

            var poor = RivalCityData.get(server).get(hawk.id()).orElseThrow();
            RivalCities.takeStock(server, hawk.id(), Resource.FOOD, 1000);
            long left = food(helper, one), freeLeft = food(helper, free);
            RivalActs.act(server, RivalCityData.get(server).get(poor.id()).orElseThrow(), today + 6);
            helper.assertTrue(food(helper, one) == left && food(helper, two) == 100 && food(helper, free) == freeLeft, "With nothing in stock it raids nobody");
            var saved = acts.save(new CompoundTag(), helper.getLevel().registryAccess());
            var back = RivalActs.Data.FACTORY.deserializer().apply(saved, helper.getLevel().registryAccess());
            helper.assertTrue(back.lastTarget(hawk.id()).equals(acts.lastTarget(hawk.id())), "Whom it went for is saved");
        } finally {
            dev.primordia.neoforge.civ.war.RealmWars.forTestsForget(server, java.util.Set.of(t.id()));
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "rival_aims_preach")
    public static void aPreacherTurnsAHeldCityUnlessNobodyIsOn(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        var data = RivalCityData.get(server);
        Town t = town(helper, p.getUUID(), AWAY + 5000), off = town(helper, UUID.randomUUID(), AWAY + 5200);
        long today = WorldClock.day(server);
        try {
            var preacher = city(helper, t, "Hymnfell", RivalTrait.DEVOUT, AWAY, 40, 900);
            data.addToAtlas(off.id(), preacher.id());
            var one = city(helper, t, "Oldmoor", RivalTrait.BUILDER, AWAY + 200, 12, 100);
            var two = city(helper, t, "Reedvale", RivalTrait.BUILDER, AWAY + 300, 12, 100);
            for (var c : List.of(one, two)) RivalCities.join(server, c.id(), t.id(), HeldKind.JOINED, 60);
            RivalCities.addRelation(server, preacher.id(), t.id(), -60, "test");
            RivalActs.act(server, preacher, today);
            for (var c : List.of(one, two)) helper.assertTrue(data.existing(c.id(), t.id()).orElseThrow().loyalty() == 60, "By itself it does nothing to a player's cities");

            // The same cities, held by a town nobody is on for.
            var far = city(helper, off, "Saltshaw", RivalTrait.BUILDER, AWAY + 150, 12, 100);
            var farther = city(helper, off, "Thornwold", RivalTrait.BUILDER, AWAY + 180, 12, 100);
            for (var c : List.of(far, farther)) RivalCities.join(server, c.id(), off.id(), HeldKind.JOINED, 60);
            RivalCities.addRelation(server, preacher.id(), off.id(), -100, "test");
            RivalActs.act(server, preacher, today + 3);
            helper.assertTrue(data.existing(far.id(), off.id()).orElseThrow().loyalty() == 60, "A town with nobody on is left alone");
            RivalPlans.newDay(server, off, new RivalPlans.Ready(true, true), (at, m, size, storm) -> RivalMoves.Done.LANDED);
            helper.assertTrue(RivalPlans.against(server, off.id()).isEmpty(), "Nor is a move against it chosen");

            // A raid that was announced waits for a dusk when someone is on.
            var plan = TownRaids.Data.get(server).of(off.id());
            TownRaids.forTestsSummon = true;
            try {
                while (TownSavedData.get(server).onlineDays(off.id()) < 5) TownSavedData.get(server).tickOnlineDay(off.id());
                helper.assertTrue(TownRaids.summon(server, off, data.get(preacher.id()).orElseThrow()), "A raid is announced");
            } finally {
                TownRaids.forTestsSummon = false;
            }
            TownSavedData.get(server).tickOnlineDay(off.id());
            TownRaids.forTestsPlan(server, off, true);
            helper.assertTrue(plan.announced().isPresent() && TownRaids.raidOn(off.id()).isEmpty(), "At dusk nobody is on, so it doesn't come");
            helper.assertTrue(data.get(preacher.id()).orElseThrow().roster().army().isEmpty(), "and no army sets out for them");

            // A free city: every town's Influence there falls.
            var free = city(helper, t, "Fernhaven", RivalTrait.BUILDER, AWAY - 100, 80, 100);
            RivalCities.setBar(server, free.id(), t.id(), Bar.SWAY, 40, "test");
            RivalCities.addRelation(server, preacher.id(), t.id(), 200, "test");
            helper.assertTrue(RivalActs.act(server, preacher, today + 6) && data.existing(free.id(), t.id()).orElseThrow().bar(Bar.SWAY) == 40 + AimTuning.now().preachFree(),
                    "Friends with the town, it preaches in a free city: " + data.existing(free.id(), t.id()).orElseThrow().bar(Bar.SWAY));
        } finally {
            cleanUp(helper, off);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** One race a city: a rival nation pulls a town's lead down and takes it, the town takes it back, and nobody is counted twice. */
    @GameTest(template = "floor", batch = "rival_races")
    public static void aRivalNationRacesATownForACity(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY + 9000);
        try {
            var rival = city(helper, t, "Ironwatch", RivalTrait.BUILDER, AWAY, 12, 100);
            var prize = city(helper, t, "Fernhaven", RivalTrait.BUILDER, AWAY + 300, 12, 100);
            var data = RivalCityData.get(server);
            UUID nation = Races.nation(server, rival.id());
            RivalCities.setBar(server, prize.id(), t.id(), Bar.TRADE, 20, "test");
            Races.push(server, prize.id(), Bar.TRADE, nation, 500);
            helper.assertTrue(data.existing(prize.id(), t.id()).orElseThrow().bar(Bar.TRADE) == 15 && Races.others(server, prize.id(), t.id()).isEmpty(), "Its delivery pulls the town's lead down");
            var push = Races.push(server, prize.id(), Bar.TRADE, nation, 2700);
            helper.assertTrue(push.passed().equals(java.util.Optional.of(t.id())) && data.existing(prize.id(), t.id()).orElseThrow().bar(Bar.TRADE) == 0
                    && data.race(prize.id()).at(Bar.TRADE, nation) == 1200, "and what is left over leads: " + data.race(prize.id()));
            helper.assertTrue(Races.others(server, prize.id(), t.id()).get(Bar.TRADE).equals("Ironwatch 12"), "The town's card says who: " + Races.others(server, prize.id(), t.id()));
            Races.push(server, prize.id(), Bar.TRADE, nation, 9000);
            helper.assertTrue(data.race(prize.id()).at(Bar.TRADE, nation) == 7500, "It stops at the cap");
            Races.push(server, prize.id(), Bar.TRADE, Races.owner(server, prize.id()), 7000);
            helper.assertTrue(data.race(prize.id()).at(Bar.TRADE, nation) == 500, "The city's own side only pulls it down");
            RivalCities.addLoyalty(server, prize.id(), t.id(), 10, dev.primordia.core.civ.rival.LoyaltySource.TRADE);
            int at = data.existing(prize.id(), t.id()).orElseThrow().bar(Bar.TRADE);
            helper.assertTrue(at > 0 && at <= 5 && Races.others(server, prize.id(), t.id()).isEmpty(), "The town takes it back with what its own is over: " + at);

            // The Atlas tells all of it, of cities the town has met and no others.
            Races.push(server, prize.id(), Bar.SWAY, nation, 3000);
            var blind = Atlas.view(p).orElseThrow();
            helper.assertTrue(blind.tally().total() == 2 && blind.tally().yours() == 0 && blind.tally().others().isEmpty() && blind.cities().stream().allMatch(c -> c.leads().isEmpty()), "Two cities count, and nothing is told of them: " + blind.tally());
            data.put(data.standing(prize.id(), t.id(), 0).metNow());
            data.put(data.standing(rival.id(), t.id(), 0).metNow());
            var view = Atlas.view(p).orElseThrow();
            var leads = view.cities().stream().filter(c -> c.name().equals("Fernhaven")).findFirst().orElseThrow().leads();
            helper.assertTrue(leads.size() == 2 && leads.stream().anyMatch(l -> l.bar() == Bar.TRADE && l.yours() && l.points() == at)
                    && dev.primordia.core.civ.rival.AtlasRace.furthest(leads).filter(l -> l.bar() == Bar.SWAY && !l.yours() && l.who().equals("Ironwatch") && l.points() == 30).isPresent(), "Who leads what there: " + leads);
            helper.assertTrue(view.tally().others().size() == 2 && view.tally().others().stream().allMatch(n -> n.cities() == 1) && view.tally().nations().get(0).name().equals(t.name()), "Each is a nation of one: " + view.tally());
            var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            dev.primordia.neoforge.network.OpenAtlasPayload.STREAM_CODEC.encode(buf, view);
            var got = dev.primordia.neoforge.network.OpenAtlasPayload.STREAM_CODEC.decode(buf);
            helper.assertTrue(got.tally().equals(view.tally()) && got.cities().equals(view.cities()) && buf.readableBytes() == 0, "It arrives whole");
            RivalCities.join(server, prize.id(), t.id(), dev.primordia.core.civ.rival.HeldKind.PARTNER, 60);
            var won = Atlas.view(p).orElseThrow().tally();
            helper.assertTrue(won.yours() == 1 && won.others().size() == 1 && won.total() == 2, "A city won is yours: " + won);
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** A rival nation wins what a town holds by the same three bars, buys it only if the town will sell, and never has its first town. */
    @GameTest(template = "floor", batch = "rival_moves")
    public static void aRivalTakesAHeldCityByAnyWayButNeverTheFirstTown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY + 21000);
        var data = RivalCityData.get(server);
        try {
            var rival = city(helper, t, "Ironwatch", RivalTrait.MARTIAL, AWAY + 21200, 12, 900);
            java.util.List<RivalCity> held = new java.util.ArrayList<>();
            for (int i = 0; i < 3; i++) {
                var c = city(helper, t, "Fernhaven" + i, RivalTrait.MERCHANT, AWAY + 20000 + 300 * i, 30, 0);
                RivalCities.join(server, c.id(), t.id(), HeldKind.PARTNER, 80);
                held.add(data.get(c.id()).orElseThrow());
            }
            java.util.function.BiFunction<RivalCity, Bar, Integer> at = (c, b) -> data.race(c.id()).at(b, Races.nation(server, rival.id())) / 100;
            var storm = held.get(0);
            int guard = dev.primordia.neoforge.civ.war.Defences.ofCity(server, storm.id());
            helper.assertTrue(!RivalMoves.forTestsLand(server, rival, storm.id(), new RivalMoves.Move(Bar.FORCE, guard - 1, false)) && at.apply(storm, Bar.FORCE) == 0, "Fewer than its Defenders are beaten: " + guard);
            helper.assertTrue(RivalMoves.forTestsLand(server, rival, storm.id(), new RivalMoves.Move(Bar.FORCE, guard, false)) && at.apply(storm, Bar.FORCE) == 30, "As many raid it: " + data.race(storm.id()));
            helper.assertTrue(!RivalMoves.forTestsLand(server, rival, storm.id(), new RivalMoves.Move(Bar.FORCE, 2 * guard - 1, true)) && RivalCities.holder(server, storm.id()).isPresent(), "A storm needs twice as many");
            RivalMoves.forTestsDawn(server);
            helper.assertTrue(at.apply(storm, Bar.FORCE) == 0, "And Force is gone by dawn");
            helper.assertTrue(RivalMoves.forTestsLand(server, rival, storm.id(), new RivalMoves.Move(Bar.FORCE, 2 * guard, true)) && RivalCities.holder(server, storm.id()).isEmpty()
                    && data.race(storm.id()).leads().isEmpty() && dev.primordia.neoforge.civ.rival.Civilizations.together(server, storm.id(), rival.id()), "With them it is theirs");

            var sold = held.get(1);
            int fund = dev.primordia.neoforge.money.Money.fund(server, t.id());
            RivalCities.addRelation(server, rival.id(), t.id(), -RivalCities.relation(server, rival, t) - 5, "test");
            helper.assertTrue(RivalMoves.act(server, rival.id(), sold.id(), new RivalMoves.Move(Bar.TRADE, 4, false)) == RivalMoves.Done.COULD_NOT_GO, "No trade with a town it dislikes");
            RivalCities.addRelation(server, rival.id(), t.id(), 5, "test");
            for (int i = 0; i < 4; i++) RivalMoves.forTestsLand(server, rival, sold.id(), new RivalMoves.Move(Bar.TRADE, 4, false));
            helper.assertTrue(at.apply(sold, Bar.TRADE) == 96, "Four deliveries a day are 24: " + data.race(sold.id()));
            RivalCities.addLoyalty(server, sold.id(), t.id(), 6, dev.primordia.core.civ.rival.LoyaltySource.TRADE);
            helper.assertTrue(at.apply(sold, Bar.TRADE) == 96, "The loyalty a delivery wins is not counted against them as well");
            Races.push(server, sold.id(), Bar.TRADE, t.id(), 600);
            helper.assertTrue(at.apply(sold, Bar.TRADE) == 90, "The town's own trade there pulls it back");
            RivalMoves.forTestsLand(server, rival, sold.id(), new RivalMoves.Move(Bar.TRADE, 4, false));
            helper.assertTrue(!RivalMoves.answer(p, sold.id(), true) && RivalCities.holder(server, sold.id()).isPresent(), "The offer only comes at dawn");
            RivalMoves.forTestsDawn(server);
            int loyal = data.existing(sold.id(), t.id()).orElseThrow().loyalty();
            helper.assertTrue(RivalMoves.answer(p, sold.id(), false) && at.apply(sold, Bar.TRADE) == 50 && data.existing(sold.id(), t.id()).orElseThrow().loyalty() == loyal - 20, "Refused, it starts from half: " + data.race(sold.id()));
            RivalCities.addRelation(server, rival.id(), t.id(), 10, "test");
            for (int i = 0; i < 3; i++) RivalMoves.forTestsLand(server, rival, sold.id(), new RivalMoves.Move(Bar.TRADE, 4, false));
            RivalMoves.forTestsDawn(server);
            helper.assertTrue(RivalMoves.answer(p, sold.id(), true) && RivalCities.holder(server, sold.id()).isEmpty() && dev.primordia.neoforge.money.Money.fund(server, t.id()) > fund, "Sold, the town is paid");

            // By road: one of a kind is out at a time, and how each ended is told once.
            java.util.List<Boolean> told = new java.util.ArrayList<>();
            java.util.function.Consumer<dev.primordia.api.event.CityEvent.RivalMove> hear = e -> { if (e.from.equals(rival.id())) told.add(e.landed); };
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(dev.primordia.api.event.CityEvent.RivalMove.class, hear);
            try {
                var goods = new RivalMoves.Move(Bar.TRADE, 1, false);
                var last = held.get(2);
                helper.assertTrue(RivalMoves.act(server, rival.id(), last.id(), goods) == RivalMoves.Done.UNDER_WAY && RivalMoves.act(server, rival.id(), last.id(), goods) == RivalMoves.Done.COULD_NOT_GO, "One cart is out at a time");
                RivalRoads.recall(server, rival.id());
                helper.assertTrue(told.equals(List.of(false)) && at.apply(last, Bar.TRADE) == 0, "Called off, it came to nothing: " + told);
                RivalMoves.act(server, rival.id(), last.id(), goods);
                RivalRoads.forTestsHurry(rival.id());
                RivalRoads.forTestsTick(server);
                helper.assertTrue(told.equals(List.of(false, true)) && at.apply(last, Bar.TRADE) == 6, "There, its goods count: " + told + " " + data.race(last.id()));
            } finally {
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(hear);
            }

            // Its people decide about preachers: these are hungry and few entertain them.
            var swayed = held.get(2);
            boolean listens = WaysIn.toRival(server, swayed.id(), rival.id(), 0).get(Bar.SWAY) != dev.primordia.core.civ.rival.WayIn.SHUT;
            helper.assertTrue(listens && RivalMoves.forTestsLand(server, rival, swayed.id(), new RivalMoves.Move(Bar.SWAY, 3, false)) && at.apply(swayed, Bar.SWAY) > 0, "Unhappy people listen: " + data.race(swayed.id()));
            for (int i = 0; i < 12 && RivalCities.holder(server, swayed.id()).isPresent(); i++) RivalMoves.forTestsLand(server, rival, swayed.id(), new RivalMoves.Move(Bar.SWAY, 3, false));
            helper.assertTrue(RivalCities.holder(server, swayed.id()).isEmpty(), "In the end the city is theirs");

            data.setRace(t.id(), dev.primordia.core.civ.rival.CityRace.NONE.set(Bar.TRADE, Races.nation(server, rival.id()), 9900));
            RivalMoves.forTestsLand(server, rival, t.id(), new RivalMoves.Move(Bar.TRADE, 4, false));
            helper.assertTrue(TownSavedData.get(server).get(t.id()).isPresent() && data.race(t.id()).at(Bar.TRADE, Races.nation(server, rival.id())) == 5000, "The first town is never theirs: " + data.race(t.id()));
            helper.assertTrue(WaysIn.toRival(server, t.id(), rival.id(), 1000).get(Bar.FORCE) == dev.primordia.core.civ.rival.WayIn.SHUT, "And one that thinks well of the town doesn't storm it");
        } finally {
            data.setRace(t.id(), dev.primordia.core.civ.rival.CityRace.NONE);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** Allied towns never pull each other down, and a city's own tribes move its bars. */
    @GameTest(template = "floor", batch = "rival_races_allies")
    public static void alliesDontPullEachOtherDownAndTribesCount(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY + 11000), o = town(helper, q.getUUID(), AWAY + 13000);
        try {
            var prize = city(helper, t, "Fernhaven", RivalTrait.BUILDER, AWAY, 12, 100);
            var data = RivalCityData.get(server);
            data.addToAtlas(o.id(), prize.id());
            RivalCities.setBar(server, prize.id(), t.id(), Bar.TRADE, 20, "test");
            var before = Relations.get(server, Side.town(t.id()), Side.town(o.id()));
            Relations.restore(server, Side.town(t.id()), Side.town(o.id()), new dev.primordia.core.faction.Relation(50, dev.primordia.core.faction.Stance.ALLIED, 1, 0, 0));
            RivalCities.addLoyalty(server, prize.id(), o.id(), 10, dev.primordia.core.civ.rival.LoyaltySource.TRADE);
            helper.assertTrue(Races.tribeWon(server, prize.id(), o.id(), Bar.TRADE, 2).off() == 0 && data.race(prize.id()).at(Bar.TRADE, t.id()) == 2000, "An ally's trade leaves the lead alone: " + data.race(prize.id()));
            Relations.restore(server, Side.town(t.id()), Side.town(o.id()), before);
            var push = Races.tribeWon(server, prize.id(), o.id(), Bar.TRADE, 1);
            helper.assertTrue(push.off() == 2000 && push.gained() == 1300 && data.race(prize.id()).at(Bar.TRADE, o.id()) == 1300, "Friends no more, its tribe counts for a third of the bar, off the leader first: " + push);
            Races.tribeWon(server, prize.id(), t.id(), Bar.FORCE, 3);
            helper.assertTrue(data.race(prize.id()).at(Bar.FORCE, t.id()) == 1100, "One of three tribes is a ninth of it: " + data.race(prize.id()));
            RivalCities.join(server, prize.id(), t.id(), HeldKind.JOINED, 60);
            helper.assertTrue(Races.tribeWon(server, prize.id(), t.id(), Bar.SWAY, 1).points() == 0 && data.existing(prize.id(), t.id()).orElseThrow().loyalty() == 60, "At a city the town holds it does nothing");
        } finally {
            cleanUp(helper, o);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "rival_aims_nemesis")
    public static void aCityKeepsANemesisAndADoveTrades(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY + 5000);
        var acts = RivalActs.Data.get(server);
        try {
            var a = city(helper, t, "Ironwatch", RivalTrait.BUILDER, AWAY, 12, 100);
            var b = city(helper, t, "Fernhaven", RivalTrait.MARTIAL, AWAY + 200, 12, 100);
            RivalMinds.forTestsDawn(server, a);
            RivalMinds.forTestsDawn(server, b);
            helper.assertTrue(acts.nemesis(a.id()).filter(b.id()::equals).isPresent() && acts.nemesis(b.id()).filter(a.id()::equals).isPresent(), "With one other in reach, they set themselves against each other");
            var c = city(helper, t, "Oldmoor", RivalTrait.BUILDER, AWAY + 100, 12, 100);
            for (int i = 0; i < 30; i++) RivalMinds.forTestsDawn(server, a);
            helper.assertTrue(acts.nemesis(a.id()).filter(b.id()::equals).isPresent(), "And keep to it while the other does");
            helper.assertTrue(RivalMinds.leaning(server, a).orElseThrow() == Leaning.DOVE && RivalMinds.leaning(server, b).orElseThrow() == Leaning.HAWK, "Alone, a city goes by its trait");
            RivalActs.act(server, a, WorldClock.day(server));
            helper.assertTrue(acts.partner(a.id()).filter(c.id()::equals).isPresent(), "A Builder city trades with its nearest neighbour");
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** 0.39.0 playtest: "ai vehicles keep teleporting rather than actually walking". A wall in its way is driven round. */
    @GameTest(template = "floor", batch = "rival_roads_wall", timeoutTicks = 1400)
    public static void aCartDrivesRoundAWallAndNeverJumps(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        var level = helper.getLevel();
        Town t = town(helper, p.getUUID(), 0);
        var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID());
        UUID folk = UUID.randomUUID();
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).player(p.getUUID(), folk, body, body, body.name(), "TRIBAL");
        var hawk = city(helper, t, "Ironwatch", RivalTrait.MARTIAL, -250, 16, folk, 12, 100);
        var free = city(helper, t, "Fernhaven", RivalTrait.BUILDER, 250, 16, folk, 12, 100);
        BlockPos by = helper.absolutePos(new BlockPos(2, 1, 2));
        p.teleportTo(level, by.getX() - 12.5, by.getY() + 6, by.getZ() + 8.5, -90, 10); // watching it from behind
        RivalRoads.forTestsSend(server, RoadParties.Kind.RAID, hawk, free, RivalRoads.forTestsWay(hawk, free) / 2);
        java.util.List<BlockPos> wall = new java.util.ArrayList<>();
        double[] was = new double[3];
        var run = helper.startSequence().thenExecute(() -> {
            RivalRoads.forTestsTick(server);
            VehicleEntity v = RivalRoads.forTestsVehicle(RoadParties.Kind.RAID, hawk.id()).orElseThrow();
            for (int z = -2; z <= 2; z++) for (int y = 0; y < 4; y++) wall.add(v.blockPosition().offset(8, y, z));
            wall.forEach(at -> level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()));
            was[0] = v.getX();
            was[1] = v.getZ();
            was[2] = v.getX() + 14;
        });
        for (int i = 0; i < 200; i++) run = run.thenIdle(5).thenExecute(() -> RivalRoads.forTestsVehicle(RoadParties.Kind.RAID, hawk.id()).ifPresent(v -> {
            helper.assertTrue(Math.hypot(v.getX() - was[0], v.getZ() - was[1]) < 5, "It never jumps: " + Math.hypot(v.getX() - was[0], v.getZ() - was[1]));
            was[0] = v.getX();
            was[1] = v.getZ();
        }));
        run.thenExecute(() -> {
            wall.forEach(at -> level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));
            helper.assertTrue(was[0] > was[2], "It got round the wall: " + was[0] + " of " + was[2]);
            RivalRoads.recall(server, hawk.id());
            cleanUp(helper, t);
        }).thenSucceed();
    }

    @GameTest(template = "floor", batch = "rival_roads", timeoutTicks = 400)
    public static void raidersOnTheRoadCanBeStopped(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), 0);
        var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID());
        UUID folk = UUID.randomUUID();
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).player(p.getUUID(), folk, body, body, body.name(), "TRIBAL");
        var hawk = city(helper, t, "Ironwatch", RivalTrait.MARTIAL, -250, 16, folk, 12, 100);
        var free = city(helper, t, "Fernhaven", RivalTrait.BUILDER, 250, 16, folk, 12, 100);
        double half = RivalRoads.forTestsWay(hawk, free) / 2;
        BlockPos by = helper.absolutePos(new BlockPos(2, 1, 2));
        p.teleportTo(helper.getLevel(), by.getX() + 0.5, by.getY() + 3, by.getZ() + 8.5, 0, 0);
        int before = RivalCities.relation(server, hawk, t);
        RivalRoads.forTestsSend(server, RoadParties.Kind.RAID, hawk, free, half);
        double[] from = new double[1];
        VehicleEntity[] cart = new VehicleEntity[1];
        helper.startSequence().thenExecute(() -> {
            RivalRoads.forTestsTick(server);
            VehicleEntity v = RivalRoads.forTestsVehicle(RoadParties.Kind.RAID, hawk.id()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("Raiders near a player are there to be seen"));
            helper.assertTrue(v.getPassengers().size() == 2, "With a crew of two: " + v.getPassengers().size());
            from[0] = v.getX();
            cart[0] = v;
        }).thenIdle(20).thenWaitUntil(() -> helper.assertTrue(cart[0].getX() > from[0] + 4, "It drives on: " + (cart[0].getX() - from[0]))).thenExecute(() -> {
            VehicleEntity v = RivalRoads.forTestsVehicle(RoadParties.Kind.RAID, hawk.id()).orElseThrow();
            helper.assertTrue(v.isAlive() && v.getX() > from[0] + 4 && v.getX() < from[0] + 30, "It drives on: " + (v.getX() - from[0]));
            v.invulnerableTime = 0;
            v.hurt(helper.getLevel().damageSources().playerAttack(p), 10_000);
        }).thenIdle(25).thenExecute(() -> {
            RivalRoads.forTestsTick(server);
            helper.assertTrue(!RivalRoads.forTestsOut(RoadParties.Kind.RAID, hawk.id()), "Knocked out, it goes no further");
            helper.assertTrue(RivalCities.relation(server, hawk, t) == before + RoadParties.ATTACKED, "Its city holds it against the town: " + before + " to " + RivalCities.relation(server, hawk, t));
            helper.assertTrue(food(helper, free) == 100, "And nobody is raided");
        }).thenIdle(25).thenExecute(() -> {
            helper.assertTrue(cart[0].isRemoved(), "Its wreck is not left behind");
            // One that nobody stops arrives.
            RivalRoads.forTestsSend(server, RoadParties.Kind.RAID, hawk, free, 2 * half + 10);
            RivalRoads.forTestsTick(server);
            helper.assertTrue(food(helper, free) == 80 && !RivalRoads.forTestsOut(RoadParties.Kind.RAID, hawk.id()), "Raiders who arrive carry off a fifth: " + food(helper, free));
            cleanUp(helper, t);
        }).thenSucceed();
    }

    /** A town that attacks a side meets its ally from the next dawn, is told so before, and has peace with both at once (docs/alliances.md). */
    @GameTest(template = "floor", batch = "rival_aims_allies")
    public static void aTownThatAttacksMeetsTheAlly(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        long today = WorldClock.day(server);
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2)).offset(AWAY + 150, 0, 18000);
        Town t = new Town(UUID.randomUUID(), p.getUUID(), "Boldby", new Town.Hall(helper.getLevel().dimension().location().toString(), hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, today - 10);
        TownSavedData.get(server).put(t);
        java.util.Set<UUID> all = new java.util.HashSet<>(List.of(t.id()));
        TownRaids.forTestsSummon = true; // the test world is Peaceful
        try {
            var foe = city(helper, t, "Palehaven", RivalTrait.MARTIAL, AWAY, 18000, UUID.randomUUID(), 40, 900);
            var ally = city(helper, t, "Oathmoor", RivalTrait.MARTIAL, AWAY + 300, 18000, UUID.randomUUID(), 40, 900);
            all.add(foe.id());
            all.add(ally.id());
            UUID us = TownSides.id(server, t.id()), theirs = RealmWars.side(server, foe.id()), its = RealmWars.side(server, ally.id());
            for (var c : List.of(foe, ally)) RivalCities.addRelation(server, c.id(), t.id(), -RivalCities.relation(server, c, t) - 50, "test");
            helper.assertTrue(dev.primordia.neoforge.civ.war.RealmPacts.forTestsAlly(server, foe.id(), ally.id()), "Two sides are allies");
            helper.assertTrue(dev.primordia.neoforge.civ.war.RealmPacts.warns(server, foe.id()).orElseThrow().getString().contains(RealmWars.name(server, its)), "Whoever would attack one is told who else they will meet");
            for (int i = 0; i < 2 && RealmWars.state(server).war(us, theirs).isEmpty(); i++) TownSides.declare(p, foe, t); // the first may only ask whether they are sure
            helper.assertTrue(RealmWars.state(server).war(us, theirs).isPresent(), "The town declares war: " + TownSides.declareRefusal(p, foe, t));
            var war = RealmWars.state(server).war(us, its).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("The ally stays out of it"));
            helper.assertTrue(war.a().equals(its) && war.began() == today + dev.primordia.core.civ.rival.TownWarRules.WARNING, "The ally goes to war with the town, from the next dawn: " + war);
            RealmWars.forTestsPeace(server, foe.id(), t.id());
            helper.assertTrue(RealmWars.state(server).war(us, theirs).isEmpty() && RealmWars.state(server).war(us, its).isEmpty(), "One peace ends both");
            // A town they think well of is left alone by the ally.
            RealmWars.forTestsForget(server, all);
            RivalCities.addRelation(server, ally.id(), t.id(), 150, "test");
            dev.primordia.neoforge.civ.war.RealmPacts.forTestsAlly(server, foe.id(), ally.id());
            for (int i = 0; i < 2 && RealmWars.state(server).war(us, theirs).isEmpty(); i++) TownSides.declare(p, foe, t);
            helper.assertTrue(RealmWars.state(server).war(us, theirs).isPresent() && RealmWars.state(server).war(us, its).isEmpty(), "Nobody goes to war with a town they think well of");
        } finally {
            TownRaids.forTestsSummon = false;
            RealmWars.forTestsForget(server, all);
            TownSides.forTestsForget(server, all);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** A town swears to a ruler: his wars and his peace are its own, it is paid, and leaving costs it (docs/serving-a-ruler.md). */
    @GameTest(template = "floor", batch = "rival_aims_oath")
    public static void aTownServesARuler(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        long today = WorldClock.day(server);
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2)).offset(AWAY + 150, 0, 15000);
        Town t = new Town(UUID.randomUUID(), p.getUUID(), "Wheelby", new Town.Hall(helper.getLevel().dimension().location().toString(), hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, today - 10);
        TownSavedData.get(server).put(t);
        java.util.Set<UUID> all = new java.util.HashSet<>(List.of(t.id()));
        try {
            var ruler = city(helper, t, "Ironwatch", RivalTrait.MARTIAL, AWAY, 15000, UUID.randomUUID(), 40, 900);
            var foe = city(helper, t, "Coldharbour", RivalTrait.MARTIAL, AWAY + 300, 15000, UUID.randomUUID(), 40, 900);
            all.add(ruler.id());
            all.add(foe.id());
            UUID us = TownSides.id(server, t.id()), his = RealmWars.side(server, ruler.id()), theirs = RealmWars.side(server, foe.id());
            helper.assertTrue(dev.primordia.neoforge.civ.war.Oaths.offers(server, ruler, t) && dev.primordia.neoforge.civ.war.Oaths.of(server, t.id()).isEmpty(), "One who rules a side takes oaths");
            RivalCities.addRelation(server, ruler.id(), t.id(), -RivalCities.relation(server, ruler, t), "test");
            helper.assertTrue(dev.primordia.neoforge.civ.war.Oaths.swearRefusal(p, ruler, t).isPresent() && !dev.primordia.neoforge.civ.war.Oaths.swear(p, ruler, t), "Not from a town he thinks nothing of");
            RivalCities.addRelation(server, ruler.id(), t.id(), 40, "test");
            ServerPlayer other = TestPlayers.mock(helper);
            helper.assertTrue(dev.primordia.neoforge.civ.war.Oaths.swearRefusal(other, ruler, t).isPresent(), "Only the leader swears");
            RealmWars.forTestsWar(server, foe.id(), t.id());
            helper.assertTrue(dev.primordia.neoforge.civ.war.Oaths.swearRefusal(p, ruler, t).isPresent(), "Not while the town is at war");
            RealmWars.forTestsForget(server, all);
            helper.assertTrue(dev.primordia.neoforge.civ.war.Oaths.swearRefusal(p, ruler, t).isEmpty() && dev.primordia.neoforge.civ.war.Oaths.swear(p, ruler, t), "A town at peace that he thinks well of swears: " + dev.primordia.neoforge.civ.war.Oaths.swearRefusal(p, ruler, t).map(net.minecraft.network.chat.Component::getString));
            helper.assertTrue(dev.primordia.neoforge.civ.war.Oaths.serves(server, t.id(), ruler.id()) && !dev.primordia.neoforge.civ.war.Oaths.serves(server, t.id(), foe.id()) && dev.primordia.neoforge.civ.war.Oaths.forTestsReadsBack(server), "It serves him, and that is kept as written");
            helper.assertTrue(dev.primordia.neoforge.civ.war.Oaths.swearRefusal(p, foe, t).isPresent(), "And nobody else");
            // His war is the town's.
            helper.assertTrue(TownSides.declareRefusal(p, foe, t).isPresent() && !TownSides.declare(p, foe, t) && RealmWars.state(server).war(us, theirs).isEmpty(), "It declares no war of its own");
            RealmWars.forTestsWar(server, foe.id(), ruler.id());
            var war = RealmWars.state(server).war(us, theirs).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("The town is not in its ruler's war"));
            helper.assertTrue(war.a().equals(theirs) && RealmWars.state(server).war(us, his).isEmpty(), "It joins on his side: " + war);
            helper.assertTrue(TownSides.askRefusal(p, foe, t).isPresent() && TownSides.ask(p, foe, t).isEmpty() && TownSides.price(server, foe, t) == 0, "And asks for no peace of its own");
            int fund = dev.primordia.neoforge.money.Money.fund(server, t.id());
            RealmWars.count(server, foe.id(), t.id(), 4, 0, 0);
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, t.id()) == fund + 4 * dev.primordia.core.civ.rival.OathRules.HEAD, "It is paid for his enemies it strikes down: " + (dev.primordia.neoforge.money.Money.fund(server, t.id()) - fund));
            RealmWars.count(server, foe.id(), t.id(), 1000, 0, 0);
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, t.id()) == fund + dev.primordia.core.civ.rival.OathRules.HEADS_A_DAY, "Up to a sum a day: " + (dev.primordia.neoforge.money.Money.fund(server, t.id()) - fund));
            helper.assertTrue(dev.primordia.neoforge.civ.war.Oaths.pay(server, t) == dev.primordia.core.civ.rival.OathRules.pay(dev.primordia.neoforge.civ.war.Payroll.worth(server, t)), "At dawn it is paid half its troops' wages");
            // His peace is the town's.
            RealmWars.forTestsPeace(server, foe.id(), ruler.id());
            helper.assertTrue(RealmWars.state(server).war(us, theirs).isEmpty() && RealmWars.state(server).war(his, theirs).isEmpty(), "When he makes peace the town is at peace");
            // Leaving.
            RealmWars.forTestsForget(server, all);
            RealmWars.forTestsWar(server, ruler.id(), foe.id());
            helper.assertTrue(RealmWars.state(server).war(us, theirs).isPresent(), "In his next war too");
            int thought = RivalCities.relation(server, ruler, t);
            helper.assertTrue(!dev.primordia.neoforge.civ.war.Oaths.leave(other, t) && dev.primordia.neoforge.civ.war.Oaths.leave(p, t), "Only the leader breaks the oath");
            helper.assertTrue(dev.primordia.neoforge.civ.war.Oaths.of(server, t.id()).isEmpty() && RealmWars.state(server).war(us, theirs).isEmpty() && RealmWars.state(server).war(his, theirs).isPresent(), "The town is at peace with his enemies, and he is not");
            helper.assertTrue(RealmWars.state(server).truce(us, his, today) && RivalCities.relation(server, ruler, t) == thought - dev.primordia.core.civ.rival.OathRules.BROKEN, "There is a truce between them, and he thinks less of it: " + RivalCities.relation(server, ruler, t));
            helper.assertTrue(dev.primordia.neoforge.civ.war.Oaths.swearRefusal(p, ruler, t).isPresent() && !dev.primordia.neoforge.civ.war.Oaths.swear(p, ruler, t), "Nobody takes its oath again at once");
        } finally {
            dev.primordia.neoforge.civ.war.Oaths.forTestsForget(server, t.id());
            RealmWars.forTestsForget(server, all);
            TownSides.forTestsForget(server, all);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** A town of players is a side in the wars: declared on while it may be, with a day's warning, standing still while they are away. */
    @GameTest(template = "floor", batch = "rival_aims_town_war")
    public static void playersAreASideInAWar(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        long today = WorldClock.day(server);
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2)).offset(AWAY + 150, 0, 9000);
        Town t = new Town(UUID.randomUUID(), p.getUUID(), "Wheelby", new Town.Hall(helper.getLevel().dimension().location().toString(), hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, today - 10);
        TownSavedData.get(server).put(t);
        java.util.Set<UUID> all = new java.util.HashSet<>(List.of(t.id()));
        try {
            var strong = city(helper, t, "Ironwatch", RivalTrait.MARTIAL, AWAY, 9000, UUID.randomUUID(), 40, 900);
            var one = city(helper, t, "Oldmoor", RivalTrait.BUILDER, AWAY + 250, 9000, UUID.randomUUID(), 12, 100);
            all.add(strong.id());
            all.add(one.id());
            RivalCities.join(server, one.id(), t.id(), HeldKind.JOINED, 60);
            UUID us = TownSides.id(server, t.id()), them = RealmWars.side(server, strong.id());
            helper.assertTrue(us.equals(t.id()) && RealmWars.side(server, one.id()).equals(us) && RealmWars.side(server, t.id()).equals(us), "A town and the city it holds are one side");
            var side = TownSides.of(server, us).orElseThrow();
            helper.assertTrue(side.towns().size() == 1 && side.held().size() == 1 && RealmWars.name(server, us).equals("Wheelby"), "Named by its town: " + side);
            TownRaids.forTestsSummon = true; // the test world is Peaceful
            TownSides.forTestsAway(server, t.id(), 0);
            RivalCities.addRelation(server, strong.id(), t.id(), 10 - RivalCities.relation(server, strong, t), "test");
            RealmWars.forTestsDawn(server, java.util.Set.of(strong.id()), t.id(), () -> 0);
            helper.assertTrue(RealmWars.state(server).war(us, them).isEmpty(), "A Peaceful town that did nothing is spared");
            RivalCities.addRelation(server, strong.id(), t.id(), -80, "test");
            double[] weighed = RealmWars.forTestsWeigh(server, strong.id(), t.id()).orElseThrow();
            helper.assertTrue(weighed[0] >= weighed[1] && weighed[4] == 2 + dev.primordia.core.civ.rival.WarRules.city(one.level()), "It is worth a war to them, for a town's land and its city's: " + java.util.Arrays.toString(weighed));
            TownSides.forTestsAway(server, t.id(), dev.primordia.core.civ.rival.TownWarRules.AWAY);
            RealmWars.forTestsDawn(server, java.util.Set.of(strong.id()), t.id(), () -> 0);
            helper.assertTrue(RealmWars.state(server).war(us, them).isEmpty(), "Nobody declares war on a town with nobody there");
            TownSides.forTestsAway(server, t.id(), 0);
            RealmWars.forTestsDawn(server, java.util.Set.of(strong.id()), t.id(), () -> 0);
            var war = RealmWars.state(server).war(us, them).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("No war: " + java.util.Arrays.toString(weighed)));
            helper.assertTrue(war.a().equals(them) && war.began() == today + 1 && !RealmWars.atWar(server, strong.id(), t.id()) && TownSides.barred(server, strong, t), "Disliked and there: war, but nothing moves until tomorrow: " + war);
            // The day has come.
            RealmWars.forTestsForget(server, all);
            RealmWars.forTestsWar(server, strong.id(), t.id());
            helper.assertTrue(RealmWars.atWar(server, strong.id(), t.id()) && RealmWars.atWar(server, strong.id(), one.id()) && !TownSides.barred(server, strong, t), "Then it goes on, for the town and its city");
            TownSides.forTestsAway(server, t.id(), dev.primordia.core.civ.rival.TownWarRules.AWAY);
            helper.assertTrue(!RealmWars.atWar(server, strong.id(), t.id()) && TownSides.barred(server, strong, t) && RealmWars.state(server).war(us, them).isPresent(), "It stands still once all have been away 10 minutes");
            TownSides.forTestsNote(server, us, them, WorldClock.now(server), -1, -1);
            helper.assertTrue(RealmWars.atWar(server, strong.id(), t.id()), "Not in the day after they declared it themselves");
            TownSides.forTestsNote(server, us, them, -1, -1, -1);
            TownSides.forTestsAway(server, t.id(), 0);
            // Peace: asked for too early it is refused, offered it is the leader's to take.
            helper.assertTrue(TownSides.ask(p, strong, t).equals(java.util.Optional.of(false)) && TownSides.askRefusal(p, strong, t).isPresent() && TownSides.ask(p, strong, t).isEmpty(), "Winning, they say no, and the town can't ask again at once");
            ServerPlayer other = TestPlayers.mock(helper);
            TownSides.forTestsNote(server, us, them, -1, today, today);
            helper.assertTrue(TownSides.offered(server, strong, t) && !TownSides.answer(other, strong, t, true) && TownSides.forTestsReadsBack(server), "An offer waits for the leader, and is kept as written");
            helper.assertTrue(TownSides.answer(p, strong, t, true) && RealmWars.state(server).war(us, them).isEmpty() && RealmWars.state(server).truce(us, them, today), "The leader takes it: peace, and a truce");
            helper.assertTrue(TownSides.declareRefusal(p, strong, t).isPresent() && !TownSides.declare(p, strong, t), "Under the truce the town can't declare war");
            RealmWars.forTestsForget(server, all);
            helper.assertTrue(TownSides.declareRefusal(other, strong, t).isPresent() && TownSides.declare(p, strong, t), "Only its leader declares war");
            war = RealmWars.state(server).war(us, them).orElseThrow();
            helper.assertTrue(war.a().equals(us) && war.began() == today && TownSides.forTestsNoteOf(server, us, them).orElseThrow().declared() >= 0 && RealmWars.atWar(server, strong.id(), t.id()), "It begins at once: " + war);
        } finally {
            TownRaids.forTestsSummon = false;
            RealmWars.forTestsForget(server, all);
            TownSides.forTestsForget(server, all);
            cleanUp(helper, t);
        }
        helper.succeed();
    }
    /** Money for peace: the side behind pays the one ahead a fixed sum at each dawn played, and nothing is minted. */
    @GameTest(template = "floor", batch = "rival_aims_raid")
    public static void peaceIsPaidFor(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        long today = WorldClock.day(server);
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2)).offset(AWAY + 150, 0, 9600);
        Town t = new Town(UUID.randomUUID(), p.getUUID(), "Payham", new Town.Hall(helper.getLevel().dimension().location().toString(), hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, today - 10);
        TownSavedData.get(server).put(t);
        java.util.Set<UUID> all = new java.util.HashSet<>(List.of(t.id()));
        try {
            var strong = city(helper, t, "Tollgard", RivalTrait.MARTIAL, AWAY, 9600, UUID.randomUUID(), 40, 900);
            all.add(strong.id());
            UUID us = TownSides.id(server, t.id()), them = RealmWars.side(server, strong.id());
            TownSides.forTestsAway(server, t.id(), 0);
            RealmWars.forTestsWar(server, strong.id(), t.id());
            helper.assertTrue(TownSides.price(server, strong, t) == 0, "In a level war no peace is for sale");
            RealmWars.count(server, t.id(), strong.id(), 0, 0, 5);
            int daily = TownSides.price(server, strong, t);
            helper.assertTrue(daily > 0 && !RealmWars.forTestsGrants(server, us, them), "Behind, and refused for nothing: it has a price: " + daily);
            ServerPlayer other = TestPlayers.mock(helper);
            helper.assertTrue(!TownSides.buy(other, strong, t, daily) && !TownSides.buy(p, strong, t, daily + 1) && RealmWars.state(server).war(us, them).isPresent(), "Only the leader, and only at the sum shown");
            helper.assertTrue(TownSides.buy(p, strong, t, daily) && RealmWars.state(server).war(us, them).isEmpty() && RealmWars.state(server).truce(us, them, today), "The leader agrees: peace, and a truce");
            var owed = dev.primordia.neoforge.civ.war.WarPayments.between(server, t.id(), them).orElseThrow();
            helper.assertTrue(owed.from().equals(t.id()) && owed.daily() == daily && owed.left() == dev.primordia.core.civ.rival.WarPayRules.DAYS && dev.primordia.neoforge.civ.war.WarPayments.forTestsReadsBack(server), "Fixed as agreed, and kept as written: " + owed);
            // A dawn played: out of the fund, into the city's market.
            int fund = dev.primordia.neoforge.money.Money.fund(server, t.id());
            if (fund < daily * 3) dev.primordia.neoforge.money.Money.earnFund(server, t.id(), daily * 3 - fund, dev.primordia.core.money.MoneyRules.DEBUG);
            fund = dev.primordia.neoforge.money.Money.fund(server, t.id());
            int purse = dev.primordia.neoforge.civ.rival.Markets.purse(server, strong);
            dev.primordia.neoforge.civ.war.WarPayments.forTestsDawn(server);
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, t.id()) == fund - daily && dev.primordia.neoforge.civ.rival.Markets.purse(server, strong) == purse + daily, "What the town pays, the city has");
            // Nobody here: nothing falls due, nothing is missed.
            TownSides.forTestsAway(server, t.id(), dev.primordia.core.civ.rival.TownWarRules.AWAY);
            dev.primordia.neoforge.civ.war.WarPayments.forTestsDawn(server);
            owed = dev.primordia.neoforge.civ.war.WarPayments.between(server, t.id(), them).orElseThrow();
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, t.id()) == fund - daily && owed.left() == dev.primordia.core.civ.rival.WarPayRules.DAYS - 1 && owed.missed() == 0, "A dawn with nobody there doesn't count: " + owed);
            TownSides.forTestsAway(server, t.id(), 0);
            // A fund that is short: a miss, and after the second the truce is over, without a war.
            dev.primordia.neoforge.money.Money.charge(server, t.id(), dev.primordia.neoforge.money.Money.fund(server, t.id()), dev.primordia.core.money.MoneyRules.DEBUG);
            dev.primordia.neoforge.civ.war.WarPayments.forTestsDawn(server);
            owed = dev.primordia.neoforge.civ.war.WarPayments.between(server, t.id(), them).orElseThrow();
            helper.assertTrue(owed.missed() == 1 && owed.left() == dev.primordia.core.civ.rival.WarPayRules.DAYS - 1 && RealmWars.state(server).truce(us, them, today), "Short: missed, still owed, the truce holds: " + owed);
            dev.primordia.neoforge.civ.war.WarPayments.forTestsDawn(server);
            helper.assertTrue(dev.primordia.neoforge.civ.war.WarPayments.between(server, t.id(), them).isEmpty() && !RealmWars.state(server).truce(us, them, today) && RealmWars.state(server).war(us, them).isEmpty(), "Twice: the truce is over, and that is all");
            // Paying off the rest at once.
            dev.primordia.neoforge.civ.war.WarPayments.forTestsBegin(server, t.id(), them, 10);
            dev.primordia.neoforge.money.Money.earnFund(server, t.id(), 10 * dev.primordia.core.civ.rival.WarPayRules.DAYS, dev.primordia.core.money.MoneyRules.DEBUG);
            purse = dev.primordia.neoforge.civ.rival.Markets.purse(server, strong);
            helper.assertTrue(!dev.primordia.neoforge.civ.war.WarPayments.payOff(other, t, them) && dev.primordia.neoforge.civ.war.WarPayments.payOff(p, t, them)
                    && dev.primordia.neoforge.civ.war.WarPayments.between(server, t.id(), them).isEmpty() && dev.primordia.neoforge.civ.rival.Markets.purse(server, strong) == purse + 10 * dev.primordia.core.civ.rival.WarPayRules.DAYS, "The rest at once, by one who may spend the fund");
            // The other way: a side that is behind and offers peace pays for it, only what its market holds.
            RealmWars.forTestsForget(server, all);
            RealmWars.forTestsWar(server, strong.id(), t.id());
            RealmWars.count(server, strong.id(), t.id(), 0, 0, 5);
            int theirs = dev.primordia.neoforge.civ.war.WarPayments.owes(server, them, us);
            TownSides.forTestsNote(server, us, them, -1, today, -1);
            helper.assertTrue(theirs > 0 && TownSides.answer(p, strong, t, true), "Behind, it would pay: " + theirs);
            owed = dev.primordia.neoforge.civ.war.WarPayments.between(server, t.id(), them).orElseThrow();
            dev.primordia.neoforge.civ.rival.Markets.forTestsPurse(server, strong, Math.max(1, theirs / 2));
            fund = dev.primordia.neoforge.money.Money.fund(server, t.id());
            dev.primordia.neoforge.civ.war.WarPayments.forTestsDawn(server);
            helper.assertTrue(owed.from().equals(them) && owed.daily() == theirs && dev.primordia.neoforge.money.Money.fund(server, t.id()) == fund + Math.max(1, theirs / 2) && dev.primordia.neoforge.civ.rival.Markets.purse(server, strong) == 0, "The town gets what there is, and nothing is minted");
        } finally {
            RealmWars.forTestsForget(server, all);
            TownSides.forTestsForget(server, all);
            dev.primordia.neoforge.civ.war.WarPayments.forTestsForget(server, all);
            cleanUp(helper, t);
        }
        helper.succeed();
    }
    /** In a war a rival lord falls on the town itself: his troops come in waves, a lost raid takes what a raid takes, and then the town has safe days. */
    @GameTest(template = "floor", batch = "rival_aims_lord_raid")
    public static void aLordFallsOnTheTown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        var towns = TownSavedData.get(server);
        Town t = town(helper, p.getUUID(), 0);
        java.util.Set<UUID> all = new java.util.HashSet<>(List.of(t.id()));
        BlockPos h = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
        try {
            var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID());
            UUID folk = UUID.randomUUID();
            dev.primordia.neoforge.species.SpeciesRegistry.get(server).player(p.getUUID(), folk, body, body, body.name(), "TRIBAL");
            var home = city(helper, t, "Tollgard", RivalTrait.MARTIAL, 250, 0, folk, 40, 900);
            all.add(home.id());
            UUID lord = UUID.randomUUID(), us = TownSides.id(server, t.id()), them = RealmWars.side(server, home.id());
            TownRaids.forTestsSummon = true; // the test world is Peaceful
            TownSides.forTestsAway(server, t.id(), 0);
            p.moveTo(h.getX() + 1.5, h.getY(), h.getZ() + 0.5);
            while (towns.onlineDays(t.id()) < dev.primordia.core.civ.rival.TownWarRules.YOUNG) towns.tickOnlineDay(t.id());
            helper.assertTrue(!TownRaids.lordMay(server, t, home) && TownRaids.lord(server, t, home, lord, "Garron", 30).isEmpty(), "No lord comes at peace");
            RealmWars.forTestsWar(server, home.id(), t.id());
            TownSides.forTestsAway(server, t.id(), dev.primordia.core.civ.rival.TownWarRules.AWAY);
            helper.assertTrue(!TownRaids.lordMay(server, t, home), "Nor in a war that stands still");
            TownSides.forTestsAway(server, t.id(), 0);
            helper.assertTrue(TownRaids.lordMay(server, t, home), "In a war that goes, with a member on, he may");
            // Thirty troops: 18 at once, the others as these fall.
            var raid = TownRaids.lord(server, t, home, lord, "Garron", 30).orElseThrow();
            var first = TownRaids.forTestsRaiders(t.id());
            helper.assertTrue(first.size() == dev.primordia.core.civ.war.LordRaidRules.WAVE, "A wave of his troops comes: " + first.size());
            for (var r : first) r.kill();
            TownRaids.forTestsStep(server, t.id(), true);
            var second = TownRaids.forTestsRaiders(t.id()).stream().filter(net.minecraft.world.entity.Entity::isAlive).toList();
            helper.assertTrue(second.size() == 12 && TownRaids.raidOn(t.id()).isPresent(), "The rest come on: " + second.size());
            for (var r : second) r.kill();
            int fund = dev.primordia.neoforge.money.Money.fund(server, t.id());
            TownRaids.forTestsStep(server, t.id(), true);
            var result = TownRaids.lordResult(lord).orElseThrow();
            helper.assertTrue(TownRaids.raidOn(t.id()).isEmpty() && result.beaten() && result.killed() == 30 && TownRaids.lordResult(lord).isEmpty(), "All fallen: he is beaten, and whoever sent him hears it once: " + result);
            var war = RealmWars.state(server).war(us, them).orElseThrow();
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, t.id()) == fund && (war.a().equals(them) ? war.lostA() : war.lostB()) == 30, "Nothing taken, and his dead count for the war: " + war);
            long online = towns.onlineDays(t.id());
            var plan = TownRaids.Data.get(server).of(t.id());
            helper.assertTrue(!TownRaids.lordMay(server, t, home) && plan.lordSame.get(them) == online + dev.primordia.core.civ.war.LordRaidRules.SAME && plan.lordSafe < 0, "His side stays away for a while; others need not");
            // Another day, another lord: this time the square is his.
            plan.lordSame.clear();
            towns.tickOnlineDay(t.id());
            dev.primordia.neoforge.money.Money.earnFund(server, t.id(), 5000, dev.primordia.core.money.MoneyRules.DEBUG);
            fund = dev.primordia.neoforge.money.Money.fund(server, t.id());
            raid = TownRaids.lord(server, t, home, lord, "Garron", 5).orElseThrow();
            TownRaids.forTestsRaiders(t.id()).get(0).moveTo(h.getX() + 0.5, h.getY(), h.getZ() + 1.5);
            p.moveTo(h.getX() + 30.5, h.getY(), h.getZ() + 0.5);
            raid.meter = 0.9999;
            TownRaids.forTestsStep(server, t.id(), true);
            result = TownRaids.lordResult(lord).orElseThrow();
            online = towns.onlineDays(t.id());
            helper.assertTrue(TownRaids.raidOn(t.id()).isEmpty() && !result.beaten() && dev.primordia.neoforge.money.Money.fund(server, t.id()) < fund, "He holds the square and takes what a raid takes: " + fund + " -> " + dev.primordia.neoforge.money.Money.fund(server, t.id()));
            helper.assertTrue(plan.lordSafe == online + dev.primordia.core.civ.war.LordRaidRules.SAFE && !TownRaids.lordMay(server, t, home), "Then the town is safe from every lord for a while");
            // And he goes there by himself: a lord of that city, out in the war, makes for the town and falls on it once he stands before it.
            plan.lordSafe = -1;
            plan.lordSame.clear();
            towns.tickOnlineDay(t.id());
            p.moveTo(h.getX() + 1.5, h.getY(), h.getZ() + 0.5);
            var out = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, home.id(), h.getX() + dev.primordia.core.civ.war.LordRaidRules.CAMP, h.getZ());
            var wants = dev.primordia.neoforge.civ.war.Roamers.forTestsWants(server, home.id());
            helper.assertTrue(wants.stream().anyMatch(w -> w.goal() == dev.primordia.core.civ.roam.Roamer.Goal.RAID && w.target().equals(t.id())) && out.purpose().same(dev.primordia.core.civ.roam.Roamer.Goal.RAID, t.id()),
                    "A lord at war weighs the town, and with nobody on guard goes for it: " + out.purpose());
            dev.primordia.neoforge.civ.war.Roamers.forTestsTick(server);
            helper.assertTrue(!TownRaids.lordAt(t.id(), out.id()) && !TownRaids.lordCamped(server, out.id()), "The lord of a seat is its ruler, who comes to take the town: he camps a day before it first");
            TownRaids.forTestsCamped(server, out.id(), dev.primordia.core.civ.war.HeldTownRules.CAMPS);
            dev.primordia.neoforge.civ.war.Roamers.forTestsTick(server);
            helper.assertTrue(TownRaids.lordAt(t.id(), out.id()) && !TownRaids.forTestsRaiders(t.id()).isEmpty(), "Then he falls on it");
            for (var r : TownRaids.forTestsRaiders(t.id())) r.kill();
            for (int i = 0; i < 8 && TownRaids.raidOn(t.id()).isPresent(); i++) {
                TownRaids.forTestsStep(server, t.id(), true);
                for (var r : TownRaids.forTestsRaiders(t.id())) if (r.isAlive()) r.kill();
            }
            helper.assertTrue(TownRaids.raidOn(t.id()).isEmpty() && TownRaids.lordEnded(out.id()), "Beaten off");
            dev.primordia.neoforge.civ.war.Roamers.forTestsTick(server);
            var after = dev.primordia.neoforge.civ.war.Roamers.get(server, out.id());
            helper.assertTrue(!TownRaids.lordEnded(out.id()) && after.map(x -> !x.purpose().same(dev.primordia.core.civ.roam.Roamer.Goal.RAID, t.id()) && x.roster().size() < out.roster().size()).orElse(true), "He hears of it, and is off home with fewer or broken: " + after);
        } finally {
            TownRaids.forTestsSummon = false;
            dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, all);
            TownRaids.forTestsForget(server, t.id());
            RealmWars.forTestsForget(server, all);
            TownSides.forTestsForget(server, all);
            cleanUp(helper, t);
        }
        helper.succeed();
    }
    /** The people of a town from before rulers took towns are told once that one can, and never in a world that knows. */
    @GameTest(template = "floor", batch = "rival_aims_held_town_told")
    public static void anOldTownIsToldThatItCanBeTaken(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p.getUUID(), 0);
        try {
            var before = dev.primordia.neoforge.util.Notices.waiting(p.server, p.getUUID()).size();
            dev.primordia.neoforge.civ.war.HeldTowns.forTestsWarn(p.server, true);
            helper.assertTrue(dev.primordia.neoforge.util.Notices.waiting(p.server, p.getUUID()).size() == before, "A world that knows says nothing");
            dev.primordia.neoforge.civ.war.HeldTowns.forTestsWarn(p.server, false);
            var told = dev.primordia.neoforge.util.Notices.waiting(p.server, p.getUUID());
            helper.assertTrue(told.size() == before + 1 && told.get(before).getString().contains(t.name()), "An old one tells whoever lives in a town: " + told);
            dev.primordia.neoforge.util.Notices.deliver(p);
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** A ruler's siege takes a town of players for real: nothing built is touched, and it comes back retaken, bought, at a peace or when the time is up. */
    @GameTest(template = "floor", batch = "rival_aims_held_town")
    public static void aRulerTakesATownAndItComesBack(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        var towns = TownSavedData.get(server);
        Town t = town(helper, p.getUUID(), 0);
        java.util.Set<UUID> all = new java.util.HashSet<>(List.of(t.id()));
        BlockPos h = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
        try {
            var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID());
            UUID folk = UUID.randomUUID();
            dev.primordia.neoforge.species.SpeciesRegistry.get(server).player(p.getUUID(), folk, body, body, body.name(), "TRIBAL");
            var home = city(helper, t, "Tollgard", RivalTrait.MARTIAL, 250, 0, folk, 40, 900);
            all.add(home.id());
            UUID lord = UUID.randomUUID(), us = TownSides.id(server, t.id()), them = RealmWars.side(server, home.id());
            TownRaids.forTestsSummon = true; // the test world is Peaceful
            TownSides.forTestsAway(server, t.id(), 0);
            while (towns.onlineDays(t.id()) < dev.primordia.core.civ.rival.TownWarRules.YOUNG) towns.tickOnlineDay(t.id());
            RealmWars.forTestsWar(server, home.id(), t.id());
            p.moveTo(h.getX() + 30.5, h.getY(), h.getZ() + 0.5);
            int fund = dev.primordia.neoforge.money.Money.fund(server, t.id());
            var raid = TownRaids.lord(server, t, home, lord, "Garron", 30, true).orElseThrow();
            TownRaids.forTestsRaiders(t.id()).get(0).moveTo(h.getX() + 0.5, h.getY(), h.getZ() + 1.5);
            raid.meter = 0.5;
            p.moveTo(h.getX() + 1.5, h.getY(), h.getZ() + 0.5);
            TownRaids.forTestsStep(server, t.id(), true);
            helper.assertTrue(raid.meter == 0 && !dev.primordia.neoforge.civ.war.HeldTowns.is(server, t.id()), "Whoever steps back into the square starts their hold again: " + raid.meter);
            p.moveTo(h.getX() + 30.5, h.getY(), h.getZ() + 0.5);
            raid.meter = 0.9999;
            TownRaids.forTestsStep(server, t.id(), true);
            var now = dev.primordia.neoforge.civ.war.HeldTowns.held(server, t.id()).orElseThrow();
            var result = TownRaids.lordResult(lord).orElseThrow();
            helper.assertTrue(TownRaids.raidOn(t.id()).isEmpty() && now.holder().equals(them) && now.city().equals(home.id()) && now.troops() >= 1 && result.killed() == now.troops() && dev.primordia.neoforge.civ.war.HeldTowns.forTestsReadsBack(server),
                    "The square held to the full with its people there: the town is the ruler's to hold, and his troops stay: " + now);
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, t.id()) == fund, "Nothing is carried off at the taking");
            // What its people can't do, and what it costs.
            helper.assertTrue(!dev.primordia.neoforge.civ.Roles.may(server, t, p.getUUID(), dev.primordia.core.civ.TownRoles.Act.BUILD) && dev.primordia.neoforge.civ.Roles.may(server, t, p.getUUID(), dev.primordia.core.civ.TownRoles.Act.FUND)
                    && dev.primordia.neoforge.civ.war.HeldTowns.refusal(server, t).isPresent(), "Nothing is built there, but the fund is still theirs to spend");
            helper.assertTrue(!TownRaids.lordMay(server, t, home), "No lord comes to a town that is held");
            int purse = dev.primordia.neoforge.civ.rival.Markets.purse(server, home);
            helper.assertTrue(dev.primordia.neoforge.civ.war.HeldTowns.income(server, t.id(), 40) && dev.primordia.neoforge.civ.rival.Markets.purse(server, home) == purse + 40, "What the town earns by itself goes to its holder");
            // Bought back.
            int price = dev.primordia.neoforge.civ.war.HeldTowns.price(server, t);
            ServerPlayer other = TestPlayers.mock(helper);
            dev.primordia.neoforge.money.Money.earnFund(server, t.id(), price, dev.primordia.core.money.MoneyRules.DEBUG);
            purse = dev.primordia.neoforge.civ.rival.Markets.purse(server, home);
            helper.assertTrue(price > 0 && dev.primordia.neoforge.civ.war.HeldTowns.sells(server, home, t) && !dev.primordia.neoforge.civ.war.HeldTowns.buyBack(other, home, t) && dev.primordia.neoforge.civ.war.HeldTowns.buyBack(p, home, t) && !dev.primordia.neoforge.civ.war.HeldTowns.is(server, t.id())
                    && dev.primordia.neoforge.civ.rival.Markets.purse(server, home) == purse + price && dev.primordia.neoforge.civ.Roles.may(server, t, p.getUUID(), dev.primordia.core.civ.TownRoles.Act.BUILD), "Bought back by one who may spend the fund, and theirs as it was: " + price);
            // Retaken at the square: every one of those who hold it, before dawn.
            dev.primordia.neoforge.civ.war.HeldTowns.forTestsPut(server, new dev.primordia.core.civ.war.HeldTown(t.id(), them, home.id(), towns.onlineDays(t.id()), 24));
            helper.assertTrue(dev.primordia.neoforge.civ.war.HeldTowns.retakeRefusal(other, t).isPresent() && dev.primordia.neoforge.civ.war.HeldTowns.retake(p, t), "Its own Marshal or leader calls it");
            var out = TownRaids.forTestsRaiders(t.id());
            helper.assertTrue(out.size() == dev.primordia.core.civ.war.LordRaidRules.WAVE && out.stream().allMatch(r -> r.distanceToSqr(h.getX(), r.getY(), h.getZ()) <= 24 * 24), "Those who hold it come out about the square: " + out.size());
            for (var r : out) r.kill();
            TownRaids.forTestsStep(server, t.id(), false);
            helper.assertTrue(dev.primordia.neoforge.civ.war.HeldTowns.held(server, t.id()).map(x -> x.troops() == 24 - dev.primordia.core.civ.war.LordRaidRules.WAVE).orElse(false) && TownRaids.raidOn(t.id()).isEmpty(), "Dawn comes first: still held, but those who fell are gone: " + dev.primordia.neoforge.civ.war.HeldTowns.held(server, t.id()));
            helper.assertTrue(dev.primordia.neoforge.civ.war.HeldTowns.retake(p, t), "The next night");
            for (int i = 0; i < 6 && TownRaids.raidOn(t.id()).isPresent(); i++) {
                for (var r : TownRaids.forTestsRaiders(t.id())) if (r.isAlive()) r.kill();
                TownRaids.forTestsStep(server, t.id(), true);
            }
            helper.assertTrue(!dev.primordia.neoforge.civ.war.HeldTowns.is(server, t.id()), "All of them down: the town is free");
            // The time runs out, and a peace gives it back.
            dev.primordia.neoforge.civ.war.HeldTowns.forTestsPut(server, new dev.primordia.core.civ.war.HeldTown(t.id(), them, home.id(), towns.onlineDays(t.id()), 10));
            dev.primordia.neoforge.civ.war.HeldTowns.forTestsSettle(server);
            helper.assertTrue(dev.primordia.neoforge.civ.war.HeldTowns.is(server, t.id()), "In the war it stays held");
            for (int i = 0; i < dev.primordia.core.civ.war.HeldTownRules.DAYS; i++) towns.tickOnlineDay(t.id());
            dev.primordia.neoforge.civ.war.HeldTowns.forTestsSettle(server);
            helper.assertTrue(!dev.primordia.neoforge.civ.war.HeldTowns.is(server, t.id()), "After 20 days played it comes back by itself");
            dev.primordia.neoforge.civ.war.HeldTowns.forTestsPut(server, new dev.primordia.core.civ.war.HeldTown(t.id(), them, home.id(), towns.onlineDays(t.id()), 10));
            RealmWars.forTestsPeace(server, home.id(), t.id());
            dev.primordia.neoforge.civ.war.HeldTowns.forTestsSettle(server);
            helper.assertTrue(!dev.primordia.neoforge.civ.war.HeldTowns.is(server, t.id()), "Any peace gives it back");
        } finally {
            TownRaids.forTestsSummon = false;
            TownRaids.forTestsForget(server, t.id());
            dev.primordia.neoforge.civ.war.HeldTowns.forTestsForget(server, all);
            RealmWars.forTestsForget(server, all);
            TownSides.forTestsForget(server, all);
            cleanUp(helper, t);
        }
        helper.succeed();
    }
}
