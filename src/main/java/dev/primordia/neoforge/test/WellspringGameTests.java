package dev.primordia.neoforge.test;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.WellspringRules;
import dev.primordia.core.civ.WellspringTuning;
import dev.primordia.core.civ.Wellsprings;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.vehicle.Errand;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.ClaimPosts;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.WellspringDeals;
import dev.primordia.neoforge.civ.rival.WellspringWorld;
import dev.primordia.neoforge.civ.vehicle.Errands;
import dev.primordia.neoforge.civ.vehicle.Preaching;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.VehicleSavedData;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Working a wellspring with vehicles, and getting one without a fight. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class WellspringGameTests {
    private WellspringGameTests() {}

    /** A town with its Hall this far from the test floor, so that a wellspring on the floor isn't at home. */
    private static Town town(GameTestHelper helper, ServerPlayer p, String name, int far) {
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2)).offset(0, 0, far);
        Town t = new Town(UUID.randomUUID(), p.getUUID(), name, new Town.Hall(helper.getLevel().dimension().location().toString(),
                hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
        TownSavedData data = TownSavedData.get(p.server);
        data.put(t);
        data.addBuilding(t.id(), new TownBuilding.Placed(TownBuilding.WORKSHOP, CityPlan.plots(2).get(0), UUID.randomUUID(), true));
        return t;
    }

    private static RivalCity city(GameTestHelper helper, Town t, RivalTrait trait, int offsetX) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(3, 1, 3)).offset(offsetX, 0, 0);
        RivalCity city = new RivalCity(UUID.randomUUID(), "Gatewick", UUID.randomUUID(), 0, trait, level.dimension().location().toString(), c.getX(), c.getY(), c.getZ(), 2, 2, 24,
                new ArrayList<>(List.of(TownBuilding.HOUSE, TownBuilding.MARKET, TownBuilding.WORKSHOP)), Stockpile.EMPTY, 0, 0, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        RivalCityData.get(level.getServer()).put(city);
        RivalCityData.get(level.getServer()).addToAtlas(t.id(), city.id());
        return city;
    }

    private static VehicleEntity vehicle(GameTestHelper helper, Town t, BlockPos at, VehiclePart part, String piece) {
        VehicleDesign d = VehicleDesign.of("Test", VehiclePart.CART, part == null ? List.of(VehiclePart.WHEELS) : List.of(VehiclePart.WHEELS, part), VehicleLooks.DEFAULT);
        if (piece != null) {
            d = VehicleDesign.framed(d.layout().place(new ShipLayout.Placed(piece, 2, 1, piece.equals("v_horn") ? 1 : 3)));
        }
        VehicleEntity v = Vehicles.spawn(helper.getLevel(), helper.absolutePos(at), d, t.id(), 0);
        VehicleSavedData.get(helper.getLevel().getServer()).addVehicle(t.id(), v.getUUID(), "Test");
        return v;
    }

    private static CreatureEntity crew(ServerLevel level, ServerPlayer p, VehicleEntity v) {
        CreatureEntity guard = Primordia.CREATURE.get().create(level);
        guard.moveTo(v.getX(), v.getY(), v.getZ(), 0, 0);
        level.addFreshEntity(guard);
        guard.tame(p);
        guard.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()));
        dev.primordia.neoforge.work.Work.setJob(guard, dev.primordia.core.work.Job.GUARD);
        guard.startRiding(v, true);
        p.moveTo(v.getX() + 2, v.getY(), v.getZ(), 0, 0);
        return guard;
    }

    private static Wellsprings.Site spring(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(4, 1, 4));
        return WellspringWorld.forTestsAdd(helper.getLevel().getServer(), helper.getLevel().dimension().location().toString(), at.getX(), at.getZ(), Wellsprings.Kind.GOLD);
    }

    private static Wellsprings.Site now(GameTestHelper helper, Wellsprings.Site s) {
        return WellspringWorld.forTestsGet(helper.getLevel().getServer(), s.id()).orElseThrow();
    }

    private static boolean holds(GameTestHelper helper, Wellsprings.Site s, Town t) {
        return now(helper, s).state() == Wellsprings.State.TOWN && t.id().equals(now(helper, s).who())
                && TownSavedData.get(helper.getLevel().getServer()).posts(t.id()).stream().anyMatch(p -> p.id().equals(now(helper, s).post()));
    }

    private static void cleanUp(GameTestHelper helper, Wellsprings.Site s, Town... towns) {
        var server = helper.getLevel().getServer();
        SaveCorpusWriter.snapshot(server); // no-op unless writing the save corpus
        WellspringWorld.forTestsForget(server, s.id());
        for (Town t : towns) {
            for (var post : List.copyOf(TownSavedData.get(server).posts(t.id()))) {
                helper.getLevel().removeBlock(new BlockPos(post.x(), post.y(), post.z()), false);
                TownSavedData.get(server).removePost(t.id(), post.id());
            }
            dev.primordia.neoforge.claim.Claims.releaseAll(server, new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, t.id()));
            TownSavedData.get(server).remove(t.id());
            var rivals = RivalCityData.get(server);
            for (UUID city : rivals.atlas(t.id())) RivalCityWorld.forget(server, city);
            rivals.forgetTown(t.id());
        }
    }

    @GameTest(template = "floor", batch = "wellspring_harvester", timeoutTicks = 1200)
    public static void aHarvesterGoesBackAndForthByItself(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p, "Wheelby", 400);
        var s = spring(helper);
        helper.assertTrue(ClaimPosts.plant(level, t, s) && holds(helper, s, t), "The town's post stands on it");
        WellspringWorld.forTestsPut(server, now(helper, s).withStore(3));
        VehicleEntity v = vehicle(helper, t, new BlockPos(6, 1, 6), null, "v_tap_rig");
        var guard = crew(level, p, v);
        var no = Errands.sendToWell(p, v);
        helper.assertTrue(no.isEmpty(), "It is sent to work it: " + no.map(Component::getString).orElse(""));
        if (!Errands.forTestsAt(v).equals("well there")) Errands.forTestsStep(level, v, true);
        helper.assertTrue(Errands.forTestsAt(v).equals("well there"), "It is there: " + Errands.forTestsAt(v));
        long before = dev.primordia.neoforge.money.Money.fund(server, t.id());
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(Errands.forTestsAt(v).equals("haul"), "It takes all there is and goes home: " + Errands.forTestsAt(v) + ", "
                + now(helper, s).store() + " left")).thenExecute(() -> {
            helper.assertTrue(now(helper, s).store() == 0 && WellspringWorld.Data.get(server).load(v.getUUID()).orElseThrow().n() == 3, "The store went down by what it has aboard");
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, t.id()) == before, "Nothing has come in yet");
            Errands.forTestsStep(level, v, true);
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, t.id()) == before + dev.primordia.core.civ.rival.RivalCityRules.worth(WellspringRules.delivered(3))
                    + dev.primordia.core.civ.TownIncome.goods(WellspringRules.delivered(3)), "Home, it unloads what wasn't lost on the way");
            helper.assertTrue(WellspringWorld.Data.get(server).load(v.getUUID()).isEmpty() && Errands.forTestsAt(v).startsWith("well"), "And goes back for more by itself: " + Errands.forTestsAt(v));
            WellspringWorld.forTestsForget(server, s.id());
            TownSavedData.get(server).posts(t.id()).forEach(x -> TownSavedData.get(server).removePost(t.id(), x.id()));
            Errands.forTestsStep(level, v, true);
            if (Errands.forTestsAt(v).startsWith("well")) Errands.forTestsStep(level, v, false);
            helper.assertTrue(!Errands.forTestsAt(v).startsWith("well"), "The wellspring lost, it stops: " + Errands.forTestsAt(v));
            guard.discard();
            v.discard();
            cleanUp(helper, s, t);
        }).thenSucceed();
    }

    @GameTest(template = "floor", batch = "wellspring_cart", timeoutTicks = 400)
    public static void aCartCarriesALittle(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p, "Wheelby", 400);
        var s = spring(helper);
        helper.assertTrue(ClaimPosts.plant(helper.getLevel(), t, s), "The town's post stands on it");
        VehicleEntity v = vehicle(helper, t, new BlockPos(6, 1, 6), VehiclePart.CARGO_CRATE, null);
        var d = WellspringWorld.Data.get(server);
        d.putLoad(v.getUUID(), new WellspringWorld.Data.Load(Resource.WEALTH, WellspringTuning.now().cartLoad() - 1));
        helper.startSequence().thenIdle(80).thenExecute(() -> {
            helper.assertTrue(now(helper, s).store() == WellspringTuning.now().store(), "Nobody aboard, nothing is loaded");
            p.startRiding(v, true);
        }).thenIdle(130).thenExecute(() -> {
            helper.assertTrue(d.load(v.getUUID()).orElseThrow().n() == WellspringTuning.now().cartLoad() && now(helper, s).store() == WellspringTuning.now().store() - 1,
                    "A cart takes one more and is full: " + d.load(v.getUUID()) + ", " + now(helper, s).store() + " left");
            p.stopRiding();
            v.discard();
            cleanUp(helper, s, t);
        }).thenSucceed();
    }

    @GameTest(template = "floor", batch = "wellspring_trader", timeoutTicks = 200)
    public static void aTraderBuysAWellspringOrBribesItsGuards(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p, "Wheelby", 0);
        RivalCity c = city(helper, t, RivalTrait.MERCHANT, 17000);
        var s = spring(helper);
        WellspringWorld.forTestsPut(server, s.eyedBy(c.id(), 0).heldByCity(0));
        VehicleEntity v = vehicle(helper, t, new BlockPos(6, 1, 6), VehiclePart.CARGO_CRATE, null);
        var guard = crew(level, p, v);
        try {
            int buy = WellspringRules.price(WellspringRules.Deal.BUY, RivalTrait.MERCHANT, now(helper, s).store(), 1, 0, false), bribe = WellspringRules.price(WellspringRules.Deal.BRIBE, RivalTrait.MERCHANT, now(helper, s).store(), 1, 0, false);
            RivalCities.addRelation(server, c.id(), t.id(), -5 - RivalCities.relation(server, c, t), "test");
            Money.earn(p, 100000, "test");
            helper.assertTrue(Errands.sendToWell(p, v, Errand.BUY_WELL, s.id()).isPresent(), "A city that dislikes the town doesn't sell");
            RivalCities.addRelation(server, c.id(), t.id(), 10, "test");
            int relation = RivalCities.relation(server, c, t), purse = Money.balance(p), fund = Money.fund(server, t.id());
            var no = Errands.sendToWell(p, v, Errand.BUY_WELL, s.id());
            helper.assertTrue(no.isEmpty() && Money.balance(p) + Money.fund(server, t.id()) == purse + fund - buy, "It sets out with the money: " + no.map(Component::getString).orElse(""));
            for (int i = 0; i < 10; i++) Errands.forTestsStep(level, v, i == 0);
            var bars = WellspringWorld.bars(server, now(helper, s), t.id());
            helper.assertTrue(bars.trade() > 0 && bars.trade() < 100 && !holds(helper, s, t), "The Trade bar rises while it is handed over: " + bars);
            var saved = WellspringWorld.Data.get(server).save(new CompoundTag(), level.registryAccess());
            var back = WellspringWorld.Data.FACTORY.deserializer().apply(saved, level.registryAccess());
            helper.assertTrue(back.claim(s.id(), t.id()).paid() == bars.trade() && back.get(s.id()).orElseThrow().store() == now(helper, s).store(), "What is paid and what is stored are saved");
            Errands.act(p, guard, "crew:follow");
            int left = WellspringDeals.price(server, now(helper, s), t, WellspringRules.Deal.BUY, false);
            helper.assertTrue(Math.abs(Money.balance(p) + Money.fund(server, t.id()) - (purse + fund - buy + left)) <= buy / 50, "Called off, what it still carried comes back, and what is paid counts next time: "
                    + (Money.balance(p) + Money.fund(server, t.id())) + ", " + left + " left");
            no = Errands.sendToWell(p, v, Errand.BUY_WELL, s.id());
            helper.assertTrue(no.isEmpty(), "Sent again: " + no.map(Component::getString).orElse(""));
            for (int i = 0; i < 40 && !holds(helper, s, t); i++) Errands.forTestsStep(level, v, i == 0);
            helper.assertTrue(holds(helper, s, t), "All of it paid, the town's Claim Post stands there");
            helper.assertTrue(Math.abs(purse + fund - Money.balance(p) - Money.fund(server, t.id()) - buy) <= buy / 50, "For its price in all");
            helper.assertTrue(RivalCities.relation(server, c, t) == relation, "And the city thinks no worse of it");

            // Bribing: nobody in the city knows until the next dawn.
            var post = now(helper, s).post();
            TownSavedData.get(server).removePost(t.id(), post);
            WellspringWorld.postRemoved(server, post);
            WellspringWorld.forTestsPut(server, now(helper, s).eyedBy(c.id(), 0).heldByCity(0));
            if (guard.getVehicle() != v) guard.startRiding(v, true); // near enough home, the crew has climbed down already
            Errands.act(p, guard, "crew:follow");
            purse = Money.balance(p) + Money.fund(server, t.id());
            no = Errands.sendToWell(p, v, Errand.BRIBE_WELL, s.id());
            helper.assertTrue(no.isEmpty(), "Sent to bribe: " + no.map(Component::getString).orElse(""));
            for (int i = 0; i < 40 && !holds(helper, s, t); i++) Errands.forTestsStep(level, v, i == 0);
            helper.assertTrue(holds(helper, s, t) && purse - Money.balance(p) - Money.fund(server, t.id()) == bribe, "Its guards bribed, the town has it for less");
            helper.assertTrue(RivalCities.relation(server, c, t) == relation, "The city hasn't heard yet");
            WellspringWorld.newDay(server);
            int after = RivalCities.relation(server, c, t);
            helper.assertTrue(after == relation + WellspringRules.bribeRelation(), "At dawn it has: " + relation + " to " + after);
            WellspringWorld.newDay(server);
            helper.assertTrue(RivalCities.relation(server, c, t) == after, "Once");
        } finally {
            guard.discard();
            v.discard();
            cleanUp(helper, s, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "wellspring_preacher")
    public static void preachersWinAWellspringsPeople(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p, "Wheelby", 0);
        RivalCity c = city(helper, t, RivalTrait.BUILDER, 19000);
        var s = spring(helper);
        WellspringWorld.forTestsPut(server, s.eyedBy(c.id(), 0).heldByCity(0));
        VehicleEntity v = vehicle(helper, t, new BlockPos(6, 1, 6), null, "v_horn");
        try {
            int relation = RivalCities.relation(server, c, t);
            for (int i = 0; i < 5; i++) {
                Preaching.forTestsHear(level, v);
                Preaching.count(server);
            }
            helper.assertTrue(WellspringWorld.bars(server, now(helper, s), t.id()).sway() == 0, "With nobody aboard, nobody listens");
            p.startRiding(v, true);
            int ticks = 0;
            for (; ticks < 200 && !holds(helper, s, t); ticks++) {
                Preaching.forTestsHear(level, v);
                Preaching.count(server);
                if (ticks == 10) helper.assertTrue(WellspringWorld.bars(server, now(helper, s), t.id()).sway() > 0, "Its people come over a few at a time");
            }
            helper.assertTrue(holds(helper, s, t) && ticks > 15, "All of them won, the town has it: " + ticks);
            helper.assertTrue(RivalCities.relation(server, c, t) == relation + WellspringTuning.now().swayRelation(), "The city likes that a little less");
        } finally {
            p.stopRiding();
            v.discard();
            cleanUp(helper, s, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "wellspring_sale")
    public static void aTownSellsItsWellspringOnlyIfItAgrees(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        var server = p.server;
        Town mine = town(helper, p, "Wheelby", 0), theirs = town(helper, q, "Oakmere", 300);
        var s = spring(helper);
        try {
            helper.assertTrue(ClaimPosts.plant(level, theirs, s), "Another town holds it");
            BlockPos at = helper.absolutePos(new BlockPos(5, 1, 5));
            p.moveTo(at.getX(), at.getY(), at.getZ(), 0, 0);
            helper.assertTrue(WellspringDeals.offer(p).isPresent(), "No offer without the money");
            int price = WellspringRules.price(now(helper, s).store(), 1);
            Money.earn(p, price, "test");
            var no = WellspringDeals.offer(p);
            helper.assertTrue(no.isEmpty() && Money.balance(p) + Money.fund(server, mine.id()) == price, "An offer moves no money: " + no.map(Component::getString).orElse(""));
            helper.assertTrue(WellspringDeals.answer(q, false).isEmpty() && holds(helper, s, theirs), "Refused, nothing changes");
            helper.assertTrue(WellspringDeals.answer(q, true).isPresent(), "And there is no offer left to take");
            helper.assertTrue(WellspringDeals.offer(p).isEmpty() && WellspringDeals.answer(p, true).isPresent(), "The buyer can't answer for the other town");
            no = WellspringDeals.answer(q, true);
            helper.assertTrue(no.isEmpty() && holds(helper, s, mine) && TownSavedData.get(server).posts(theirs.id()).isEmpty(), "Agreed, the post and the wellspring change hands: " + no.map(Component::getString).orElse(""));
            helper.assertTrue(Money.balance(p) + Money.fund(server, mine.id()) == 0 && Money.fund(server, theirs.id()) == price, "And the money goes to the other town's fund");
        } finally {
            cleanUp(helper, s, mine, theirs);
        }
        helper.succeed();
    }
}
