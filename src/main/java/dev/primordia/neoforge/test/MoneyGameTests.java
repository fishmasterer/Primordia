package dev.primordia.neoforge.test;

import dev.primordia.api.event.MoneyEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.money.TownFund;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.money.MoneyData;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Outposts;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** The purse and the town fund in the world. The prices themselves are checked where each thing is bought or sold. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class MoneyGameTests {
    private MoneyGameTests() {}

    private static Town town(GameTestHelper helper, ServerPlayer p, String name) {
        TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), name).orElseThrow();
        helper.assertTrue(Money.fund(p.server, town.id()) == dev.primordia.core.civ.TownIncome.start(), "A new town has its first money");
        Money.forget(p.server, p.getUUID(), town.id()); // these tests count from an empty fund
        Stages.completeCurrent(p);
        p.getInventory().clearContent();
        return town;
    }

    /** Takes the town and its land away again, so no later test is built on it. */
    private static void raze(GameTestHelper helper, Town town) {
        TownGameTests.cleanUp(helper, TribeSavedData.get(helper.getLevel().getServer()).get(town.id()).orElseThrow());
    }

    @GameTest(template = "floor", batch = "money", timeoutTicks = 100)
    public static void dyingAndANewStageKeepThePurse(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Money.earn(p, 75, "test");
        p.setHealth(0);
        ServerPlayer again = p.server.getPlayerList().respawn(p, false, Entity.RemovalReason.KILLED);
        try {
            helper.assertTrue(Money.balance(again) == 75, "Dying keeps it: " + Money.balance(again));
            Stages.completeCurrent(again);
            helper.assertTrue(Money.balance(again) == 75, "So does a new stage");
            MoneyData back = WorldStoreGameTests.reload(again.server, MoneyData.KIND);
            helper.assertTrue(back.get().purse(again.getUUID()).balance() == 75 && Money.balance(again) == 75, "And a restart");
        } finally {
            Money.forget(again.server, again.getUUID(), again.getUUID());
            again.server.getPlayerList().remove(again);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "money", timeoutTicks = 100)
    public static void aPlayerPaysOneNearby(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        List<MoneyEvent> heard = new ArrayList<>();
        Consumer<MoneyEvent> hear = e -> { if (e.getReason().equals(MoneyRules.PAID)) heard.add(e); };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, MoneyEvent.class, hear);
        try {
            Money.earn(p, 50, "test");
            q.teleportTo(p.getX() + MoneyRules.PAY_RANGE + 2, p.getY(), p.getZ());
            helper.assertTrue(!Money.give(p, q, 10) && Money.balance(p) == 50, "Not from too far away");
            q.teleportTo(p.getX() + 3, p.getY(), p.getZ());
            helper.assertTrue(!Money.give(p, q, 51) && !Money.give(p, q, 0) && !Money.give(p, q, -5) && !Money.give(p, p, 5) && !Money.give(p, null, 5), "Not more than they have, nor nothing, nor to nobody");
            helper.assertTrue(heard.isEmpty() && Money.balance(p) == 50 && Money.balance(q) == 0, "And nothing moved");
            helper.assertTrue(Money.give(p, q, 20) && Money.balance(p) == 30 && Money.balance(q) == 20, "Twenty of fifty");
            helper.assertTrue(heard.size() == 2 && heard.get(0).getAmount() == -20 && heard.get(0).getPlayer().orElseThrow().equals(p.getUUID())
                    && heard.get(1).getAmount() == 20 && heard.get(1).getBalance() == 20, "An event for each side");
            helper.assertTrue(Money.screen(p).getList("Near", 10).stream().anyMatch(t -> ((net.minecraft.nbt.CompoundTag) t).getUUID("Id").equals(q.getUUID())), "The purse screen lists who is near");
        } finally {
            NeoForge.EVENT_BUS.unregister(hear);
            for (ServerPlayer x : List.of(p, q)) Money.forget(x.server, x.getUUID(), x.getUUID());
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "money", timeoutTicks = 100)
    public static void emeraldsChangeUpToADailyLimit(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        int limit = PrimordiaConfig.EMERALDS_A_DAY.get();
        try {
            p.getInventory().clearContent();
            helper.assertTrue(!Money.change(p, 5, false), "No emeralds, no change");
            for (int left = limit + 10; left > 0; left -= 64) p.getInventory().add(new ItemStack(Items.EMERALD, Math.min(64, left)));
            helper.assertTrue(!Money.change(p, 5, true), "Not away from a Trade Post");
            helper.assertTrue(Money.change(p, 5, false) && Money.balance(p) == 5 * MoneyRules.EMERALD && p.getInventory().countItem(Items.EMERALD) == limit + 5, "Five emeralds, 50 each");
            helper.assertTrue(Money.change(p, 1000, false) && Money.balance(p) == limit * MoneyRules.EMERALD && p.getInventory().countItem(Items.EMERALD) == 10, "Then up to the day's limit: " + Money.balance(p));
            helper.assertTrue(!Money.change(p, 1, false) && p.getInventory().countItem(Items.EMERALD) == 10, "And no more today");
            var world = p.server.overworld();
            long was = world.getDayTime();
            try {
                world.setDayTime(was + 24_000); // what sleeping through a night does
                helper.assertTrue(Money.changeable(p) == 0, "Nor after a night's sleep: only time played counts");
            } finally {
                world.setDayTime(was);
            }
        } finally {
            Money.forget(p.server, p.getUUID(), p.getUUID());
        }
        helper.succeed();
    }

    /** In a town of three, a citizen pays in but can't spend; a steward buys an embassy from the fund. */
    @GameTest(template = "floor", batch = "money_fund", timeoutTicks = 100)
    public static void aStewardSpendsTheTownFund(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), b = TestPlayers.mock(helper), c = TestPlayers.mock(helper);
        Town town = town(helper, p, "Fundholm");
        var server = p.server;
        for (ServerPlayer x : List.of(b, c)) {
            dev.primordia.neoforge.team.Teams.offer(p, x);
            dev.primordia.neoforge.team.Teams.offer(x, p);
        }
        EmpireGen.Realm realm = EmpireRealms.realms(server).values().stream().filter(r -> r.id().startsWith(EmpireGen.ID) && !r.empire().temperament().fights()).findFirst().orElseThrow();
        String place = EmpireLand.STAR + EmpireRealms.forTestsBorderStar(server, realm.id());
        int price = EmpireRules.EMBASSY_PRICE;
        try {
            Relations.restore(server, Side.town(town.id()), Empire.side(realm.id()), new Relation(60, Stance.NEUTRAL, 0, 0, 0));
            Money.earn(c, price, "test");
            dev.primordia.neoforge.voyage.Deeds.forTestsBadge(b, "alliance", 1);
            dev.primordia.neoforge.voyage.Deeds.forTestsBadge(c, "alliance", 1);
            helper.assertTrue(Money.payIn(c, price) && Money.balance(c) == 0 && Money.fund(server, town.id()) == price, "A citizen pays in");
            helper.assertTrue(!Money.payIn(c, 1), "Not what they don't have");
            helper.assertTrue(Roles.acting(server, town, c.getUUID()) == TownRoles.Rank.CITIZEN && !Money.payForTown(c, town.id(), 1, MoneyRules.EMBASSY), "But can't spend it");
            helper.assertTrue(!Empires.act(c, place, "embassy", "", false) && Money.fund(server, town.id()) == price, "Not on an embassy either");
            helper.assertTrue(!Money.payForTown(TestPlayers.mock(helper), town.id(), 1, MoneyRules.EMBASSY), "Nor can a stranger");
            helper.assertTrue(Roles.toggleSteward(p, b.getUUID()) && Money.spends(b, town.id()), "A steward may");
            helper.assertTrue(Empires.act(b, place, "embassy", "", false) && Money.fund(server, town.id()) == 0 && Money.balance(b) == 0, "The fund pays for the embassy");
            helper.assertTrue(Money.fundLog(server, town.id()).equals(List.of(new TownFund.Move(WorldClock.day(server), c.getGameProfile().getName(), price, MoneyRules.FUND),
                    new TownFund.Move(WorldClock.day(server), b.getGameProfile().getName(), -price, MoneyRules.EMBASSY))), "Both are written down: " + Money.fundLog(server, town.id()));
            Money.earnFund(server, town.id(), 40, MoneyRules.ROUTE);
            helper.assertTrue(!Money.payOut(b, b, 5) && !Money.payOut(c, c, 5) && !Money.payOut(p, TestPlayers.mock(helper), 5) && !Money.payOut(p, c, 41) && Money.fund(server, town.id()) == 40, "Only the leader pays out, only to a member, and only what there is");
            helper.assertTrue(Money.payOut(p, p, 30) && Money.payOut(p, c, 10) && Money.balance(p) == 30 && Money.balance(c) == 10 && Money.fund(server, town.id()) == 0, "To themselves and to a citizen");
            var saved = MoneyData.KIND.get(server).get();
            helper.assertTrue(WorldStoreGameTests.reload(server, MoneyData.KIND).get().equals(saved), "And saved");
        } finally {
            Teams.leave(b);
            Teams.leave(c);
            Roles.Data.get(server).forget(town.id());
            EmpireRealms.forTestsForget(server, town.id(), p.getUUID(), realm.id());
            Empires.forTestsForget(server, town.id(), p.getUUID());
            for (ServerPlayer x : List.of(p, b, c)) Money.forget(server, x.getUUID(), town.id());
            raze(helper, town);
        }
        helper.succeed();
    }

    /** A colony's route sells at dawn: the town's fund is paid, and no emerald comes to the pad. */
    @GameTest(template = "floor", batch = "money_route", timeoutTicks = 100)
    public static void aSpiceRoutePaysTheFund(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        UUID town = UUID.randomUUID();
        // Each post buys three spices: the colony stands on a planet whose spice Hush's post buys.
        String from = "primordia:" + Empires.wants(server, "primordia:hush").stream().filter(sp -> sp != dev.primordia.core.voyage.Spice.DUSTROOT)
                .findFirst().orElseThrow().planet;
        Outpost o = Outpost.found(town, from, from, 0, 100, 0, WorldClock.day(server)).withSells("primordia:hush");
        try {
            Voyage.Data.get(server).putOutpost(o);
            Empires.forTestsClearGlut(server, "primordia:hush");
            Empires.forTestsStored(server, o, 8);
            Outposts.forTestsDawn(server, o, 1);
            int paid = Money.fund(server, town);
            helper.assertTrue(paid > 0 && Empires.stored(server, town, o.key()) == 0, "Two lots are sold: " + paid);
            helper.assertTrue(Money.fundLog(server, town).equals(List.of(new TownFund.Move(WorldClock.day(server), "", paid, MoneyRules.ROUTE))), "Written down as the route's");
            helper.assertTrue(!Voyage.Data.get(server).depot(town).containsKey("minecraft:emerald"), "And no emeralds wait at the pad");
        } finally {
            Outposts.forTestsForget(server, town);
            Empires.forTestsForget(server, town, town);
            Money.forget(server, town, town);
        }
        helper.succeed();
    }

    /** With a Market a route names two posts and sells at the one that pays more; without one the second doesn't count. */
    @GameTest(template = "floor", batch = "money_route_two", timeoutTicks = 100)
    public static void aMarketsRouteSellsAtTheBetterPost(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        UUID town = UUID.randomUUID();
        String hush = "primordia:hush";
        var spice = Empires.wants(server, hush).stream().filter(sp -> sp != dev.primordia.core.voyage.Spice.DUSTROOT).findFirst().orElseThrow();
        // The first post is the planet's own, which never buys its spice: only Hush's pays.
        Outpost plain = Outpost.found(town, spice.planet, spice.planet, 0, 100, 0, WorldClock.day(server)).withSells(spice.planet).withAlso(hush);
        Outpost market = plain.add(new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.MARKET, dev.primordia.core.civ.CityPlan.plots(dev.primordia.core.voyage.ColonyRules.RINGS).get(0), UUID.randomUUID(), true));
        List<String> bought = new java.util.ArrayList<>();
        java.util.function.Consumer<dev.primordia.api.event.SpiceRouteEvent> hear = e -> { if (e.getTown().equals(town)) bought.add(e.getPost()); };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(hear);
        try {
            helper.assertTrue(plain.buyers().equals(List.of(spice.planet)) && market.buyers().equals(List.of(spice.planet, hush)), "Two posts take a Market");
            Empires.forTestsClearGlut(server, hush);
            Voyage.Data.get(server).putOutpost(plain);
            Empires.forTestsStored(server, plain, 8);
            Outposts.forTestsDawn(server, plain, 1);
            helper.assertTrue(Money.fund(server, town) == 0 && bought.isEmpty(), "Without a Market the second post isn't tried");
            Voyage.Data.get(server).putOutpost(market);
            Outposts.forTestsDawn(server, market, 1);
            helper.assertTrue(Money.fund(server, town) > 0 && bought.equals(List.of(hush)), "With one it sells there, and the sale names who bought: " + bought);
            helper.assertTrue(Outposts.forTestsSaved(market).equals(market) && Outposts.forTestsSaved(plain.withAlso("")).also().isEmpty(), "Both posts are saved");
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(hear);
            Outposts.forTestsForget(server, town);
            Empires.forTestsForget(server, town, town);
            Money.forget(server, town, town);
        }
        helper.succeed();
    }

    /** Someone already in Civilization or Voyage hears once that prices changed; anyone earlier never needs to. */
    @GameTest(template = "floor", batch = "money_notice", timeoutTicks = 100)
    public static void theChangeIsToldOnce(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        Town town = town(helper, p, "Newsworth");
        var saved = MoneyData.KIND.get(p.server).get();
        try {
            // Joining as mocks may have told them already.
            MoneyData.KIND.get(p.server).update(b -> new dev.primordia.core.money.Bank(b.purses(), b.funds(), b.changed(), java.util.Set.of()));
            helper.assertTrue(Money.loggedIn(p) && !Money.loggedIn(p), "In Civilization: once");
            MoneyData.KIND.get(p.server).update(b -> new dev.primordia.core.money.Bank(b.purses(), b.funds(), b.changed(), java.util.Set.of()));
            helper.assertTrue(Stages.enter(p, Stage.VOYAGE) && Money.loggedIn(p) && !Money.loggedIn(p), "In Voyage: once");
            helper.assertTrue(!Money.loggedIn(q), "Before both: never");
        } finally {
            MoneyData.KIND.get(p.server).update(b -> saved);
            raze(helper, town);
        }
        helper.succeed();
    }
}
