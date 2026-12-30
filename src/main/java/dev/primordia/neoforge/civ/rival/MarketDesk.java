package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CheerRules;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.MarketRules;
import dev.primordia.core.civ.rival.PriceBand;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.TradeRank;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.civ.rival.WeaponOrders;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.neoforge.civ.Cheer;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.war.PartyGoods;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.MarketPayload;
import dev.primordia.neoforge.network.MarketTradePayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.skill.Skills;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.weapon.Weapons;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The market of a rival city: what its keeper shows a player, and a trade of many goods at once ({@code docs/city-prices.md}).
 * Goods come from and go to the player's inventory and the holds of their town's vehicles parked near by. The money is the
 * player's own and the keeper's purse; a crate sold also counts for the town's route while it carries more that day.
 */
public final class MarketDesk {
    private MarketDesk() {}

    /** How near a town's vehicle has to stand for its hold to count, in blocks. */
    static final int NEAR = 48;

    /** Why nothing is traded, or empty. */
    static Optional<String> closed(ServerPlayer p, RivalCity c, Town t) {
        if (Dealings.paused(p.server, c.id(), t.id())) return Optional.of(Notify.text("civ.dealings.is_stopped", c.name()).getString());
        if (!MarketRules.trades(RivalCities.relation(p.server, c, t))) return Optional.of(Notify.text("civ.market.closed", c.name(), t.name()).getString());
        return Optional.empty();
    }

    /** Shows the market, or shows it again after a trade. */
    static void open(ServerPlayer p, RivalCity c, Town t, Entity keeper) {
        Net.send(p, look(p, c, t, keeper.getId()));
        saw(p, c, t);
    }

    static MarketPayload look(ServerPlayer p, RivalCity c, Town t, int keeper) {
        CityMarket m = CityMarket.of(p, c, t.id());
        List<Slot> slots = slots(p, t);
        int free = 0;
        for (Slot s : slots) if (s.get().isEmpty()) free += Item.DEFAULT_MAX_STACK_SIZE / TradeRoute.CRATE;
        List<MarketPayload.Row> rows = new ArrayList<>();
        double markUp = 0;
        int trading = Skills.of(p.server, p.getUUID()).level(Skill.TRADING), rank = TradeRank.of(trading);
        Map<RivalCity, CityMarket> news = Markets.news(p, c, t.id());
        for (String id : RivalCityRules.GOODS) {
            CityGoods.Good g = m.good(id);
            markUp = g.markUp();
            Optional<Markets.Place> best = Markets.best(news, c, id).or(() -> Markets.best(p, c, id));
            CityGoods.Held then = rank >= TradeRank.TREND ? Markets.tomorrow(p.server, c, id) : new CityGoods.Held(-1, -1);
            rows.add(new MarketPayload.Row(id, g.stock(), g.supply(), g.need(), g.usual(), count(slots, item(id)) / TradeRoute.CRATE,
                    best.map(Markets.Place::city).orElse(""), best.map(Markets.Place::pays).orElse(0), best.map(Markets.Place::blocks).orElse(0), best.map(Markets.Place::daysAgo).orElse(0),
                    then.stock(), then.supply()));
        }
        return new MarketPayload(keeper, c.name(), t.name(), markUp, Markets.purse(p.server, c), Money.balance(p), free, deliveries(p, c, t), trading, rows, Markets.orders(p.server, c));
    }

    /** The player has now seen what this city pays. */
    static void saw(ServerPlayer p, RivalCity c, Town t) {
        CityMarket m = CityMarket.of(p, c, t.id());
        Map<String, Integer> pays = new HashMap<>();
        for (String id : RivalCityRules.GOODS) pays.put(id, m.pays(id));
        Markets.saw(p, c, pays);
    }

    /** Crates that still count for the town's route today, or -1 with no route. */
    private static int deliveries(ServerPlayer p, RivalCity c, Town t) {
        return !TradeRoutes.isOpen(p.server, c.id(), t.id()) ? -1
                : TradeRoutes.left(p.server, c, t);
    }

    /** A trade as the player sent it: everything is worked out again here, and either all of it happens or none. */
    public static void trade(ServerPlayer p, MarketTradePayload msg) {
        Entity e = p.serverLevel().getEntity(msg.entity());
        if (e == null || e.distanceTo(p) > CityTalk.REACH || !RivalCityWorld.keeps(e.getPersistentData().getString(RivalCityWorld.TAG_ROLE)) && !CityFolk.trades(p.server, e)) return;
        Optional<RivalCity> c = RivalCityWorld.cityOf(e).flatMap(id -> RivalCityData.get(p.server).get(id));
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (c.isEmpty() || t.isEmpty() || RivalCityWorld.shut(p, c.get().id())) return;
        deal(p, c.get(), t.get(), msg);
        open(p, c.get(), t.get(), e);
    }

    static boolean deal(ServerPlayer p, RivalCity c, Town t, MarketTradePayload msg) {
        Optional<String> shut = closed(p, c, t);
        if (shut.isPresent()) {
            p.displayClientMessage(net.minecraft.network.chat.Component.literal(shut.get()), true);
            return false;
        }
        CityMarket m = CityMarket.of(p, c, t.id());
        List<Slot> slots = slots(p, t);
        long gets = 0, costs = 0;
        Map<String, Long> each = new HashMap<>();
        int sold = 0, bought = 0;
        for (Map.Entry<String, Integer> x : msg.crates().entrySet()) {
            int n = x.getValue();
            if (n == 0 || !RivalCityRules.GOODS.contains(x.getKey())) return refuse(p, "moved");
            CityGoods.Good g = m.good(x.getKey());
            if (n > 0 ? n > g.whole() : -(long) n * TradeRoute.CRATE > count(slots, item(x.getKey()))) return refuse(p, "moved");
            if (n > 0) {
                costs += g.asksFor(n);
                each.put(x.getKey(), (long) g.asksFor(n));
                bought += n;
            } else {
                gets += g.paysFor(-n);
                each.put(x.getKey(), (long) g.paysFor(-n));
                sold -= n;
            }
        }
        if (sold + bought + msg.weapons().size() == 0) return false;
        Optional<List<Weapon>> weapons = Weapons.forSale(p, msg.weapons());
        if (weapons.isEmpty()) return refuse(p, "moved");
        WeaponOrders.Sale sale = WeaponOrders.sell(Markets.orders(p.server, c), weapons.get());
        int arms = sale.total(), ordered = sale.ordered();
        long gain = gets + arms - costs;
        if (gets + arms != msg.gets() || costs != msg.costs()) return refuse(p, "moved");
        if (gain - ordered > Markets.purse(p.server, c)) return refuse(p, "purse");
        if (-gain > Money.balance(p)) return refuse(p, "money");
        // Tried on copies first: what is sold makes room for what is bought.
        List<ItemStack> after = new ArrayList<>();
        for (Slot s : slots) after.add(s.get().copy());
        for (var x : msg.crates().entrySet()) if (x.getValue() < 0) take(after, item(x.getKey()), -x.getValue() * TradeRoute.CRATE);
        for (var x : msg.crates().entrySet()) if (x.getValue() > 0 && !put(after, item(x.getKey()), x.getValue() * TradeRoute.CRATE)) return refuse(p, "room");

        if (gain > 0) Money.earn(p, (int) gain, MoneyRules.MARKET);
        else if (gain < 0 && !Money.pay(p, (int) -gain, MoneyRules.MARKET)) return refuse(p, "money");
        for (int i = 0; i < slots.size(); i++) if (!ItemStack.matches(slots.get(i).get(), after.get(i))) slots.get(i).set(after.get(i));
        Markets.pay(p.server, c, (int) (ordered - gain)); // what it ordered is paid from money set aside
        if (arms > 0) {
            Weapons.spent(p, msg.weapons());
            Markets.filled(p.server, c, sale.filled().values());
            int orders = sale.filled().size(), others = msg.weapons().size() - orders;
            if (orders > 0) Notify.news(p, Notify.Tone.HINT, orders == 1 ? "civ.market.order" : "civ.market.orders", c.name(), Money.text(ordered), orders);
            if (others > 0) Notify.news(p, Notify.Tone.HINT, others == 1 ? "civ.market.weapon" : "civ.market.weapons", c.name(), Money.text(arms - ordered), others);
        }
        dev.primordia.neoforge.civ.hero.Heroes.traded(p, gets + costs);
        int more = dev.primordia.neoforge.civ.hero.Heroes.sold(p, c.id(), gets, costs);
        if (more > 0) {
            Money.earn(p, more, MoneyRules.MARKET);
            Notify.news(p, Notify.Tone.HINT, "civ.heroes.sold", Money.text(more));
        }
        Markets.traded(p, msg.crates(), each);
        Doors.passed(p.server, c, sold + bought, Doors.at(p, c) && Doors.toll(p.server, c, t.id()) > 0 ? dev.primordia.core.civ.rival.DoorRules.toll(gets, costs, m.markUp()) : 0);

        int counted = 0, won = 0;
        for (var x : msg.crates().entrySet()) {
            if (x.getValue() > 0) {
                m.moved(x.getKey(), -x.getValue());
                Markets.bought(p.server, c, t.id(), x.getKey(), x.getValue());
            } else for (int i = 0; i < -x.getValue(); i++) {
                PriceBand band = m.band(x.getKey());
                if (deliveries(p, c, t) > 0) {
                    won += TradeRoutes.count(p.server, c, t, x.getKey(), band, 0).loyaltyGained();
                    counted++;
                }
                m.moved(x.getKey(), 1);
            }
        }
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRADE_DEAL.get(), SoundSource.NEUTRAL, 1, 1);
        if (sold + bought > 0) Notify.news(p, Notify.Tone.HINT, "civ.market.traded", c.name(), sold, Money.text((int) gets), bought, Money.text((int) costs));
        if (counted > 0) {
            Cheer.drop(p.serverLevel(), p.blockPosition(), p, CheerRules.DELIVERY);
            boolean holds = RivalCityData.get(p.server).existing(c.id(), t.id()).map(s -> s.holds()).orElse(false);
            Notify.news(p, Notify.Tone.HINT, "civ.market.counted", counted, holds ? "loyalty" : "Trade", won);
        }
        return true;
    }

    private static boolean refuse(ServerPlayer p, String why) {
        Notify.bar(p, Notify.Tone.NOTE, "civ.market." + why);
        return false;
    }

    // ---- what the player has at hand --------------------------------------------------------------------------------

    /** One place goods can be. */
    public record Slot(Container of, int at) {
        public ItemStack get() { return of.getItem(at); }

        public void set(ItemStack s) {
            of.setItem(at, s);
            of.setChanged();
        }
    }

    /** The player's pockets, the holds of their town's vehicles and their own near by, and the goods of the party beside them but for what they keep. */
    static List<Slot> slots(ServerPlayer p, Town t) {
        List<Slot> out = new ArrayList<>();
        for (int i = 0; i < p.getInventory().items.size(); i++) out.add(new Slot(p.getInventory(), i));
        for (VehicleEntity v : p.serverLevel().getEntitiesOfClass(VehicleEntity.class, p.getBoundingBox().inflate(NEAR), v -> (t.id().equals(v.town()) || p.getUUID().equals(v.owner())) && !v.knockedOut()))
            for (int i = 0; i < Math.min(v.holdSlots(), v.hold().getContainerSize()); i++) out.add(new Slot(v.hold(), i));
        Container goods = PartyGoods.chest(p);
        for (int i = 0; i < goods.getContainerSize(); i++) out.add(new Slot(goods, i));
        return out;
    }

    public static Item item(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
    }

    /** Only plain goods count: a named or marked stack is never sold by mistake. */
    public static boolean plain(ItemStack s, Item item) {
        return s.is(item) && s.getComponentsPatch().isEmpty();
    }

    static int count(List<Slot> slots, Item item) {
        int n = 0;
        for (Slot s : slots) if (plain(s.get(), item)) n += s.get().getCount();
        return n;
    }

    static void take(List<ItemStack> from, Item item, int n) {
        for (int i = 0; i < from.size() && n > 0; i++) {
            ItemStack s = from.get(i);
            if (!plain(s, item)) continue;
            int by = Math.min(n, s.getCount());
            s.shrink(by);
            if (s.isEmpty()) from.set(i, ItemStack.EMPTY);
            n -= by;
        }
    }

    static boolean put(List<ItemStack> to, Item item, int n) {
        for (ItemStack s : to) {
            if (n == 0 || !plain(s, item)) continue;
            int by = Math.min(n, s.getMaxStackSize() - s.getCount());
            s.grow(by);
            n -= by;
        }
        for (int i = 0; i < to.size() && n > 0; i++) {
            if (!to.get(i).isEmpty()) continue;
            int by = Math.min(n, new ItemStack(item).getMaxStackSize());
            to.set(i, new ItemStack(item, by));
            n -= by;
        }
        return n == 0;
    }

    // ---- tests ------------------------------------------------------------------------------------------------------

    /** The trade a player's screen would send for these crates, priced as the market stands. */
    public static MarketTradePayload forTestsOffer(ServerPlayer p, RivalCity c, Town t, int keeper, Map<String, Integer> crates) {
        CityMarket m = CityMarket.of(p, c, t.id());
        int gets = 0, costs = 0;
        for (var x : crates.entrySet())
            if (x.getValue() > 0) costs += m.good(x.getKey()).asksFor(x.getValue());
            else gets += m.good(x.getKey()).paysFor(-x.getValue());
        return new MarketTradePayload(keeper, crates, gets, costs);
    }

    public static MarketPayload forTestsLook(ServerPlayer p, RivalCity c, Town t, int keeper) {
        return look(p, c, t, keeper);
    }

    public static void forTestsSaw(ServerPlayer p, RivalCity c, Town t) {
        saw(p, c, t);
    }

    /** Opens the market of the speaker's city or else of the nearest to the player's town, with {@code speaker} for the keeper (screenshots). */
    public static boolean forTestsOpen(ServerPlayer p, Entity speaker) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isPresent() && RivalCityWorld.cityOf(speaker).flatMap(id -> RivalCityData.get(p.server).get(id)).isPresent()) {
            open(p, RivalCityWorld.cityOf(speaker).flatMap(id -> RivalCityData.get(p.server).get(id)).get(), t.get(), speaker);
            return true;
        }
        Optional<RivalCity> c = t.stream().flatMap(x -> RivalCities.ensureRing(p.server, x).stream()).flatMap(id -> RivalCityData.get(p.server).get(id).stream()).findFirst();
        c.ifPresent(x -> open(p, x, t.get(), speaker));
        return c.isPresent();
    }
}
