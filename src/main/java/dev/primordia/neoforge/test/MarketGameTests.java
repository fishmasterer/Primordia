package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.MarketRules;
import dev.primordia.core.civ.rival.PriceBand;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.TradeRank;
import dev.primordia.core.civ.rival.WorkshopRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.rival.CityMarket;
import dev.primordia.neoforge.civ.rival.CitySheets;
import dev.primordia.neoforge.civ.rival.MarketDesk;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.TradeRoutes;
import dev.primordia.neoforge.civ.rival.Workshops;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.MarketPayload;
import dev.primordia.neoforge.network.MarketTradePayload;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.weapon.Weapons;
import dev.primordia.core.civ.rival.WeaponOrders;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.weapon.Quality;
import dev.primordia.neoforge.skill.Learning;
import dev.primordia.neoforge.skill.Skills;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The Market in the world: a trade of several goods, the keeper's purse, prices seen, and caravans that carry real stock. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class MarketGameTests {
    private MarketGameTests() {}

    private static final String WHEAT = "minecraft:wheat", CLAY = "minecraft:clay_ball", LEATHER = "minecraft:leather", WOOL = "minecraft:white_wool";

    /** A city with a known board, a Builder, at the test's own place or a way off. */
    private static RivalCity city(MinecraftServer server, UUID id, BlockPos at) {
        RivalCityData data = RivalCityData.get(server);
        data.put(TownGameTests.withTrait(data.get(id).orElseThrow(), RivalTrait.BUILDER).withWants(List.of(WHEAT, "minecraft:sand", LEATHER), CLAY, 0).at(at.getX(), at.getY(), at.getZ()));
        Markets.forTestsForget(server, id);
        dev.primordia.neoforge.civ.rival.CityPeople.forTestsPlain(id);
        return data.get(id).orElseThrow();
    }

    /** A weapon the city ordered brings what the order pays, even from a keeper with nothing to spend, and the order is gone. */
    @GameTest(template = "floor", batch = "town_market_orders", timeoutTicks = 200)
    public static void aCityPaysForAWeaponItOrdered(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), "Oakmere").orElseThrow();
        MinecraftServer server = p.server;
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        RivalCity city = city(server, RivalCities.ensureRing(server, town).get(0), at);
        p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        var keeper = new ArmorStand(helper.getLevel(), p.getX(), p.getY(), p.getZ());
        helper.getLevel().addFreshEntity(keeper);
        keeper.getPersistentData().putUUID(RivalCityWorld.TAG_CITY, city.id());
        keeper.getPersistentData().putString(RivalCityWorld.TAG_ROLE, "keeper");

        var orders = Markets.orders(server, city);
        helper.assertTrue(orders.size() == WeaponOrders.OPEN && MarketDesk.forTestsLook(p, city, town, keeper.getId()).orders().equals(orders), "The market shows what the city ordered: " + orders);
        WeaponOrders.Order order = orders.get(0);
        var good = Weapons.win(server, p.getUUID(), order.likely(), Quality.FINE, "Redcrag");
        var poor = Weapons.win(server, p.getUUID(), order.likely(), Quality.POOR, "Redcrag");
        Markets.forTestsPurse(server, city, 10);
        int purse = Money.balance(p), pays = order.pays(good.design(), good.quality());
        MarketDesk.trade(p, new MarketTradePayload(keeper.getId(), Map.of(), Set.of(good.id()), MarketRules.weapon(good.design(), good.quality()), 0));
        helper.assertTrue(Money.balance(p) == purse, "Not at the usual price");
        MarketDesk.trade(p, new MarketTradePayload(keeper.getId(), Map.of(), Set.of(good.id()), pays, 0));
        helper.assertTrue(Money.balance(p) == purse + pays && Markets.purse(server, city) == 10, "It pays with money set aside: " + (Money.balance(p) - purse) + " of " + pays);
        helper.assertTrue(Weapons.book(server, p.getUUID()).weapon(good.id()).isEmpty() && Markets.orders(server, city).equals(orders.subList(1, orders.size())), "The weapon and the order are gone");
        var read = Markets.Data.FACTORY.deserializer().apply(Markets.Data.get(server).save(new net.minecraft.nbt.CompoundTag(), server.registryAccess()), server.registryAccess());
        helper.assertTrue(read.save(new net.minecraft.nbt.CompoundTag(), server.registryAccess()).getCompound("Cities").getCompound(city.id().toString()).getIntArray("Orders").length == 1, "And a save remembers it");
        Markets.forTestsPurse(server, city, 1_000);
        MarketDesk.trade(p, new MarketTradePayload(keeper.getId(), Map.of(), Set.of(poor.id()), MarketRules.weapon(poor.design(), poor.quality()), 0));
        helper.assertTrue(Weapons.book(server, p.getUUID()).weapons().isEmpty(), "A poor one brings what any weapon does");
        keeper.discard();
        TownGameTests.cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A city whose food is bought up takes in less than it eats, and its sheet says so. A lord's party never buys it short, and nobody sells to one under siege. */
    @GameTest(template = "floor", batch = "town_market_food", timeoutTicks = 200)
    public static void anEmptyFoodMarketMakesACityHungry(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), "Oakmere").orElseThrow();
        MinecraftServer server = p.server;
        RivalCity city = city(server, RivalCities.ensureRing(server, town).get(0), helper.absolutePos(new BlockPos(1, 1, 1)));
        List<String> foods = dev.primordia.core.civ.rival.RivalCityRules.GOODS.stream().filter(i -> CityMarket.kind(i) == dev.primordia.core.civ.rival.CityPrices.Kind.FOOD).toList();
        helper.assertTrue(Markets.fed(server, city) == 1, "A market nobody bought from has enough");
        int may = foods.stream().mapToInt(i -> Markets.forArmies(server, city, i)).max().orElse(0);
        helper.assertTrue(may > 0 && Markets.forArmies(server, city, CLAY) == 0, "A lord's party may buy some food, and only food: " + may);

        for (String i : foods) for (int left = Markets.forArmies(server, city, i); left > 0; left = Markets.forArmies(server, city, i)) Markets.forTestsStock(server, city, i, Markets.stock(server, city, i) - 1);
        helper.assertTrue(Markets.fed(server, city) == 1, "Lords buy all they may, and its people still have enough: " + Markets.fed(server, city));

        for (String i : foods) Markets.forTestsStock(server, city, i, 0);
        helper.assertTrue(Markets.fed(server, city) == 0, "Bought out, there is nothing: " + Markets.fed(server, city));
        var why = CitySheets.forTestsFood(server, town, city);
        helper.assertTrue(why.stream().anyMatch(c -> c.key().equals("city.food.market") && c.n() < 0), "The sheet says why: " + why);
        for (String i : foods) Markets.forTestsStock(server, city, i, 20);
        helper.assertTrue(Markets.fed(server, city) == 1, "Food sold there makes it good again");
        TownGameTests.cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_market", timeoutTicks = 200)
    public static void aMarketTradesManyGoodsAtOnce(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), "Oakmere").orElseThrow();
        MinecraftServer server = p.server;
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        List<UUID> ring = RivalCities.ensureRing(server, town);
        RivalCity city = city(server, ring.get(0), at);
        p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        var keeper = new ArmorStand(helper.getLevel(), p.getX(), p.getY(), p.getZ());
        helper.getLevel().addFreshEntity(keeper);
        keeper.getPersistentData().putUUID(RivalCityWorld.TAG_CITY, city.id());
        keeper.getPersistentData().putString(RivalCityWorld.TAG_ROLE, "keeper");
        Money.earn(p, 1_000, "test");
        p.getInventory().add(new ItemStack(Items.WHEAT, 64));
        Markets.forTestsStock(server, city, CLAY, 9);

        // Two crates of wheat for three of clay: the money, the goods and both stocks move together.
        double wheat = Markets.stock(server, city, WHEAT), clay = Markets.stock(server, city, CLAY);
        int purse = Money.balance(p), keeps = Markets.purse(server, city);
        MarketTradePayload offer = MarketDesk.forTestsOffer(p, city, town, keeper.getId(), Map.of(WHEAT, -2, CLAY, 3));
        MarketDesk.trade(p, offer);
        helper.assertTrue(Money.balance(p) == purse + offer.gets() - offer.costs() && Markets.purse(server, city) == keeps - offer.gets() + offer.costs(), "The money changes hands: " + offer);
        helper.assertTrue(p.getInventory().countItem(Items.WHEAT) == 32 && p.getInventory().countItem(Items.CLAY_BALL) == 48, "And the goods");
        helper.assertTrue(Math.abs(Markets.stock(server, city, WHEAT) - wheat - 2) < 1e-6 && Math.abs(Markets.stock(server, city, CLAY) - clay + 3) < 1e-6, "And the city's stock");

        helper.assertTrue(Math.abs(Markets.supply(server, city, CLAY) - clay) < 1e-6, "But not what it is used to having, not yet");

        // The same offer again is at prices that are gone, so nothing happens.
        purse = Money.balance(p);
        MarketDesk.trade(p, offer);
        helper.assertTrue(Money.balance(p) == purse && p.getInventory().countItem(Items.WHEAT) == 32, "Old prices buy nothing");
        // Nor can more be sold than is there, or numbers too large to be true.
        MarketDesk.trade(p, new MarketTradePayload(keeper.getId(), Map.of(WHEAT, -200_000_000), 0, 0));
        MarketDesk.trade(p, new MarketTradePayload(keeper.getId(), Map.of(WHEAT, Integer.MIN_VALUE), 0, 0));
        MarketDesk.trade(p, new MarketTradePayload(keeper.getId(), Map.of(CLAY, Integer.MAX_VALUE), 0, 0));
        helper.assertTrue(Money.balance(p) == purse && p.getInventory().countItem(Items.WHEAT) == 32, "A trade that can't be is refused");

        // A weapon nobody wears is sold for good, once, together with goods. One that is worn stays.
        Markets.forTestsNoOrders(server, city);
        var kept = Weapons.win(server, p.getUUID(), 2, "Redcrag");
        var worn = Weapons.win(server, p.getUUID(), 1, "Redcrag");
        Weapons.forTest(server, p.getUUID(), b -> b.wear(worn.id(), p.getUUID(), false));
        int pays = MarketRules.weapon(kept.design(), kept.quality());
        MarketTradePayload crate = MarketDesk.forTestsOffer(p, city, town, keeper.getId(), Map.of(CLAY, 1));
        MarketTradePayload arms = new MarketTradePayload(keeper.getId(), crate.crates(), Set.of(kept.id()), pays, crate.costs());
        MarketDesk.trade(p, new MarketTradePayload(keeper.getId(), Map.of(), Set.of(kept.id()), pays + 1, 0));
        MarketDesk.trade(p, new MarketTradePayload(keeper.getId(), Map.of(), Set.of(worn.id()), MarketRules.weapon(worn.design(), worn.quality()), 0));
        MarketDesk.trade(p, new MarketTradePayload(keeper.getId(), Map.of(), Set.of(UUID.randomUUID()), 0, 0));
        helper.assertTrue(Money.balance(p) == purse && Weapons.book(server, p.getUUID()).weapons().size() == 2, "A wrong price, a worn weapon and one that isn't there are refused");
        keeps = Markets.purse(server, city);
        MarketDesk.trade(p, arms);
        helper.assertTrue(Money.balance(p) == purse + pays - crate.costs() && Markets.purse(server, city) == keeps - pays + crate.costs(), "The weapon pays for the clay");
        helper.assertTrue(Weapons.book(server, p.getUUID()).weapon(kept.id()).isEmpty() && Weapons.book(server, p.getUUID()).weapon(worn.id()).isPresent() && p.getInventory().countItem(Items.CLAY_BALL) == 64, "And is gone");
        purse = Money.balance(p);
        MarketDesk.trade(p, new MarketTradePayload(keeper.getId(), Map.of(), Set.of(kept.id()), pays, 0));
        helper.assertTrue(Money.balance(p) == purse, "It is sold once");

        // A keeper with nothing left to spend buys nothing, and has a quarter of a purse the next day.
        Markets.forTestsPurse(server, city, 10);
        MarketDesk.trade(p, MarketDesk.forTestsOffer(p, city, town, keeper.getId(), Map.of(WHEAT, -1)));
        helper.assertTrue(Money.balance(p) == purse && Markets.purse(server, city) == 10, "An empty purse buys nothing");
        Markets.forTestsAge(server, city, 1);
        helper.assertTrue(Math.abs(Markets.purse(server, city) - (10 + (Markets.full(city) - 10) / 4.0)) <= 1, "A quarter of the gap to full in the morning");

        // With a route open, a crate sold counts as a delivery. One bought there wins no Trade when it comes back.
        Money.earnFund(server, town.id(), 5_000, "debug");
        helper.assertTrue(TradeRoutes.open(p, city.id()), "The route opens");
        int bar = trade(server, city, town);
        MarketDesk.trade(p, MarketDesk.forTestsOffer(p, city, town, keeper.getId(), Map.of(CLAY, -1)));
        helper.assertTrue(TradeRoutes.doneToday(server, city.id(), town.id()) == 1 && trade(server, city, town) == bar, "Clay from here counts as a delivery and wins nothing");

        // The screen: what the player has at hand, and the best price seen elsewhere, only once it was seen.
        RivalCity other = city(server, ring.get(1), at.offset(900, 0, 0));
        // Clay bought and sold back makes no profit, and wheat from home counts for a sixth of what it brought.
        Learning.learn(p);
        double knows = Skills.value(server, p.getUUID(), Skill.TRADING);
        int made = Skills.of(server, p.getUUID()).today().of(Skill.TRADING, dev.primordia.neoforge.clock.WorldClock.playedDay(server));
        helper.assertTrue(made > 0 && made <= TradeRank.TEACHES * offer.gets() / 6.0 + 1e-6, "Profit: " + made);
        MarketPayload look = MarketDesk.forTestsLook(p, city, town, keeper.getId());
        var row = look.rows().stream().filter(r -> r.item().equals(WHEAT)).findFirst().orElseThrow();
        helper.assertTrue(row.mine() == 2 && row.place().isEmpty(), "Two crates of wheat, and no other price known: " + row);
        MarketDesk.forTestsSaw(p, other, town);
        row = MarketDesk.forTestsLook(p, city, town, keeper.getId()).rows().stream().filter(r -> r.item().equals(WHEAT)).findFirst().orElseThrow();
        helper.assertTrue(row.place().equals(other.name()) && row.pays() == CityMarket.of(server, other, town.id()).pays(WHEAT) && row.blocks() == 900 && row.daysAgo() == 0, "Now it is: " + row);
        helper.assertTrue(row.tomorrow() < 0, "A new trader can't tell tomorrow's price");
        // At the second rank a trader knows today's prices in a city the town has met, though they changed since.
        Markets.forTestsProfit(server, p.getUUID(), 2_500);
        RivalCityData data = RivalCityData.get(server);
        data.put(data.standing(other.id(), town.id(), 0).metNow());
        Markets.forTestsStock(server, other, WHEAT, 1);
        row = MarketDesk.forTestsLook(p, city, town, keeper.getId()).rows().stream().filter(r -> r.item().equals(WHEAT)).findFirst().orElseThrow();
        helper.assertTrue(row.tomorrow() > 0 && row.pays() >= CityMarket.of(server, other, town.id()).pays(WHEAT), "The second rank knows both: " + row);
        // Each rank lowers the keeper's cut: from 6% to 3.75% at the top.
        Markets.forTestsProfit(server, p.getUUID(), 12_000);
        helper.assertTrue(Math.abs(MarketDesk.forTestsLook(p, city, town, keeper.getId()).markUp() - look.markUp() * (1 + TradeRank.SKILL * knows) / 1.6) < 1e-9 && Heroes.sold(p, other.id(), 1_000, 0) == 0, "Rank 4 pays a smaller cut, and nothing on top");
        var buf = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), helper.getLevel().registryAccess());
        MarketPayload.STREAM_CODEC.encode(buf, look);
        helper.assertTrue(MarketPayload.STREAM_CODEC.decode(buf).equals(look) && buf.readableBytes() == 0, "The screen's numbers arrive whole");
        MarketTradePayload.STREAM_CODEC.encode(buf, arms);
        helper.assertTrue(MarketTradePayload.STREAM_CODEC.decode(buf).equals(arms) && buf.readableBytes() == 0, "And so does a trade");
        keeper.discard();
        TownGameTests.cleanUp(helper, tribe);
        helper.succeed();
    }

    private static int trade(MinecraftServer server, RivalCity c, Town t) {
        return RivalCityData.get(server).existing(c.id(), t.id()).map(s -> s.bar(dev.primordia.core.civ.rival.Bar.TRADE)).orElse(0);
    }

    /** A workshop is bought at the keeper's, works at dawn out of the city's market, pays its owner, and is lost in a war. */
    @GameTest(template = "floor", batch = "town_market", timeoutTicks = 200)
    public static void aWorkshopWorksInAnotherCity(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), "Oakmere").orElseThrow();
        MinecraftServer server = p.server;
        List<UUID> ring = RivalCities.ensureRing(server, town);
        RivalCity city = city(server, ring.get(0), helper.absolutePos(new BlockPos(1, 1, 1))), other = city(server, ring.get(1), helper.absolutePos(new BlockPos(900, 1, 1)));
        var keeper = new ArmorStand(helper.getLevel(), p.getX(), p.getY(), p.getZ());
        Markets.forTestsStock(server, city, WHEAT, 20);
        Markets.forTestsStock(server, city, LEATHER, 2);
        Money.forget(server, p.getUUID(), town.id());
        WorkshopRules.Kind tannery = WorkshopRules.Kind.LEATHER;
        int price = dev.primordia.core.civ.CivTuning.money(WorkshopRules.price(tannery, city.level()));

        Workshops.forTestsPress(p, city, town, keeper, "workshop:buy:LEATHER");
        helper.assertTrue(Workshops.of(server, p.getUUID(), city.id()).isEmpty(), "Nobody gives one away");
        Money.earn(p, 3 * price, "test");
        Workshops.forTestsPress(p, city, town, keeper, "workshop:buy:NONSENSE");
        Workshops.forTestsPress(p, city, town, keeper, "workshop:buy:LEATHER");
        Workshops.forTestsPress(p, city, town, keeper, "workshop:buy:LEATHER");
        helper.assertTrue(Money.balance(p) == 2 * price && Workshops.owned(server, p.getUUID()) == 1, "Bought once: " + Money.balance(p));
        helper.assertTrue(!Workshops.buy(p, other, town, tannery), "A trader without a rank owns one");

        int purse = Markets.purse(server, city), had = Money.balance(p);
        Learning.learn(p);
        double learned = Skills.value(server, p.getUUID(), Skill.TRADING);
        Workshops.forTestsDawn(server);
        Learning.learn(p);
        Workshops.Shop shop = Workshops.of(server, p.getUUID(), city.id()).orElseThrow();
        helper.assertTrue(Math.abs(Markets.stock(server, city, WHEAT) - 19) < 1e-6 && Math.abs(Markets.stock(server, city, LEATHER) - 4) < 1e-6, "A crate of wheat became two of leather: " + shop);
        helper.assertTrue(shop.made() > 0 && Markets.purse(server, city) < purse && Money.balance(p) > had && shop.capital() > WorkshopRules.CAPITAL && Skills.value(server, p.getUUID(), Skill.TRADING) > learned,
                "The keeper paid, and a share came to the owner, who learned from it: " + shop);
        // With nothing to work with it stands still, and still costs.
        Markets.forTestsStock(server, city, WHEAT, 0);
        Workshops.forTestsDawn(server);
        shop = Workshops.of(server, p.getUUID(), city.id()).orElseThrow();
        helper.assertTrue(shop.stop() == WorkshopRules.Stop.NOTHING_TO_USE && shop.made() == -WorkshopRules.COSTS && shop.left() == 1, "Idle: " + shop);

        var registries = helper.getLevel().registryAccess();
        CompoundTag saved = Markets.Data.get(server).save(new CompoundTag(), registries), broken = saved.copy();
        helper.assertTrue(!saved.getList("Workshops", 10).isEmpty() && Markets.Data.FACTORY.deserializer().apply(saved, registries).save(new CompoundTag(), registries).equals(saved), "Saved whole");
        broken.getList("Workshops", 10).add(0, new CompoundTag());
        helper.assertTrue(Markets.Data.FACTORY.deserializer().apply(broken, registries).save(new CompoundTag(), registries).get("Workshops").equals(saved.get("Workshops")), "A broken one is left out");

        // Another kind, a sale only on the second page, and a new one when the first ran dry.
        had = Money.balance(p);
        Workshops.forTestsPress(p, city, town, keeper, "workshop:make:GLASS");
        helper.assertTrue(Workshops.of(server, p.getUUID(), city.id()).orElseThrow().kind() == WorkshopRules.Kind.GLASS && Money.balance(p) == had - dev.primordia.core.civ.CivTuning.money(200), "New tools cost their price");
        Workshops.forTestsPress(p, city, town, keeper, "workshop:sell");
        helper.assertTrue(Workshops.owned(server, p.getUUID()) == 1, "The first press only asks");
        had = Money.balance(p);
        Workshops.forTestsPress(p, city, town, keeper, "workshop:sold");
        Workshops.forTestsPress(p, city, town, keeper, "workshop:sold");
        int gets = dev.primordia.core.civ.CivTuning.money(WorkshopRules.sells(WorkshopRules.Kind.GLASS, city.level(), shop.capital()));
        helper.assertTrue(Workshops.owned(server, p.getUUID()) == 0 && Money.balance(p) == had + gets, "Sold once: " + (Money.balance(p) - had) + " for " + gets);
        Money.forget(server, p.getUUID(), town.id());
        Workshops.forTestsPut(server, new Workshops.Shop(p.getUUID(), city.id(), tannery, 10, 0, 0, WorkshopRules.Stop.NONE));
        Workshops.forTestsDawn(server);
        helper.assertTrue(Workshops.owned(server, p.getUUID()) == 0 && Money.balance(p) > 0, "One that can't pay for its day is sold");

        // While nobody of the town is on a war only stops it. This player isn't on the server's list, as a tester never is.
        Workshops.forTestsPut(server, new Workshops.Shop(p.getUUID(), city.id(), tannery, 2_000, 0, 0, WorkshopRules.Stop.NONE));
        Sieges.forTestsDeclared(server, city.id(), town.id(), city.dim(), helper.absolutePos(BlockPos.ZERO));
        Workshops.forTestsDawn(server);
        helper.assertTrue(Workshops.of(server, p.getUUID(), city.id()).orElseThrow().stop() == WorkshopRules.Stop.WAR, "Shut by the siege");
        boolean on = server.getPlayerList().getPlayer(p.getUUID()) != null;
        Workshops.forTestsTick(server);
        helper.assertTrue(Workshops.owned(server, p.getUUID()) == (on ? 0 : 1), "Seized only while somebody is on");
        Sieges.forTestsForget(server, city.id());
        Workshops.sell(p, city);
        Money.forget(server, p.getUUID(), town.id());
        TownGameTests.cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A town's Workers grow wool on a furred body: it waits while there is no chest, goes into one by the Hall, and is saved while it waits. */
    @GameTest(template = "floor", batch = "town_body_goods", timeoutTicks = 200)
    public static void workersGrowAGoodForTheirTown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), "Oakmere").orElseThrow();
        MinecraftServer server = p.server;
        var tribes = dev.primordia.neoforge.tribe.TribeSavedData.get(server);
        Tribe now = tribes.get(town.id()).orElseThrow();
        for (int i = 0; i < 4; i++) {
            UUID kin = UUID.randomUUID();
            now = now.join(kin, dev.primordia.core.tribe.TribeMember.Kind.KIN, 100).withRole(kin, i < 3 ? dev.primordia.core.sim.Roles.BUILDER : dev.primordia.core.sim.Roles.GUARD);
        }
        int workers = (int) now.members().stream().filter(m -> m.kin() && dev.primordia.core.tribe.JobBodies.Plan.of(m.role()).filter(dev.primordia.core.tribe.JobBodies.Plan.WORKER::equals).isPresent()).count();
        var chief = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID());
        tribes.put(now.withCopy(new dev.primordia.core.tribe.ChiefCopy(chief, dev.primordia.core.progress.Diet.OMNIVORE, java.util.Set.of(), dev.primordia.core.progress.StageGoals.Style.KINDRED)));
        var bodies = dev.primordia.neoforge.tribe.JobBodyData.get(server);
        helper.assertTrue(dev.primordia.neoforge.civ.BodyGoods.dawn(server, town) == 0 && Markets.Data.get(server).grown(town.id()).isEmpty(), "A bare body grows nothing");

        List<dev.primordia.core.genome.PartPlacement> parts = new java.util.ArrayList<>(chief.parts());
        parts.add(new dev.primordia.core.genome.PartPlacement("primordia:body_fur", 0, 0, null, 1, false, null));
        bodies.forTestsPut(town.id(), dev.primordia.core.tribe.JobBodies.NONE.with(dev.primordia.core.tribe.JobBodies.Plan.WORKER, chief.withParts(parts)));
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        for (BlockPos b : BlockPos.betweenClosed(hall.offset(-10, -10, -10), hall.offset(10, 10, 10)))
            if (helper.getLevel().getBlockEntity(b) instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity) helper.getLevel().removeBlock(b.immutable(), false);
        dev.primordia.neoforge.civ.BodyGoods.dawn(server, town);
        helper.assertTrue(Markets.Data.get(server).grown(town.id()).equals(java.util.Map.of(WOOL, workers)), "With no chest it waits, one from each of " + workers + ": " + Markets.Data.get(server).grown(town.id()));
        var registries = helper.getLevel().registryAccess();
        CompoundTag saved = Markets.Data.get(server).save(new CompoundTag(), registries);
        helper.assertTrue(Markets.Data.FACTORY.deserializer().apply(saved, registries).grown(town.id()).equals(java.util.Map.of(WOOL, workers)), "And is saved");
        BlockPos at = hall.offset(2, 0, 2);
        helper.getLevel().setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState());
        int put = dev.primordia.neoforge.civ.BodyGoods.dawn(server, town);
        int lies = ((net.minecraft.world.Container) helper.getLevel().getBlockEntity(at)).countItem(Items.WHITE_WOOL);
        helper.assertTrue(put == 2 * workers && lies == put && Markets.Data.get(server).grown(town.id()).isEmpty(), "Then two days of it lie in the barrel: " + lies);
        helper.getLevel().removeBlock(at, false);
        dev.primordia.neoforge.tribe.JobBodyData.forget(server, town.id());
        TownGameTests.cleanUp(helper, tribe);
        helper.succeed();
    }

    /** What a city's people eat and wear moves its prices, and the screen's words say why. */
    @GameTest(template = "floor", batch = "town_market", timeoutTicks = 200)
    public static void aCitysPricesGoByItsPeoplesBodies(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), "Oakmere").orElseThrow();
        MinecraftServer server = p.server;
        for (UUID id : RivalCities.ensureRing(server, town)) {
            RivalCity c = RivalCityData.get(server).get(id).orElseThrow();
            Markets.forTestsForget(server, id);
            var who = dev.primordia.neoforge.civ.rival.CityPeople.needs(server, c);
            helper.assertTrue(who.way() != null, "Its people are known: " + who);
            for (String good : List.of("minecraft:beef", "minecraft:porkchop")) helper.assertTrue(Markets.stock(server, c, good) > 0, "It has " + good);
            String liked = who.uses("minecraft:beef") > 1 ? "minecraft:beef" : who.uses(WHEAT) > 1 ? WHEAT : null;
            if (liked == null) continue;
            String other = liked.equals(WHEAT) ? "minecraft:beef" : WHEAT;
            var m = CityMarket.of(server, c, town.id());
            Markets.forTestsStock(server, c, liked, 5);
            Markets.forTestsStock(server, c, other, 5);
            m = CityMarket.of(server, c, town.id());
            double a = m.pays(liked) / (double) dev.primordia.core.civ.rival.CityGoods.worth(liked), b = m.pays(other) / (double) dev.primordia.core.civ.rival.CityGoods.worth(other);
            helper.assertTrue(a > 1.8 * b && who.why(liked).isPresent() && m.says(other).contains("little use"), "With as much of both it pays more for what they eat: " + a + " and " + b + " by " + who);
        }
        TownGameTests.cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A caravan's crates leave one city and reach the other by dusk. A robbed one's lie on the road, and the city that waited stays short. */
    @GameTest(template = "floor", batch = "town_market", timeoutTicks = 200)
    public static void aRobbedCaravanLeavesAShortage(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), "Oakmere").orElseThrow();
        MinecraftServer server = p.server;
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        List<UUID> ring = RivalCities.ensureRing(server, town);
        RivalCity from = city(server, ring.get(0), at.offset(3000, 0, 0)), to = city(server, ring.get(1), at.offset(3600, 0, 0));
        Markets.forTestsStock(server, from, LEATHER, 14);
        Markets.forTestsStock(server, to, LEATHER, 1);
        long day = helper.getLevel().getDayTime();
        helper.getLevel().setDayTime(day - Math.floorMod(day, 24000L) + 1000);

        Markets.forTestsProfit(server, p.getUUID(), 700);
        Markets.forTestsLot(server, p.getUUID(), "minecraft:iron_ingot", 2, 40);
        Markets.Load load = Markets.forTestsSend(server, from, to).orElseThrow();
        helper.assertTrue(load.item().equals(LEATHER) && load.crates() == 3 && Markets.stock(server, from, LEATHER) == 11 && Markets.stock(server, to, LEATHER) == 1, "Three crates set out: " + load);
        helper.assertTrue(Markets.forTestsSend(server, from, to).isEmpty(), "One caravan at a time");
        // Kept over a restart while it is on the road.
        var registries = helper.getLevel().registryAccess();
        CompoundTag saved = Markets.Data.get(server).save(new CompoundTag(), registries);
        helper.assertTrue(Markets.Data.FACTORY.deserializer().apply(saved, registries).save(new CompoundTag(), registries).equals(saved) && !saved.getList("Loads", 10).isEmpty(), "Saved whole");
        // One broken entry of each kind is left out, and never costs the rest.
        CompoundTag broken = saved.copy(), odd = new CompoundTag();
        broken.getCompound("Cities").put("not a city", new CompoundTag());
        odd.putString("Item", LEATHER);
        broken.getList("Loads", 10).add(0, odd);
        CompoundTag prices = new CompoundTag();
        prices.put("not a city", new CompoundTag());
        broken.getCompound("Seen").put("not a player", new CompoundTag());
        broken.getCompound("Seen").put(p.getUUID().toString(), prices);
        broken.getCompound("Traders").put("not a player", new CompoundTag());
        CompoundTag lots = broken.getCompound("Traders").getCompound(p.getUUID().toString()).getCompound("Lots"), gone = new CompoundTag();
        gone.putInt("Crates", 2);
        gone.putDouble("Paid", 50);
        lots.put("gone:item", gone);
        lots.put(LEATHER, new CompoundTag());
        CompoundTag read = Markets.Data.FACTORY.deserializer().apply(broken, registries).save(new CompoundTag(), registries);
        helper.assertTrue(read.getCompound("Cities").equals(saved.getCompound("Cities")) && read.get("Loads").equals(saved.get("Loads")) && java.util.Objects.equals(read.get("Traders"), saved.get("Traders"))
                && !read.getCompound("Seen").contains("not a player") && read.getCompound("Seen").getCompound(p.getUUID().toString()).isEmpty(), "A broken entry is skipped and the rest is read");
        Markets.forTestsTick(server);
        helper.assertTrue(Markets.load(server, from.id(), to.id()).isPresent(), "Still on the road in the morning");
        helper.getLevel().setDayTime(helper.getLevel().getDayTime() + 11_000);
        Markets.forTestsTick(server);
        helper.assertTrue(Markets.load(server, from.id(), to.id()).isEmpty() && Markets.stock(server, to, LEATHER) == 4, "There by dusk: " + Markets.stock(server, to, LEATHER));

        Markets.forTestsStock(server, to, LEATHER, 1);
        helper.getLevel().setDayTime(helper.getLevel().getDayTime() - 11_000);
        load = Markets.forTestsSend(server, from, to).orElseThrow();
        int liked = RivalCities.relation(server, from, town), waits = RivalCities.relation(server, to, town);
        Markets.robbed(helper.getLevel(), at, from.id(), to.id(), p);
        int lies = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(3), e -> e.getItem().is(Items.LEATHER)).stream().mapToInt(e -> e.getItem().getCount()).sum();
        helper.assertTrue(lies == load.crates() * 16, "Its crates lie on the road: " + lies);
        helper.getLevel().setDayTime(helper.getLevel().getDayTime() + 11_000);
        Markets.forTestsTick(server);
        helper.assertTrue(Markets.stock(server, to, LEATHER) == 1 && CityMarket.of(server, to, town.id()).band(LEATHER) == PriceBand.SCARCE, "And the city goes without");
        helper.assertTrue(RivalCities.relation(server, from, town) < liked && RivalCities.relation(server, to, town) < waits, "Both think less of whoever did it");
        for (ItemEntity e : helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(3))) e.discard();
        TownGameTests.cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A world from before cities had stock: each good starts with the stock its old price stood for, and everything else at rest. */
    @GameTest(template = "floor", batch = "town_market", timeoutTicks = 200)
    public static void oldPricesBecomeStock(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), "Oakmere").orElseThrow();
        MinecraftServer server = p.server;
        RivalCity c = city(server, RivalCities.ensureRing(server, town).get(0), helper.absolutePos(new BlockPos(1, 1, 1)).offset(3000, 0, 0));
        RivalCityData.get(server).forTestsLegacyShelf(c.id(), LEATHER, 6, WorldClock.day(server));
        CityMarket m = CityMarket.of(server, c, town.id());
        helper.assertTrue(m.band(LEATHER) == PriceBand.GLUT, "A flooded market is still flooded: " + m.band(LEATHER));
        helper.assertTrue(m.band(WHEAT) == PriceBand.SHORT && m.band(CLAY) == PriceBand.PLENTY, "The rest starts where it would settle");
        helper.assertTrue(Markets.purse(server, c) == Markets.full(c) && CityGoods.need(c.citizens()) > 0, "With a full purse");
        TownGameTests.cleanUp(helper, tribe);
        helper.succeed();
    }
}
